package io.github.zustuser.yomerune

/**
 * The format of the language files (assets/lang/ko.txt, ja.txt, en.txt; docs/PLAN.md 4.20): one text per line, `id = text`.
 * A line that starts with # is a comment, empty lines are skipped. In the text `\n` is a line break, `\s` a space (so a space at the start
 * or the end survives), `\t` a tab and `\\` a backslash. Android-free.
 */
object LangFile {
    /** id -> text, in the order of the file (a later line of the same id replaces the earlier one). */
    @JvmStatic
    fun parse(content: String): LinkedHashMap<String, String> {
        val out = LinkedHashMap<String, String>()
        for (raw in content.split('\n')) {
            val line = raw.trimEnd('\r')
            if (line.isEmpty() || line[0] == '#') continue
            val eq = line.indexOf('=')
            if (eq <= 0) continue
            val id = line.substring(0, eq).trim(' ', '\t')
            if (id.isEmpty()) continue
            out[id] = unescape(line.substring(eq + 1).trim(' ', '\t'))
        }
        return out
    }

    @JvmStatic
    fun unescape(s: String): String {
        if (s.indexOf('\\') < 0) return s
        val sb = StringBuilder(s.length)
        var i = 0
        while (i < s.length) {
            val c = s[i]
            if (c == '\\' && i + 1 < s.length) {
                when (val n = s[i + 1]) {
                    'n' -> sb.append('\n')
                    's' -> sb.append(' ')
                    't' -> sb.append('\t')
                    else -> sb.append(n)
                }
                i += 2
            } else {
                sb.append(c)
                i++
            }
        }
        return sb.toString()
    }

    /** The reverse of [unescape] (used by the tools and the checks). */
    @JvmStatic
    fun escape(s: String): String {
        val e = s.replace("\\", "\\\\").replace("\n", "\\n").replace("\t", "\\t")
        val lead = e.length - e.trimStart(' ').length
        val body = "\\s".repeat(lead) + e.substring(lead)
        if (e.isBlank()) return body
        val trail = body.length - body.trimEnd(' ').length
        return body.substring(0, body.length - trail) + "\\s".repeat(trail)
    }

    /** The names of the {placeholders} of a text, in order of appearance. */
    @JvmStatic
    fun placeholders(text: String): List<String> = PLACEHOLDER.findAll(text).map { it.groupValues[1] }.toList()

    internal val PLACEHOLDER = Regex("\\{([a-z][a-z0-9]*)\\}")
}
