package io.github.zustuser.yomerune

/**
 * What goes on a card (docs/PLAN.md 4.7 and 4.8.5), shared by the Anki export and the in-app quiz so both show the same thing:
 * which example is the front, how the saved word is marked with brackets, and the text renderings. Android-free.
 */
object CardFormat {
    /** Bracket shapes for marking the saved word in its sentence (open, close). Index = AnkiOptions.bracket. */
    @JvmField
    val BRACKETS = arrayOf(arrayOf("(", ")"), arrayOf("（", "）"), arrayOf("「", "」"), arrayOf("【", "】"), arrayOf("『", "』"), arrayOf("[", "]"))

    @JvmField
    val BRACKET_NAMES = arrayOf("( ) 소괄호", "（ ） 전각 괄호", "「 」 낫표", "【 】 굵은 괄호", "『 』 겹낫표", "[ ] 대괄호")

    /** Default marker: 『 』. */
    const val DEFAULT_BRACKET = 4

    /** Front composition: the sentence with the word marked, the dictionary form alone, or both. */
    const val FRONT_SENTENCE = 0
    const val FRONT_WORD = 1
    const val FRONT_BOTH = 2

    // ---------------------------------------------------------------- choosing examples
    /** Newest first: larger created_at, then larger sentence id. */
    @JvmStatic
    fun byRecency(examples: List<SavedStore.Example>): List<SavedStore.Example> =
        examples.sortedWith(compareByDescending<SavedStore.Example> { it.createdAt }.thenByDescending { it.sentenceId })

    /** The newest example, or null when there is none. */
    @JvmStatic
    fun latest(examples: List<SavedStore.Example>): SavedStore.Example? = byRecency(examples).firstOrNull()

    /** The other examples, newest first. `limit` < 0 means all, 0 means none. */
    @JvmStatic
    fun others(examples: List<SavedStore.Example>, front: SavedStore.Example?, limit: Int): List<SavedStore.Example> {
        val out = ArrayList<SavedStore.Example>()
        if (limit == 0) return out
        for (e in byRecency(examples)) {
            if (e === front || (front != null && e.sentenceId == front.sentenceId)) continue
            out.add(e)
            if (limit > 0 && out.size >= limit) break
        }
        return out
    }

    // ---------------------------------------------------------------- marking the word
    /** Start of the saved word in its sentence: the stored position when it still matches, else the first match, else -1. */
    @JvmStatic
    fun start(e: SavedStore.Example): Int {
        if (e.surfaceStart >= 0 && e.sentence.startsWith(e.surface, e.surfaceStart)) return e.surfaceStart
        return e.sentence.indexOf(e.surface)
    }

    /** The example's ruby segments with `open`/`close` inserted around the saved word. A ruby segment is never split. */
    @JvmStatic
    fun marked(e: SavedStore.Example, open: String, close: String): List<Array<String>> {
        val segs = RubyJson.decode(e.rubyJson, e.sentence)
        val s = start(e)
        return if (s < 0) segs else mark(segs, s, s + e.surface.length, open, close)
    }

    @JvmStatic
    fun mark(segs: List<Array<String>>, start: Int, end: Int, open: String, close: String): List<Array<String>> {
        val out = ArrayList<Array<String>>()
        var pos = 0
        var opened = false
        var closed = false
        for (s in segs) {
            val t = s[0]
            val r = s[1]
            if (r.isEmpty()) {
                for (i in t.indices) {
                    val ch = t.substring(i, i + 1)
                    val a = pos + i
                    if (!opened && a <= start && start < a + 1) {
                        out.add(arrayOf(open, ""))
                        opened = true
                    }
                    out.add(arrayOf(ch, ""))
                    if (opened && !closed && a <= end - 1 && end - 1 < a + 1) {
                        out.add(arrayOf(close, ""))
                        closed = true
                    }
                }
            } else {
                val a = pos
                val b = pos + t.length
                if (!opened && a <= start && start < b) {
                    out.add(arrayOf(open, ""))
                    opened = true
                }
                out.add(arrayOf(t, r))
                if (opened && !closed && a <= end - 1 && end - 1 < b) {
                    out.add(arrayOf(close, ""))
                    closed = true
                }
            }
            pos += t.length
        }
        if (opened && !closed) out.add(arrayOf(close, ""))
        return out
    }

    @JvmStatic
    fun plain(segs: List<Array<String>>): String {
        val sb = StringBuilder()
        for (s in segs) sb.append(s[0])
        return sb.toString()
    }

    /** The example sentence with the saved word in brackets, no readings: 天気が悪いので、傘を(持っ)て行ってください。 */
    @JvmStatic
    fun markedSentence(e: SavedStore.Example, bracket: Int): String = plain(marked(e, BRACKETS[bracket][0], BRACKETS[bracket][1]))

    /** Front text of a card (plain text, may contain a newline): see [FRONT_SENTENCE]. */
    @JvmStatic
    fun front(v: SavedStore.Vocab, e: SavedStore.Example, mode: Int, bracket: Int): String = when (mode) {
        FRONT_WORD -> v.baseForm
        FRONT_BOTH -> v.baseForm + "\n" + markedSentence(e, bracket)
        else -> markedSentence(e, bracket)
    }

    // ---------------------------------------------------------------- HTML and Anki syntax
    @JvmStatic
    fun esc(s: String): String {
        val sb = StringBuilder()
        for (c in s) {
            when (c) {
                '&' -> sb.append("&amp;")
                '<' -> sb.append("&lt;")
                '>' -> sb.append("&gt;")
                '\r' -> {}
                '\n' -> sb.append("<br>")
                else -> sb.append(c)
            }
        }
        return sb.toString()
    }

    /** HTML text of the segments with ruby: 今日<ruby>…</ruby>. */
    @JvmStatic
    fun htmlRuby(segs: List<Array<String>>): String {
        val sb = StringBuilder()
        for (s in segs) {
            if (s[1].isEmpty()) sb.append(esc(s[0]))
            else sb.append("<ruby>").append(esc(s[0])).append("<rt>").append(esc(s[1])).append("</rt></ruby>")
        }
        return sb.toString()
    }

    private fun brackets(s: String): String = esc(s).replace("[", "&#91;").replace("]", "&#93;")

    /**
     * Anki's bracket syntax (docs/PLAN.md 4.7.5): 漢字[かんじ], with a space before every kanji run unless one is already there, so
     * the reading attaches to exactly that run. A space that follows an opening mark goes inside it: `を( 持[も]っ)て`.
     * Text is HTML-escaped (the file is imported with #html:true) and a literal [ or ] becomes &amp;#91; / &amp;#93;.
     */
    @JvmStatic
    fun ankiSyntax(segs: List<Array<String>>): String {
        val sb = StringBuilder()
        for (s in segs) {
            if (s[1].isEmpty()) {
                sb.append(brackets(s[0]))
            } else {
                if (sb.isNotEmpty() && sb[sb.length - 1] != ' ') sb.append(' ')
                sb.append(brackets(s[0])).append('[').append(s[1]).append(']')
            }
        }
        return sb.toString()
    }

    /** The dictionary form with its reading in Anki's syntax: 持つ/もつ -> 持[も]つ, 日本/にほん -> 日本[にほん]. */
    @JvmStatic
    fun wordSyntax(baseForm: String, reading: String): String {
        var common = 0
        while (common < baseForm.length - 1 && common < reading.length - 1 &&
            baseForm[baseForm.length - 1 - common] == reading[reading.length - 1 - common] &&
            isHiragana(baseForm[baseForm.length - 1 - common])
        ) {
            common++
        }
        val head = baseForm.substring(0, baseForm.length - common)
        val tail = baseForm.substring(baseForm.length - common)
        val headReading = reading.substring(0, reading.length - common)
        return brackets(head) + "[" + headReading + "]" + esc(tail)
    }

    private fun isHiragana(c: Char): Boolean = c.code in 0x3041..0x309F
}
