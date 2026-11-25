package io.github.zustuser.yomerune

/** CSV for the saved words (docs/PLAN.md 4.5.3): UTF-8 with BOM, every field quoted, CRLF, one row per example. */
object CsvExport {
    @JvmField
    val HEADER = arrayOf("문장", "단어", "후리가나", "영어 뜻", "단어ID", "문장ID")

    /** rows: {sentence, word, reading, meaning, vocabId, sentenceId} */
    @JvmStatic
    fun build(rows: List<Array<String>>): String {
        val sb = StringBuilder("﻿")
        line(sb, HEADER)
        for (r in rows) line(sb, r)
        return sb.toString()
    }

    private fun line(sb: StringBuilder, fields: Array<String>) {
        for (i in fields.indices) {
            if (i > 0) sb.append(',')
            sb.append('"').append(fields[i].replace("\"", "\"\"")).append('"')
        }
        sb.append("\r\n")
    }
}
