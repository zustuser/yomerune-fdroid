package io.github.zustuser.yomerune

import java.text.Normalizer

/**
 * The typing practice (prototype v28-v37), Android-free. A saved sentence is cut into display units (a word with furigana is one unit, a
 * kana or a sign is one unit each); what has to be typed is the sentence itself, its reading in hiragana, or the reading in Latin letters.
 * Brackets with everything inside, emoji, signs and spaces can be left out. In romaji mode every spelling an input method accepts counts
 * (shi/si, tsu/tu, kka/xtuka, n/nn, the long vowel mark as a hyphen / the vowel repeated / left out): the typed letters are judged against
 * all spellings at once. Characters are code points, as in the prototype.
 */
object TypingEngine {
    /** The bracket pairs a sentence can have (open, close). */
    @JvmField
    val PAIRS: Array<Array<String>> = arrayOf(
        arrayOf("(", ")"), arrayOf("（", "）"), arrayOf("【", "】"), arrayOf("[", "]"), arrayOf("〔", "〕"), arrayOf("<", ">"),
        arrayOf("＜", "＞"), arrayOf("{", "}"), arrayOf("「", "」"), arrayOf("『", "』"), arrayOf("〈", "〉"), arrayOf("《", "》")
    )

    private val SPACES = Regex("\\s+")

    const val TODO = 0
    const val CUR = 1
    const val OK = 2
    const val BAD = 3

    /** One display unit of the sentence and its place [a, b) in the target (a = -1: not typed). */
    class Unit(@JvmField val text: String, @JvmField val reading: String, @JvmField val a: Int, @JvmField val b: Int)

    /** One typing step in romaji mode: the spellings (the first is shown), the word group, the characters of the sentence it covers. */
    class RomUnit(@JvmField val alts: List<String>, @JvmField val g: Int, @JvmField val i0: Int, @JvmField val i1: Int, @JvmField val vow: String) {
        /** The spellings as characters, split once (the judge walks them on every typed letter). */
        val altChars: List<List<String>> = alts.map { cps(it) }
    }

    /** The sentence prepared for typing: `target` is what is typed (one string per character), `rom` only in romaji mode. */
    class Build(@JvmField val disp: List<Unit>, @JvmField val target: List<String>, @JvmField val rom: List<RomUnit>?, @JvmField val gs: List<Boolean>?) {
        /** The target as a string, with a space where a gap between words is shown. */
        fun targetString(): String {
            val sb = StringBuilder()
            for (i in target.indices) {
                if (gs != null && gs[i]) sb.append(' ')
                sb.append(target[i])
            }
            return sb.toString()
        }
    }

    /** How far the input is: `st` has TODO/CUR/OK/BAD for every character of the target. */
    class Judge(@JvmField val st: IntArray, @JvmField val bad: Int, @JvmField val done: Boolean)

    // ------------------------------------------------------------------ characters
    private fun cps(s: String): List<String> {
        val out = ArrayList<String>()
        var i = 0
        while (i < s.length) {
            val cp = s.codePointAt(i)
            val n = Character.charCount(cp)
            out.add(s.substring(i, i + n))
            i += n
        }
        return out
    }

    private fun isEmoji(ch: String): Boolean {
        val cp = ch.codePointAt(0)
        return Character.getType(cp) == Character.OTHER_SYMBOL.toInt() || cp == 0x200D || cp == 0xFE0F || cp == 0x20E3 || cp in 0x1F000..0x1FAFF
    }

    private fun isPunct(ch: String): Boolean {
        val cp = ch.codePointAt(0)
        val t = Character.getType(cp)
        return t == Character.CONNECTOR_PUNCTUATION.toInt() || t == Character.DASH_PUNCTUATION.toInt() || t == Character.START_PUNCTUATION.toInt() ||
            t == Character.END_PUNCTUATION.toInt() || t == Character.INITIAL_QUOTE_PUNCTUATION.toInt() || t == Character.FINAL_QUOTE_PUNCTUATION.toInt() ||
            t == Character.OTHER_PUNCTUATION.toInt() || cp == 0x301C || cp == 0xFF5E
    }

    private fun isSpace(ch: String): Boolean {
        val cp = ch.codePointAt(0)
        return Character.isWhitespace(cp) || Character.isSpaceChar(cp)
    }

    private fun nfkc(s: String): String = Normalizer.normalize(s, Normalizer.Form.NFKC)

    /**
     * Which characters of a sentence are left out: bracket pairs with everything inside (nested pairs count once, an unmatched bracket
     * stays), then emoji / punctuation / spaces if chosen.
     */
    @JvmStatic
    fun flags(chars: List<String>, o: TypingOptions): BooleanArray {
        val flags = BooleanArray(chars.size)
        if (o.brackets) {
            val closer = HashMap<String, String>()
            val isCloser = HashSet<String>()
            for (p in PAIRS) if (o.open.contains(p[0])) {
                closer[p[0]] = p[1]
                isCloser.add(p[1])
            }
            val stack = ArrayList<Pair<Int, String>>()
            for (i in chars.indices) {
                val ch = chars[i]
                if (closer.containsKey(ch)) {
                    stack.add(Pair(i, closer[ch]!!))
                } else if (isCloser.contains(ch) && stack.isNotEmpty() && stack[stack.size - 1].second == ch) {
                    val st = stack.removeAt(stack.size - 1)
                    if (stack.isEmpty()) for (k in st.first..i) flags[k] = true
                }
            }
        }
        for (i in chars.indices) {
            if (flags[i]) continue
            val ch = chars[i]
            if ((o.emoji && isEmoji(ch)) || (o.punct && isPunct(ch)) || (o.space && isSpace(ch))) flags[i] = true
        }
        return flags
    }

    // ------------------------------------------------------------------ romaji tables
    private val R_KANA: Map<String, String> = hashMapOf(
        "あ" to "a", "い" to "i", "う" to "u", "え" to "e", "お" to "o", "か" to "ka", "き" to "ki", "く" to "ku", "け" to "ke", "こ" to "ko",
        "さ" to "sa", "し" to "shi", "す" to "su", "せ" to "se", "そ" to "so", "た" to "ta", "ち" to "chi", "つ" to "tsu", "て" to "te", "と" to "to",
        "な" to "na", "に" to "ni", "ぬ" to "nu", "ね" to "ne", "の" to "no", "は" to "ha", "ひ" to "hi", "ふ" to "fu", "へ" to "he", "ほ" to "ho",
        "ま" to "ma", "み" to "mi", "む" to "mu", "め" to "me", "も" to "mo", "や" to "ya", "ゆ" to "yu", "よ" to "yo",
        "ら" to "ra", "り" to "ri", "る" to "ru", "れ" to "re", "ろ" to "ro", "わ" to "wa", "を" to "wo",
        "が" to "ga", "ぎ" to "gi", "ぐ" to "gu", "げ" to "ge", "ご" to "go", "ざ" to "za", "じ" to "ji", "ず" to "zu", "ぜ" to "ze", "ぞ" to "zo",
        "だ" to "da", "ぢ" to "di", "づ" to "du", "で" to "de", "ど" to "do", "ば" to "ba", "び" to "bi", "ぶ" to "bu", "べ" to "be", "ぼ" to "bo",
        "ぱ" to "pa", "ぴ" to "pi", "ぷ" to "pu", "ぺ" to "pe", "ぽ" to "po", "ゔ" to "vu",
        "ぁ" to "xa", "ぃ" to "xi", "ぅ" to "xu", "ぇ" to "xe", "ぉ" to "xo", "ゃ" to "xya", "ゅ" to "xyu", "ょ" to "xyo", "ゎ" to "xwa"
    )
    private val R_ALT: Map<String, List<String>> = hashMapOf(
        "し" to listOf("si", "ci"), "ち" to listOf("ti"), "つ" to listOf("tu"), "ふ" to listOf("hu"), "じ" to listOf("zi"), "ぢ" to listOf("ji"), "づ" to listOf("zu")
    )
    private val R_KUN: Map<String, String> = hashMapOf(
        "shi" to "si", "chi" to "ti", "tsu" to "tu", "fu" to "hu", "ji" to "zi", "sha" to "sya", "shu" to "syu", "sho" to "syo",
        "cha" to "tya", "chu" to "tyu", "cho" to "tyo", "ja" to "zya", "ju" to "zyu", "jo" to "zyo", "she" to "sye", "che" to "tye", "je" to "zye"
    )
    private val R_IROW: Map<String, String> = hashMapOf("き" to "k", "ぎ" to "g", "に" to "n", "ひ" to "h", "み" to "m", "り" to "r", "び" to "b", "ぴ" to "p")
    private val R_SPECIAL: Map<String, List<String>> = hashMapOf(
        "しゃ" to listOf("sha", "sya"), "しゅ" to listOf("shu", "syu"), "しょ" to listOf("sho", "syo"), "しぇ" to listOf("she", "sye"),
        "ちゃ" to listOf("cha", "tya", "cya"), "ちゅ" to listOf("chu", "tyu", "cyu"), "ちょ" to listOf("cho", "tyo", "cyo"), "ちぇ" to listOf("che", "tye"),
        "じゃ" to listOf("ja", "zya", "jya"), "じゅ" to listOf("ju", "zyu", "jyu"), "じょ" to listOf("jo", "zyo", "jyo"), "じぇ" to listOf("je", "zye"),
        "ぢゃ" to listOf("dya"), "ぢゅ" to listOf("dyu"), "ぢょ" to listOf("dyo"),
        "ふぁ" to listOf("fa", "fwa"), "ふぃ" to listOf("fi", "fwi"), "ふぇ" to listOf("fe", "fwe"), "ふぉ" to listOf("fo", "fwo"),
        "てぃ" to listOf("thi"), "でぃ" to listOf("dhi"), "てゅ" to listOf("thu"), "でゅ" to listOf("dhu"), "うぃ" to listOf("wi"), "うぇ" to listOf("we"),
        "ゔぁ" to listOf("va"), "ゔぃ" to listOf("vi"), "ゔぇ" to listOf("ve"), "ゔぉ" to listOf("vo")
    )
    private val R_PUNCT: Map<String, List<String>> = hashMapOf(
        "。" to listOf("."), "、" to listOf(","), "！" to listOf("!"), "!" to listOf("!"), "？" to listOf("?"), "?" to listOf("?"), "・" to listOf("/"),
        "ー" to listOf("-"), "〜" to listOf("~"), "～" to listOf("~"), "「" to listOf("["), "」" to listOf("]"), "『" to listOf("["), "』" to listOf("]"),
        "（" to listOf("("), "）" to listOf(")"), "(" to listOf("("), ")" to listOf(")"), "…" to listOf("...")
    )

    /** The spelling shown first: Hepburn (shi, tsu) or Kunrei (si, tu); every spelling is accepted either way. */
    private fun rOrder(alts: List<String>, o: TypingOptions): List<String> {
        if (!o.kunrei) return alts
        val k = R_KUN[alts[0]] ?: return alts
        return listOf(k) + alts.filter { it != k }
    }

    private class Seq(val c: String, val g: Int, val si: Int, val ci: Int)

    private class RK(val alts: List<String>, val len: Int)

    /** The spellings of the kana at seq[i] (taking a small kana after it along), or null for anything that is not a kana. */
    private fun rKana(seq: List<Seq>, i: Int, o: TypingOptions): RK? {
        val c = Furigana.toHira(seq[i].c)
        val n = if (i + 1 < seq.size) Furigana.toHira(seq[i + 1].c) else ""
        val two = c + n
        val y = if (n.isEmpty()) -1 else "ゃゅょ".indexOf(n)
        if (n.isNotEmpty()) R_SPECIAL[two]?.let { return RK(rOrder(it, o), 2) }
        if (n.isNotEmpty() && y > -1 && R_IROW.containsKey(c)) {
            return RK(listOf(R_IROW[c] + "y" + "auo"[y], R_KANA[c] + "xy" + "auo"[y]), 2)
        }
        R_KANA[c]?.let { return RK(rOrder(listOf(it) + (R_ALT[c] ?: emptyList()), o), 1) }
        return null
    }

    /**
     * The spellings of a long vowel mark ー: the shown one first; hyphen, the vowel before it repeated (koohii), or nothing (kohi, as in a
     * passport).
     */
    private fun longAlts(vow: String, o: TypingOptions): List<String> {
        val show = if (o.lvShowRepeat && vow.isNotEmpty()) "repeat" else "hyphen"
        val okHyphen = show == "hyphen" || o.lvHyphen
        val okRepeat = vow.isNotEmpty() && (show == "repeat" || o.lvRepeat)
        val a = ArrayList<String>()
        for (m in if (show == "repeat") listOf("repeat", "hyphen") else listOf("hyphen", "repeat")) {
            if (m == "repeat" && okRepeat) a.add(vow) else if (m == "hyphen" && okHyphen) a.add("-")
        }
        if (o.lvSkip) a.add("")
        return a
    }

    private class Rom(val rom: List<RomUnit>, val target: List<String>, val gs: List<Boolean>, val segRange: Array<IntArray?>, val charRange: Array<Array<IntArray?>>)

    /** The sentence as typing steps and the letters shown for them (the first spelling of each). */
    private fun romBuild(segs: List<Array<String>>, flags: BooleanArray, o: TypingOptions): Rom {
        val seq = ArrayList<Seq>()
        var pos = 0
        var g = -1
        val segRange = arrayOfNulls<IntArray>(segs.size)
        val charRange = Array(segs.size) { si -> arrayOfNulls<IntArray>(cps(segs[si][0]).size) }
        for (si in segs.indices) {
            val sg = segs[si]
            val sc = cps(sg[0])
            val all = sc.isNotEmpty() && (0 until sc.size).all { flags[pos + it] }
            val fpos = pos
            pos += sc.size
            if (all) continue
            if (sg[1].isNotEmpty()) {
                g++
                for (c in cps(sg[1])) seq.add(Seq(c, g, si, -1))
            } else {
                if (g < 0) g = 0 // kana without a reading stay with the word before
                for (j in sc.indices) if (!flags[fpos + j]) seq.add(Seq(sc[j], g, si, j))
            }
        }
        val rom = ArrayList<RomUnit>()
        var i = 0
        while (i < seq.size) {
            val c = Furigana.toHira(seq[i].c)
            val grp = seq[i].g
            val lit = nfkc(c).lowercase()
            var kana = false
            val last = if (rom.isEmpty()) null else rom[rom.size - 1]
            var alts: List<String>? = null
            var len = 1
            var vowOverride: String? = null
            if (c == "っ") {
                val nx = if (i + 1 < seq.size) rKana(seq, i + 1, o) else null
                if (nx != null && "aiueon".indexOf(nx.alts[0][0]) == -1) {
                    val d = ArrayList<String>()
                    for (a in nx.alts) {
                        if (a.startsWith("ch")) {
                            d.add("t$a")
                            d.add("c$a")
                        } else {
                            d.add(a[0] + a)
                        }
                    }
                    d.add("xtu" + nx.alts[0])
                    d.add("ltu" + nx.alts[0])
                    alts = d
                    len = 1 + nx.len
                    kana = true
                } else {
                    alts = listOf("xtu", "ltu", "xtsu")
                }
            } else if (c == "ん") {
                val nx = if (i + 1 < seq.size) rKana(seq, i + 1, o) else null
                alts = if (nx != null) {
                    if ("aiueoyn".indexOf(nx.alts[0][0]) == -1) listOf("n", "nn") else listOf("nn", "n'")
                } else listOf("nn", "n")
            } else {
                val rk = rKana(seq, i, o)
                if (rk != null) {
                    alts = rk.alts
                    len = rk.len
                    kana = true
                } else if (c == "ー") {
                    val v = last?.vow ?: ""
                    alts = longAlts(v, o)
                    vowOverride = v // the vowel goes on through the mark
                } else if (R_PUNCT.containsKey(c)) {
                    alts = R_PUNCT[c]
                } else if (lit.length == 1 && (lit[0] in 'a'..'z' || lit[0] in '0'..'9')) {
                    alts = listOf(lit)
                }
            }
            if (alts == null) { // a kanji without a reading or anything else that cannot be typed in Latin letters is left out
                i++
                continue
            }
            val vow = vowOverride ?: (if (kana && "aiueo".indexOf(alts[0].last()) > -1) alts[0].last().toString() else "")
            rom.add(RomUnit(alts, grp, i, i + len, vow))
            i += len
        }
        val target = ArrayList<String>()
        val gs = ArrayList<Boolean>()
        for (k in rom.indices) {
            val r = rom[k]
            val disp = cps(r.alts[0])
            val a = target.size
            for (j in disp.indices) {
                target.add(disp[j])
                gs.add(j == 0 && k > 0 && o.gap && r.g != rom[k - 1].g)
            }
            for (m in r.i0 until r.i1) { // tell the characters of the sentence which letters of the target are theirs
                val it = seq[m]
                if (it.ci >= 0) {
                    charRange[it.si][it.ci] = intArrayOf(a, target.size)
                } else {
                    val old = segRange[it.si]
                    segRange[it.si] = if (old != null) intArrayOf(minOf(old[0], a), maxOf(old[1], target.size)) else intArrayOf(a, target.size)
                }
            }
        }
        return Rom(rom, target, gs, segRange, charRange)
    }

    /**
     * A character of the target. In the reading mode with 「히라가나만」 on, a katakana (also the half width one) becomes the hiragana; anything else,
     * the long vowel mark ー too, stays as it is.
     */
    @JvmStatic
    fun kana(ch: String, o: TypingOptions): String {
        if (o.mode != TypingOptions.MODE_READING || !o.hiraOnly) return ch
        val n = nfkc(ch)
        val cp = n.codePointAt(0)
        return if (n.codePointCount(0, n.length) == 1 && cp in 0x30A1..0x30F6) String(Character.toChars(cp - 0x60)) else ch
    }

    /**
     * The sentence as display units (a word with furigana is one unit, kana and signs are one unit each; the left-out parts are not part of
     * it) with the place of each unit in the target, and the characters that have to be typed. `ruby` may be empty (a plain sentence).
     */
    @JvmStatic
    fun build(text: String, ruby: List<Array<String>>?, o: TypingOptions): Build {
        val chars = cps(text)
        val flags = flags(chars, o)
        val segs: List<Array<String>> = if (ruby != null && ruby.isNotEmpty()) ruby else listOf(arrayOf(text, ""))
        val target = ArrayList<String>()
        val disp = ArrayList<Unit>()
        val rb = if (o.mode == TypingOptions.MODE_ROMAJI) romBuild(segs, flags, o) else null
        var pos = 0
        for (si in segs.indices) {
            val sg = segs[si]
            val sc = cps(sg[0])
            val fpos = pos
            pos += sc.size
            val all = sc.isNotEmpty() && (0 until sc.size).all { flags[fpos + it] }
            if (all) continue
            if (sg[1].isNotEmpty()) {
                val kept = sc.filterIndexed { j, _ -> !flags[fpos + j] }
                val a: Int
                val b: Int
                if (rb != null) {
                    val r = rb.segRange[si]
                    a = r?.get(0) ?: -1
                    b = r?.get(1) ?: -1
                } else {
                    a = target.size
                    target.addAll((if (o.mode == TypingOptions.MODE_READING) cps(sg[1]) else kept).map { kana(it, o) })
                    b = target.size
                }
                disp.add(Unit(kept.joinToString(""), sg[1], a, b))
            } else {
                for (j in sc.indices) {
                    if (flags[fpos + j]) continue
                    val a: Int
                    val b: Int
                    if (rb != null) {
                        val r = rb.charRange[si][j]
                        a = r?.get(0) ?: -1
                        b = r?.get(1) ?: -1
                    } else {
                        a = target.size
                        target.add(kana(sc[j], o))
                        b = target.size
                    }
                    disp.add(Unit(sc[j], "", a, b))
                }
            }
        }
        return if (rb != null) Build(disp, rb.target, rb.rom, rb.gs) else Build(disp, target, null, null)
    }

    // ------------------------------------------------------------------ judging
    private fun norm(ch: String, o: TypingOptions): String = if (o.fold) nfkc(ch) else ch

    /** Judges what is typed against the target: letter by letter in text and reading modes, against all spellings at once in romaji mode. */
    @JvmStatic
    fun judge(b: Build, input: String, o: TypingOptions): Judge {
        val rom = b.rom
        if (rom != null) return judgeRom(rom, b.target, input)
        val inp = cps(input)
        val st = IntArray(b.target.size)
        var bad = 0
        for (i in b.target.indices) {
            if (i < inp.size) {
                val ok = norm(inp[i], o) == norm(b.target[i], o)
                st[i] = if (ok) OK else BAD
                if (!ok) bad++
            } else {
                st[i] = if (i == inp.size) CUR else TODO
            }
        }
        return Judge(st, bad + maxOf(0, inp.size - b.target.size), inp.size == b.target.size && bad == 0)
    }

    private class RState(val u: Int, val a: Int, val k: Int)

    private class RSet {
        val list = ArrayList<RState>()
        var end = false
    }

    /** Judges the typed Latin letters against all the spellings at once (every way a spelling can be chosen is followed). */
    private fun judgeRom(rom: List<RomUnit>, target: List<String>, input: String): Judge {
        val s = cps(input.lowercase().replace(SPACES, ""))
        val cum = IntArray(rom.size)
        var tot = 0
        for (i in rom.indices) {
            cum[i] = tot
            tot += rom[i].altChars[0].size
        }
        fun expand(u: Int, set: RSet) {
            if (u >= rom.size) {
                set.end = true
                return
            }
            for (ai in rom[u].alts.indices) if (rom[u].alts[ai].isEmpty()) expand(u + 1, set) else set.list.add(RState(u, ai, 0))
        }
        var cur = RSet()
        var consumed = 0
        expand(0, cur)
        for (i in s.indices) {
            val next = RSet()
            for (st in cur.list) {
                val alt = rom[st.u].altChars[st.a]
                if (st.k < alt.size && alt[st.k] == s[i]) {
                    if (st.k + 1 == alt.size) expand(st.u + 1, next) else next.list.add(RState(st.u, st.a, st.k + 1))
                }
            }
            if (next.list.isEmpty() && !next.end) break
            cur = next
            consumed = i + 1
        }
        val valid = consumed == s.size
        var prog = if (cur.end) tot else 0
        for (x in cur.list) prog = maxOf(prog, cum[x.u] + minOf(x.k, rom[x.u].altChars[0].size))
        val st = IntArray(target.size)
        for (i in target.indices) st[i] = if (i < prog) OK else (if (i == prog) (if (valid) CUR else BAD) else TODO)
        if (!valid && prog >= target.size && st.isNotEmpty()) st[st.size - 1] = BAD
        return Judge(st, if (valid) 0 else 1, valid && cur.end)
    }

    /** How far a unit of the sentence is: 0 not reached, 1 busy (being typed), 2 done, 3 bad (a wrong letter in it). */
    @JvmStatic
    fun unitState(st: IntArray?, a: Int, b: Int): Int {
        if (st == null || a < 0) return 0
        var ok = 0
        var bad = false
        var cur = false
        for (i in a until b) {
            if (st[i] == BAD) bad = true else if (st[i] == OK) ok++ else if (st[i] == CUR) cur = true
        }
        return if (bad) 3 else if (b > a && ok == b - a) 2 else if (cur || ok > 0) 1 else 0
    }
}
