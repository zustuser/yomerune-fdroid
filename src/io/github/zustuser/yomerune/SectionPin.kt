package io.github.zustuser.yomerune

/**
 * The rules of the word tab while it scrolls (docs/PLAN.md 4.1.3). Positions are in the scrolled content (px, top to bottom). Android-free.
 */
object SectionPin {
    /**
     * The section whose sentence is pinned: the last section whose top has reached the top edge (within `slop`); the first section
     * while none has. -1 when there are no sections.
     */
    @JvmStatic
    fun current(sectionTops: FloatArray, scrollY: Float, slop: Float): Int {
        if (sectionTops.isEmpty()) return -1
        var cur = 0
        for (i in sectionTops.indices) {
            if (sectionTops[i] - scrollY <= slop) cur = i
        }
        return cur
    }

    /**
     * How far the sentence of a section is moved down from its natural place so that it stays at the top edge. It follows the scroll but
     * stops right above the last word of its section: the sentence never goes lower than `lastWordTop - headerHeight`. A section whose
     * last word starts right under the sentence (one word, or none: pass `sectionTop + headerHeight`) is not moved at all.
     */
    @JvmStatic
    fun offset(scrollY: Float, sectionTop: Float, lastWordTop: Float, headerHeight: Float): Float {
        val max = maxOf(0f, lastWordTop - sectionTop - headerHeight)
        return maxOf(0f, minOf(scrollY - sectionTop, max))
    }
}
