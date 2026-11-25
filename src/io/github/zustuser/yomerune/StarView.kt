package io.github.zustuser.yomerune

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.view.View

/** The star next to a word card: outline when not saved, filled when saved. */
class StarView(c: Context) : View(c) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()
    private var checked = false
    private var add = false
    private var onColor = 0xFFFFC83D.toInt()
    private var offColor = 0xFF8C939B.toInt()

    init {
        paint.strokeJoin = Paint.Join.ROUND
        paint.strokeWidth = Format.dp(c, 1.6f).toFloat()
    }

    fun setChecked(on: Boolean) {
        if (checked != on) {
            checked = on
            invalidate()
        }
    }

    /** The word is saved but this sentence is not one of its examples yet: an outline star with a plus (tap adds the sentence). */
    fun setAdd(on: Boolean) {
        if (add != on) {
            add = on
            invalidate()
        }
    }

    fun isChecked(): Boolean = checked

    fun setColors(on: Int, off: Int) {
        onColor = on
        offColor = off
        invalidate()
    }

    override fun onDraw(cv: Canvas) {
        val cx = width / 2f
        val cy = height / 2f + Format.dp(context, 1f)
        val outer = minOf(width, height) * 0.36f
        val inner = outer * 0.42f
        path.reset()
        for (i in 0 until 10) {
            val ang = -Math.PI / 2 + i * Math.PI / 5
            val r = if (i % 2 == 0) outer else inner
            val x = cx + Math.cos(ang).toFloat() * r
            val y = cy + Math.sin(ang).toFloat() * r
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        path.close()
        paint.color = if (checked || add) onColor else offColor
        paint.style = if (checked) Paint.Style.FILL_AND_STROKE else Paint.Style.STROKE
        cv.drawPath(path, paint)
        if (add) { // a plus in the middle
            val arm = outer * 0.34f
            paint.style = Paint.Style.STROKE
            paint.strokeCap = Paint.Cap.ROUND
            cv.drawLine(cx - arm, cy + outer * 0.08f, cx + arm, cy + outer * 0.08f, paint)
            cv.drawLine(cx, cy + outer * 0.08f - arm, cx, cy + outer * 0.08f + arm, paint)
            paint.strokeCap = Paint.Cap.BUTT
        }
    }
}
