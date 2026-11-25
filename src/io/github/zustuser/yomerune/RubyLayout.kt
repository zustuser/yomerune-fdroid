package io.github.zustuser.yomerune

/**
 * Line layout for a sentence drawn with ruby (reading above the text). Pure logic: widths come from a Measurer, so the
 * same code is tested on the JVM and used by RubyView on the device (docs/PLAN.md 4.5.3).
 * A ruby segment (kanji run + reading) is one unbreakable unit as wide as the wider of the two; plain text breaks
 * between any two characters. Punctuation that must not start a line hangs on the previous line instead.
 */
object RubyLayout {
    interface Measurer {
        fun base(s: String): Float

        fun ruby(s: String): Float
    }

    class Unit(
        @JvmField val text: String,
        @JvmField val reading: String,
        @JvmField val start: Int,
        @JvmField val end: Int,
        @JvmField val width: Float
    ) {
        @JvmField var x = 0f
        @JvmField var line = 0
        @JvmField var highlight = false
    }

    class Result(@JvmField val units: List<Unit>, @JvmField val lines: Int)

    private const val NO_LINE_START = "、。，．,.!?！？)）」』】〕〉》…ー・:;：；ぁぃぅぇぉっゃゅょ"

    /** hlFrom/hlTo: character range (in the concatenated text) to highlight; hlFrom < 0 for none. */
    @JvmStatic
    fun layout(segs: List<Array<String>>, hlFrom: Int, hlTo: Int, m: Measurer, maxWidth: Float): Result {
        val units = ArrayList<Unit>()
        var offset = 0
        for (seg in segs) {
            val text = seg[0]
            val reading = seg[1]
            if (reading.isNotEmpty()) {
                units.add(Unit(text, reading, offset, offset + text.length, maxOf(m.base(text), m.ruby(reading))))
                offset += text.length
            } else {
                var i = 0
                while (i < text.length) {
                    val cp = text.codePointAt(i)
                    val ch = String(Character.toChars(cp))
                    units.add(Unit(ch, "", offset, offset + ch.length, m.base(ch)))
                    offset += ch.length
                    i += ch.length
                }
            }
        }
        var x = 0f
        var line = 0
        var onLine = 0
        for (u in units) {
            val hang = u.reading.isEmpty() && NO_LINE_START.indexOf(u.text[0]) >= 0
            if (x + u.width > maxWidth && onLine > 0 && !hang) {
                line++
                x = 0f
                onLine = 0
            }
            u.x = x
            u.line = line
            u.highlight = hlFrom >= 0 && u.start < hlTo && u.end > hlFrom
            x += u.width
            onLine++
        }
        return Result(units, if (units.isEmpty()) 0 else line + 1)
    }
}
