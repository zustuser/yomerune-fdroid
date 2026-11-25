package io.github.zustuser.yomerune

/**
 * Where to put the readings of "글자 위 표시" (docs/PLAN.md 4.9.3): from the on-screen rectangle of every character of a bubble (the
 * accessibility node reports them), the rectangle of each furigana word. Android-free; a rectangle is float[]{left, top, right, bottom}.
 */
object CharMarks {
    class Mark(@JvmField val left: Float, @JvmField val top: Float, @JvmField val right: Float, @JvmField val bottom: Float, @JvmField val reading: String)

    /** True when the rectangles are good enough to place readings: at least half of the characters have one. */
    @JvmStatic
    fun usable(rects: Array<FloatArray?>?, textLength: Int): Boolean {
        if (rects == null || textLength == 0) return false
        var ok = 0
        for (i in 0 until minOf(rects.size, textLength)) {
            if (valid(rects[i])) ok++
        }
        return ok * 2 >= textLength
    }

    /**
     * How many lines the bubble's text has: the number of different line tops among the character rectangles (a rectangle starts a new line
     * when its top is more than half its height away from the top of the line before). Characters without a rectangle are ignored; 1 when
     * there are none. A bubble that is cut off by the screen edge gives only the lines that are visible.
     */
    @JvmStatic
    fun lineCount(rects: Array<FloatArray?>?, textLength: Int): Int {
        if (rects == null) return 1
        var lines = 0
        var lineTop = 0f
        for (i in 0 until minOf(rects.size, textLength)) {
            if (!valid(rects[i])) continue
            val r = rects[i]!!
            if (lines == 0 || !sameLine(r[1], lineTop, r[3] - r[1])) {
                lines++
                lineTop = r[1]
            }
        }
        return maxOf(1, lines)
    }

    /** Two tops belong to one line when they differ by at most half the character height. */
    @JvmStatic
    fun sameLine(topA: Float, topB: Float, height: Float): Boolean = Math.abs(topA - topB) <= height * 0.5f

    private fun valid(r: FloatArray?): Boolean = r != null && r.size == 4 && r[2] > r[0] && r[3] > r[1]

    /**
     * One mark per furigana word whose characters all have a rectangle. A word that wraps onto a second line gets only the part on its
     * first line. Words without rectangles are left out (the caller falls back to the line under the bubble when nothing is left).
     */
    @JvmStatic
    fun build(words: List<Furigana.Word>, rects: Array<FloatArray?>?): List<Mark> {
        val out = ArrayList<Mark>()
        if (rects == null) return out
        for (w in words) {
            if (!Furigana.isFuriganaWord(w) || w.surface.isEmpty()) continue
            val from = w.offset
            val to = w.offset + w.surface.length
            if (from < 0 || to > rects.size) continue
            var ok = true
            for (i in from until to) {
                if (!valid(rects[i])) {
                    ok = false
                    break
                }
            }
            if (!ok) continue
            val first = rects[from]!!
            val height = first[3] - first[1]
            var l = first[0]
            var t = first[1]
            var r = first[2]
            var b = first[3]
            for (i in from + 1 until to) {
                val c = rects[i]!!
                if (!sameLine(c[1], first[1], height)) break // the next line
                l = minOf(l, c[0])
                r = maxOf(r, c[2])
                t = minOf(t, c[1])
                b = maxOf(b, c[3])
            }
            out.add(Mark(l, t, r, b, w.reading ?: ""))
        }
        return out
    }
}
