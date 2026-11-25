package io.github.zustuser.yomerune

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.view.View
import android.view.accessibility.AccessibilityNodeInfo

/** A small pill switch (drawn by hand so it does not depend on the theme of the accessibility-service context). */
class SwitchView(c: Context) : View(c) {
    interface OnChange {
        fun changed(on: Boolean)
    }

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rect = RectF()
    private val w = Format.dp(c, 42f)
    private val h = Format.dp(c, 24f)
    private var checked = false
    private var listener: OnChange? = null

    init {
        isClickable = true
        setOnClickListener {
            setChecked(!checked)
            listener?.changed(checked)
        }
    }

    fun setOnChange(l: OnChange?) {
        listener = l
    }

    fun setChecked(on: Boolean) {
        checked = on
        invalidate()
    }

    fun isChecked(): Boolean = checked

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) = setMeasuredDimension(w, h)

    override fun onDraw(cv: Canvas) {
        paint.color = if (checked) 0xFF3B82F6.toInt() else 0xFF5F6368.toInt()
        rect.set(0f, 0f, w.toFloat(), h.toFloat())
        cv.drawRoundRect(rect, h / 2f, h / 2f, paint)
        paint.color = 0xFFFFFFFF.toInt()
        val r = h / 2f - Format.dp(context, 3f)
        val cx = if (checked) w - h / 2f else h / 2f
        cv.drawCircle(cx, h / 2f, r, paint)
    }

    override fun onInitializeAccessibilityNodeInfo(info: AccessibilityNodeInfo) {
        super.onInitializeAccessibilityNodeInfo(info)
        info.className = "android.widget.Switch"
        info.isCheckable = true
        info.isChecked = checked
    }
}
