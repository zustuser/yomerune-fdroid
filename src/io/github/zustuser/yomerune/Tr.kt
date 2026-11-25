package io.github.zustuser.yomerune

import java.util.regex.Matcher
import java.util.regex.Pattern

/** Where the language files come from: the app reads them from its assets, the JVM checks from a folder. Returns null when there is none. */
fun interface LangSource {
    fun read(name: String): String?
}

/**
 * The texts of the screens (docs/PLAN.md 4.12, 4.20). They live in the language files assets/lang/ko.txt, ja.txt and en.txt (`id = text`,
 * see [LangFile]); ko.txt is the base language and its ids are shared by the other files.
 *
 * Two ways to ask for a text:
 *  - [k]: by id (`Tr.k("quiz.title", "n", "3")`), the new way. A missing translation falls back to English, then to Korean.
 *    An id that starts with @ can only be reached this way: it is for a Korean text that another text shares ("월" = Monday or month).
 *  - [t]: by the Korean text, which the code still has in many places. The text is looked up in ko.txt to find its id, so Japanese and English
 *    come from the same files; texts with numbers or names match the templates of ko.txt (`오늘 {n}문장`), line by line and sentence by sentence.
 * Text without Hangul (Japanese sample sentences, English meanings, file names) is never touched. Android-free: the files arrive through [install].
 */
object Tr {
    const val KO = "ko"
    const val JA = "ja"
    const val EN = "en"

    /** The choice "follow the language of the phone" (the default of the LANGUAGE page). */
    const val AUTO = "auto"

    @Volatile private var lang = KO

    /** Counts language changes, so open screens can notice and redraw. */
    @Volatile private var version = 0

    @Volatile private var source: LangSource? = null
    private val lock = Any()

    /** The Korean file: text -> id for whole phrases, and the templates in file order. */
    private class Base(val ids: HashMap<String, String>, val templates: List<Template>, val texts: Map<String, String>)

    /** A Korean text with {placeholders} as a pattern: `오늘 {n}문장`. n = digits, c = digits or …, a = ▴ or ▾, s = any text. */
    private class Template(val id: String, ko: String) {
        val names = ArrayList<String>()
        val pattern: Pattern

        init {
            val sb = StringBuilder("^")
            var at = 0
            for (m in LangFile.PLACEHOLDER.findAll(ko)) {
                sb.append(literal(ko.substring(at, m.range.first)))
                val name = m.groupValues[1]
                names.add(name)
                sb.append('(').append(when (name[0]) { 'n' -> "\\d+"; 'c' -> "\\d+|…"; 'a' -> "[▴▾]"; else -> ".+" }).append(')')
                at = m.range.last + 1
            }
            sb.append(literal(ko.substring(at))).append('$')
            pattern = Pattern.compile(sb.toString())
        }

        private fun literal(s: String): String = s.split(' ').joinToString("\\s+") { if (it.isEmpty()) "" else Pattern.quote(it) }
    }

    @Volatile private var base: Base? = null
    private val packs = HashMap<String, Map<String, String>>()

    /** Sets where the language files are read from; texts that were loaded before are read again. */
    @JvmStatic
    fun install(s: LangSource) {
        synchronized(lock) {
            source = s
            base = null
            packs.clear()
        }
    }

    @JvmStatic
    fun installed(): Boolean = source != null

    private fun base(): Base {
        base?.let { return it }
        synchronized(lock) {
            base?.let { return it }
            val texts = LangFile.parse(source?.read(KO) ?: "")
            val ids = HashMap<String, String>()
            val templates = ArrayList<Template>()
            for ((id, ko) in texts) {
                if (id.startsWith("@")) continue // only reachable by id (Tr.k)
                if (LangFile.PLACEHOLDER.containsMatchIn(ko)) templates.add(Template(id, ko)) else ids[ko] = id
            }
            return Base(ids, templates, texts).also { base = it }
        }
    }

    private fun pack(l: String): Map<String, String> {
        synchronized(lock) {
            return packs.getOrPut(l) { LangFile.parse(source?.read(l) ?: "") }
        }
    }

    @JvmStatic
    fun setLanguage(l: String?) {
        val n = if (JA == l) JA else if (EN == l) EN else KO
        if (n != lang) {
            lang = n
            version++
        }
    }

    @JvmStatic
    fun language(): String = lang

    /**
     * The language of the screens for a [choice] ("auto", "ko", "ja" or "en") on a phone whose language is [system] (its code, e.g. "ko"): a chosen
     * language is used as it is; "auto" follows the phone for Korean and Japanese, and any other language of the phone shows English.
     */
    @JvmStatic
    fun resolve(choice: String?, system: String?): String = when (choice) {
        KO -> KO
        JA -> JA
        EN -> EN
        else -> if (system == KO) KO else if (system == JA) JA else EN
    }

    @JvmStatic
    fun version(): Int = version

    /** The text of [id] in the current language; [args] are name/value pairs for the {placeholders}. */
    @JvmStatic
    fun k(id: String, vararg args: String): String = get(id, lang, *args)

    /** Same as [k] for an explicit language. A missing translation falls back to English, then Korean; an unknown id is returned as it is. */
    @JvmStatic
    fun get(id: String, l: String, vararg args: String): String {
        val text = (if (KO == l) null else pack(l)[id]) ?: (if (JA == l) pack(EN)[id] else null) ?: base().texts[id] ?: return id
        if (args.isEmpty()) return text
        return fill(text, args)
    }

    private fun fill(text: String, args: Array<out String>): String =
        LangFile.PLACEHOLDER.replace(text) { m ->
            var v = m.value
            var i = 0
            while (i + 1 < args.size) {
                if (args[i] == m.groupValues[1]) v = args[i + 1]
                i += 2
            }
            v
        }

    /** Translates a screen text. Korean is returned unchanged; anything it cannot translate stays Korean. */
    @JvmStatic
    fun t(ko: String): String = translate(ko, lang)

    @JvmStatic
    fun t(ko: CharSequence?): CharSequence? = if (ko is String) translate(ko, lang) else ko

    /** Same as [t] for an explicit language (used by the JVM checks). */
    @JvmStatic
    fun translate(ko: String, l: String): String {
        if (KO == l || ko.isEmpty() || !HANGUL.matcher(ko).find()) return ko
        val whole = phrase(ko, l)
        if (whole != null) return whole
        if (ko.indexOf('\n') >= 0) {
            val lines = ko.split("\n")
            return lines.joinToString("\n") { translateLine(it, l) }
        }
        return translateLine(ko, l)
    }

    private val PREFIXED = Pattern.compile("^(.+?): (.*)$", Pattern.DOTALL)
    private val ARROW = Pattern.compile("^(.+?) ([›▴▾])$")
    private val SENTENCE_END = Pattern.compile("(?<=[.!?。])\\s+")
    private val HANGUL = Pattern.compile("[가-힣]")

    private fun jtrim(s: String): String = s.trim { it <= ' ' } // like Java's trim()

    private fun translateLine(line: String, l: String): String {
        val core = jtrim(line)
        if (core.isEmpty() || !HANGUL.matcher(core).find()) return line
        val at = line.indexOf(core)
        val lead = line.substring(0, at)
        val tail = line.substring(at + core.length)
        var out = phrase(core, l) ?: viaRules(core, l)
        if (out == null) {
            // several sentences on one line: translate each, only if all of them are known
            val parts = SENTENCE_END.split(core)
            if (parts.size > 1) {
                val sb = StringBuilder()
                var all = true
                for (p in parts) {
                    val o = (if (HANGUL.matcher(p).find()) phrase(p, l) else p) ?: viaRules(p, l)
                    if (o == null) {
                        all = false
                        break
                    }
                    if (sb.isNotEmpty()) sb.append(' ')
                    sb.append(o)
                }
                if (all) out = sb.toString()
            }
        }
        return if (out == null) line else lead + out + tail
    }

    /** The whole text (without the spaces around it) is a phrase of ko.txt that has a translation. */
    private fun phrase(s: String, l: String): String? {
        val core = jtrim(s)
        val id = base().ids[core] ?: return null
        val hit = lookup(id, l) ?: return null
        val at = s.indexOf(core)
        return s.substring(0, at) + hit + s.substring(at + core.length)
    }

    /** The translation of [id], English when Japanese has none; null when neither has one (the text then stays Korean). */
    private fun lookup(id: String, l: String): String? = pack(if (JA == l) JA else EN)[id] ?: (if (JA == l) pack(EN)[id] else null)

    private fun viaRules(core: String, l: String): String? {
        for (tp in base().templates) {
            val m = tp.pattern.matcher(core)
            if (m.matches()) {
                val target = lookup(tp.id, l) ?: continue
                return expand(target, tp, m)
            }
        }
        val a = ARROW.matcher(core)
        if (a.matches()) {
            val head = phrase(a.group(1), l)
            if (head != null) return head + " " + a.group(2)
        }
        val p = PREFIXED.matcher(core)
        if (p.matches()) {
            val head = phrase(p.group(1), l)
            if (head != null) {
                val rest = p.group(2)
                val restT = if (HANGUL.matcher(rest).find()) translateLine(rest, l) else rest
                return "$head: $restT"
            }
        }
        return null
    }

    /** The {placeholders} of the translation are filled with what the Korean pattern matched (in any order). */
    private fun expand(template: String, tp: Template, m: Matcher): String =
        LangFile.PLACEHOLDER.replace(template) { r ->
            val i = tp.names.indexOf(r.groupValues[1])
            if (i < 0) r.value else m.group(i + 1)
        }
}
