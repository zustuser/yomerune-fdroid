package io.github.zustuser.yomerune

/** One entry of the word tab: a word that gets furigana, with its readings and (once looked up) its meaning. */
class WordCard(w: Furigana.Word) {
    @JvmField val surface: String = w.surface
    @JvmField val reading: String = w.reading ?: ""
    @JvmField val parts: List<Furigana.Part>? = w.parts
    @JvmField val baseForm: String = w.baseForm
    @JvmField var baseReading: String = w.baseReading ?: w.reading ?: ""
    @JvmField var meaning: Meaning? = null

    /** Start of the word in the bubble text; -1 when unknown. */
    @JvmField val offset: Int = w.offset
    @JvmField val kanjiCount: Int = w.parts?.count { it.isKanji } ?: 0

    /** Same word = same dictionary form and reading (docs/PLAN.md 4.5.1). */
    fun key(): String = SavedStore.key(baseForm, baseReading)

    fun inflected(): Boolean = baseForm != surface

    /** "学=がっ 校=こう"; empty when the word could not be split per kanji. */
    fun partsText(): String {
        val ps = parts ?: return ""
        return ps.filter { it.isKanji }.joinToString(" ") { it.text + "=" + it.reading }
    }

    companion object {
        /** Cards for a sentence: furigana words only, counters after numbers left out, one card per word key. */
        @JvmStatic
        fun build(words: List<Furigana.Word>): List<WordCard> {
            val out = ArrayList<WordCard>()
            val seen = HashSet<String>()
            for (i in words.indices) {
                val w = words[i]
                if (!Furigana.isFuriganaWord(w) || Furigana.isUnit(words, i)) continue
                val c = WordCard(w)
                if (seen.add(c.key())) out.add(c)
            }
            return out
        }
    }
}
