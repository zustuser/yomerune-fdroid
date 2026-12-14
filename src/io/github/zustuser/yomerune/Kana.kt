package io.github.zustuser.yomerune

/**
 * 기초문자 (docs/KANA_PLAN.md): a hiragana deck and a katakana deck of 104 characters each (basic 46, voiced 25, combined 33).
 * They are scheduled by the same FSRS as the word list ([Scheduler.grade]) but kept apart from it: their progress is a text in the
 * preferences ([Settings.kanaText]), so it goes into the backup with the other preferences and the database is not touched.
 * The 학습률 of a deck is the share of its characters whose review interval has reached [LONG_DAYS] days. Android-free (JVM checks).
 */
object Kana {
    const val HIRA = "hira"
    const val KATA = "kata"

    /** New characters a day; the limit of the word list does not apply (user decision 2026-12-12: 5). */
    const val NEW_PER_DAY = 5

    /** 「새 글자 더 하기」: this many more new characters at a time, beyond the day's [NEW_PER_DAY]. */
    const val MORE = 5

    /** An interval of this many days counts as learned for the 학습률. */
    const val LONG_DAYS = 14

    /** The state of a character, for the colours of the table: not seen, still being learned, in review under 14 days, 14 days or more. */
    const val NEW = 0
    const val LEARNING = 1
    const val REVIEW = 2
    const val LONG = 3

    /** The groups of the table, in this order. */
    @JvmField val GROUPS = listOf("청음", "탁음 · 반탁음", "요음")

    class Char(@JvmField val id: Int, @JvmField val ch: String, @JvmField val other: String, @JvmField val romaji: String, @JvmField val group: Int)

    /** One row of the table: its group and its places, null for an empty place (や行, わ行, ん). */
    class Row(@JvmField val group: Int, @JvmField val cells: List<Int?>)

    // "hiragana romaji", null = an empty place of the table; the first item is the group
    private val SRC: List<List<Any?>> = listOf(
        listOf(0, "あ a", "い i", "う u", "え e", "お o"), listOf(0, "か ka", "き ki", "く ku", "け ke", "こ ko"),
        listOf(0, "さ sa", "し shi", "す su", "せ se", "そ so"), listOf(0, "た ta", "ち chi", "つ tsu", "て te", "と to"),
        listOf(0, "な na", "に ni", "ぬ nu", "ね ne", "の no"), listOf(0, "は ha", "ひ hi", "ふ fu", "へ he", "ほ ho"),
        listOf(0, "ま ma", "み mi", "む mu", "め me", "も mo"), listOf(0, "や ya", null, "ゆ yu", null, "よ yo"),
        listOf(0, "ら ra", "り ri", "る ru", "れ re", "ろ ro"), listOf(0, "わ wa", null, null, null, "を wo"), listOf(0, "ん n", null, null, null, null),
        listOf(1, "が ga", "ぎ gi", "ぐ gu", "げ ge", "ご go"), listOf(1, "ざ za", "じ ji", "ず zu", "ぜ ze", "ぞ zo"),
        listOf(1, "だ da", "ぢ ji", "づ zu", "で de", "ど do"), listOf(1, "ば ba", "び bi", "ぶ bu", "べ be", "ぼ bo"),
        listOf(1, "ぱ pa", "ぴ pi", "ぷ pu", "ぺ pe", "ぽ po"),
        listOf(2, "きゃ kya", "きゅ kyu", "きょ kyo"), listOf(2, "しゃ sha", "しゅ shu", "しょ sho"), listOf(2, "ちゃ cha", "ちゅ chu", "ちょ cho"),
        listOf(2, "にゃ nya", "にゅ nyu", "にょ nyo"), listOf(2, "ひゃ hya", "ひゅ hyu", "ひょ hyo"), listOf(2, "みゃ mya", "みゅ myu", "みょ myo"),
        listOf(2, "りゃ rya", "りゅ ryu", "りょ ryo"), listOf(2, "ぎゃ gya", "ぎゅ gyu", "ぎょ gyo"), listOf(2, "じゃ ja", "じゅ ju", "じょ jo"),
        listOf(2, "びゃ bya", "びゅ byu", "びょ byo"), listOf(2, "ぴゃ pya", "ぴゅ pyu", "ぴょ pyo")
    )

    /** Hiragana to katakana (the same letters 0x60 further on). */
    @JvmStatic
    fun katakana(s: String): String = buildString { for (c in s) append(if (c in 'ぁ'..'ゖ') (c.code + 0x60).toChar() else c) }

    @JvmField val HIRAGANA: List<Char>
    @JvmField val KATAKANA: List<Char>
    @JvmField val ROWS: List<Row>

    init {
        val h = ArrayList<Char>()
        val k = ArrayList<Char>()
        val rows = ArrayList<Row>()
        for (src in SRC) {
            val g = src[0] as Int
            val cells = ArrayList<Int?>()
            for (item in src.drop(1)) {
                if (item == null) {
                    cells.add(null)
                    continue
                }
                val p = (item as String).split(" ")
                val id = h.size
                h.add(Char(id, p[0], katakana(p[0]), p[1], g))
                k.add(Char(id, katakana(p[0]), p[0], p[1], g))
                cells.add(id)
            }
            rows.add(Row(g, cells))
        }
        HIRAGANA = h
        KATAKANA = k
        ROWS = rows
    }

    @JvmStatic
    fun chars(script: String): List<Char> = if (script == KATA) KATAKANA else HIRAGANA

    /** The review state of one character and the study day it was first answered (to count the new characters of a day). */
    class Entry(@JvmField var state: Scheduler.State, @JvmField var firstDay: Int)

    /** The progress of one deck: character id -> entry. Absent = never answered. */
    class Progress(@JvmField val entries: HashMap<Int, Entry> = HashMap()) {
        /** One line per answered character: id, first day, reps, lapses, last day, due day, box, FSRS state, stability, difficulty (tab separated). */
        fun encode(): String = entries.keys.sorted().joinToString("\n") { id ->
            val e = entries[id]!!
            val s = e.state
            listOf(id, e.firstDay, s.reps, s.lapses, s.lastDay, s.dueDay, s.box, s.fstate, s.stability, s.difficulty).joinToString("\t")
        }

        companion object {
            /** Reads [encode]'s text; a line it cannot read is skipped, an unknown id too (so a broken value never stops the app). */
            @JvmStatic
            fun decode(text: String?): Progress {
                val p = Progress()
                if (text.isNullOrBlank()) return p
                for (line in text.split("\n")) {
                    val f = line.split("\t")
                    if (f.size < 10) continue
                    try {
                        val id = f[0].toInt()
                        if (id < 0 || id >= HIRAGANA.size) continue
                        val s = Scheduler.State()
                        s.reps = f[2].toInt()
                        s.lapses = f[3].toInt()
                        s.lastDay = f[4].toInt()
                        s.dueDay = f[5].toInt()
                        s.box = f[6].toInt()
                        s.fstate = f[7].toInt()
                        s.stability = f[8].toDouble()
                        s.difficulty = f[9].toDouble()
                        p.entries[id] = Entry(s, f[1].toInt())
                    } catch (e: NumberFormatException) {
                        continue
                    }
                }
                return p
            }
        }
    }

    /** The interval of a character in review (days from its last review to its next), 0 when it is not in review. */
    @JvmStatic
    fun interval(e: Entry?): Int = if (e == null || e.state.reps == 0 || e.state.fstate != Fsrs.REVIEW || e.state.lastDay < 0) 0 else e.state.dueDay - e.state.lastDay

    @JvmStatic
    fun stateOf(e: Entry?): Int = when {
        e == null || e.state.reps == 0 -> NEW
        e.state.fstate != Fsrs.REVIEW -> LEARNING
        interval(e) >= LONG_DAYS -> LONG
        else -> REVIEW
    }

    /** How many characters are learned (interval of 14 days or more) and the size of the deck. */
    @JvmStatic
    fun learned(p: Progress): Int = HIRAGANA.indices.count { stateOf(p.entries[it]) == LONG }

    /** The 학습률 in percent, rounded. */
    @JvmStatic
    fun ratePercent(p: Progress): Int = Math.round(learned(p) * 100f / HIRAGANA.size)

    /** Characters first answered on [today]: they used up that many of the new characters of the day. */
    @JvmStatic
    fun newDoneOn(p: Progress, today: Int): Int = p.entries.values.count { it.firstDay == today }

    /** Today's cards: the due reviews (earliest first), then the new characters the day still allows, in the order of the table. */
    @JvmStatic
    fun queue(p: Progress, today: Int): List<Int> {
        val due = ArrayList<Int>()
        val fresh = ArrayList<Int>()
        for (id in HIRAGANA.indices) {
            val e = p.entries[id]
            if (e == null || e.state.reps == 0) fresh.add(id) else if (e.state.dueDay <= today) due.add(id)
        }
        due.sortWith(compareBy<Int>({ p.entries[it]!!.state.dueDay }, { it }))
        return due + fresh.take(maxOf(0, NEW_PER_DAY - newDoneOn(p, today)))
    }

    /** The next [MORE] characters never answered, in the order of the table: 「새 글자 더 하기」 once the day's new ones are used up. */
    @JvmStatic
    fun more(p: Progress): List<Int> = HIRAGANA.indices.filter { p.entries[it]?.state?.reps?.let { r -> r > 0 } != true }.take(MORE)

    /** The due reviews among today's cards (the rest of [queue] are new characters). */
    @JvmStatic
    fun reviewsDue(p: Progress, today: Int): Int = p.entries.values.count { it.state.reps > 0 && it.state.dueDay <= today }

    /** Seeds the fuzz of the interval, apart from the word ids. */
    @JvmStatic
    fun seed(script: String, id: Int): Long = id + if (script == KATA) 5000L else 3000L

    /** Answers character [id] with [grade] (Scheduler.AGAIN / HARD / GOOD) on [today]; returns its new state. */
    @JvmStatic
    @JvmOverloads
    fun answer(p: Progress, script: String, id: Int, grade: Int, today: Int, cfg: Fsrs.Config = Fsrs.Config.DEFAULT): Scheduler.State {
        val e = p.entries.getOrPut(id) { Entry(Scheduler.State(), today) }
        if (e.state.reps == 0) e.firstDay = today
        e.state = Scheduler.grade(e.state, grade, today, cfg, seed(script, id))
        return e.state
    }
}
