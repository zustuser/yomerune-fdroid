package io.github.zustuser.yomerune

/** The colours of the app screens (settings, word list, quiz) in the light and the dark theme. Android-free so that the contrast can be tested. */
class AppPalette private constructor(
    @JvmField val bg: Int, @JvmField val card: Int, @JvmField val ink: Int, @JvmField val muted: Int, @JvmField val line: Int,
    @JvmField val accent: Int, @JvmField val warn: Int, @JvmField val danger: Int, @JvmField val onAccent: Int, @JvmField val soft: Int,
    @JvmField val handle: Int, @JvmField val mark: Int, @JvmField val grade0: Int, @JvmField val grade1: Int, @JvmField val grade2: Int,
    /** The track of a segmented control and the selected segment on it. */
    @JvmField val seg: Int, @JvmField val segOn: Int,
    /** A light tint of the accent: the icon of a home card, a highlighted badge, a selected chip, a notice (the prototype's soft). */
    @JvmField val tint: Int
) {
    companion object {
        /** 0xAARRGGBB literals do not fit an Int in Kotlin: they are written as Long and narrowed here. */
        private fun c(argb: Long): Int = argb.toInt()

        @JvmField
        val LIGHT = AppPalette(
            c(0xFFF4F6F9), c(0xFFFFFFFF), c(0xFF1C2127), c(0xFF5E6773), c(0xFFDCE1E8), c(0xFF1A56DB), c(0xFFB26A00), c(0xFFC0332D),
            c(0xFFFFFFFF), c(0xFFFAFBFC), c(0xFFC3CAD3), c(0xFFFFE9A8), c(0xFFC0332D), c(0xFFB26A00), c(0xFF1E7F3F), c(0xFFDCE1E8), c(0xFFFFFFFF), c(0xFFE8EEFC)
        )

        @JvmField
        val DARK = AppPalette(
            c(0xFF12161B), c(0xFF1B2128), c(0xFFE6EAF0), c(0xFF9AA5B4), c(0xFF2E3640), c(0xFF7EA6FF), c(0xFFF0B35A), c(0xFFFF8A84),
            c(0xFF0F1620), c(0xFF20262D), c(0xFF4A525C), c(0xFF5C4A10), c(0xFFFF8A84), c(0xFFF0B35A), c(0xFF6BD08A), c(0xFF2E3640), c(0xFF3D4856), c(0xFF24324F)
        )

        @JvmStatic
        fun of(dark: Boolean): AppPalette = if (dark) DARK else LIGHT
    }
}
