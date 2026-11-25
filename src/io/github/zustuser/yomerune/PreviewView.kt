package io.github.zustuser.yomerune

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.util.TypedValue
import android.view.View

/**
 * The sample chat of the bubble panel settings: two sample bubbles (received and mine) drawn with the same [BubbleArt] that draws
 * over LINE, in the chosen display mode and colours, on a light or dark chat background (docs/PLAN.md 4.9.8).
 */
class PreviewView(c: Context) : View(c) {
    private var style = BubbleStyle()
    private var dark = false
    private val art = BubbleArt(c)
    private val text = TextPaint(Paint.ANTI_ALIAS_FLAG)
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)

    private class Sample(val layout: StaticLayout, val bubble: Rect, val mine: Boolean, val segs: List<Array<String>>)

    init {
        text.textSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 15f, c.resources.displayMetrics)
    }

    fun set(s: BubbleStyle, dark: Boolean) {
        this.style = s
        this.dark = dark
        requestLayout()
        invalidate()
    }

    private fun dp(v: Float): Int = Format.dp(context, v)

    private fun layoutSamples(w: Int): List<Sample> {
        val out = ArrayList<Sample>()
        val padX = dp(12f)
        val padY = dp(9f)
        val side = dp(12f)
        val maxText = (w * 0.78f).toInt() - 2 * padX
        var y = dp(30f) // room above the first bubble for the readings
        val samples = if (style.hybrid) HYBRID_SAMPLES else SAMPLES
        for (i in samples.indices) {
            val segs = ArrayList<Array<String>>()
            val sb = StringBuilder()
            for (seg in samples[i]) {
                segs.add(seg)
                sb.append(seg[0])
            }
            val plain = sb.toString()
            val layout = StaticLayout.Builder.obtain(plain, 0, plain.length, text, maxText).setLineSpacing(0f, 1.3f).build()
            var tw = 0
            for (l in 0 until layout.lineCount) tw = maxOf(tw, Math.ceil(layout.getLineWidth(l).toDouble()).toInt())
            val bw = tw + 2 * padX
            val bh = layout.height + 2 * padY
            val mine = i == 1
            val left = if (mine) w - side - bw else side
            out.add(Sample(layout, Rect(left, y, left + bw, y + bh), mine, segs))
            y += bh + dp(58f) // room for the line under the bubble
        }
        return out
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = if (MeasureSpec.getMode(widthMeasureSpec) == MeasureSpec.UNSPECIFIED) dp(320f) else MeasureSpec.getSize(widthMeasureSpec)
        val ss = layoutSamples(w)
        val last = ss[ss.size - 1]
        val extra = if (style.mode == BubbleStyle.UNDER) dp(58f) else dp(26f)
        setMeasuredDimension(w, last.bubble.bottom + extra)
    }

    override fun onDraw(cv: Canvas) {
        val w = width
        fill.color = if (dark) 0xFF1B1D21.toInt() else 0xFFE4E9F0.toInt()
        cv.drawRoundRect(RectF(0f, 0f, w.toFloat(), height.toFloat()), dp(12f).toFloat(), dp(12f).toFloat(), fill)
        text.color = if (dark) 0xFFE8EAED.toInt() else 0xFF1C2127.toInt()
        val padX = dp(12f)
        val padY = dp(9f)
        for (s in layoutSamples(w)) {
            fill.color = if (s.mine) (if (dark) 0xFF2F5D3C.toInt() else 0xFFCFE2FF.toInt()) else (if (dark) 0xFF33373D.toInt() else 0xFFFFFFFF.toInt())
            cv.drawRoundRect(RectF(s.bubble), dp(16f).toFloat(), dp(16f).toFloat(), fill)
            cv.save()
            cv.translate((s.bubble.left + padX).toFloat(), (s.bubble.top + padY).toFloat())
            s.layout.draw(cv)
            cv.restore()
            val kind = style.kindFor(true, s.layout.lineCount) // the sample's own line count decides, like the real bubbles
            val item = BubbleArt.forKind(
                kind, s.bubble, s.mine, BubbleArt.inline(s.segs), s.segs,
                if (kind == BubbleStyle.ABOVE) marks(s, (s.bubble.left + padX).toFloat(), (s.bubble.top + padY).toFloat()) else null
            )
            if (item != null) art.draw(cv, item, style, w)
        }
    }

    /** The rectangle of each word with a reading, from the text layout (the app gets the same from the accessibility node). */
    private fun marks(s: Sample, ox: Float, oy: Float): List<CharMarks.Mark> {
        val out = ArrayList<CharMarks.Mark>()
        var offset = 0
        val l: Layout = s.layout
        for (seg in s.segs) {
            val from = offset
            val to = offset + seg[0].length
            offset = to
            if (seg[1].isEmpty()) continue
            val line = l.getLineForOffset(from)
            val left = l.getPrimaryHorizontal(from)
            val right = if (l.getLineForOffset(to - 1) == line) l.getPrimaryHorizontal(to) else l.getLineRight(line)
            out.add(CharMarks.Mark(ox + left, oy + l.getLineTop(line), ox + right, oy + l.getLineBottom(line), seg[1]))
        }
        return out
    }

    private companion object {
        val SAMPLES: Array<Array<Array<String>>> = arrayOf(
            arrayOf(arrayOf("明日", "あした"), arrayOf("の", ""), arrayOf("予定", "よてい"), arrayOf("を", ""), arrayOf("確認", "かくにん"), arrayOf("してください。", "")),
            arrayOf(arrayOf("了解", "りょうかい"), arrayOf("です。", ""), arrayOf("何時", "なんじ"), arrayOf("に", ""), arrayOf("集合", "しゅうごう"), arrayOf("しますか?", ""))
        )

        /** With the hybrid on: a bubble of one line (readings side by side show the fitting) and one of two lines. */
        val HYBRID_SAMPLES: Array<Array<Array<String>>> = arrayOf(
            arrayOf(arrayOf("日本", "にっぽん"), arrayOf("放送", "ほうそう"), arrayOf("協会", "きょうかい"), arrayOf("のニュースです。", "")),
            arrayOf(
                arrayOf("天気", "てんき"), arrayOf("が", ""), arrayOf("悪", "わる"), arrayOf("いので、", ""), arrayOf("傘", "かさ"), arrayOf("を", ""),
                arrayOf("持", "も"), arrayOf("って", ""), arrayOf("行", "い"), arrayOf("ってください。", "")
            )
        )
    }
}
