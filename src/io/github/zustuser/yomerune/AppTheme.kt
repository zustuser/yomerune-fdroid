package io.github.zustuser.yomerune

import android.content.Context
import android.content.res.Configuration

/**
 * The colours the app screens use right now. Every screen calls [apply] first in onCreate (before it builds its views) and reads the
 * colours from here, so switching the theme takes effect when a screen is created again. The overlay over LINE has its own colours.
 */
object AppTheme {
    @JvmField var dark = false
    @JvmField var BG = 0
    @JvmField var CARD = 0
    @JvmField var INK = 0
    @JvmField var MUTED = 0
    @JvmField var LINE = 0
    @JvmField var ACCENT = 0
    @JvmField var WARN = 0
    @JvmField var DANGER = 0
    @JvmField var ON_ACCENT = 0
    @JvmField var SOFT = 0
    @JvmField var HANDLE = 0
    @JvmField var MARK = 0
    @JvmField var GRADE0 = 0
    @JvmField var GRADE1 = 0
    @JvmField var GRADE2 = 0
    @JvmField var SEG = 0
    @JvmField var SEG_ON = 0
    @JvmField var TINT = 0

    init {
        set(AppPalette.LIGHT)
    }

    /** Whether the phone itself is in dark mode. */
    @JvmStatic
    fun systemDark(c: Context): Boolean =
        (c.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES

    /** Reads the setting (the first time: like the phone's dark mode) and sets the colours. */
    @JvmStatic
    fun apply(c: Context) {
        dark = Settings(c).darkTheme(systemDark(c))
        set(AppPalette.of(dark))
    }

    /** The window theme of a plain screen (the settings page, the quiz) for the current setting. */
    @JvmStatic
    fun plainTheme(c: Context): Int = c.resources.getIdentifier(if (dark) "AppDark" else "AppLight", "style", c.packageName)

    private fun set(p: AppPalette) {
        BG = p.bg
        CARD = p.card
        INK = p.ink
        MUTED = p.muted
        LINE = p.line
        ACCENT = p.accent
        WARN = p.warn
        DANGER = p.danger
        ON_ACCENT = p.onAccent
        SOFT = p.soft
        HANDLE = p.handle
        MARK = p.mark
        GRADE0 = p.grade0
        GRADE1 = p.grade1
        GRADE2 = p.grade2
        SEG = p.seg
        SEG_ON = p.segOn
        TINT = p.tint
    }
}
