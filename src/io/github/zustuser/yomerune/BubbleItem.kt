package io.github.zustuser.yomerune

/** One chat bubble currently visible in LINE, with its analysis. Android-free (rect as four ints). */
class BubbleItem(
    @JvmField val key: String,
    @JvmField val text: String,
    @JvmField val mine: Boolean,
    @JvmField val left: Int,
    @JvmField val top: Int,
    @JvmField val right: Int,
    @JvmField val bottom: Int,
    @JvmField val words: List<Furigana.Word>
) {
    /** "今日(きょう)は…" shown under the bubble; equals text when no word gets furigana. */
    @JvmField val label: String = Furigana.inline(words)

    /** The word cards of this bubble (meanings are filled in later by the dictionary); built once. */
    @JvmField val baseCards: List<WordCard> = WordCard.build(words)
    @JvmField val cardCount: Int = baseCards.size

    fun hasFurigana(): Boolean = Furigana.containsReadable(words)

    /**
     * Whether the panel lists this bubble: exactly the bubbles that get a furigana label. Bubbles without any furigana written
     * are left out. A bubble whose only furigana words are counters after numbers (11月9日, 3時) is still listed; it just has no
     * word card.
     */
    fun listable(): Boolean = hasFurigana()

    companion object {
        /** The bubbles the panel shows, in screen order. Keys must be computed from ALL visible texts before calling this. */
        @JvmStatic
        fun listable(all: List<BubbleItem>): List<BubbleItem> = all.filter { it.listable() }

        /** Stable keys in screen order: the first occurrence of a text is the text itself, later ones get "#n". */
        @JvmStatic
        fun keys(texts: List<String>): List<String> {
            val seen = HashMap<String, Int>()
            val out = ArrayList<String>()
            for (t in texts) {
                val n = seen[t] ?: 0
                seen[t] = n + 1
                out.add(if (n == 0) t else "$t#$n")
            }
            return out
        }
    }
}
