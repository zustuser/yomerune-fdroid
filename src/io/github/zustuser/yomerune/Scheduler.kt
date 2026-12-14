package io.github.zustuser.yomerune

import java.util.TimeZone

/**
 * Review schedule of the in-app quiz: FSRS (docs/FSRS_PLAN.md; before version 0.10 a Leitner box scheme, docs/PLAN.md 4.8) with day
 * granularity and three grades. The queue, the daily limits, the session and the undo are the same for both. Pure logic; the date is
 * always passed in so midnight boundaries can be tested.
 */
object Scheduler {
    /** Grades: not known, unsure, known. */
    const val AGAIN = 0
    const val HARD = 1
    const val GOOD = 2

    /** The days of the boxes of the old Leitner scheme: FSRS keeps the box column up to date from the stability (see [Fsrs.boxOf]). */
    @JvmField val INTERVAL = intArrayOf(0, 1, 3, 7, 14, 30)
    @JvmField val MAX_BOX = INTERVAL.size - 1

    /** A failed card comes back after at least this many other cards in the same session. */
    const val RETRY_GAP = 3

    /**
     * One card's review state. dueDay and lastDay count days since the epoch in local time; reps == 0 means never reviewed.
     * [stability] <= 0 means "not stored" (a card an older version reviewed): it is worked out from [box].
     */
    class State {
        @JvmField var stability = 0.0
        @JvmField var difficulty = 0.0

        /** [Fsrs.NEW], [Fsrs.LEARNING], [Fsrs.REVIEW] or [Fsrs.RELEARNING]. */
        @JvmField var fstate = Fsrs.NEW
        @JvmField var box = 0
        @JvmField var dueDay = 0
        @JvmField var reps = 0
        @JvmField var lapses = 0
        @JvmField var lastDay = -1

        fun copy(): State {
            val s = State()
            s.stability = stability
            s.difficulty = difficulty
            s.fstate = fstate
            s.box = box
            s.dueDay = dueDay
            s.reps = reps
            s.lapses = lapses
            s.lastDay = lastDay
            return s
        }
    }

    class Card(@JvmField val vocabId: Long, @JvmField var state: State)

    /** The share of a session that is kept for the new cards when many reviews are due: 1/[NEW_SHARE]. */
    const val NEW_SHARE = 3

    /** The study day number: a new day starts at `dayStartHour`:`dayStartMinute` local time, before it it is still the day before. Without them the day starts at midnight. */
    @JvmStatic
    @JvmOverloads
    fun today(nowMillis: Long, tz: TimeZone, dayStartHour: Int = 0, dayStartMinute: Int = 0): Int =
        Math.floorDiv(nowMillis + tz.getOffset(nowMillis) - (dayStartHour * 60L + dayStartMinute) * 60000L, 86400000L).toInt()

    /** The study day of right now with the 단어장 settings (a new day starts at `o.dayStart`:`o.dayStartMin`). */
    @JvmStatic
    fun today(o: DeckOptions): Int = today(System.currentTimeMillis(), TimeZone.getDefault(), o.dayStart, o.dayStartMin)

    /** How many cards the session of `today` has (the number on the quiz button). */
    @JvmStatic
    @JvmOverloads
    fun dueCount(s: SavedStore, deck: DeckOptions, today: Int, excluded: Set<Long> = emptySet(), newUsed: Int = s.newCardsStartedOn(today)): Int =
        queue(s.reviews(), today, deck, 0, newUsed, s.reviewedCardsOn(today), excluded).size

    /** A "random" order that is the same for the whole day, so a card does not move when the queue is built again. */
    @JvmStatic
    fun dayRandom(vocabId: Long, today: Int): Long = ((vocabId * 2654435761L + today * 40503L) and 0xFFFFFFFFL) % 100003L

    /**
     * The state after a grade. FSRS rating = grade + 1 (not known = again, unsure = hard, known = good). "Not known" keeps the card in
     * (re)learning and due today (the session shows it again a few cards later). "Unsure" does the same for a card that is still being learned
     * (a new card, or one that was failed today): like Anki's Hard on a learning step it repeats the step instead of finishing it, and the session
     * shows the card again later (twice as far as after "not known"). Every other answer makes the card a review card with the FSRS interval
     * ("unsure" on a review card gives the FSRS hard interval). The same day's answers use the short-term stability formula, like Anki's learning
     * steps do. [vocabId] seeds the fuzz.
     */
    @JvmStatic
    @JvmOverloads
    fun grade(s: State, grade: Int, today: Int, cfg: Fsrs.Config = Fsrs.Config.DEFAULT, vocabId: Long = 0L): State {
        val n = s.copy()
        val rating = grade + 1
        val first = s.reps == 0
        val learning = first || s.fstate == Fsrs.LEARNING || s.fstate == Fsrs.RELEARNING // a card that is still being learned
        var stab = s.stability
        var diff = s.difficulty
        if (!first && stab <= 0.0) { // reviewed by an older version: the box tells how well it is remembered
            stab = Fsrs.legacyStability(s.box)
            diff = Fsrs.initialDifficulty(cfg, Fsrs.GOOD)
        }
        val mem = DoubleArray(2)
        Fsrs.review(cfg, first, stab, diff, if (s.lastDay < 0) 0 else maxOf(0, today - s.lastDay), rating, mem)
        n.stability = mem[0]
        n.difficulty = mem[1]
        n.reps = s.reps + 1
        n.lastDay = today
        if (grade == AGAIN) {
            if (s.fstate == Fsrs.REVIEW || (!first && s.fstate == Fsrs.NEW)) n.lapses = s.lapses + 1 // a review card (or one of an older version) was forgotten
            n.fstate = if (first || s.fstate == Fsrs.LEARNING) Fsrs.LEARNING else Fsrs.RELEARNING
            n.dueDay = today
        } else if (grade == HARD && learning) {
            n.fstate = if (first || s.fstate == Fsrs.LEARNING) Fsrs.LEARNING else Fsrs.RELEARNING // no lapse: the card was not forgotten again
            n.dueDay = today
        } else {
            n.fstate = Fsrs.REVIEW
            n.dueDay = today + Fsrs.fuzzed(cfg, Fsrs.nextInterval(cfg, n.stability), vocabId * 1315423911L + n.reps)
        }
        n.box = Fsrs.boxOf(n.stability, n.fstate)
        return n
    }

    /** Days until the next review if `grade` is chosen (0 = again in this session), for the button labels. */
    @JvmStatic
    @JvmOverloads
    fun daysAfter(s: State, grade: Int, today: Int, cfg: Fsrs.Config = Fsrs.Config.DEFAULT, vocabId: Long = 0L): Int =
        grade(s, grade, today, cfg, vocabId).dueDay - today

    @JvmStatic
    fun dayLabel(days: Int): String = when {
        days <= 0 -> "지금 다시"
        days >= 30 && days % 30 == 0 -> "${days / 30}개월 뒤"
        else -> "${days}일 뒤"
    }

    /**
     * When a card comes back, like Anki: minutes in steps of 10 ("<10분" = within 10 minutes, "30분" = exactly), hours, days, months.
     * The schedule itself is in days; a card marked "not known" (days <= 0) comes back after about `retryGap` other cards, counted as one minute
     * each. With `detail` off it is the plain day label.
     */
    @JvmStatic
    fun intervalLabel(days: Int, retryGap: Int, detail: Boolean): String {
        if (!detail) return dayLabel(days)
        val m = if (days <= 0) maxOf(1, retryGap) else days * 1440
        return when {
            m < 60 -> if (m % 10 == 0) "${m}분" else "<${(m + 9) / 10 * 10}분"
            m < 1440 -> if (m % 60 == 0) "${m / 60}시간" else "<${(m + 59) / 60}시간"
            days < 30 -> "${days}일"
            days % 30 == 0 -> "${days / 30}개월"
            else -> "<${(days + 29) / 30}개월"
        }
    }

    @JvmStatic
    fun isNew(s: State): Boolean = s.reps == 0

    /**
     * Cards for a session: the due cards (oldest due date first), then new cards (oldest first) up to what is left of the daily
     * allowance, together at most `cap`.
     *
     * @param newDoneToday how many new cards were already started today (earlier sessions count against the allowance)
     */
    @JvmStatic
    fun queue(all: List<Card>, today: Int, newLimit: Int, newDoneToday: Int, cap: Int): List<Card> {
        val o = DeckOptions()
        o.newPerDay = newLimit
        o.cap = cap
        return queue(all, today, o, 0, newDoneToday, 0)
    }

    /**
     * The queue of a session with the 단어장 settings: due cards (at most `maxReviews` per day, counting `reviewedToday`
     * cards already reviewed today), then new cards (at most `newPerDay + extraNew` per day, counting `newDoneToday`), in the
     * chosen orders, cut at `cap + extraNew`.
     */
    @JvmStatic
    @JvmOverloads
    fun queue(all: List<Card>, today: Int, o: DeckOptions, extraNew: Int, newDoneToday: Int, reviewedToday: Int, excluded: Set<Long> = emptySet()): List<Card> {
        val due = ArrayList<Card>()
        val fresh = ArrayList<Card>()
        for (c in all) {
            if (excluded.contains(c.vocabId)) continue // a word left out of the quiz ("다시 보지 않기")
            if (isNew(c.state)) fresh.add(c) else if (c.state.dueDay <= today) due.add(c)
        }
        val randomReviews = o.reviewOrder == DeckOptions.REVIEW_RANDOM
        due.sortWith(Comparator { a, b ->
            when {
                randomReviews -> dayRandom(a.vocabId, today).compareTo(dayRandom(b.vocabId, today))
                a.state.dueDay != b.state.dueDay -> if (a.state.dueDay < b.state.dueDay) -1 else 1
                else -> a.vocabId.compareTo(b.vocabId)
            }
        })
        sortFresh(fresh, o, today)
        val freshAllowed = allowedNew(fresh.size, o, extraNew, newDoneToday)
        val reviewAllowed = allowedReviews(due.size, o, reviewedToday)
        // a session of one size: `cap` > 0 cuts the queue; 0 (what the app uses: the setting is gone) means no cut, the session is all that is left for today
        val cap = if (o.cap <= 0) Int.MAX_VALUE else maxOf(0, o.cap + extraNew)
        // The reviews come first, but they must not use the whole session: with many reviews due, the new cards that the day allows would never get a place
        // (a quiz that said 0 new cards until enough reviews were done). A third of the session is kept for them (the new cards that are allowed, no more
        // than there are), the reviews fill the rest, and the new cards then fill what the reviews leave.
        val reserve = minOf(freshAllowed, cap / NEW_SHARE) // a session of fewer than NEW_SHARE cards keeps no place for new cards
        val reviewsTaken = minOf(reviewAllowed, cap - reserve)
        val freshTaken = minOf(freshAllowed, cap - reviewsTaken)
        return place(due.subList(0, reviewsTaken), fresh.subList(0, freshTaken), o.newPlace)
    }

    /**
     * The reviews and the new cards of a session in the chosen order ([DeckOptions.newPlace]): after the reviews, before them, or spread evenly over the whole
     * session (n new cards among t cards: the j-th stands at floor((j + 0.5) * t / n), the reviews fill the other places in their order). Each kind keeps its order.
     */
    @JvmStatic
    fun place(reviews: List<Card>, news: List<Card>, where: Int): List<Card> {
        val out = ArrayList<Card>(reviews.size + news.size)
        when {
            news.isEmpty() || reviews.isEmpty() || where == DeckOptions.NEW_AFTER -> {
                out.addAll(reviews)
                out.addAll(news)
            }
            where == DeckOptions.NEW_BEFORE -> {
                out.addAll(news)
                out.addAll(reviews)
            }
            else -> {
                val total = reviews.size + news.size
                var j = 0
                var r = 0
                for (k in 0 until total) out.add(if (j < news.size && k == ((j + 0.5) * total / news.size).toInt()) news[j++] else reviews[r++])
            }
        }
        return out
    }

    /** The new cards in the chosen order (oldest first, or the order of the day that is random). */
    private fun sortFresh(fresh: MutableList<Card>, o: DeckOptions, today: Int) {
        val randomNew = o.newOrder == DeckOptions.NEW_RANDOM
        fresh.sortWith(Comparator { a, b ->
            if (randomNew) dayRandom(a.vocabId, today).compareTo(dayRandom(b.vocabId, today)) else a.vocabId.compareTo(b.vocabId)
        })
    }

    /** The new cards the day still allows (`newPerDay + extraNew` minus the ones started today), at most [fresh] of them. */
    private fun allowedNew(fresh: Int, o: DeckOptions, extraNew: Int, newDoneToday: Int): Int = minOf(fresh, maxOf(0, o.newPerDay + extraNew - newDoneToday))

    /** The reviews the day still allows (all that are due when `maxReviews` is 0), at most [due] of them. */
    private fun allowedReviews(due: Int, o: DeckOptions, reviewedToday: Int): Int = minOf(due, if (o.maxReviews == 0) due else maxOf(0, o.maxReviews - reviewedToday))

    /**
     * How many cards are still left for today: the reviews that are due (cards left over from yesterday are due as well) and the new cards the day allows,
     * with no cut at the size of one session ([queue] cuts at `cap`, so a session of 30 is not "done" while more are waiting).
     */
    @JvmStatic
    @JvmOverloads
    fun leftToday(all: List<Card>, today: Int, o: DeckOptions, extraNew: Int, newDoneToday: Int, reviewedToday: Int, excluded: Set<Long> = emptySet()): Int {
        var due = 0
        var fresh = 0
        for (c in all) {
            if (excluded.contains(c.vocabId)) continue
            if (isNew(c.state)) fresh++ else if (c.state.dueDay <= today) due++
        }
        return allowedNew(fresh, o, extraNew, newDoneToday) + allowedReviews(due, o, reviewedToday)
    }

    /** The size of a session of 「새 카드 더 하기」 or 「복습 미리 더 하기」. */
    const val MORE_CARDS = 10

    /**
     * The new cards that nobody has started, the next one first (the chosen order), without the words left out of the quiz. 「새 카드 더 하기」 takes its
     * [MORE_CARDS] from here whatever the day allows: it does not matter how many new cards today has used.
     */
    @JvmStatic
    @JvmOverloads
    fun freshOrdered(all: List<Card>, today: Int, o: DeckOptions, excluded: Set<Long> = emptySet()): List<Card> {
        val fresh = ArrayList<Card>()
        for (c in all) if (!excluded.contains(c.vocabId) && isNew(c.state)) fresh.add(c)
        sortFresh(fresh, o, today)
        return fresh
    }

    /**
     * The review cards that are not due yet, the one that comes due soonest first (a card that was answered today is not one of them: it was just
     * reviewed). 「복습 미리 더 하기」 takes its [MORE_CARDS] from here.
     */
    @JvmStatic
    @JvmOverloads
    fun aheadOrdered(all: List<Card>, today: Int, excluded: Set<Long> = emptySet()): List<Card> =
        all.filter { !excluded.contains(it.vocabId) && !isNew(it.state) && it.state.dueDay > today && it.state.lastDay != today }
            .sortedWith(compareBy<Card>({ it.state.dueDay }, { it.vocabId }))

    /** [leftToday] for the saved cards, as the quiz button, the home and the end of the quiz show it. */
    @JvmStatic
    @JvmOverloads
    fun leftCount(s: SavedStore, deck: DeckOptions, today: Int, excluded: Set<Long> = emptySet(), newUsed: Int = s.newCardsStartedOn(today)): Int =
        leftToday(s.reviews(), today, deck, 0, newUsed, s.reviewedCardsOn(today), excluded)

    /** A running session: grading, retrying failed cards a few cards later, and undo. */
    class Session @JvmOverloads constructor(cards: List<Card>, private val retryGap: Int = RETRY_GAP, private val cfg: Fsrs.Config = Fsrs.Config.DEFAULT) {
        private class Undo(
            val queueBefore: List<Card>, val card: Card, val stateBefore: State, val wasGraduation: Boolean, val wasGood: Boolean,
            val dropped: Boolean = false
        )

        private val queue: MutableList<Card> = ArrayList(cards)

        /** The cards that were new when the session began: a new card that was failed stays one of them (it still has to be learned). */
        private val fresh: Set<Card> = cards.filter { Scheduler.isNew(it.state) }.toHashSet()
        private val undos = ArrayList<Undo>()
        private var total = cards.size
        private var graduated = 0
        private var good = 0

        fun current(): Card? = if (queue.isEmpty()) null else queue[0]

        fun finished(): Boolean = queue.isEmpty()

        /** Cards that left the queue for good (anything but "not known"). */
        fun graduated(): Int = graduated

        fun total(): Int = total

        fun knownCount(): Int = good

        fun remaining(): Int = queue.size

        /** How many of the cards still to come were new when the session began (the left number of the counter of the quiz). */
        fun remainingNew(): Int = queue.count { it in fresh }

        /** How many of the cards still to come are reviews (the right number of the counter of the quiz). */
        fun remainingReview(): Int = queue.count { it !in fresh }

        /** Applies a grade to the current card and returns the card with its new state. */
        fun answer(grade: Int, today: Int): Card {
            val c = queue[0]
            val before = ArrayList(queue)
            val prev = c.state
            queue.removeAt(0)
            c.state = Scheduler.grade(prev, grade, today, cfg, c.vocabId)
            // a card that is due today again stays in the session: "not known", and "unsure" while the card is still being learned (that one waits twice as long)
            val grad = c.state.dueDay > today
            if (grad) {
                graduated++
                if (grade == GOOD) good++
            } else {
                queue.add(minOf(queue.size, if (grade == HARD) retryGap * 2 else retryGap), c)
            }
            undos.add(Undo(before, c, prev, grad, grade == GOOD))
            return c
        }

        /** The current card leaves the session without a grade (it is left out of the quiz for good): the session is one card shorter. */
        fun drop(): Card {
            val c = queue[0]
            val before = ArrayList(queue)
            queue.removeAt(0)
            total--
            undos.add(Undo(before, c, c.state, wasGraduation = false, wasGood = false, dropped = true))
            return c
        }

        fun canUndo(): Boolean = undos.isNotEmpty()

        /** Whether the next [undo] takes back a [drop] (no review is stored for it, so the screen has nothing to restore in the database). */
        fun nextUndoIsDrop(): Boolean = undos.isNotEmpty() && undos[undos.size - 1].dropped

        /** Reverts the last grade; returns the card and, in [Card.state], the state it has again. */
        fun undo(): Card {
            val u = undos.removeAt(undos.size - 1)
            queue.clear()
            queue.addAll(u.queueBefore)
            u.card.state = u.stateBefore
            if (u.dropped) total++
            if (u.wasGraduation) {
                graduated--
                if (u.wasGood) good--
            }
            return u.card
        }
    }
}
