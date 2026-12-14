package io.github.zustuser.yomerune

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode

/**
 * Leaving the quiz and coming back: the cards that were answered must not be asked again as new ones. The quiz is played the way QuizActivity does it:
 * a session of the queue, every answer is stored at once ([SavedStore.saveReview]), and coming back builds the queue again from the store.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "ko-w360dp-h2000dp-xxhdpi")
@ConscryptMode(ConscryptMode.Mode.OFF)
class QuizReenterTest {
    private fun ctx(): Context = ApplicationProvider.getApplicationContext<Context>()

    private fun seed(words: Int): SavedStore {
        Services.appContext = ctx()
        val st = SavedStore(TestSqlDb())
        val now = 1_700_000_000_000L
        val sentence = "予定を確認してから、学校に行きます。"
        val ruby = "[[\"予定\",\"よてい\"],[\"を\",\"\"],[\"確認\",\"かくにん\"],[\"してから、\",\"\"],[\"学校\",\"がっこう\"],[\"に行きます。\",\"\"]]"
        for (i in 0 until words) st.save(sentence, ruby, "語$i", "ご$i", "meaning $i", "명사", 0, "語$i", "ご$i", "", 0, now + i)
        Services.saved = st
        return st
    }

    /** What QuizActivity.start(TODAY) asks for. */
    private fun enter(st: SavedStore, deck: DeckOptions, today: Int): List<Scheduler.Card> =
        Scheduler.queue(st.reviews(), today, deck, 0, st.newCardsStartedOn(today), st.reviewedCardsOn(today), emptySet())

    /** Plays `answers` cards (or until the session is finished): `grade(n, card)` is the grade of the n-th answer; every answer is stored as the app does. */
    private fun play(st: SavedStore, deck: DeckOptions, today: Int, answers: Int, grade: (Int, Scheduler.Card) -> Int): Int {
        val sess = Scheduler.Session(enter(st, deck, today), deck.retryGap, Fsrs.Config.DEFAULT)
        var n = 0
        while (n < answers && !sess.finished()) {
            val g = grade(n, sess.current()!!)
            val c = sess.answer(g, today)
            st.saveReview(c.vocabId, c.state.copy(), today, g)
            n++
        }
        return n
    }

    @Test fun everythingKnownLeavesNothingWhenYouComeBack() {
        val st = seed(10)
        val deck = DeckOptions()
        val today = 20000
        assertEquals(10, enter(st, deck, today).size)
        play(st, deck, today, 1000) { _, _ -> Scheduler.GOOD }
        assertEquals("all 10 new cards were answered: no new card comes back", 0, enter(st, deck, today).size)
    }

    @Test fun cardsThatWereAnsweredAreNotNewAnyMore() {
        val st = seed(10)
        val deck = DeckOptions()
        val today = 20000
        play(st, deck, today, 4) { _, _ -> Scheduler.GOOD } // 4 known, then left
        val back = enter(st, deck, today)
        assertEquals("6 new cards are left, nothing of the 4 comes back", 6, back.size)
    }

    @Test fun notKnownCardsComeBackAsLearningCardsNotAsNewOnes() {
        val st = seed(10)
        val deck = DeckOptions()
        val today = 20000
        play(st, deck, today, 3) { _, _ -> Scheduler.AGAIN } // 3 times "not known", then left
        val back = enter(st, deck, today)
        val newOnes = back.count { Scheduler.isNew(it.state) }
        assertEquals("7 cards were never answered: they are the new ones (the day allows 10 - 3 started)", 7, newOnes)
        assertEquals("the 3 that were not known are still to be learned today", 3, back.size - newOnes)
    }

    @Test fun finishedAfterRetriesLeavesNothing() {
        val st = seed(10)
        val deck = DeckOptions()
        val today = 20000
        play(st, deck, today, 1000) { n, _ -> if (n < 10) Scheduler.AGAIN else Scheduler.GOOD }
        assertEquals(0, enter(st, deck, today).size)
    }

    /** A bonus session ("새 카드 더 하기"): the next MORE_CARDS new cards, whatever the day allows; `answers` of them are played, the grade is `g`. */
    private fun bonus(st: SavedStore, deck: DeckOptions, today: Int, answers: Int, g: Int): Int {
        val next = Scheduler.freshOrdered(st.reviews(), today, deck, emptySet()).take(Scheduler.MORE_CARDS)
        val sess = Scheduler.Session(next, deck.retryGap, Fsrs.Config.DEFAULT)
        var n = 0
        while (n < answers && !sess.finished()) {
            val c = sess.answer(g, today)
            st.saveReview(c.vocabId, c.state.copy(), today, g)
            n++
        }
        return next.size
    }

    @Test fun afterBonusSessionsTheDayAsksForNothingNew() {
        val st = seed(60)
        val deck = DeckOptions()
        val today = 20000
        val seen = StringBuilder()
        play(st, deck, today, 1000) { _, _ -> Scheduler.GOOD }
        seen.append("after the day: ").append(enter(st, deck, today).size)
        for (k in 1..3) {
            bonus(st, deck, today, 1000, Scheduler.GOOD)
            seen.append(" | after bonus $k: ").append(enter(st, deck, today).size)
        }
        // a bonus session that is left after 3 answers
        bonus(st, deck, today, 3, Scheduler.GOOD)
        seen.append(" | bonus left after 3 good: ").append(enter(st, deck, today).size)
        bonus(st, deck, today, 3, Scheduler.AGAIN)
        val back = enter(st, deck, today)
        seen.append(" | after 3 not known: ").append(back.size).append(" (new ").append(back.count { Scheduler.isNew(it.state) }).append(")")
        assertEquals("sizes", "after the day: 0 | after bonus 1: 0 | after bonus 2: 0 | after bonus 3: 0 | bonus left after 3 good: 0 | after 3 not known: 3 (new 0)", seen.toString())
    }

    /** What the user described: the reviews are nearly done, some new cards are studied (known / unsure / not known), the quiz is left and entered again. */
    @Test fun theCountsBeforeLeavingAndAfterComingBack() {
        val st = seed(30)
        val deck = DeckOptions()
        val today = 20000
        // 6 words were learned on an earlier day: they are the reviews, due today
        val earlier = st.reviews().take(6)
        for (c in earlier) st.saveReview(c.vocabId, Scheduler.grade(Scheduler.State(), Scheduler.GOOD, today - 3).also { it.dueDay = today }, today - 3, Scheduler.GOOD)
        val sess = Scheduler.Session(enter(st, deck, today), deck.retryGap, Fsrs.Config.DEFAULT)
        val seen = StringBuilder("start " + sess.remainingNew() + "/" + sess.remainingReview())
        fun answer(g: Int) {
            val c = sess.answer(g, today)
            st.saveReview(c.vocabId, c.state.copy(), today, g)
        }
        repeat(5) { answer(Scheduler.GOOD) } // 5 of the 6 reviews, one is left
        seen.append(" | reviews nearly done " + sess.remainingNew() + "/" + sess.remainingReview())
        // the new cards: 2 known (one day later), 2 unsure, 2 not known
        val grades = listOf(Scheduler.GOOD, Scheduler.GOOD, Scheduler.HARD, Scheduler.HARD, Scheduler.AGAIN, Scheduler.AGAIN)
        var left = 0
        while (left < 7 && !sess.finished()) { // the reviews' last card first (1), then the new ones
            val c = sess.current()!!
            if (!Scheduler.isNew(c.state)) { answer(Scheduler.GOOD); left++; continue }
            break
        }
        for (g in grades) answer(g)
        seen.append(" | after 6 new cards " + sess.remainingNew() + "/" + sess.remainingReview())
        val back = Scheduler.Session(enter(st, deck, today), deck.retryGap, Fsrs.Config.DEFAULT)
        seen.append(" | back " + back.remainingNew() + "/" + back.remainingReview())
        // 10 new cards a day, 6 studied (2 known, 2 unsure, 2 not known): 4 were never shown. They are the new cards after coming back, nothing is added;
        // the 4 that are still being learned are reviews of the day now (before leaving the counter still counted them as new ones)
        assertEquals("start 10/6 | reviews nearly done 10/1 | after 6 new cards 8/0 | back 4/4", seen.toString())
        assertEquals("the day gives no more new cards than it allowed", 10 - 6, back.remainingNew())
        assertEquals("nothing is lost or added: what was left is what is asked", sess.remaining(), back.remaining())
    }

    /** "다시 보지 않기" on new cards: they count against today's new cards (QuizActivity keeps them in Settings.droppedNew), so no other card takes their place. */
    @Test fun newCardsLeftOutAreNotReplacedWhenYouComeBack() {
        val st = seed(30)
        val settings = Settings(ctx())
        val deck = DeckOptions()
        val today = 20000
        val sess = Scheduler.Session(enter(st, deck, today), deck.retryGap, Fsrs.Config.DEFAULT)
        repeat(2) { val c = sess.answer(Scheduler.GOOD, today); st.saveReview(c.vocabId, c.state.copy(), today, Scheduler.GOOD) }
        val excluded = HashSet<Long>()
        repeat(3) { // swiped to the left: left out of the quiz, as QuizActivity.never does it
            val c = sess.drop()
            excluded.add(c.vocabId)
            settings.setDroppedNew(today, settings.droppedNew(today) + c.vocabId)
        }
        val before = sess.remainingNew()
        val back = Scheduler.queue(st.reviews(), today, deck, 0, settings.newCardsUsed(st, today), st.reviewedCardsOn(today), excluded)
        assertEquals("10 new cards: 2 answered, 3 left out, 5 still to come before leaving", 5, before)
        assertEquals("and the same 5 after coming back (not 8)", 5, back.count { Scheduler.isNew(it.state) })
        assertEquals("another day keeps nothing of it", emptySet<Long>(), settings.droppedNew(today + 1))
    }

    /** A word with no example left cannot be asked: it is not a card, so it does not hold a place among today's new cards that another card fills later. */
    @Test fun aWordThatCannotBeAskedTakesNoPlace() {
        val st = seed(12)
        val deck = DeckOptions()
        val today = 20000
        val first = st.reviews().first().vocabId
        st.unsaveExample(first, "予定を確認してから、学校に行きます。") // its only example is gone, the word stays
        assertEquals("the word is still saved", true, st.list("", false).any { it.id == first })
        val q = enter(st, deck, today)
        assertEquals("not in the quiz", false, q.any { it.vocabId == first })
        assertEquals("10 new cards that can all be asked", 10, q.size)
        play(st, deck, today, 4) { _, _ -> Scheduler.GOOD }
        assertEquals("4 answered, 6 left: the count only goes down", 6, enter(st, deck, today).size)
    }

    /**
     * The quiz left open over the start of a day (4:00): an answer of the old session was stored under the day that is over, so the new day counted no new card
     * as started and coming back gave all 10 again. QuizActivity now loads the new day's quiz before anything is stored (newDayReload); this is the rule it keeps.
     */
    @Test fun anAnswerCountsForTheDayItIsStoredUnder() {
        val st = seed(40)
        val deck = DeckOptions()
        val yesterday = 20000
        val today = yesterday + 1
        play(st, deck, yesterday, 1000) { _, _ -> Scheduler.GOOD } // yesterday's 10 new cards
        val c = Scheduler.freshOrdered(st.reviews(), today, deck).first() // a new card answered this morning in the session that stayed open
        st.saveReview(c.vocabId, Scheduler.grade(c.state, Scheduler.GOOD, yesterday), yesterday, Scheduler.GOOD) // stored under the old day (the bug)
        assertEquals("stored under yesterday: today still gives 10 new cards", 10, enter(st, deck, today).count { Scheduler.isNew(it.state) })
        val d = Scheduler.freshOrdered(st.reviews(), today, deck).first()
        st.saveReview(d.vocabId, Scheduler.grade(d.state, Scheduler.GOOD, today), today, Scheduler.GOOD) // stored under today (the reloaded quiz)
        assertEquals("stored under today: 9 are left", 9, enter(st, deck, today).count { Scheduler.isNew(it.state) })
        // the day starts at 4:00: 3:59 is still the day before
        val tz = java.util.TimeZone.getTimeZone("UTC")
        val four = 20001L * 86400000L + 4 * 3600000L
        assertEquals(20000, Scheduler.today(four - 60000, tz, 4, 0))
        assertEquals(20001, Scheduler.today(four, tz, 4, 0))
    }
}
