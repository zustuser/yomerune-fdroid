package io.github.zustuser.yomerune

/**
 * FSRS-6, the memory model of Anki's spaced repetition (docs/FSRS_PLAN.md). The formulas, the 21 default parameters and their bounds are the
 * ones of py-fsrs 6.3.3 (open-spaced-repetition); tools/fsrs_reference.tsv holds values made by that library and the JVM checks compare them.
 *
 * A card has a stability S (the days until the chance to recall it falls to 90%) and a difficulty D (1..10). Pure functions without
 * allocation (the results go into a caller's array), Android-free. Ratings: 1 again, 2 hard, 3 good, 4 easy.
 */
object Fsrs {
    const val PARAM_COUNT = 21

    const val AGAIN = 1
    const val HARD = 2
    const val GOOD = 3
    const val EASY = 4

    /** The state of a card: not reviewed yet, in its first learning, a review card, and learning again after a lapse. */
    const val NEW = 0
    const val LEARNING = 1
    const val REVIEW = 2
    const val RELEARNING = 3

    const val S_MIN = 0.001
    const val D_MIN = 1.0
    const val D_MAX = 10.0

    @JvmField
    val DEFAULT_PARAMS = doubleArrayOf(
        0.212, 1.2931, 2.3065, 8.2956, 6.4133, 0.8334, 3.0194, 0.001, 1.8722, 0.1666, 0.796,
        1.4835, 0.0614, 0.2629, 1.6483, 0.6014, 1.8729, 0.5425, 0.0912, 0.0658, 0.1542
    )

    private val LOWER = doubleArrayOf(S_MIN, S_MIN, S_MIN, S_MIN, 1.0, 0.001, 0.001, 0.001, 0.0, 0.0, 0.001, 0.001, 0.001, 0.001, 0.0, 0.0, 1.0, 0.0, 0.0, 0.0, 0.1)
    private val UPPER = doubleArrayOf(100.0, 100.0, 100.0, 100.0, 10.0, 4.0, 4.0, 0.75, 4.5, 0.8, 3.5, 5.0, 0.25, 0.9, 4.0, 1.0, 6.0, 2.0, 2.0, 0.8, 0.8)

    /** The least and most a retention (in percent) and the longest interval may be. */
    const val RETENTION_MIN = 70
    const val RETENTION_MAX = 99
    const val MAX_INTERVAL = 36500

    /** The parameters, the wanted retention and the limits of a deck; the numbers every interval needs are worked out once here. */
    class Config @JvmOverloads constructor(
        params: DoubleArray = DEFAULT_PARAMS, retentionPercent: Int = 90, @JvmField val maxInterval: Int = MAX_INTERVAL, @JvmField val fuzz: Boolean = true
    ) {
        @JvmField val w: DoubleArray = params.copyOf()
        @JvmField val retention: Double = Math.max(RETENTION_MIN, Math.min(RETENTION_MAX, retentionPercent)) / 100.0
        @JvmField val decay: Double = -w[20]
        @JvmField val factor: Double = Math.pow(0.9, 1.0 / decay) - 1.0

        /** interval = stability * k */
        @JvmField val k: Double = (Math.pow(retention, 1.0 / decay) - 1.0) / factor

        /** D of an Easy first review without the clamp, the pull of the mean reversion. */
        @JvmField val easyD: Double = w[4] - Math.exp(w[5] * 3.0) + 1.0

        companion object {
            @JvmField val DEFAULT = Config()
        }
    }

    /** The 21 numbers of a text ("a, b, c ..."), or null when there are not 21 or one is outside its bounds (the bounds of py-fsrs). */
    @JvmStatic
    fun parseParams(text: String?): DoubleArray? {
        if (text == null) return null
        val parts = text.split(',', ' ', ';', '\n', '\t').filter { it.isNotEmpty() }
        if (parts.size != PARAM_COUNT) return null
        val out = DoubleArray(PARAM_COUNT)
        for (i in 0 until PARAM_COUNT) {
            val v = parts[i].toDoubleOrNull() ?: return null
            if (v.isNaN() || v < LOWER[i] || v > UPPER[i]) return null
            out[i] = v
        }
        return out
    }

    @JvmStatic
    fun encodeParams(p: DoubleArray): String = p.joinToString(",")

    private fun clampS(s: Double): Double = if (s < S_MIN) S_MIN else s

    private fun clampD(d: Double): Double = if (d < D_MIN) D_MIN else if (d > D_MAX) D_MAX else d

    @JvmStatic
    fun initialStability(c: Config, rating: Int): Double = clampS(c.w[rating - 1])

    @JvmStatic
    fun initialDifficulty(c: Config, rating: Int): Double = clampD(c.w[4] - Math.exp(c.w[5] * (rating - 1)) + 1.0)

    @JvmStatic
    fun nextDifficulty(c: Config, d: Double, rating: Int): Double {
        val delta = -(c.w[6] * (rating - 3))
        val arg2 = d + (10.0 - d) * delta / 9.0
        return clampD(c.w[7] * c.easyD + (1.0 - c.w[7]) * arg2)
    }

    /** The chance to recall a card `elapsedDays` after its last review. */
    @JvmStatic
    fun retrievability(c: Config, elapsedDays: Int, s: Double): Double = Math.pow(1.0 + c.factor * Math.max(0, elapsedDays) / s, c.decay)

    /** A review on the same day as the one before (less than a day since it). */
    @JvmStatic
    fun shortTermStability(c: Config, s: Double, rating: Int): Double {
        var inc = Math.exp(c.w[17] * (rating - 3 + c.w[18])) * Math.pow(s, -c.w[19])
        if (rating >= HARD && inc < 1.0) inc = 1.0
        return clampS(s * inc)
    }

    @JvmStatic
    fun nextForgetStability(c: Config, d: Double, s: Double, r: Double): Double {
        val longTerm = c.w[11] * Math.pow(d, -c.w[12]) * (Math.pow(s + 1.0, c.w[13]) - 1.0) * Math.exp((1.0 - r) * c.w[14])
        val shortTerm = s / Math.exp(c.w[17] * c.w[18])
        return Math.min(longTerm, shortTerm)
    }

    @JvmStatic
    fun nextRecallStability(c: Config, d: Double, s: Double, r: Double, rating: Int): Double {
        val hard = if (rating == HARD) c.w[15] else 1.0
        val easy = if (rating == EASY) c.w[16] else 1.0
        return s * (1.0 + Math.exp(c.w[8]) * (11.0 - d) * Math.pow(s, -c.w[9]) * (Math.exp((1.0 - r) * c.w[10]) - 1.0) * hard * easy)
    }

    @JvmStatic
    fun nextStability(c: Config, d: Double, s: Double, r: Double, rating: Int): Double =
        clampS(if (rating == AGAIN) nextForgetStability(c, d, s, r) else nextRecallStability(c, d, s, r, rating))

    /**
     * The memory after a review: `out[0]` = stability, `out[1]` = difficulty. `first` is the very first review of the card; otherwise `s`
     * and `d` are the memory before and `elapsedDays` the days since the last review (0 = the same day, which uses the short-term formula).
     */
    @JvmStatic
    fun review(c: Config, first: Boolean, s: Double, d: Double, elapsedDays: Int, rating: Int, out: DoubleArray) {
        if (first) {
            out[0] = initialStability(c, rating)
            out[1] = initialDifficulty(c, rating)
            return
        }
        out[0] = if (elapsedDays < 1) shortTermStability(c, s, rating) else nextStability(c, d, s, retrievability(c, elapsedDays, s), rating)
        out[1] = nextDifficulty(c, d, rating)
    }

    /** Whole days until the next review for a stability: rounded half to even like Python's round, at least 1, at most the limit. */
    @JvmStatic
    fun nextInterval(c: Config, s: Double): Int {
        val days = Math.rint(s * c.k)
        return if (days < 1.0) 1 else if (days > c.maxInterval) c.maxInterval else days.toInt()
    }

    /**
     * The same spread as Anki's fuzz (2.5-7 days 15%, 7-20 days 10%, over 20 days 5%), but the "random" number comes from the seed, so the same
     * card in the same state always gets the same day: the number under a button, the saved date and an undo agree.
     */
    @JvmStatic
    fun fuzzed(c: Config, interval: Int, seed: Long): Int {
        if (!c.fuzz || interval < 3) return interval
        var delta = 1.0
        delta += 0.15 * Math.max(Math.min(interval.toDouble(), 7.0) - 2.5, 0.0)
        delta += 0.10 * Math.max(Math.min(interval.toDouble(), 20.0) - 7.0, 0.0)
        delta += 0.05 * Math.max(interval.toDouble() - 20.0, 0.0)
        var lo = Math.rint(interval - delta).toInt()
        val hi = Math.min(Math.rint(interval + delta).toInt(), c.maxInterval)
        lo = Math.min(Math.max(2, lo), hi)
        val u = ((seed * 2654435761L + 40503L) and 0xFFFFFFFFL) % 1000003L / 1000003.0
        return Math.min(Math.floor(u * (hi - lo + 1) + lo).toInt(), c.maxInterval)
    }

    /** The box 0..5 an older version knows (its intervals 1, 3, 7, 14 and 30 days are the thresholds); a card in (re)learning is in box 0. */
    @JvmStatic
    fun boxOf(s: Double, fstate: Int): Int =
        if (fstate != REVIEW) 0 else if (s >= 30.0) 5 else if (s >= 14.0) 4 else if (s >= 7.0) 3 else if (s >= 3.0) 2 else 1

    /** The memory of a card that was reviewed by an older version (no stability stored): its box says how long it is expected to be remembered. */
    @JvmStatic
    fun legacyStability(box: Int): Double = Scheduler.INTERVAL[Math.max(1, Math.min(box, Scheduler.MAX_BOX))].toDouble()
}
