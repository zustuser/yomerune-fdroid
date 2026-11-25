package io.github.zustuser.yomerune

/**
 * How the furigana on chat bubbles looks (docs/PLAN.md 4.9): the display mode (under the bubble or a card over it), the colours of each
 * mode and the hybrid, which shows the reading above the text for one-line bubbles. Stored as one string. Android-free.
 */
class BubbleStyle {
    /** The chosen panel mode. With the hybrid on it is UNDER or COVER (what a bubble gets unless the hybrid turns it into the reading above the text). */
    @JvmField var mode = UNDER

    // UNDER: the line under the bubble
    @JvmField var underBg = argb(0xFFFFF7D6)
    @JvmField var underInk = argb(0xFF202124)

    // ABOVE (the hybrid's own colours, used when they do not follow the panel mode): the reading above each word, with an optional background pill
    @JvmField var aboveInk = argb(0xFF1B3F8F)
    @JvmField var aboveBg = argb(0xFFFFFFFF)
    @JvmField var aboveBgPercent = 85
    @JvmField var aboveNone = false

    /** Mode ABOVE without the hybrid, when a bubble gives no character positions: show the line under the bubble instead (off: show nothing for it). */
    @JvmField var aboveFallback = false

    // COVER: a card over the whole bubble, one colour for received and one for my bubbles
    @JvmField var coverBg = argb(0xFFFFFFFF)
    @JvmField var coverBgMine = argb(0xFFCFE2FF)
    @JvmField var coverPercent = 100
    @JvmField var coverInk = argb(0xFF1C2127)
    @JvmField var coverRt = argb(0xFF1B3F8F)

    // hybrid: bubbles of one line get the reading above the text, bubbles of two or more lines the chosen mode
    @JvmField var hybrid = false

    /** The reading above the text takes the colours of the chosen panel mode instead of its own. */
    @JvmField var aboveFollow = true

    /** A reading that would overlap its neighbour on the line is drawn smaller, down to [aboveFitMin] percent. */
    @JvmField var aboveFit = true
    @JvmField var aboveFitMin = 60

    /**
     * Which kind of overlay a bubble gets. With the hybrid on, a bubble of one line whose characters have positions gets the reading above
     * the text; every other bubble gets the chosen mode (UNDER or COVER), whether or not the positions are known: never left blank. With the
     * hybrid off it is always the chosen mode; the only thing that can fail is the reading above the words (no character positions), and then
     * the line under the bubble is used only if the user turned that option on. Never another mode by surprise (docs/PLAN.md 4.9).
     */
    fun kindFor(positionsAvailable: Boolean, lines: Int): Int {
        if (hybrid) return if (positionsAvailable && lines <= 1) ABOVE else (if (mode == COVER) COVER else UNDER)
        if (mode == ABOVE && !positionsAvailable) return if (aboveFallback) UNDER else NONE
        return mode
    }

    /** Turns the hybrid on or off. Turning it on while the reading above the text is the mode makes the under-line the mode (its colours stay its own). */
    fun setHybrid(on: Boolean) {
        hybrid = on
        if (on && mode == ABOVE) {
            mode = UNDER
            aboveFollow = false
        }
    }

    fun aboveHasBg(): Boolean = !aboveNone

    /** The reading above the text takes the colours of the chosen panel mode (only the hybrid can follow). */
    private fun follows(): Boolean = aboveFollow && hybrid

    /** Whether the character positions of the bubbles are needed at all (the hybrid, or the reading above the text as the mode). */
    fun needsPositions(): Boolean = hybrid || mode == ABOVE

    /** Colour of the reading above the text: its own, or (hybrid with "follow") the one of the chosen panel mode. */
    fun readingInk(): Int {
        if (follows()) return if (mode == COVER) coverRt else underInk
        return aboveInk
    }

    /** Background behind the reading in ARGB (alpha applied), 0 when there is none. */
    fun readingBg(mine: Boolean): Int {
        if (follows()) return if (mode == COVER) coverBgArgb(mine) else (underBg or argb(0xFF000000))
        return if (aboveNone) 0 else ColorSetting.withAlpha(aboveBg, aboveBgPercent)
    }

    fun coverBgArgb(mine: Boolean): Int = ColorSetting.withAlpha(if (mine) coverBgMine else coverBg, coverPercent)

    // ---------------------------------------------------------------- presets (quick settings)
    fun presetUnder(dark: Boolean) {
        underBg = if (dark) argb(0xFF33373D) else argb(0xFFFFF7D6)
        underInk = if (dark) argb(0xFFFFFFFF) else argb(0xFF202124)
    }

    fun presetAbove(dark: Boolean) {
        aboveInk = if (dark) argb(0xFF8AB4F8) else argb(0xFF1B3F8F)
        aboveBg = if (dark) argb(0xFF000000) else argb(0xFFFFFFFF)
        aboveBgPercent = if (dark) 70 else 85
        aboveNone = false
    }

    fun presetCover(dark: Boolean) {
        coverBg = if (dark) argb(0xFF33373D) else argb(0xFFFFFFFF)
        coverBgMine = if (dark) argb(0xFF2F5D3C) else argb(0xFFCFE2FF)
        coverPercent = 100
        coverInk = if (dark) argb(0xFFE8EAED) else argb(0xFF1C2127)
        coverRt = if (dark) argb(0xFF8AB4F8) else argb(0xFF1B3F8F)
    }

    // ---------------------------------------------------------------- storage
    /** 17 fields (12 the first ones, 13 added the fallback option, 17 the hybrid). */
    fun encode(): String = listOf(
        mode, underBg, underInk, aboveInk, aboveBg, bit(aboveNone), aboveBgPercent, coverBg, coverBgMine, coverPercent, coverInk, coverRt,
        bit(aboveFallback), bit(hybrid), bit(aboveFollow), bit(aboveFit), aboveFitMin
    ).joinToString(",")

    fun copy(): BubbleStyle = decode(encode())

    companion object {
        /** 아래 줄에 표시 / 글자 위 표시 / 말풍선 덮어쓰기. With the hybrid on only UNDER and COVER can be chosen; ABOVE is then what one-line bubbles get. */
        const val UNDER = 0
        const val ABOVE = 1
        const val COVER = 2

        /** "Nothing is drawn for this bubble". */
        const val NONE = -1

        /** The names of the three modes (UNDER, ABOVE, COVER), in Korean source text. */
        @JvmField
        val MODE_NAMES = listOf("아래 줄에 표시", "글자 위 표시", "말풍선 덮어쓰기")

        /** 0xAARRGGBB literals do not fit an Int in Kotlin: they are written as Long and narrowed here. */
        private fun argb(v: Long): Int = v.toInt()

        private fun bit(b: Boolean): Int = if (b) 1 else 0

        /** Defaults for anything missing or unreadable. Styles of 12 and 13 fields (before the hybrid) load with the hybrid off. */
        @JvmStatic
        fun decode(s: String?): BubbleStyle {
            val b = BubbleStyle()
            if (s == null) return b
            val p = s.split(",").dropLastWhile { it.isEmpty() } // like Java's split: trailing empty pieces are dropped
            if (p.size != 12 && p.size != 13 && p.size != 17) return b
            try {
                val mode = p[0].toInt()
                b.mode = if (mode < UNDER || mode > COVER) UNDER else mode
                b.underBg = p[1].toInt()
                b.underInk = p[2].toInt()
                b.aboveInk = p[3].toInt()
                b.aboveBg = p[4].toInt()
                b.aboveNone = p[5] == "1"
                b.aboveBgPercent = clamp(p[6].toInt(), 0, 100)
                b.coverBg = p[7].toInt()
                b.coverBgMine = p[8].toInt()
                b.coverPercent = clamp(p[9].toInt(), 40, 100)
                b.coverInk = p[10].toInt()
                b.coverRt = p[11].toInt()
                b.aboveFallback = p.size >= 13 && p[12] == "1"
                if (p.size == 17) {
                    b.aboveFollow = p[14] == "1"
                    b.aboveFit = p[15] == "1"
                    b.aboveFitMin = clamp(p[16].toInt(), 40, 100)
                    b.setHybrid(p[13] == "1")
                }
            } catch (e: NumberFormatException) {
                return BubbleStyle()
            }
            return b
        }

        private fun clamp(v: Int, min: Int, max: Int): Int = maxOf(min, minOf(max, v))
    }
}
