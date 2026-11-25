package io.github.zustuser.yomerune

/**
 * The swipe rules of a bottom sheet (docs/PLAN.md 4.6.2), Android-free so the JVM checks can exercise them. Used by both the
 * word list sheet and the overlay panel: HALF is the small size, FULL the large one, CLOSED dismisses the sheet.
 */
object SheetState {
    enum class Level { CLOSED, HALF, FULL }

    /** Flings faster than this (px/s) move one step in the fling direction regardless of distance. */
    const val FLING_VELOCITY = 900f

    /** Height in px of a level. */
    @JvmStatic
    fun heightOf(level: Level, halfH: Float, fullH: Float): Float = when (level) {
        Level.FULL -> fullH
        Level.HALF -> halfH
        else -> 0f
    }

    /**
     * Where a drag ends up.
     *
     * @param start     the level the drag began at
     * @param height    the sheet height under the finger when released (px)
     * @param velocityY release velocity in px/s, positive = moving down
     */
    @JvmStatic
    fun settle(start: Level, height: Float, halfH: Float, fullH: Float, velocityY: Float): Level {
        if (velocityY > FLING_VELOCITY) return down(start)
        if (velocityY < -FLING_VELOCITY) return up(start)
        val dClosed = Math.abs(height)
        val dHalf = Math.abs(height - halfH)
        val dFull = Math.abs(height - fullH)
        if (dClosed <= dHalf && dClosed <= dFull) return Level.CLOSED
        return if (dHalf <= dFull) Level.HALF else Level.FULL
    }

    @JvmStatic
    fun up(l: Level): Level = if (l == Level.CLOSED) Level.HALF else Level.FULL

    @JvmStatic
    fun down(l: Level): Level = if (l == Level.FULL) Level.HALF else Level.CLOSED

    /** Back key: FULL goes to HALF, HALF closes. */
    @JvmStatic
    fun back(l: Level): Level = down(l)

    /** Height of the sheet while it is being dragged: follows the finger, never below 0 or above FULL. */
    @JvmStatic
    fun dragHeight(startHeight: Float, dy: Float, fullH: Float): Float = maxOf(0f, minOf(fullH, startHeight - dy))

    /**
     * Whether a vertical drag that began on scrolling content should move the sheet instead of the content: a downward drag when
     * the content is at its top, or an upward drag while the sheet is not yet full.
     */
    @JvmStatic
    fun sheetTakesDrag(level: Level, dy: Float, contentAtTop: Boolean): Boolean {
        if (dy > 0) return contentAtTop
        return dy < 0 && level == Level.HALF
    }
}
