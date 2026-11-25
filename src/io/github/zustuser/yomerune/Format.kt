package io.github.zustuser.yomerune

import android.content.Context
import android.graphics.Typeface
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.text.style.RelativeSizeSpan
import android.text.style.StyleSpan

/** Shared text formatting for the list panel and the in-app test screen. */
object Format {
    @JvmStatic
    fun dp(c: Context, v: Float): Int = Math.round(v * c.resources.displayMetrics.density)

    /** "学校  がっこう  학=がっ 校=こう": word, whole-word reading, then the reading of each kanji. */
    @JvmStatic
    fun wordLine(w: Furigana.Word, cMain: Int, cReading: Int, cSub: Int): CharSequence {
        val sb = SpannableStringBuilder()
        append(sb, w.surface, ForegroundColorSpan(cMain), StyleSpan(Typeface.BOLD), RelativeSizeSpan(1.2f))
        sb.append("   ")
        append(sb, w.reading ?: "", ForegroundColorSpan(cReading))
        val parts = w.parts
        if (parts == null) {
            append(sb, "   " + Tr.t("(한자별 분해 불가: 단어 단위 읽기)"), ForegroundColorSpan(cSub), RelativeSizeSpan(0.8f))
        } else if (parts.count { it.isKanji } > 1) {
            val per = StringBuilder("   ")
            for (p in parts) if (p.isKanji) per.append(p.text).append('=').append(p.reading).append("  ")
            append(sb, per.toString(), ForegroundColorSpan(cSub), RelativeSizeSpan(0.9f))
        }
        return sb
    }

    private fun append(sb: SpannableStringBuilder, text: String, vararg spans: Any) {
        val s = sb.length
        sb.append(text)
        for (sp in spans) sb.setSpan(sp, s, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
    }
}
