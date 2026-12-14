package io.github.zustuser.yomerune

import com.atilika.kuromoji.ipadic.Token
import com.atilika.kuromoji.ipadic.Tokenizer
import java.io.BufferedReader
import java.io.IOException
import java.io.InputStream
import java.io.InputStreamReader
import java.nio.charset.StandardCharsets

/**
 * Reading engine (no Android dependencies): Kuromoji gives each word's reading, then the reading is
 * aligned against per-kanji on/kun readings from KANJIDIC2 so every kanji gets its own furigana.
 * Words that cannot be aligned (jukujikun such as 今日=きょう) keep only the word-level reading.
 */
object Furigana {
    /** One piece of a word: a single kanji with its reading, or a kana character with reading "". */
    class Part(@JvmField val text: String, @JvmField val reading: String) {
        val isKanji: Boolean get() = reading.isNotEmpty()
    }

    class Word(
        @JvmField val surface: String,
        /** Whole-word reading in hiragana, or null when unknown / no kanji. */
        @JvmField val reading: String?,
        @JvmField val hasKanji: Boolean,
        /** Per-character split, or null when the reading could not be aligned to the kanji. */
        @JvmField val parts: List<Part>?,
        /** Dictionary form (食べ -> 食べる); equals [surface] when the word is not inflected or has no kanji. */
        @JvmField val baseForm: String,
        /** Reading of [baseForm] in hiragana (たべる), assembled from the aligned kanji readings; null when unknown. */
        @JvmField val baseReading: String?
    ) {
        /** Start of [surface] in the analysed text (the words cover the text without gaps), set by [analyze]. */
        @JvmField var offset = 0
    }

    /** Looks a written form up in the full dictionary: its readings in hiragana, or null when it is not a word there. */
    fun interface Compounds {
        fun readings(surface: String): Set<String>?
    }

    /**
     * Set by the app once the dictionary is open. Kuromoji cuts words the dictionary has as one (加湿器 is 加湿 + 器): a run of 2 to 4 nouns
     * (or prefixes) that is a word of the dictionary becomes one word, but only when the reading of the whole is the reading Kuromoji gave
     * the pieces (so 今日 + は is not turned into the greeting 今日は = こんにちは). Runs with a verb, adjective or particle are not joined: the
     * word card of 変わった must stay 変わる.
     */
    @JvmField @Volatile var compounds: Compounds? = null

    private const val MAX_COMPOUND = 4

    /**
     * Readings that IPADIC gets wrong for very common words (docs/PLAN.md 4.3). IPADIC reads the word 日本 as ニッポン;
     * in chat it is almost always にほん. Applied to whole tokens only (日本語 etc. are separate tokens and unaffected).
     */
    private val CORRECTIONS = hashMapOf("日本" to "にほん") // the built-in default; [loadRules] puts the `word` rules of assets/reading_rules.txt on top

    /** A context rule of assets/reading_rules.txt (docs/READING_RULES.md). [clues] is by kind: near+, near-, prev+, prev-, next+, next-, prevpos+, prevpos-, start+ (no words). */
    private class Rule(val key: String, val from: String, val to: String, val base: String?, val min: Int, val clues: Map<String, Set<String>>)

    private val RULES = HashMap<String, List<Rule>>()
    private val CLUE_KINDS = setOf("near+", "near-", "prev+", "prev-", "next+", "next-", "prevpos+", "prevpos-")
    private const val SENTENCE_END = "。！？!?\n"

    /**
     * Reads the reading rules (assets/reading_rules.txt) and replaces the ones read before. Returns the problems found as texts
     * ("line 12: ..."); a line with a problem is left out and the others still count, so the list is empty when the file is right.
     */
    @JvmStatic
    @Synchronized
    fun loadRules(input: InputStream): List<String> {
        val problems = ArrayList<String>()
        val rules = HashMap<String, ArrayList<Rule>>()
        val words = HashMap<String, String>()
        var no = 0
        BufferedReader(InputStreamReader(input, StandardCharsets.UTF_8)).use { br ->
            while (true) {
                val raw = br.readLine() ?: break
                no++
                val line = raw.trim()
                if (line.isEmpty() || line.startsWith("#")) continue
                val parts = line.split(Regex("\\s+"))
                try {
                    when (parts[0]) {
                        "word" -> {
                            require(parts.size == 3) { "word needs a surface and a reading" }
                            require(parts[2].all { isKana(it) }) { "the reading must be kana" }
                            words[parts[1]] = parts[2]
                        }
                        "ctx" -> {
                            require(parts.size >= 4) { "ctx needs a word, from>to and a clue" }
                            val ft = parts[2].split(">")
                            require(ft.size == 2 && ft[0].isNotEmpty() && ft[1].isNotEmpty() && ft[0] != ft[1]) { "write the change as from>to" }
                            require(ft[0].all { isKana(it) } && ft[1].all { isKana(it) }) { "from and to must be kana" }
                            var base: String? = null
                            var min = 1
                            val clues = HashMap<String, Set<String>>()
                            for (opt in parts.subList(3, parts.size)) {
                                when {
                                    opt.startsWith("base=") -> base = opt.substring(5).also { require(it.isNotEmpty()) { "base= is empty" } }
                                    opt.startsWith("min=") -> min = opt.substring(4).toIntOrNull()?.takeIf { it >= 1 } ?: throw IllegalArgumentException("min= must be a number of 1 or more")
                                    opt == "start+" -> clues["start+"] = emptySet()   // the word opens its sentence (後から行くね)
                                    else -> {
                                        val c = opt.indexOf(':')
                                        require(c > 0) { "unknown option " + opt }
                                        val kind = opt.substring(0, c)
                                        require(kind in CLUE_KINDS) { "unknown clue kind " + kind }
                                        require(kind !in clues) { "clue kind " + kind + " twice" }
                                        val ws = opt.substring(c + 1).split(",").filter { it.isNotEmpty() }
                                        require(ws.isNotEmpty()) { "clue " + kind + " has no words" }
                                        clues[kind] = ws.toSet()
                                    }
                                }
                            }
                            require(clues.keys.any { it.endsWith("+") }) { "a rule needs a + clue" }
                            rules.getOrPut(parts[1]) { ArrayList() }.add(Rule(parts[1], ft[0], ft[1], base, min, clues))
                        }
                        else -> throw IllegalArgumentException("unknown rule kind " + parts[0])
                    }
                } catch (e: IllegalArgumentException) {
                    problems.add("line " + no + ": " + e.message)
                }
            }
        }
        RULES.clear()
        RULES.putAll(rules)
        CORRECTIONS.clear()
        CORRECTIONS["日本"] = "にほん"
        CORRECTIONS.putAll(words)
        return problems
    }

    private fun isKana(c: Char): Boolean = c in 'ぁ'..'ゖ' || c == 'ー'

    /** The rule that applies to token [ti] with the reading [reading] the analysis gave; null when none does. */
    private fun ruleFor(toks: List<Token>, ti: Int, reading: String): Rule? {
        if (RULES.isEmpty()) return null
        val tk = toks[ti]
        val keys = if (tk.baseForm != null && "*" != tk.baseForm && tk.baseForm != tk.surface) listOf(tk.surface, tk.baseForm) else listOf(tk.surface)
        for (key in keys) {
            val list = RULES[key] ?: continue
            for (r in list) if (reading.startsWith(r.from) && passes(toks, ti, r)) return r
        }
        return null
    }

    private fun passes(toks: List<Token>, ti: Int, r: Rule): Boolean {
        var from = ti
        while (from > 0 && toks[from - 1].surface.none { it in SENTENCE_END }) from--
        var to = ti
        while (to + 1 < toks.size && toks[to + 1].surface.none { it in SENTENCE_END }) to++
        fun has(tk: Token, kind: String): Boolean {
            val ws = r.clues[kind] ?: return false
            return tk.surface in ws || (tk.baseForm != null && tk.baseForm in ws)
        }
        var score = 0
        for (i in from..to) {
            if (i == ti) continue
            if (has(toks[i], "near+")) score++
            if (has(toks[i], "near-")) score--
        }
        if (ti - 1 >= from) {
            if (has(toks[ti - 1], "prev+")) score += 2
            if (has(toks[ti - 1], "prev-")) score -= 2
            // the part of speech of the token just before (動詞, 助動詞...): 待っている間 is あいだ whatever the verb is
            // either the first level (名詞) or the first two (名詞,数) of IPADIC's part of speech
            val p1 = toks[ti - 1].partOfSpeechLevel1
            val p2 = p1 + "," + toks[ti - 1].partOfSpeechLevel2
            fun pos(kind: String) = r.clues[kind]?.let { p1 in it || p2 in it } == true
            if (pos("prevpos+")) score += 2
            if (pos("prevpos-")) score -= 2
        }
        if (ti == from && "start+" in r.clues) score += 2
        if (ti + 1 <= to) {
            if (has(toks[ti + 1], "next+")) score += 2
            if (has(toks[ti + 1], "next-")) score -= 2
        }
        return score >= r.min
    }

    /** The reading of token [ti] after the rules: the whole-token fix, else the context rule. [reading] is what the analysis gave (hiragana). */
    private fun ruled(toks: List<Token>, ti: Int, reading: String): String {
        CORRECTIONS[toks[ti].surface]?.let { return it }
        val r = ruleFor(toks, ti, reading) ?: return reading
        return r.to + reading.substring(r.from.length)
    }

    private val KANJI = HashMap<Int, List<String>>()
    private val RENDAKU = HashMap<Char, String>()
    private var tokenizer: Tokenizer? = null

    private val MONTH = arrayOf("", "いち", "に", "さん", "し", "ご", "ろく", "しち", "はち", "く", "じゅう", "じゅういち", "じゅうに")
    private val DAY = arrayOf(
        "", "ついたち", "ふつか", "みっか", "よっか", "いつか", "むいか", "なのか", "ようか",
        "ここのか", "とおか", "じゅういちにち", "じゅうににち", "じゅうさんにち", "じゅうよっか", "じゅうごにち",
        "じゅうろくにち", "じゅうしちにち", "じゅうはちにち", "じゅうくにち", "はつか", "にじゅういちにち",
        "にじゅうににち", "にじゅうさんにち", "にじゅうよっか", "にじゅうごにち", "にじゅうろくにち",
        "にじゅうしちにち", "にじゅうはちにち", "にじゅうくにち", "さんじゅうにち", "さんじゅういちにち"
    )

    init {
        val r = arrayOf("かが", "きぎ", "くぐ", "けげ", "こご", "さざ", "しじ", "すず", "せぜ", "そぞ", "ただ", "ちじぢ", "つずづ", "てで", "とど", "はばぱ", "ひびぴ", "ふぶぷ", "へべぺ", "ほぼぽ")
        for (s in r) RENDAKU[s[0]] = s.substring(1)
    }

    /** True for a word that gets furigana: it has kanji and a known reading. Labels, cards and saving all use this. */
    @JvmStatic
    fun isFuriganaWord(w: Word): Boolean = w.hasKanji && w.reading != null

    /** A counter after a number (3時, 2026年) or a merged date word (11月, 9日): shown in labels, left out of word cards. */
    @JvmStatic
    fun isUnit(words: List<Word>, index: Int): Boolean {
        val w = words[index]
        if (!w.hasKanji) return false
        val s = w.surface
        if (s.length >= 2 && allDigits(s.substring(0, s.length - 1)) && "月日".indexOf(s[s.length - 1]) >= 0) return true
        return s.length == 1 && "年月日時分秒".indexOf(s[0]) >= 0 && index > 0 && allDigits(words[index - 1].surface)
    }

    private fun allDigits(s: String): Boolean {
        if (s.isEmpty()) return false
        for (c in s) if (Character.digit(c, 10) < 0) return false
        return true
    }

    /** Loads the kanji table and the Kuromoji dictionary (slow; call off the main thread). */
    @JvmStatic
    @Synchronized
    @Throws(IOException::class)
    fun init(kanjiTsv: InputStream) {
        if (tokenizer != null) return
        BufferedReader(InputStreamReader(kanjiTsv, StandardCharsets.UTF_8)).use { br ->
            while (true) {
                val ln = br.readLine() ?: break
                val t = ln.indexOf('\t')
                if (t < 1) continue
                KANJI[ln.codePointAt(0)] = ln.substring(t + 1).split(",")
            }
        }
        tokenizer = Tokenizer()
    }

    @JvmStatic
    @Synchronized
    fun isReady(): Boolean = tokenizer != null

    @JvmStatic
    @Synchronized
    fun analyze(text: String?): List<Word> {
        val out = ArrayList<Word>()
        val tz = tokenizer
        if (tz == null || text == null || text.isEmpty()) return out
        val toks = tz.tokenize(text)
        var ti = 0
        while (ti < toks.size) {
            val tk = toks[ti]
            val s = tk.surface
            // Kuromoji reads "11月" as じゅういち+つき and "9日" as きゅう+にち; fix dates with fixed readings.
            if (ti + 1 < toks.size && isDigits(s)) {
                val unit = toks[ti + 1].surface
                val n = number(s)
                var dr: String? = null
                if ("月" == unit && n in 1..12) dr = MONTH[n] + "がつ"
                else if ("日" == unit && n in 1..31) dr = DAY[n]
                if (dr != null) {
                    out.add(Word(s + unit, dr, true, null, s + unit, dr))
                    ti += 2
                    continue
                }
            }
            val lookup = compounds
            if (lookup != null) {
                val joined = joinNouns(toks, ti, lookup)
                if (joined != null) {
                    out.add(joined.first)
                    ti += joined.second
                    continue
                }
            }
            val kj = hasKanji(s)
            var rd: String? = null
            var ruleBase: String? = null
            if (kj) {
                val r = tk.reading
                if (r != null && "*" != r) rd = toHira(r)
                if (rd != null) {
                    rd = ruled(toks, ti, rd)
                    ruleBase = ruleFor(toks, ti, toHira(r!!))?.base
                } else {
                    CORRECTIONS[s]?.let { rd = it }
                }
            }
            val parts = if (kj && rd != null) align(s, rd) else null
            var base: String? = tk.baseForm
            if (base == null || "*" == base || !kj) base = s
            if (ruleBase != null) base = ruleBase
            out.add(Word(s, rd, kj, parts, base, if (rd == null) null else baseReading(s, rd, parts, base)))
            ti++
        }
        var pos = 0
        for (w in out) {
            w.offset = pos
            pos += w.surface.length
        }
        return out
    }

    /** The reading of a token as the analysis gives it (a kana token reads as it is); null for a word with kanji that Kuromoji has no reading for. */
    private fun tokenReading(toks: List<Token>, ti: Int): String? {
        val tk = toks[ti]
        val s = tk.surface
        if (!hasKanji(s)) return toHira(s)
        val r = tk.reading
        if (r != null && "*" != r) return ruled(toks, ti, toHira(r))
        return CORRECTIONS[s]
    }

    /** The longest run of nouns from token `ti` on that is one word of the dictionary: the word and how many tokens it took; null if none. */
    private fun joinNouns(toks: List<Token>, ti: Int, lookup: Compounds): Pair<Word, Int>? {
        for (n in minOf(MAX_COMPOUND, toks.size - ti) downTo 2) {
            val surface = StringBuilder()
            val reading = StringBuilder()
            var ok = true
            for (k in 0 until n) {
                val t = toks[ti + k]
                val pos = t.partOfSpeechLevel1
                val r = if (pos == "名詞" || pos == "接頭詞") tokenReading(toks, ti + k) else null
                if (r == null) {
                    ok = false
                    break
                }
                surface.append(t.surface)
                reading.append(r)
            }
            if (!ok) continue
            val s = surface.toString()
            if (!hasKanji(s)) continue
            val rd = reading.toString()
            val known = lookup.readings(s)
            if (known != null && known.contains(rd)) return Pair(Word(s, rd, true, align(s, rd), s, rd), n)
        }
        return null
    }

    /**
     * Reading of the dictionary form. Not inflected: the token reading. Inflected (食べ -> 食べる): the aligned reading of the
     * leading kanji run plus the kana left over in the dictionary form (た + べる). The dictionary check in WordCard/Dictionary
     * corrects stem changes such as 来る.
     */
    private fun baseReading(surface: String, reading: String, parts: List<Part>?, base: String): String {
        if (base == surface || parts == null || parts.isEmpty() || !parts[0].isKanji) return reading
        val kr = StringBuilder()
        var kanjiChars = 0
        for (p in parts) {
            if (!p.isKanji) break
            kr.append(p.reading)
            kanjiChars += p.text.length
        }
        return kr.toString() + toHira(base.substring(minOf(kanjiChars, base.length)))
    }

    /**
     * The whole text as ruby segments {text, reading}: a run of kanji carries the reading of that run, a word that
     * cannot be split per kanji carries its whole-word reading, everything else has reading "". The segments always
     * concatenate back to the analyzed text, so a view can draw the reading above each segment (docs/PLAN.md 4.5.3).
     */
    @JvmStatic
    fun rubySegments(words: List<Word>): List<Array<String>> {
        val out = ArrayList<Array<String>>()
        for (w in words) {
            if (!w.hasKanji || w.reading == null) {
                addPlain(out, w.surface)
            } else if (w.parts == null) {
                out.add(arrayOf(w.surface, w.reading))
            } else {
                val kj = StringBuilder()
                val rd = StringBuilder()
                for (p in w.parts) {
                    if (p.isKanji) {
                        kj.append(p.text)
                        rd.append(p.reading)
                    } else {
                        flushRuby(out, kj, rd)
                        addPlain(out, p.text)
                    }
                }
                flushRuby(out, kj, rd)
            }
        }
        return out
    }

    private fun addPlain(out: MutableList<Array<String>>, s: String) {
        if (out.isNotEmpty() && out[out.size - 1][1].isEmpty()) out[out.size - 1][0] += s else out.add(arrayOf(s, ""))
    }

    private fun flushRuby(out: MutableList<Array<String>>, kj: StringBuilder, rd: StringBuilder) {
        if (kj.isNotEmpty()) {
            out.add(arrayOf(kj.toString(), rd.toString()))
            kj.setLength(0)
            rd.setLength(0)
        }
    }

    /** "今日(きょう)は学校(がっこう)に行(い)きます": the reading follows each run of kanji. */
    @JvmStatic
    fun inline(words: List<Word>): String {
        val sb = StringBuilder()
        for (seg in rubySegments(words)) {
            sb.append(seg[0])
            if (seg[1].isNotEmpty()) sb.append('(').append(seg[1]).append(')')
        }
        return sb.toString()
    }

    @JvmStatic
    fun containsReadable(words: List<Word>): Boolean = words.any { it.hasKanji && it.reading != null }

    private fun isDigits(s: String): Boolean {
        if (s.isEmpty() || s.length > 2) return false
        for (c in s) if (Character.digit(c, 10) < 0) return false
        return true
    }

    private fun number(s: String): Int {
        var n = 0
        for (c in s) n = n * 10 + Character.digit(c, 10)
        return n
    }

    // ------------------------------------------------------------------ kana / kanji helpers
    @JvmStatic
    fun isKanji(cp: Int): Boolean = cp == 0x3005 || Character.UnicodeScript.of(cp) == Character.UnicodeScript.HAN

    @JvmStatic
    fun hasKanji(s: String): Boolean {
        var i = 0
        while (i < s.length) {
            val cp = s.codePointAt(i)
            if (isKanji(cp)) return true
            i += Character.charCount(cp)
        }
        return false
    }

    @JvmStatic
    fun toHira(s: String): String {
        val sb = StringBuilder(s.length)
        for (c in s) sb.append(hira(c.code).toChar())
        return sb.toString()
    }

    private fun hira(c: Int): Int = if (c in 0x30A1..0x30F6) c - 0x60 else c

    // ------------------------------------------------------------------ per-kanji alignment
    private fun align(surface: String, reading: String): List<Part>? {
        val cps = surface.codePoints().toArray()
        val dead = Array(cps.size + 1) { BooleanArray(reading.length + 1) }
        val out = ArrayList<Part>()
        return if (dfs(cps, 0, reading, 0, dead, out)) out else null
    }

    private fun dfs(cps: IntArray, i: Int, rd: String, j: Int, dead: Array<BooleanArray>, out: ArrayList<Part>): Boolean {
        if (i == cps.size) return j == rd.length
        if (dead[i][j]) return false
        val c = cps[i]
        val ch = String(Character.toChars(c))
        val mark = out.size
        if (isKanji(c)) {
            for (r in candidates(cps, i)) {
                if (r.isNotEmpty() && rd.startsWith(r, j)) {
                    out.add(Part(ch, r))
                    if (dfs(cps, i + 1, rd, j + r.length, dead, out)) return true
                    truncate(out, mark)
                }
            }
        } else if (j < rd.length && rd[j].code == hira(c)) {
            out.add(Part(ch, ""))
            if (dfs(cps, i + 1, rd, j + 1, dead, out)) return true
            truncate(out, mark)
        }
        dead[i][j] = true
        return false
    }

    private fun truncate(l: ArrayList<Part>, n: Int) {
        while (l.size > n) l.removeAt(l.size - 1)
    }

    /** Dictionary readings of the kanji at i plus sound-change variants (rendaku, sokuon). */
    private fun candidates(cps: IntArray, i: Int): Collection<String> {
        val c = cps[i]
        val base = KANJI[if (c == 0x3005 && i > 0) cps[i - 1] else c]
        val out = LinkedHashSet<String>()
        if (base == null) return out
        for (r in base) {
            if (r.isEmpty()) continue
            val forms = ArrayList<String>()
            forms.add(r)
            val last = r[r.length - 1]
            if ("つくちき".indexOf(last) >= 0) forms.add(r.substring(0, r.length - 1) + "っ")
            for (f in forms) {
                out.add(f)
                if (i > 0) {
                    val alt = RENDAKU[f[0]]
                    if (alt != null) for (a in alt) out.add(a + f.substring(1))
                }
            }
        }
        return out
    }
}
