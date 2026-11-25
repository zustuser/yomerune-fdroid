package io.github.zustuser.yomerune

import java.io.BufferedReader
import java.io.IOException
import java.io.Reader

/**
 * A small pull parser for JSON (RFC 8259) that reads a file of any size: the caller walks the top level object and the big array in it
 * element by element ([beginObject]/[nextKey], [beginArray]/[hasNext]) and only the element in hand is held in memory ([readValue]). The
 * JMdict files of jmdict-simplified are 25 to 250 MB of text, which no DOM parser could hold on a phone. Android-free (android.util.JsonReader
 * is not there on the JVM, where the checks run). Numbers come as Long or Double, objects as LinkedHashMap, arrays as ArrayList.
 */
class JsonStream(reader: Reader) {
    class JsonException(message: String) : IOException(message)

    private val r: BufferedReader = if (reader is BufferedReader) reader else BufferedReader(reader, 1 shl 16)
    private var peeked = NONE
    private var line = 1

    private fun peek(): Int {
        if (peeked == NONE) peeked = r.read()
        return peeked
    }

    private fun next(): Int {
        val c = peek()
        peeked = NONE
        if (c == '\n'.code) line++
        return c
    }

    private fun skipWhitespace() {
        while (true) {
            val c = peek()
            if (c == ' '.code || c == '\n'.code || c == '\r'.code || c == '\t'.code) next() else return
        }
    }

    private fun fail(what: String): Nothing = throw JsonException("JSON line $line: $what")

    private fun expect(c: Char) {
        skipWhitespace()
        val got = next()
        if (got != c.code) fail("expected '$c'" + if (got < 0) ", the file ends" else ", found '" + got.toChar() + "'")
    }

    // ---------------------------------------------------------------- walking
    /** Reads the `{` of an object. */
    @Throws(IOException::class)
    fun beginObject() = expect('{')

    /** The next key of the object in hand, or null when its `}` was read (the object is over). Call [beginObject] first. */
    @Throws(IOException::class)
    fun nextKey(first: Boolean): String? {
        skipWhitespace()
        if (peek() == '}'.code) {
            next()
            return null
        }
        if (!first) {
            expect(',')
            skipWhitespace()
        }
        val key = readString()
        expect(':')
        return key
    }

    /** Reads the `[` of an array. */
    @Throws(IOException::class)
    fun beginArray() = expect('[')

    /** Whether the array in hand has another element (reading the comma), false when its `]` was read. */
    @Throws(IOException::class)
    fun hasNext(first: Boolean): Boolean {
        skipWhitespace()
        if (peek() == ']'.code) {
            next()
            return false
        }
        if (!first) {
            expect(',')
            skipWhitespace()
        }
        return true
    }

    /** True when the next value starts an array. */
    @Throws(IOException::class)
    fun nextIsArray(): Boolean {
        skipWhitespace()
        return peek() == '['.code
    }

    // ---------------------------------------------------------------- values
    /** The next value, completely: Map, List, String, Long, Double, Boolean or null. */
    @Throws(IOException::class)
    fun readValue(): Any? {
        skipWhitespace()
        return when (val c = peek()) {
            '{'.code -> {
                beginObject()
                val m = LinkedHashMap<String, Any?>()
                var first = true
                while (true) {
                    val k = nextKey(first) ?: break
                    first = false
                    m[k] = readValue()
                }
                m
            }
            '['.code -> {
                beginArray()
                val l = ArrayList<Any?>()
                var first = true
                while (hasNext(first)) {
                    first = false
                    l.add(readValue())
                }
                l
            }
            '"'.code -> readString()
            't'.code -> literal("true", true)
            'f'.code -> literal("false", false)
            'n'.code -> literal("null", null)
            -1 -> fail("the file ends in the middle of a value")
            else -> if (c == '-'.code || (c >= '0'.code && c <= '9'.code)) readNumber() else fail("unexpected '" + c.toChar() + "'")
        }
    }

    private fun literal(word: String, value: Any?): Any? {
        for (ch in word) if (next() != ch.code) fail("expected $word")
        return value
    }

    private fun readNumber(): Any {
        val sb = StringBuilder()
        var isDouble = false
        while (true) {
            val c = peek()
            if (c == '-'.code || c == '+'.code || (c >= '0'.code && c <= '9'.code)) {
                sb.append(next().toChar())
            } else if (c == '.'.code || c == 'e'.code || c == 'E'.code) {
                isDouble = true
                sb.append(next().toChar())
            } else {
                break
            }
        }
        val s = sb.toString()
        return try {
            if (isDouble) s.toDouble() else s.toLong()
        } catch (e: NumberFormatException) {
            fail("not a number: $s")
        }
    }

    private fun readString(): String {
        skipWhitespace()
        if (next() != '"'.code) fail("expected a string")
        val sb = StringBuilder()
        while (true) {
            val c = next()
            when {
                c < 0 -> fail("the file ends in the middle of a string")
                c == '"'.code -> return sb.toString()
                c == '\\'.code -> {
                    when (val e = next()) {
                        '"'.code -> sb.append('"')
                        '\\'.code -> sb.append('\\')
                        '/'.code -> sb.append('/')
                        'b'.code -> sb.append('\b')
                        'f'.code -> sb.append('\u000C')
                        'n'.code -> sb.append('\n')
                        'r'.code -> sb.append('\r')
                        't'.code -> sb.append('\t')
                        'u'.code -> {
                            var v = 0
                            for (i in 0 until 4) {
                                val h = Character.digit(next(), 16)
                                if (h < 0) fail("bad \\u escape")
                                v = v * 16 + h
                            }
                            sb.append(v.toChar())
                        }
                        else -> fail("bad escape \\" + (if (e < 0) "" else e.toChar().toString()))
                    }
                }
                else -> sb.append(c.toChar())
            }
        }
    }

    private companion object {
        const val NONE = -2
    }
}
