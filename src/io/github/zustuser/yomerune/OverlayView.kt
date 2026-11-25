package io.github.zustuser.yomerune

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.view.View

/**
 * Full-screen, touch-transparent view that draws the furigana of each chat bubble in the chosen mode (see [BubbleArt]) and, when
 * the overlay panel has a selected bubble, a red frame around it.
 */
class OverlayView(c: Context) : View(c) {
    private var items: List<BubbleArt.Item> = ArrayList()
    private var style = BubbleStyle()
    private var highlight: Rect? = null
    private val art = BubbleArt(c)
    private val frame = Paint(Paint.ANTI_ALIAS_FLAG)
    private val pad = Format.dp(c, 4f)

    init {
        frame.style = Paint.Style.STROKE
        frame.color = 0xFFE5484D.toInt()
        frame.strokeWidth = Format.dp(c, 3f).toFloat()
    }

    fun setLabels(l: List<BubbleArt.Item>) {
        items = l
        invalidate()
    }

    fun setStyle(s: BubbleStyle) {
        style = s
        invalidate()
    }

    /** Frame around a bubble (screen coordinates), or null. */
    fun setHighlight(r: Rect?) {
        highlight = r
        invalidate()
    }

    override fun onDraw(cv: Canvas) {
        val hl = highlight
        if (items.isEmpty() && hl == null) return
        val loc = IntArray(2)
        getLocationOnScreen(loc)
        cv.translate(-loc[0].toFloat(), -loc[1].toFloat()) // bubble bounds are in screen coordinates
        val sw = resources.displayMetrics.widthPixels
        for (it in items) art.draw(cv, it, style, sw)
        if (hl != null) {
            val o = Format.dp(context, 2f).toFloat()
            cv.drawRoundRect(RectF(hl.left - o, hl.top - o, hl.right + o, hl.bottom + o), pad * 3f, pad * 3f, frame)
        }
    }
}
