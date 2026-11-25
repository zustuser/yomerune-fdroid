package io.github.zustuser.yomerune

/** Colour helpers for the bubble panel settings (docs/PLAN.md 4.9.6): parsing "#RRGGBB", alpha, and a readability warning. Android-free. */
object ColorSetting {
    const val OK = 0
    const val LOW_CONTRAST = 1
    const val NO_BACKGROUND = 2

    /** WCAG contrast ratio below which small text is hard to read. */
    const val MIN_CONTRAST = 4.5

    /** A background this transparent (percent) is treated as "no background". */
    const val MIN_BG_PERCENT = 30

    /** "#RRGGBB" or "RRGGBB" (any case) -> opaque ARGB; null when invalid. */
    @JvmStatic
    fun parse(s: String?): Int? {
        if (s == null) return null
        var t = s.trim { it <= ' ' }
        if (t.startsWith("#")) t = t.substring(1)
        if (t.length != 6) return null
        for (i in 0 until 6) if (Character.digit(t[i], 16) < 0) return null
        return 0xFF000000.toInt() or t.toInt(16)
    }

    @JvmStatic
    fun hex(argb: Int): String = String.format("#%06X", argb and 0xFFFFFF)

    /** The colour `rgb` with an alpha of `percent` (0..100). */
    @JvmStatic
    fun withAlpha(rgb: Int, percent: Int): Int {
        val p = maxOf(0, minOf(100, percent))
        val a = Math.round(p * 2.55f)
        return (a shl 24) or (rgb and 0xFFFFFF)
    }

    @JvmStatic
    fun luminance(argb: Int): Double = 0.2126 * channel((argb shr 16) and 0xFF) + 0.7152 * channel((argb shr 8) and 0xFF) + 0.0722 * channel(argb and 0xFF)

    private fun channel(v: Int): Double {
        val c = v / 255.0
        return if (c <= 0.03928) c / 12.92 else Math.pow((c + 0.055) / 1.055, 2.4)
    }

    /** WCAG contrast ratio, 1..21. */
    @JvmStatic
    fun contrast(a: Int, b: Int): Double {
        val la = luminance(a)
        val lb = luminance(b)
        val hi = maxOf(la, lb)
        val lo = minOf(la, lb)
        return (hi + 0.05) / (lo + 0.05)
    }

    /**
     * Whether text in `ink` on a background of `bgRgb` with `bgPercent` opacity is readable.
     * `hasBg` false means no background at all: the reading then sits straight on the bubble, whose colour is unknown.
     */
    @JvmStatic
    fun check(ink: Int, hasBg: Boolean, bgRgb: Int, bgPercent: Int): Int {
        if (!hasBg || bgPercent < MIN_BG_PERCENT) return NO_BACKGROUND
        return if (contrast(ink, bgRgb) < MIN_CONTRAST) LOW_CONTRAST else OK
    }

    /** Message (Korean source text, translated by Tr) for a result of [check], or null. */
    @JvmStatic
    fun message(result: Int): String? = when (result) {
        LOW_CONTRAST -> "글자색과 배경색이 비슷해 읽기 어려울 수 있습니다."
        NO_BACKGROUND -> "배경이 없으면 말풍선 색에 따라 안 읽힐 수 있습니다."
        else -> null
    }
}
