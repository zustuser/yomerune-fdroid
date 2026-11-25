package io.github.zustuser.yomerune

/** Tiny JSON codec for ruby segments: [["今日","きょう"],["は",""]]. Android-free so it can be tested on the JVM. */
object RubyJson {
    @JvmStatic
    fun encode(segs: List<Array<String>>): String {
        val sb = StringBuilder("[")
        for (i in segs.indices) {
            if (i > 0) sb.append(',')
            sb.append('[')
            quote(sb, segs[i][0])
            sb.append(',')
            quote(sb, segs[i][1])
            sb.append(']')
        }
        return sb.append(']').toString()
    }

    private fun quote(sb: StringBuilder, s: String) {
        sb.append('"')
        for (c in s) {
            when (c) {
                '"' -> sb.append("\\\"")
                '\\' -> sb.append("\\\\")
                '\n' -> sb.append("\\n")
                '\r' -> sb.append("\\r")
                '\t' -> sb.append("\\t")
                else -> if (c.code < 0x20) sb.append(String.format("\\u%04x", c.code)) else sb.append(c)
            }
        }
        sb.append('"')
    }

    /** Returns the segments, or a single plain segment holding `fallbackText` when the JSON is unreadable. */
    @JvmStatic
    fun decode(json: String, fallbackText: String): List<Array<String>> {
        try {
            val out = Parser(json).parse()
            if (out.isNotEmpty()) return out
        } catch (ignored: RuntimeException) {
            // fall through to the plain-text fallback
        }
        return listOf(arrayOf(fallbackText, ""))
    }

    private class Parser(private val s: String) {
        private var i = 0

        fun parse(): List<Array<String>> {
            val out = ArrayList<Array<String>>()
            expect('[')
            skip()
            if (peek() == ']') {
                i++
                return out
            }
            while (true) {
                expect('[')
                val a = string()
                expect(',')
                val b = string()
                expect(']')
                out.add(arrayOf(a, b))
                skip()
                val c = next()
                if (c == ']') return out
                require(c == ',') { "expected , or ] at $i" }
            }
        }

        private fun skip() {
            while (i < s.length && Character.isWhitespace(s[i])) i++
        }

        private fun peek(): Char = s[i]

        private fun next(): Char = s[i++]

        private fun expect(c: Char) {
            skip()
            require(next() == c) { "expected $c at ${i - 1}" }
        }

        private fun string(): String {
            skip()
            require(next() == '"') { "string expected at ${i - 1}" }
            val sb = StringBuilder()
            while (true) {
                val c = next()
                if (c == '"') return sb.toString()
                if (c != '\\') {
                    sb.append(c)
                    continue
                }
                when (val e = next()) {
                    'n' -> sb.append('\n')
                    'r' -> sb.append('\r')
                    't' -> sb.append('\t')
                    'u' -> {
                        sb.append(s.substring(i, i + 4).toInt(16).toChar())
                        i += 4
                    }
                    else -> sb.append(e)
                }
            }
        }
    }
}
