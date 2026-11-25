package io.github.zustuser.yomerune

/**
 * Makes the readings above the text fit (docs/PLAN.md 4.9.9): two neighbouring readings on a line may not overlap, so a reading that is
 * wider than the room its word leaves is drawn smaller. Android-free.
 */
object ReadingFit {
    /**
     * The size factor of each reading (1 = unchanged), in the order of `marks`. `widths` are the widths of the readings at their
     * normal size including their own padding (`pad` in total, left plus right), `gap` is the space to leave between two
     * neighbours. Readings of one line are neighbours; for each pair that would overlap both are made smaller by the factor that makes them
     * just touch, so one pass is enough (a reading next to two tight neighbours takes the smaller factor). Never below `minScale`.
     */
    @JvmStatic
    fun scales(marks: List<CharMarks.Mark>, widths: FloatArray, pad: Float, gap: Float, minScale: Float): FloatArray {
        val n = marks.size
        val k = FloatArray(n) { 1f }
        // top to bottom
        val order = (0 until n).sortedWith(Comparator { a, b -> java.lang.Float.compare(marks[a].top, marks[b].top) })
        var i = 0
        while (i < n) { // split into lines: a mark belongs to the line of the first mark whose top is within half its height
            val first = marks[order[i]]
            val height = maxOf(2f, first.bottom - first.top)
            var j = i
            val line = ArrayList<Int>()
            while (j < n && CharMarks.sameLine(marks[order[j]].top, first.top, height)) {
                line.add(order[j])
                j++
            }
            i = j
            line.sortWith(Comparator { a, b -> java.lang.Float.compare(marks[a].left + marks[a].right, marks[b].left + marks[b].right) }) // left to right
            for (q in 0 until line.size - 1) {
                val a = line[q]
                val b = line[q + 1]
                val cxa = (marks[a].left + marks[a].right) / 2f
                val cxb = (marks[b].left + marks[b].right) / 2f
                val need = ((widths[a] - pad) + (widths[b] - pad)) / 2f
                val room = cxb - cxa - gap - pad
                if (need > 0 && room < need) {
                    val f = maxOf(0f, room) / need
                    k[a] = minOf(k[a], f)
                    k[b] = minOf(k[b], f)
                }
            }
        }
        for (q in 0 until n) k[q] = maxOf(minScale, minOf(1f, k[q]))
        return k
    }
}
