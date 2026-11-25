package io.github.zustuser.yomerune

import android.graphics.Canvas
import android.graphics.Paint

/** Draws a sentence with ruby (reading above the words) straight onto a canvas, with the line breaking of [RubyLayout]. */
object RubyDraw {
    class Laid(@JvmField val result: RubyLayout.Result, @JvmField val lineHeight: Float, @JvmField val rubyHeight: Float) {
        @JvmField val height: Float = result.lines * lineHeight
    }

    @JvmStatic
    fun layout(segs: List<Array<String>>, base: Paint, ruby: Paint, width: Float, lineGap: Float): Laid {
        val r = RubyLayout.layout(segs, -1, -1, object : RubyLayout.Measurer {
            override fun base(s: String): Float = base.measureText(s)

            override fun ruby(s: String): Float = ruby.measureText(s)
        }, maxOf(1f, width))
        val rh = ruby.descent() - ruby.ascent()
        return Laid(r, rh + (base.descent() - base.ascent()) + lineGap, rh)
    }

    /** Draws the laid-out sentence with its top left corner at (x, y). */
    @JvmStatic
    fun draw(cv: Canvas, l: Laid, base: Paint, ruby: Paint, x: Float, y: Float) {
        for (u in l.result.units) {
            val ux = x + u.x
            val uy = y + u.line * l.lineHeight
            if (u.reading.isNotEmpty()) {
                val rw = ruby.measureText(u.reading)
                cv.drawText(u.reading, ux + (u.width - rw) / 2f, uy - ruby.ascent(), ruby)
            }
            val bw = base.measureText(u.text)
            cv.drawText(u.text, ux + (u.width - bw) / 2f, uy + l.rubyHeight - base.ascent(), base)
        }
    }
}
