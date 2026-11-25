package io.github.zustuser.yomerune

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PixelFormat
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.WindowInsets
import android.view.WindowManager
import android.view.accessibility.AccessibilityNodeInfo

/**
 * The floating 「あ」 button (docs/PLAN.md 3.1): tap opens the panel, long press switches the labels on/off, dragging moves it
 * and it snaps to the left or right edge on release. Position (edge + vertical ratio) is stored in Settings.
 */
class ButtonController(
    private val ctx: Context,
    private val wm: WindowManager,
    private val settings: Settings,
    private val listener: Listener
) {
    interface Listener {
        fun onTap()

        fun onLongPress()
    }

    private val handler = Handler(Looper.getMainLooper())
    private val size = Format.dp(ctx, SIZE_DP.toFloat())
    private val inset = Format.dp(ctx, INSET_DP.toFloat())
    private val slop = Format.dp(ctx, 8f)
    private val fab = Fab(ctx)
    private val lp = WindowManager.LayoutParams(
        size, size, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
        PixelFormat.TRANSLUCENT
    )
    private var attached = false
    private var on = true
    private var dragging = false
    private var longFired = false
    private var downX = 0f
    private var downY = 0f
    private var startX = 0
    private var startY = 0
    private var snap: ValueAnimator? = null

    private val longPress = Runnable {
        if (!dragging) {
            longFired = true
            fab.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
            listener.onLongPress()
        }
    }
    private val idle = Runnable { fab.alpha = 0.4f }

    init {
        lp.gravity = Gravity.TOP or Gravity.START
        lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
        fab.setOnTouchListener { _, e -> touch(e) }
    }

    // ---------------------------------------------------------------- window
    fun attach() {
        if (attached) return
        placeAtSavedPosition()
        wm.addView(fab, lp)
        attached = true
        wake()
    }

    fun detach() {
        handler.removeCallbacksAndMessages(null)
        snap?.cancel()
        if (attached) {
            try {
                wm.removeView(fab)
            } catch (ignored: RuntimeException) {
                // already gone
            }
            attached = false
        }
    }

    /** Re-adds the window so the button is drawn above windows added later (the panel). */
    fun bringToFront() {
        if (!attached) return
        try {
            wm.removeView(fab)
            wm.addView(fab, lp)
        } catch (ignored: RuntimeException) {
            // keep going with the old z-order
        }
    }

    fun setVisible(visible: Boolean) {
        fab.visibility = if (visible) View.VISIBLE else View.GONE
    }

    fun setOn(on: Boolean) {
        this.on = on
        fab.invalidate()
        wake()
    }

    fun resetPosition() {
        settings.resetButton()
        placeAtSavedPosition()
        update()
    }

    /** Screen size or rotation changed: put the button back on the edge inside the new usable area. */
    fun reposition() {
        if (attached) {
            placeAtSavedPosition()
            update()
        }
    }

    // ---------------------------------------------------------------- geometry
    private fun area(): ButtonGeometry.Area {
        val m = wm.currentWindowMetrics
        val b = m.bounds
        val i = m.windowInsets.getInsetsIgnoringVisibility(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
        return ButtonGeometry.Area(b.left + i.left, b.top + i.top, b.right - i.right, b.bottom - i.bottom)
    }

    private fun placeAtSavedPosition() {
        val a = area()
        lp.x = ButtonGeometry.xFor(settings.buttonSide(), a, size, inset)
        lp.y = ButtonGeometry.yFor(settings.buttonY(), a, size)
    }

    private fun update() {
        if (attached) {
            try {
                wm.updateViewLayout(fab, lp)
            } catch (ignored: RuntimeException) {
                // window is being removed
            }
        }
    }

    // ---------------------------------------------------------------- touch
    private fun wake() {
        handler.removeCallbacks(idle)
        fab.alpha = 1f
        handler.postDelayed(idle, IDLE_MS)
    }

    private fun touch(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                snap?.cancel()
                downX = e.rawX
                downY = e.rawY
                startX = lp.x
                startY = lp.y
                dragging = false
                longFired = false
                wake()
                handler.postDelayed(longPress, LONG_PRESS_MS)
            }
            MotionEvent.ACTION_MOVE -> {
                val dx = e.rawX - downX
                val dy = e.rawY - downY
                if (!dragging && Math.hypot(dx.toDouble(), dy.toDouble()) < slop) return true
                if (!dragging) {
                    dragging = true
                    handler.removeCallbacks(longPress)
                }
                val a = area()
                lp.x = ButtonGeometry.clampX(startX + dx, a, size)
                lp.y = ButtonGeometry.clampY(startY + dy, a, size)
                update()
            }
            MotionEvent.ACTION_UP -> {
                handler.removeCallbacks(longPress)
                if (dragging) snapToEdge() else if (!longFired) listener.onTap()
                wake()
            }
            MotionEvent.ACTION_CANCEL -> {
                handler.removeCallbacks(longPress)
                if (dragging) snapToEdge()
                wake()
            }
            else -> {}
        }
        return true
    }

    private fun snapToEdge() {
        val a = area()
        val side = ButtonGeometry.nearestSide(lp.x + size / 2f, a)
        val from = lp.x
        val to = ButtonGeometry.xFor(side, a, size, inset)
        settings.setButton(side, ButtonGeometry.ratioFor(lp.y.toFloat(), a, size))
        val an = ValueAnimator.ofInt(from, to)
        an.duration = 170
        an.addUpdateListener {
            lp.x = it.animatedValue as Int
            update()
        }
        snap = an
        an.start()
    }

    // ---------------------------------------------------------------- the round button itself
    private inner class Fab(c: Context) : View(c) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

        init {
            contentDescription = Tr.t("후리가나 버튼. 누르면 오버레이 패널, 길게 누르면 켜기와 끄기, 끌면 이동")
        }

        override fun onDraw(cv: Canvas) {
            val cx = width / 2f
            val cy = height / 2f
            val r = minOf(cx, cy)
            paint.style = Paint.Style.FILL
            paint.color = if (on) 0xFF3B82F6.toInt() else 0xFF6B7280.toInt()
            cv.drawCircle(cx, cy, r, paint)
            paint.color = 0xFFFFFFFF.toInt()
            paint.textAlign = Paint.Align.CENTER
            paint.textSize = r * 0.95f
            paint.isFakeBoldText = true
            cv.drawText("あ", cx, cy - (paint.descent() + paint.ascent()) / 2f, paint)
            if (!on) {
                paint.strokeWidth = Format.dp(context, 2.5f).toFloat()
                paint.style = Paint.Style.STROKE
                cv.drawLine(cx - r * 0.62f, cy + r * 0.62f, cx + r * 0.62f, cy - r * 0.62f, paint)
            }
        }

        override fun onInitializeAccessibilityNodeInfo(info: AccessibilityNodeInfo) {
            super.onInitializeAccessibilityNodeInfo(info)
            info.stateDescription = if (on) "켜짐" else "꺼짐"
        }
    }

    private companion object {
        const val SIZE_DP = 46
        const val INSET_DP = 6
        const val LONG_PRESS_MS = 550L
        const val IDLE_MS = 3000L
    }
}
