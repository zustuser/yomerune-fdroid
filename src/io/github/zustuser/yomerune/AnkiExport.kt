package io.github.zustuser.yomerune

/**
 * Builds the Anki import file from the saved words (docs/PLAN.md 4.7). Pure text work on stored data: the reading engine is not
 * involved. Format 0 (plain CSV) is left to [CsvExport].
 */
object AnkiExport {
    /** A saved word with all its examples. */
    class Entry(@JvmField val vocab: SavedStore.Vocab, @JvmField val examples: List<SavedStore.Example>)

    /** Front and back template for the "yomerune" note type (format 2), shown by the "카드 템플릿 복사" button. */
    const val TEMPLATE_FRONT = "{{kanji:Sentence}}"
    const val TEMPLATE_BACK = "{{FrontSide}}<hr id=answer>{{furigana:WordFurigana}}<br>{{Meaning}}<br>{{furigana:Sentence}}<br>{{furigana:OtherExamples}}"

    @JvmField
    val YOMERUNE_FIELDS = arrayOf("Sentence", "WordFurigana", "Meaning", "OtherExamples")

    /** One note: its GUID, the example on its front and the examples for its back. */
    private class Note(val guid: String, val vocab: SavedStore.Vocab, val front: SavedStore.Example, val others: List<SavedStore.Example>)

    @JvmStatic
    fun build(entries: List<Entry>, o: AnkiOptions): String {
        val notes = notes(entries, o)
        val sb = StringBuilder()
        if (o.header) {
            sb.append("#separator:").append(if (o.tab) "Tab" else "Comma").append("\r\n")
            sb.append("#html:true\r\n")
            sb.append("#guid column:1\r\n")
            sb.append("#tags column:").append(if (o.format == AnkiOptions.YOMERUNE) 6 else 4).append("\r\n")
        }
        val sep = if (o.tab) '\t' else ','
        for (n in notes) {
            val row = if (o.format == AnkiOptions.YOMERUNE) yomeruneRow(n, o) else basicRow(n, o)
            for (i in row.indices) {
                if (i > 0) sb.append(sep)
                sb.append('"').append(row[i].replace("\"", "\"\"")).append('"')
            }
            sb.append("\r\n")
        }
        return sb.toString()
    }

    /** Number of notes [build] would write. */
    @JvmStatic
    fun noteCount(entries: List<Entry>, o: AnkiOptions): Int = notes(entries, o).size

    // ---------------------------------------------------------------- note selection
    private fun notes(entries: List<Entry>, o: AnkiOptions): List<Note> {
        val out = ArrayList<Note>()
        val usedFronts = HashSet<String>()
        for (e in entries) {
            if (e.examples.isEmpty()) continue
            if (o.perExample) {
                for (ex in CardFormat.byRecency(e.examples)) {
                    out.add(Note("yomerune-v" + e.vocab.id + "-s" + ex.sentenceId, e.vocab, ex, ArrayList()))
                }
                continue
            }
            // one note per word: the newest example is the front; if another note already has exactly that front, the next newest
            var front: SavedStore.Example? = null
            for (ex in CardFormat.byRecency(e.examples)) {
                val f = CardFormat.front(e.vocab, ex, o.front, o.bracket)
                if (o.front == CardFormat.FRONT_WORD || usedFronts.add(f)) {
                    front = ex
                    break
                }
            }
            if (front == null) front = CardFormat.latest(e.examples)
            out.add(Note("yomerune-v" + e.vocab.id, e.vocab, front!!, CardFormat.others(e.examples, front, o.others)))
        }
        return out
    }

    // ---------------------------------------------------------------- format 1: Basic
    private fun basicRow(n: Note, o: AnkiOptions): Array<String> {
        val frontText = CardFormat.front(n.vocab, n.front, o.front, o.bracket)
        val back = StringBuilder()
        if (o.backReading) back.append("<div>").append(CardFormat.esc(n.vocab.reading)).append("</div>")
        if (o.backMeaning) back.append("<div>").append(CardFormat.esc(n.vocab.meaning)).append("</div>")
        if (o.backSentence) back.append("<div>").append(CardFormat.htmlRuby(exampleSegs(n.front, o))).append("</div>")
        if (o.backForm && n.front.surface != n.vocab.baseForm) {
            back.append("<div>문장 속 형태: ").append(CardFormat.esc(n.front.surface)).append(" (")
                .append(CardFormat.esc(n.front.surfaceReading)).append(")</div>")
        }
        for (ex in n.others) back.append("<div>").append(CardFormat.htmlRuby(exampleSegs(ex, o))).append("</div>")
        return arrayOf(n.guid, CardFormat.esc(frontText), back.toString(), "yomerune")
    }

    private fun exampleSegs(e: SavedStore.Example, o: AnkiOptions): List<Array<String>> {
        if (!o.backMark) return RubyJson.decode(e.rubyJson, e.sentence)
        val b = CardFormat.BRACKETS[o.bracket]
        return CardFormat.marked(e, b[0], b[1])
    }

    // ---------------------------------------------------------------- format 2: "yomerune" note with separate fields
    private fun yomeruneRow(n: Note, o: AnkiOptions): Array<String> {
        val b = CardFormat.BRACKETS[o.bracket]
        // the Sentence field always carries the marked sentence: {{kanji:Sentence}} is the front
        val sentence = CardFormat.ankiSyntax(CardFormat.marked(n.front, b[0], b[1]))
        val others = StringBuilder()
        for (ex in n.others) {
            if (others.isNotEmpty()) others.append("<br>")
            others.append(CardFormat.ankiSyntax(if (o.backMark) CardFormat.marked(ex, b[0], b[1]) else RubyJson.decode(ex.rubyJson, ex.sentence)))
        }
        return arrayOf(
            n.guid, sentence, CardFormat.wordSyntax(n.vocab.baseForm, n.vocab.reading),
            CardFormat.esc(n.vocab.meaning), others.toString(), "yomerune"
        )
    }
}
