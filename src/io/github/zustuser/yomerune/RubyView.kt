package io.github.zustuser.yomerune

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.util.TypedValue
import android.view.View

/**
 * A sentence with the reading drawn above every furigana word (docs/PLAN.md 4.5.3). Android's TextView cannot draw ruby, so
 * the line breaking comes from RubyLayout (tested on the JVM) and this view only measures and paints.
 */
class RubyView(c: Context) : View(c) {
    private val basePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rubyPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val hlPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rect = RectF()
    private var segs: List<Array<String>> = ArrayList()
    private var hlFrom = -1
    private var hlTo = -1
    private var showRuby = true
    private var result: RubyLayout.Result? = null
    private var laidOutWidth = -1

    init {
        basePaint.color = AppTheme.INK
        rubyPaint.color = AppTheme.ACCENT
        hlPaint.color = AppTheme.MARK
        setTextSizeSp(15f)
    }

    fun setTextSizeSp(sp: Float) {
        val px = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, sp, resources.displayMetrics)
        basePaint.textSize = px
        rubyPaint.textSize = px * 0.6f
        laidOutWidth = -1
        requestLayout()
        invalidate()
    }

    fun setColors(base: Int, ruby: Int, highlight: Int) {
        basePaint.color = base
        rubyPaint.color = ruby
        hlPaint.color = highlight
        invalidate()
    }

    /** segs: ruby segments; the characters [hlFrom, hlTo) are highlighted (hlFrom < 0: none). */
    fun setContent(segs: List<Array<String>>, hlFrom: Int, hlTo: Int, showRuby: Boolean, plainText: String?) {
        this.segs = segs
        this.hlFrom = hlFrom
        this.hlTo = hlTo
        this.showRuby = showRuby
        contentDescription = plainText
        laidOutWidth = -1
        requestLayout()
        invalidate()
    }

    private val measurer = object : RubyLayout.Measurer {
        override fun base(s: String): Float = basePaint.measureText(s)

        override fun ruby(s: String): Float = if (showRuby) rubyPaint.measureText(s) else 0f
    }

    private fun rubyHeight(): Float = if (showRuby) rubyPaint.descent() - rubyPaint.ascent() else 0f

    private fun lineHeight(): Float = rubyHeight() + (basePaint.descent() - basePaint.ascent()) + Format.dp(context, 3f)

    private fun ensureLayout(width: Int): RubyLayout.Result {
        var r = result
        if (r == null || laidOutWidth != width) {
            r = RubyLayout.layout(segs, hlFrom, hlTo, measurer, maxOf(1, width).toFloat())
            result = r
            laidOutWidth = width
        }
        return r
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = if (MeasureSpec.getMode(widthMeasureSpec) == MeasureSpec.UNSPECIFIED) Format.dp(context, 320f) else MeasureSpec.getSize(widthMeasureSpec)
        val inner = w - paddingLeft - paddingRight
        val r = ensureLayout(inner)
        val h = Math.round(r.lines * lineHeight()) + paddingTop + paddingBottom
        setMeasuredDimension(w, h)
    }

    override fun onDraw(cv: Canvas) {
        val r = ensureLayout(width - paddingLeft - paddingRight)
        val lh = lineHeight()
        val rh = rubyHeight()
        for (u in r.units) {
            val x = paddingLeft + u.x
            val y = paddingTop + u.line * lh
            if (u.highlight) {
                rect.set(x, y + rh, x + u.width, y + lh)
                cv.drawRoundRect(rect, 4f, 4f, hlPaint)
            }
            if (showRuby && u.reading.isNotEmpty()) {
                val rw = rubyPaint.measureText(u.reading)
                cv.drawText(u.reading, x + (u.width - rw) / 2f, y - rubyPaint.ascent(), rubyPaint)
            }
            val bw = basePaint.measureText(u.text)
            cv.drawText(u.text, x + (u.width - bw) / 2f, y + rh - basePaint.ascent(), basePaint)
        }
    }
}
