package io.github.zustuser.yomerune

/** JMdict (all entries, see tools/make_jmdict_db.py) lookups for word cards and for joining the parts of a compound. */
class Dictionary(private val db: SqlDb) {
    /** The glosses of the language chosen for the meanings (docs/JMDICT_LANGS_PLAN.md), or null for English. */
    @Volatile var pack: GlossPack.Reader? = null

    private val readingCache = object : LinkedHashMap<String, Set<String>>(256, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Set<String>>?): Boolean = size > 4096
    }

    /** The readings (in hiragana) of a written form, or null when the dictionary has no such form. Cached: the analysis asks for many. */
    fun readingsOf(form: String): Set<String>? {
        synchronized(readingCache) { readingCache[form]?.let { return it.ifEmpty { null } } }
        val set = HashSet<String>()
        for (r in db.query(READINGS, form)) set.add(Furigana.toHira(r[0] as String))
        synchronized(readingCache) { readingCache[form] = set }
        return set.ifEmpty { null }
    }

    /**
     * Fills the meaning of each card and fixes the dictionary-form reading when JMdict knows better (来る), then drops cards
     * that became duplicates. Order is kept.
     */
    fun resolve(cards: List<WordCard>): List<WordCard> {
        val out = ArrayList<WordCard>()
        val seen = HashSet<String>()
        for (c in cards) {
            c.meaning = lookup(c)
            if (seen.add(c.key())) out.add(c)
        }
        return out
    }

    private fun lookup(c: WordCard): Meaning? {
        var rows = db.query(BY_FORM, c.baseForm)
        val byBase = rows.isNotEmpty()
        if (rows.isEmpty() && c.baseForm != c.surface) rows = db.query(BY_FORM, c.surface)
        // a word written in kana may be found by its reading; a word with kanji may not: its reading alone also fits other words
        // (加湿 かしつ would have taken the meaning of 過失 かしつ)
        if (rows.isEmpty() && !Furigana.hasKanji(c.baseForm)) rows = db.query(BY_FORM, c.baseReading)
        if (rows.isEmpty()) return null
        var best: Array<Any?>? = null
        val readings = HashSet<String>()
        for (r in rows) {
            readings.add(r[3] as String)
            if (best == null && c.baseReading == r[3]) best = r
        }
        if (best == null) {
            best = rows[0]
            // the assembled reading matches no entry (stem change such as 来る): trust JMdict when it has a single reading
            if (byBase && readings.size == 1) c.baseReading = best[3] as String
        }
        val id = SavedStore.num(best[0])
        val english = Meaning.parseSenses(best[2] as String)
        val local = pack?.senses(id)
        return Meaning(id, Meaning.posLabel(best[1] as String?), local ?: english, english)
    }

    private companion object {
        // the common entries first (a form of the whole dictionary has rare entries too), then the oldest
        // the compact layout stores '' as the reading of a form that is its own reading (tools/make_jmdict_db.py --compact); the old layout never has ''
        const val BY_FORM = "SELECT e.id, e.pos, e.gloss, CASE WHEN f.reading='' THEN f.text ELSE f.reading END FROM form f JOIN entry e ON e.id=f.id" +
            " WHERE f.text=? ORDER BY e.common DESC, e.id"
        const val READINGS = "SELECT DISTINCT CASE WHEN reading='' THEN text ELSE reading END FROM form WHERE text=?"
    }
}
