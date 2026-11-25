package io.github.zustuser.yomerune

/**
 * The 타자연습 settings (prototype v37): what is typed, how a sentence is cut, what is left out. Stored as one string of key=value lines
 * (Android-free, so the JVM checks can use it). Unknown keys are ignored, missing ones keep their default.
 */
class TypingOptions {
    /** What is typed: the sentence as it is, its reading in hiragana, or the reading in Latin letters. */
    @JvmField var mode = MODE_TEXT

    /** Right: a short ✓ and the next sentence at once; off: the 「다음 문장」 button. */
    @JvmField var auto = true

    /** Start with the text to type wiped out (reading and romaji modes). */
    @JvmField var hide = false

    /** The spelling shown first: Hepburn (shi, tsu) or Kunrei (si, tu). Every spelling is accepted either way. */
    @JvmField var kunrei = false

    /** Long vowel mark ー: which spelling is shown (false = hyphen, true = the vowel repeated) and what else is accepted. */
    @JvmField var lvShowRepeat = false
    @JvmField var lvHyphen = true
    @JvmField var lvRepeat = true
    @JvmField var lvSkip = false

    /** A gap between words in the line shown in romaji mode (typing the gap is not needed). */
    @JvmField var gap = true

    /** Bracket pairs (with everything inside) are left out; `open` lists the opening brackets that count. */
    @JvmField var brackets = true
    @JvmField var open: MutableList<String> = ArrayList(DEFAULT_OPEN)
    @JvmField var emoji = true
    @JvmField var punct = false
    @JvmField var space = true

    /** Full-width and half-width forms count as the same character. */
    @JvmField var fold = true

    /**
     * Reading mode only, 「히라가나만」: a katakana of the sentence is typed as the hiragana (コーヒー -> こーひー, 히라가나가키); off, it is typed
     * as written (가나가키). The long vowel mark ー has no hiragana form and stays. The same setting is used by the typing practice and the quiz.
     */
    @JvmField var hiraOnly = false

    /** Sentence order: false = as saved, true = random. */
    @JvmField var random = false

    /** Furigana over the sentence while practising (a button on the practice screen switches it per session). */
    @JvmField var furi = true

    /** The look of that furigana: colour (#RRGGBB), background (#RRGGBB or "none") and its opacity in percent. */
    @JvmField var rtColor = "#1A56DB"
    @JvmField var rtBg = "none"
    @JvmField var rtAlpha = 85

    fun encode(): String {
        val m = linkedMapOf(
            "mode" to MODES[mode], "auto" to b(auto), "hide" to b(hide), "kunrei" to b(kunrei), "lvShowRepeat" to b(lvShowRepeat),
            "lvHyphen" to b(lvHyphen), "lvRepeat" to b(lvRepeat), "lvSkip" to b(lvSkip), "gap" to b(gap), "brackets" to b(brackets),
            "open" to open.joinToString(""), "emoji" to b(emoji), "punct" to b(punct), "space" to b(space), "fold" to b(fold),
            "hiraOnly" to b(hiraOnly), "random" to b(random), "furi" to b(furi), "rtColor" to rtColor, "rtBg" to rtBg, "rtAlpha" to rtAlpha.toString()
        )
        return m.entries.joinToString("\n") { it.key + "=" + it.value }
    }

    fun copy(): TypingOptions = decode(encode())

    companion object {
        const val MODE_TEXT = 0
        const val MODE_READING = 1
        const val MODE_ROMAJI = 2

        @JvmField val MODES = arrayOf("text", "reading", "romaji")

        /** The brackets that count by default: the ones that mark an aside, not the 「 」 of a quotation. */
        @JvmField val DEFAULT_OPEN = listOf("(", "（", "【", "[", "〔", "<", "＜")

        private fun b(v: Boolean): String = if (v) "1" else "0"

        /** Defaults for anything missing or unreadable. */
        @JvmStatic
        fun decode(s: String?): TypingOptions {
            val o = TypingOptions()
            if (s == null) return o
            for (line in s.split("\n")) {
                val at = line.indexOf('=')
                if (at < 1) continue
                val k = line.substring(0, at)
                val v = line.substring(at + 1)
                val on = v == "1"
                when (k) {
                    "mode" -> o.mode = MODES.indexOf(v).coerceAtLeast(MODE_TEXT)
                    "auto" -> o.auto = on
                    "hide" -> o.hide = on
                    "kunrei" -> o.kunrei = on
                    "lvShowRepeat" -> o.lvShowRepeat = on
                    "lvHyphen" -> o.lvHyphen = on
                    "lvRepeat" -> o.lvRepeat = on
                    "lvSkip" -> o.lvSkip = on
                    "gap" -> o.gap = on
                    "brackets" -> o.brackets = on
                    "open" -> o.open = ArrayList(TypingEngine.PAIRS.map { it[0] }.filter { v.contains(it) })
                    "emoji" -> o.emoji = on
                    "punct" -> o.punct = on
                    "space" -> o.space = on
                    "fold" -> o.fold = on
                    "hiraOnly" -> o.hiraOnly = on
                    "random" -> o.random = on
                    "furi" -> o.furi = on
                    "rtColor" -> if (ColorSetting.parse(v) != null) o.rtColor = v
                    "rtBg" -> if (v == "none" || ColorSetting.parse(v) != null) o.rtBg = v
                    "rtAlpha" -> v.toIntOrNull()?.let { o.rtAlpha = it.coerceIn(0, 100) }
                }
            }
            return o
        }
    }
}
