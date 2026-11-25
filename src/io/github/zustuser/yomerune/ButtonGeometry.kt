package io.github.zustuser.yomerune

/**
 * Position math of the floating button (docs/PLAN.md 3.1): it rests on the left or right edge of the usable area, its
 * vertical position is stored as a 0..1 ratio so it survives rotation and different screen sizes.
 */
object ButtonGeometry {
    const val LEFT = "left"
    const val RIGHT = "right"

    /** Usable screen area in pixels (system bars and cutouts already excluded). */
    class Area(@JvmField val left: Int, @JvmField val top: Int, @JvmField val right: Int, @JvmField val bottom: Int)

    @JvmStatic
    fun nearestSide(centerX: Float, a: Area): String = if (centerX < (a.left + a.right) / 2f) LEFT else RIGHT

    @JvmStatic
    fun xFor(side: String, a: Area, size: Int, inset: Int): Int = if (LEFT == side) a.left + inset else a.right - size - inset

    @JvmStatic
    fun yFor(ratio: Float, a: Area, size: Int): Int {
        val span = maxOf(0, a.bottom - a.top - size)
        val r = maxOf(0f, minOf(1f, ratio))
        return a.top + Math.round(r * span)
    }

    @JvmStatic
    fun ratioFor(y: Float, a: Area, size: Int): Float {
        val span = a.bottom - a.top - size
        if (span <= 0) return 0f
        return maxOf(0f, minOf(1f, (y - a.top) / span))
    }

    @JvmStatic
    fun clampX(x: Float, a: Area, size: Int): Int = Math.round(maxOf(a.left.toFloat(), minOf(x, (a.right - size).toFloat())))

    @JvmStatic
    fun clampY(y: Float, a: Area, size: Int): Int = Math.round(maxOf(a.top.toFloat(), minOf(y, (a.bottom - size).toFloat())))
}
