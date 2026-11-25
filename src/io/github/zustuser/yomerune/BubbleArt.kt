package io.github.zustuser.yomerune

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import android.util.TypedValue

/**
 * Draws what goes on a chat bubble in the three display modes (docs/PLAN.md 4.9). Used by the overlay window over LINE and by the
 * preview in the settings, so both look the same.
 */
class BubbleArt(private val ctx: Context) {
    /** One bubble's overlay. `kind` is a [BubbleStyle] mode. */
    class Item(
        @JvmField val kind: Int,
        @JvmField val anchor: Rect,
        @JvmField val mine: Boolean,
        @JvmField val text: String?,
        @JvmField val segs: List<Array<String>>?,
        @JvmField val marks: List<CharMarks.Mark>?
    ) {
        // drawing cache of the reading above the text: normal sizes and widths, and the fitting for one smallest size (the item lives for a scan)
        @JvmField var sizes: FloatArray? = null
        @JvmField var widths: FloatArray? = null
        @JvmField var fit: FloatArray? = null
        @JvmField var fitMin = -1
    }

    private val underText = TextPaint(Paint.ANTI_ALIAS_FLAG)
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG)
    private val readingText = TextPaint(Paint.ANTI_ALIAS_FLAG)
    private val cardBase = TextPaint(Paint.ANTI_ALIAS_FLAG)
    private val cardRuby = TextPaint(Paint.ANTI_ALIAS_FLAG)

    init {
        underText.textSize = sp(11.5f)
        stroke.style = Paint.Style.STROKE
        stroke.color = 0x55000000
        stroke.strokeWidth = Format.dp(ctx, 0.8f).toFloat()
        readingText.isFakeBoldText = true
        cardBase.textSize = sp(15f)
        cardRuby.textSize = sp(15f) * 0.6f
        cardRuby.isFakeBoldText = true
    }

    private fun sp(v: Float): Float = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, v, ctx.resources.displayMetrics)

    private fun dp(v: Float): Float = Format.dp(ctx, v).toFloat()

    fun draw(cv: Canvas, item: Item, st: BubbleStyle, screenWidth: Int) {
        when (item.kind) {
            BubbleStyle.ABOVE -> drawAbove(cv, item, st, screenWidth)
            BubbleStyle.COVER -> drawCover(cv, item, st)
            else -> drawUnder(cv, item, st, screenWidth)
        }
    }

    // ---------------------------------------------------------------- 아래 줄에 표시
    private fun drawUnder(cv: Canvas, item: Item, st: BubbleStyle, sw: Int) {
        val pad = Format.dp(ctx, 4f)
        val margin = Format.dp(ctx, 4f)
        val text = item.text ?: ""
        underText.color = st.underInk
        fill.color = st.underBg
        val w = minOf(maxOf(item.anchor.width(), Format.dp(ctx, 170f)), sw - 2 * margin)
        val sl = StaticLayout.Builder.obtain(text, 0, text.length, underText, w - 2 * pad)
            .setMaxLines(3).setEllipsize(TextUtils.TruncateAt.END).build()
        var left = if (item.mine) item.anchor.right - w else item.anchor.left
        left = maxOf(margin, minOf(left, sw - w - margin))
        val top = item.anchor.bottom + Format.dp(ctx, 1f)
        val box = RectF(left.toFloat(), top.toFloat(), (left + w).toFloat(), (top + sl.height + 2 * pad).toFloat())
        cv.drawRoundRect(box, pad * 1.5f, pad * 1.5f, fill)
        cv.drawRoundRect(box, pad * 1.5f, pad * 1.5f, stroke)
        cv.save()
        cv.translate((left + pad).toFloat(), (top + pad).toFloat())
        sl.draw(cv)
        cv.restore()
    }

    // ---------------------------------------------------------------- 글자 위 표시
    private fun drawAbove(cv: Canvas, item: Item, st: BubbleStyle, sw: Int) {
        val marks = item.marks ?: return
        readingText.color = st.readingInk()
        val bg = st.readingBg(item.mine)
        val padX = dp(2f)
        val padY = dp(1f)
        val n = marks.size
        var sizes = item.sizes
        var widths = item.widths
        if (sizes == null || widths == null) { // the normal size of each reading and its width with padding: the same on every draw of this item
            sizes = FloatArray(n)
            widths = FloatArray(n)
            for (i in 0 until n) {
                val m = marks[i]
                sizes[i] = maxOf(sp(7f), minOf(sp(11f), (m.bottom - m.top) * 0.5f))
                readingText.textSize = sizes[i]
                widths[i] = readingText.measureText(m.reading) + 2 * padX
            }
            item.sizes = sizes
            item.widths = widths
        }
        // readings that would overlap their neighbour on the line are drawn smaller (docs/PLAN.md 4.9.9)
        if (st.aboveFit && (item.fit == null || item.fitMin != st.aboveFitMin)) {
            item.fit = ReadingFit.scales(marks, widths, 2 * padX, dp(1f), st.aboveFitMin / 100f)
            item.fitMin = st.aboveFitMin
        }
        val fit = if (st.aboveFit) item.fit else null
        for (i in 0 until n) {
            val m = marks[i]
            val size = if (fit == null) sizes[i] else sizes[i] * fit[i]
            readingText.textSize = size
            val tw = readingText.measureText(m.reading)
            val cx = (m.left + m.right) / 2f
            val bottom = m.top + dp(1f)
            val top = bottom - (size + 2 * padY)
            val left = maxOf(0f, minOf(cx - tw / 2f - padX, sw - tw - 2 * padX))
            if (bg != 0) {
                fill.color = bg
                cv.drawRoundRect(RectF(left, top, left + tw + 2 * padX, bottom), dp(3f), dp(3f), fill)
            }
            cv.drawText(m.reading, left + padX, bottom - padY - readingText.descent(), readingText)
        }
    }

    // ---------------------------------------------------------------- 말풍선 덮어쓰기
    private fun drawCover(cv: Canvas, item: Item, st: BubbleStyle) {
        val segs = item.segs ?: return
        val padX = dp(12f)
        val padY = dp(9f)
        cardBase.color = st.coverInk
        cardRuby.color = st.coverRt
        val l = RubyDraw.layout(segs, cardBase, cardRuby, item.anchor.width() - 2 * padX, dp(3f))
        val h = maxOf(l.height + 2 * padY, item.anchor.height().toFloat())
        fill.color = st.coverBgArgb(item.mine)
        val card = RectF(item.anchor.left.toFloat(), item.anchor.top.toFloat(), item.anchor.right.toFloat(), item.anchor.top + h)
        cv.drawRoundRect(card, dp(16f), dp(16f), fill)
        cv.drawRoundRect(card, dp(16f), dp(16f), stroke)
        RubyDraw.draw(cv, l, cardBase, cardRuby, item.anchor.left + padX, item.anchor.top + padY)
    }

    companion object {
        /**
         * The overlay of a bubble for the kind [BubbleStyle.kindFor] chose, or null when nothing is drawn. Only the data of that kind is
         * needed: `label` for under, `segs` for the card, `marks` for the reading above the text.
         */
        @JvmStatic
        fun forKind(kind: Int, anchor: Rect, mine: Boolean, label: String?, segs: List<Array<String>>?, marks: List<CharMarks.Mark>?): Item? = when (kind) {
            BubbleStyle.ABOVE -> above(anchor, marks, mine)
            BubbleStyle.COVER -> cover(anchor, segs, mine)
            BubbleStyle.UNDER -> under(anchor, label, mine)
            else -> null
        }

        @JvmStatic
        fun under(anchor: Rect, text: String?, mine: Boolean): Item = Item(BubbleStyle.UNDER, anchor, mine, text, null, null)

        @JvmStatic
        fun above(anchor: Rect, marks: List<CharMarks.Mark>?, mine: Boolean): Item = Item(BubbleStyle.ABOVE, anchor, mine, null, null, marks)

        @JvmStatic
        fun cover(anchor: Rect, segs: List<Array<String>>?, mine: Boolean): Item = Item(BubbleStyle.COVER, anchor, mine, null, segs, null)

        /** "明日(あした)の予定(よてい)…": the one-line form used under the bubble. */
        @JvmStatic
        fun inline(segs: List<Array<String>>): String {
            val sb = StringBuilder()
            for (s in segs) {
                sb.append(s[0])
                if (s[1].isNotEmpty()) sb.append('(').append(s[1]).append(')')
            }
            return sb.toString()
        }
    }
}
