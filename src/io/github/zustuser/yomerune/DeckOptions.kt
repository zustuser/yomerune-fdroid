package io.github.zustuser.yomerune

/**
 * The 단어장 settings (docs/PLAN.md, taken from the Anki deck options and fitted to the Leitner quiz): daily limits, session size,
 * the retry gap, the display order and when a study day starts. Stored as one short string. Android-free.
 */
class DeckOptions {
    @JvmField var newPerDay = 10

    /** Most review cards per day; 0 = no limit. */
    @JvmField var maxReviews = 0

    /** Most cards (reviews + new) in one session. */
    @JvmField var cap = 0 // 0 = no limit: a session is all that is left for today (it was 30: 40 reviews came in two parts)

    /** A card marked "not known" comes back after this many other cards of the session. */
    @JvmField var retryGap = 3
    @JvmField var newOrder = NEW_SAVED
    @JvmField var reviewOrder = REVIEW_DUE

    /** Where the new cards of a session stand among its reviews: [NEW_AFTER] (default), [NEW_MIXED] (spread evenly), [NEW_BEFORE]. Kept in a preference of its own. */
    @JvmField var newPlace = NEW_AFTER

    /** The study day starts at this hour (0 = midnight): before it, it is still yesterday. */
    @JvmField var dayStart = 4

    /** ... and at this minute of that hour (0-59). */
    @JvmField var dayStartMin = 0

    /** The start time is shown with AM/PM (12 hours) instead of 24 hours. */
    @JvmField var ampm = false

    /** The quiz buttons show when a card comes back like Anki (<10 minutes, 2 hours, 3 days, 1 month), not only in days. */
    @JvmField var detail = true

    /** FSRS (docs/FSRS_PLAN.md): the wanted chance to recall a card when it is shown again, in percent. */
    @JvmField var retention = 90

    /** The longest time between two reviews of a card, in days. */
    @JvmField var maxInterval = Fsrs.MAX_INTERVAL

    /** A small spread of the intervals so that cards learnt together do not all come back on one day (the same card always gets the same day). */
    @JvmField var fuzz = true

    /** The seven numbers an older version knows (it clamps the hour to 0-8); the newer ones follow in [encodeExtra]. */
    fun encode(): String = "$newPerDay,$maxReviews,$cap,$retryGap,$newOrder,$reviewOrder,$dayStart"

    /** What was added later (minute, AM/PM, detailed labels), kept in its own preference so that an older version still reads [encode]. */
    fun encodeExtra(): String = "$dayStartMin,${if (ampm) 1 else 0},${if (detail) 1 else 0},$retention,$maxInterval,${if (fuzz) 1 else 0}"

    fun applyExtra(s: String?) {
        val p = s?.split(",") ?: return
        if (p.size != 3 && p.size != 6) return // 3: written before FSRS
        try {
            dayStartMin = clamp(p[0].toInt(), R_MINUTE)
            ampm = p[1].toInt() == 1
            detail = p[2].toInt() != 0
            if (p.size == 6) {
                retention = clamp(p[3].toInt(), R_RETENTION)
                maxInterval = clamp(p[4].toInt(), R_MAX_INTERVAL)
                fuzz = p[5].toInt() != 0
            }
        } catch (e: NumberFormatException) {
            // keep the defaults
        }
    }

    fun copy(): DeckOptions = decode(encode()).also {
        it.applyExtra(encodeExtra())
        it.newPlace = newPlace
    }

    companion object {
        /** New cards: in the order they were saved / in an order that is random but the same all day. */
        const val NEW_SAVED = 0
        const val NEW_RANDOM = 1

        /** Review cards: the most overdue first / random (the same all day). */
        const val REVIEW_DUE = 0

        /** [newPlace]: after the reviews, spread evenly between them, before them. */
        const val NEW_AFTER = 0
        const val NEW_MIXED = 1
        const val NEW_BEFORE = 2
        const val REVIEW_RANDOM = 1

        /** {min, max, step} of the numbers the settings screen changes with - and +. */
        @JvmField val R_NEW = intArrayOf(0, 200, 5)
        @JvmField val R_REVIEWS = intArrayOf(0, 1000, 10)
        @JvmField val R_CAP = intArrayOf(0, 200, 5)
        @JvmField val R_RETRY = intArrayOf(0, 10, 1)
        @JvmField val R_DAYSTART = intArrayOf(0, 23, 1)
        @JvmField val R_MINUTE = intArrayOf(0, 59, 1)
        @JvmField val R_RETENTION = intArrayOf(Fsrs.RETENTION_MIN, Fsrs.RETENTION_MAX, 1)
        @JvmField val R_MAX_INTERVAL = intArrayOf(1, Fsrs.MAX_INTERVAL, 30)

        /**
         * The value after pressing - (dir = -1) or + (dir = +1) on a number with the given range: the next multiple of the step in that
         * direction (a typed 37 goes to 40 or 35), kept within the range.
         */
        @JvmStatic
        fun stepped(value: Int, dir: Int, range: IntArray): Int {
            val s = range[2]
            val next = if (dir > 0) (Math.floorDiv(value, s) + 1) * s else (-Math.floorDiv(-value, s) - 1) * s
            return clamp(next, range)
        }

        /** A typed number brought into the range. */
        @JvmStatic
        fun clamped(value: Int, range: IntArray): Int = clamp(value, range)

        /** Defaults for anything missing or unreadable; every number is brought into its range. */
        @JvmStatic
        fun decode(s: String?): DeckOptions {
            val o = DeckOptions()
            if (s == null) return o
            val p = s.split(",").dropLastWhile { it.isEmpty() }
            if (p.size != 7) return o
            try {
                o.newPerDay = clamp(p[0].toInt(), R_NEW)
                o.maxReviews = clamp(p[1].toInt(), R_REVIEWS)
                o.cap = clamp(p[2].toInt(), R_CAP)
                o.retryGap = clamp(p[3].toInt(), R_RETRY)
                o.newOrder = if (p[4].toInt() == NEW_RANDOM) NEW_RANDOM else NEW_SAVED
                o.reviewOrder = if (p[5].toInt() == REVIEW_RANDOM) REVIEW_RANDOM else REVIEW_DUE
                o.dayStart = clamp(p[6].toInt(), R_DAYSTART)
            } catch (e: NumberFormatException) {
                return DeckOptions()
            }
            return o
        }

        private fun clamp(v: Int, r: IntArray): Int = maxOf(r[0], minOf(r[1], v))
    }
}
