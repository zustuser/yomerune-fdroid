package io.github.zustuser.yomerune

/** The choices of the export dialog (docs/PLAN.md 4.7.2), stored as one short string. Android-free. */
class AnkiOptions {
    /** 0 plain CSV (as in 0.2.0), 1 Anki Basic note, 2 Anki "yomerune" note with separate fields. */
    @JvmField var format = 1
    @JvmField var front = CardFormat.FRONT_SENTENCE
    @JvmField var bracket = CardFormat.DEFAULT_BRACKET

    /** One note per example instead of one per word (front = that example, no other examples on the back). */
    @JvmField var perExample = false

    /** Other examples on the back: -1 all, 0 none, n = at most n (newest first). */
    @JvmField var others = -1
    @JvmField var backReading = true
    @JvmField var backMeaning = true
    @JvmField var backSentence = true
    @JvmField var backForm = false
    @JvmField var backMark = true
    @JvmField var tab = false
    @JvmField var txt = false
    @JvmField var header = true

    fun isAnki(): Boolean = format != PLAIN

    fun copy(): AnkiOptions = decode(encode())

    fun extension(): String = if (txt) "txt" else "csv"

    fun mime(): String = if (txt) "text/plain" else "text/csv"

    fun encode(): String = listOf(
        format, front, bracket, bit(perExample), others, bit(backReading), bit(backMeaning), bit(backSentence), bit(backForm), bit(backMark),
        bit(tab), bit(txt), bit(header)
    ).joinToString(",")

    companion object {
        const val PLAIN = 0
        const val BASIC = 1
        const val YOMERUNE = 2

        private fun bit(b: Boolean): Int = if (b) 1 else 0

        /** Defaults for anything missing or unreadable. */
        @JvmStatic
        fun decode(s: String?): AnkiOptions {
            val o = AnkiOptions()
            if (s == null) return o
            val p = s.split(",").dropLastWhile { it.isEmpty() } // like Java's split: trailing empty pieces are dropped
            if (p.size != 13) return o
            try {
                o.format = clamp(p[0].toInt(), 0, 2, 1)
                o.front = clamp(p[1].toInt(), 0, 2, 0)
                o.bracket = clamp(p[2].toInt(), 0, CardFormat.BRACKETS.size - 1, CardFormat.DEFAULT_BRACKET)
                o.perExample = p[3] == "1"
                o.others = maxOf(-1, minOf(50, p[4].toInt()))
                o.backReading = p[5] == "1"
                o.backMeaning = p[6] == "1"
                o.backSentence = p[7] == "1"
                o.backForm = p[8] == "1"
                o.backMark = p[9] == "1"
                o.tab = p[10] == "1"
                o.txt = p[11] == "1"
                o.header = p[12] == "1"
            } catch (e: NumberFormatException) {
                return AnkiOptions()
            }
            return o
        }

        private fun clamp(v: Int, lo: Int, hi: Int, dflt: Int): Int = if (v < lo || v > hi) dflt else v
    }
}
