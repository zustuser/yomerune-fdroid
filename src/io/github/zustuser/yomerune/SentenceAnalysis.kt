package io.github.zustuser.yomerune

/** A sentence analysed like a chat bubble: the item the panel would hold, and its word cards with their meanings. */
class SentenceAnalysis(@JvmField val text: String, @JvmField val item: BubbleItem, @JvmField val cards: List<WordCard>)

/**
 * Takes a sentence the way the overlay takes a bubble (docs/SENTENCE_ADD_PLAN.md): the same analysis (readings, dictionary forms, compounds), the same word
 * cards, and the item that Services.toggle saves with the word as its example. Android-free (the dictionary is handed over), so the JVM checks can run it.
 */
object SentenceAnalyzer {
    /** The longest sentence the page takes (a bubble is a few lines; this is a page of text at most). */
    const val MAX = 1000

    @JvmStatic
    fun analyze(raw: String, dictionary: Dictionary?): SentenceAnalysis {
        val text = raw.trim().take(MAX)
        val words = Furigana.analyze(text)
        val item = BubbleItem(text, text, false, 0, 0, 0, 0, words)
        val cards = dictionary?.resolve(item.baseCards) ?: item.baseCards
        return SentenceAnalysis(text, item, cards)
    }
}
