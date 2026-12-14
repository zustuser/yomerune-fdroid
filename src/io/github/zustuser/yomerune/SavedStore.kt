package io.github.zustuser.yomerune

/**
 * Saved words, normalized (docs/PLAN.md 4.5.2): sentence (stored once, with its ruby snapshot), vocab (one row per
 * dictionary form + reading) and example (sentence x vocab link). Android-free; talks to SQLite through [SqlDb].
 *
 * Ported from SavedStore.java without changing a single SQL statement: the schema, the `PRAGMA user_version` steps and the
 * rules of the import are the data contract with every earlier version of the app.
 */
class SavedStore @JvmOverloads constructor(private val db: SqlDb, cfg: Fsrs.Config = Fsrs.Config.DEFAULT) {
    /** The FSRS settings the review state is worked out with (when a database is migrated, imported or rescheduled). */
    @Volatile var fsrs: Fsrs.Config = cfg

    /** The file was written by a newer app than this one; opening it could damage it. */
    class TooNewException(@JvmField val found: Long) :
        IllegalStateException("이 데이터베이스는 더 새로운 버전의 앱(데이터베이스 v$found)에서 만들어졌습니다. 앱을 최신 버전으로 업데이트하세요.")

    /** What [importFrom] did. */
    class ImportResult {
        @JvmField var sourceVersion = 0
        @JvmField var sentencesAdded = 0
        @JvmField var vocabAdded = 0
        @JvmField var vocabKnown = 0
        @JvmField var examplesAdded = 0
        @JvmField var reviewsTaken = 0
    }

    class Vocab {
        @JvmField var id = 0L
        @JvmField var baseForm = ""
        @JvmField var reading = ""
        @JvmField var meaning = ""
        @JvmField var pos: String? = null
        @JvmField var createdAt = 0L
        @JvmField var exampleCount = 0

        /** The JMdict entry of the word (0 when it has none): the meaning can be shown in another language through it. */
        @JvmField var jmdictId = 0L
    }

    class Example {
        @JvmField var sentenceId = 0L
        @JvmField var createdAt = 0L
        @JvmField var sentence = ""
        @JvmField var rubyJson = ""
        @JvmField var surface = ""
        @JvmField var surfaceReading = ""
        @JvmField var kanjiParts = ""

        /** Where the word starts in the sentence; -1 for examples saved before version 2 (the first match is used then). */
        @JvmField var surfaceStart = -1
    }

    /** Rows removed by [unsave], enough to put everything back with [restore]. */
    class Snapshot {
        @JvmField val sentences: MutableList<Array<Any?>> = ArrayList()
        @JvmField val vocab: MutableList<Array<Any?>> = ArrayList()
        @JvmField val examples: MutableList<Array<Any?>> = ArrayList()
        @JvmField val reviews: MutableList<Array<Any?>> = ArrayList()
        @JvmField val logs: MutableList<Array<Any?>> = ArrayList()
    }

    /** Throws if the connection does not enforce foreign keys: without it ON DELETE CASCADE silently does nothing. */
    init {
        val fk = num(db.query("PRAGMA foreign_keys")[0][0])
        check(fk == 1L) { "PRAGMA foreign_keys must be ON (open the database with foreign keys enabled)" }
        val found = num(db.query("PRAGMA user_version")[0][0])
        if (found > VERSION) throw TooNewException(found) // an older app must not touch a newer database
        for (ddl in DDL) db.exec(ddl)
        val version = num(db.query("PRAGMA user_version")[0][0])
        if (version < 2) {
            // version 2: where the saved word sits in its sentence (NULL for rows saved before)
            var has = false
            for (c in db.query("PRAGMA table_info(example)")) has = has or ("surface_start" == c[1])
            if (!has) db.exec("ALTER TABLE example ADD COLUMN surface_start INTEGER")
            db.exec("PRAGMA user_version = 2")
        }
        if (version < 3) {
            // version 3: quiz progress (docs/PLAN.md 4.8.4). Every saved word gets a review row; reps = 0 marks a new card.
            db.exec(
                "CREATE TABLE IF NOT EXISTS review(vocab_id INTEGER PRIMARY KEY REFERENCES vocab(id) ON DELETE CASCADE," +
                    " box INTEGER NOT NULL DEFAULT 0, due_day INTEGER NOT NULL DEFAULT 0, reps INTEGER NOT NULL DEFAULT 0," +
                    " lapses INTEGER NOT NULL DEFAULT 0, last_day INTEGER)"
            )
            db.exec(
                "CREATE TABLE IF NOT EXISTS review_log(vocab_id INTEGER NOT NULL REFERENCES vocab(id) ON DELETE CASCADE," +
                    " day INTEGER NOT NULL, grade INTEGER NOT NULL)"
            )
            db.exec("CREATE INDEX IF NOT EXISTS review_log_day ON review_log(day)")
            db.exec("INSERT OR IGNORE INTO review(vocab_id, box, due_day, reps, lapses) SELECT id, 0, 0, 0, 0 FROM vocab")
            db.exec("PRAGMA user_version = 3")
        }
        if (version < 4) {
            // version 4: FSRS (docs/FSRS_PLAN.md). The memory of a card goes into three new columns; the old ones stay (box is kept up to date from the stability).
            for ((col, type) in listOf("stability" to "REAL", "difficulty" to "REAL", "fstate" to "INTEGER")) {
                if (!hasColumn(db, "review", col)) db.exec("ALTER TABLE review ADD COLUMN $col $type")
            }
            db.begin()
            try {
                rebuild(null) // every card is worked out again from its review log, the way FSRS would have scheduled it
                db.exec("PRAGMA user_version = 4")
                db.commit()
            } catch (e: RuntimeException) {
                db.rollback()
                throw e
            }
        }
    }

    // ---------------------------------------------------------------- the review state is a cache of the review log
    /**
     * Plays the review log of the cards (all of them, or the ids in [only]) through FSRS and writes the resulting memory and date. The log is the
     * truth: this is what the migration, an import and "reschedule all cards" do. A card that has reps but no log (a file of an old import) gets its
     * stability from its box and keeps its date. Runs inside the caller's transaction.
     */
    private fun rebuild(only: Set<Long>?) {
        val cfg = fsrs
        val cur = HashMap<Long, Array<Any?>>()
        for (r in db.query("SELECT vocab_id, box, due_day, reps, lapses, last_day FROM review")) cur[num(r[0])] = r
        var id = -1L
        var s = Scheduler.State()
        var any = false
        val done = HashSet<Long>()
        fun flush() {
            if (any && (only == null || id in only)) {
                db.exec(
                    "UPDATE review SET box=?, due_day=?, reps=?, lapses=?, last_day=?, stability=?, difficulty=?, fstate=? WHERE vocab_id=?",
                    s.box, s.dueDay, s.reps, s.lapses, s.lastDay.toLong(), s.stability, s.difficulty, s.fstate, id
                )
                done.add(id)
            }
        }
        for (l in db.query("SELECT vocab_id, day, grade FROM review_log ORDER BY vocab_id, rowid")) {
            val v = num(l[0])
            if (v != id) {
                flush()
                id = v
                s = Scheduler.State()
                any = true
            }
            s = Scheduler.grade(s, maxOf(0, minOf(2, num(l[2]).toInt())), num(l[1]).toInt(), cfg, v)
        }
        flush()
        for ((v, r) in cur) {
            if (v in done || (only != null && v !in only) || num(r[3]) == 0L) continue
            val box = num(r[1]).toInt()
            db.exec(
                "UPDATE review SET stability=?, difficulty=?, fstate=? WHERE vocab_id=?",
                Fsrs.legacyStability(box), Fsrs.initialDifficulty(cfg, Fsrs.GOOD), if (box > 0) Fsrs.REVIEW else Fsrs.RELEARNING, v
            )
        }
    }

    /** Works out every card again from its review log with the current FSRS settings ("reschedule all cards"). Returns how many cards have a review. */
    fun rescheduleAll(): Int = transaction {
        rebuild(null)
        num(db.query("SELECT COUNT(*) FROM review WHERE reps>0")[0][0]).toInt()
    }

    // ---------------------------------------------------------------- importing a database of another version
    private fun hasTable(d: SqlDb, name: String): Boolean =
        d.query("SELECT 1 FROM sqlite_master WHERE type='table' AND name=?", name).isNotEmpty()

    private fun hasColumn(d: SqlDb, table: String, column: String): Boolean {
        for (c in d.query("PRAGMA table_info($table)")) if (column == c[1]) return true
        return false
    }

    private fun count(table: String): Long = num(db.query("SELECT COUNT(*) FROM $table")[0][0])

    /**
     * Moves the content of another saved-words database into this one, whatever schema version it has (1 to [VERSION]). Nothing is
     * overwritten: sentences are matched by text and words by (dictionary form, reading), exactly like saving does; examples that exist
     * are kept; a word that is new here arrives with its examples. Quiz progress of a word is taken from the file only when it has been
     * reviewed more than here (ties: the more recent review), together with its review log, so importing the same file twice changes
     * nothing. Throws [TooNewException] for a newer file and IllegalArgumentException when it is not a Yomerune database.
     */
    fun importFrom(src: SqlDb): ImportResult {
        val ver = num(src.query("PRAGMA user_version")[0][0])
        if (ver > VERSION) throw TooNewException(ver)
        require(hasTable(src, "sentence") && hasTable(src, "vocab") && hasTable(src, "example")) { "이 파일은 yomerune 데이터베이스가 아닙니다." }
        val hasStart = hasColumn(src, "example", "surface_start")
        val hasReview = hasTable(src, "review")
        val hasLog = hasTable(src, "review_log")
        val res = ImportResult()
        res.sourceVersion = ver.toInt()
        db.begin()
        try {
            val sid = HashMap<Long, Long>()
            val vid = HashMap<Long, Long>()
            val s0 = count("sentence")
            for (r in src.query("SELECT id, text, ruby, created_at FROM sentence")) {
                db.exec("INSERT OR IGNORE INTO sentence(text, ruby, created_at) VALUES(?,?,?)", r[1], r[2], r[3])
                sid[num(r[0])] = num(db.query("SELECT id FROM sentence WHERE text=?", r[1])[0][0])
            }
            res.sentencesAdded = (count("sentence") - s0).toInt()

            for (r in src.query("SELECT id, base_form, reading, meaning_en, pos, jmdict_id, created_at FROM vocab")) {
                val have = db.query("SELECT id, meaning_en FROM vocab WHERE base_form=? AND reading=?", r[1], r[2])
                val dest: Long
                if (have.isEmpty()) {
                    db.exec("INSERT INTO vocab(base_form, reading, meaning_en, pos, jmdict_id, created_at) VALUES(?,?,?,?,?,?)", r[1], r[2], r[3], r[4], r[5], r[6])
                    dest = num(db.query("SELECT id FROM vocab WHERE base_form=? AND reading=?", r[1], r[2])[0][0])
                    res.vocabAdded++
                } else {
                    dest = num(have[0][0])
                    res.vocabKnown++
                    val mine = have[0][1] as String?
                    val noMeaning = mine == null || mine.isEmpty() || "(뜻 없음)" == mine
                    if (noMeaning && r[3] != null && "(뜻 없음)" != r[3]) {
                        db.exec("UPDATE vocab SET meaning_en=?, pos=?, jmdict_id=? WHERE id=?", r[3], r[4], r[5], dest) // a better snapshot
                    }
                }
                db.exec("INSERT OR IGNORE INTO review(vocab_id, box, due_day, reps, lapses) VALUES(?,0,0,0,0)", dest)
                vid[num(r[0])] = dest
            }

            val e0 = count("example")
            for (r in src.query(
                "SELECT sentence_id, vocab_id, surface, surface_reading, kanji_parts, created_at" +
                    (if (hasStart) ", surface_start" else "") + " FROM example"
            )) {
                val ds = sid[num(r[0])]
                val dv = vid[num(r[1])]
                if (ds == null || dv == null) continue // a row that points nowhere (a damaged file)
                val start: Any? = if (hasStart) r[6] else null
                db.exec(
                    "INSERT OR IGNORE INTO example(sentence_id, vocab_id, surface, surface_reading, kanji_parts, created_at, surface_start) VALUES(?,?,?,?,?,?,?)",
                    ds, dv, r[2], r[3], r[4], r[5], start
                )
                if (start != null) {
                    db.exec("UPDATE example SET surface_start=? WHERE sentence_id=? AND vocab_id=? AND surface_start IS NULL", start, ds, dv)
                }
            }
            res.examplesAdded = (count("example") - e0).toInt()

            if (hasReview) {
                val taken = HashSet<Long>()
                for (r in src.query("SELECT vocab_id, box, due_day, reps, lapses, last_day FROM review")) {
                    val dv = vid[num(r[0])]
                    val srcReps = num(r[3])
                    if (dv == null || srcReps == 0L) continue // never reviewed there: nothing to bring over
                    val mine = db.query("SELECT reps, last_day FROM review WHERE vocab_id=?", dv)[0]
                    val myReps = num(mine[0])
                    val myLast = if (mine[1] == null) -1L else num(mine[1])
                    val srcLast = if (r[5] == null) -1L else num(r[5])
                    if (srcReps > myReps || (srcReps == myReps && srcLast > myLast)) {
                        db.exec("INSERT OR REPLACE INTO review(vocab_id, box, due_day, reps, lapses, last_day) VALUES(?,?,?,?,?,?)", dv, r[1], r[2], r[3], r[4], r[5])
                        db.exec("DELETE FROM review_log WHERE vocab_id=?", dv)
                        if (hasLog) {
                            for (l in src.query("SELECT day, grade FROM review_log WHERE vocab_id=?", r[0])) {
                                db.exec("INSERT INTO review_log(vocab_id, day, grade) VALUES(?,?,?)", dv, l[0], l[1])
                            }
                        }
                        res.reviewsTaken++
                        taken.add(dv)
                    }
                }
                if (taken.isNotEmpty()) rebuild(taken)
            }
            db.commit()
            return res
        } catch (e: RuntimeException) {
            db.rollback()
            throw e
        }
    }

    // ---------------------------------------------------------------- quiz progress
    /** Review progress rows by vocab id. Day numbers are local days since the epoch (see [Scheduler.today]). */
    fun reviews(): List<Scheduler.Card> {
        val out = ArrayList<Scheduler.Card>()
        // only words that can be asked (a word with no example left cannot): one that cannot would take a place among today's new cards, and when fewer were left
        // the place went to another new card (the count of new cards went up after leaving the quiz and coming back)
        for (r in db.query(
            "SELECT vocab_id, box, due_day, reps, lapses, last_day, stability, difficulty, fstate FROM review" +
                " WHERE vocab_id IN (SELECT vocab_id FROM example) ORDER BY vocab_id"
        )) {
            out.add(Scheduler.Card(num(r[0]), state(r)))
        }
        return out
    }

    private fun state(r: Array<Any?>): Scheduler.State {
        val s = Scheduler.State()
        s.box = num(r[1]).toInt()
        s.dueDay = num(r[2]).toInt()
        s.reps = num(r[3]).toInt()
        s.lapses = num(r[4]).toInt()
        s.lastDay = if (r[5] == null) -1 else num(r[5]).toInt()
        s.stability = if (r[6] == null) 0.0 else (r[6] as Number).toDouble() // NULL: reviewed by an older version, [Scheduler.grade] works it out from the box
        s.difficulty = if (r[7] == null) 0.0 else (r[7] as Number).toDouble()
        s.fstate = if (r[8] == null) Fsrs.NEW else num(r[8]).toInt()
        return s
    }

    /** Runs the writes of [body] as one transaction. */
    private inline fun <T> transaction(body: () -> T): T {
        db.begin()
        try {
            val r = body()
            db.commit()
            return r
        } catch (e: RuntimeException) {
            db.rollback()
            throw e
        }
    }

    private fun writeState(vocabId: Long, s: Scheduler.State) {
        db.exec(
            "INSERT OR REPLACE INTO review(vocab_id, box, due_day, reps, lapses, last_day, stability, difficulty, fstate) VALUES(?,?,?,?,?,?,?,?,?)",
            vocabId, s.box, s.dueDay, s.reps, s.lapses, if (s.lastDay < 0) null else s.lastDay.toLong(),
            if (s.stability <= 0.0) null else s.stability, if (s.stability <= 0.0) null else s.difficulty, if (s.stability <= 0.0) null else s.fstate
        )
    }

    /** Writes the new state of a graded card and appends a log row. */
    fun saveReview(vocabId: Long, s: Scheduler.State, day: Int, grade: Int) = transaction {
        writeState(vocabId, s)
        db.exec("INSERT INTO review_log(vocab_id, day, grade) VALUES(?,?,?)", vocabId, day, grade)
    }

    /** Takes back the last [saveReview] of this card: writes the previous state and removes the newest log row of that day. */
    fun undoReview(vocabId: Long, previous: Scheduler.State, day: Int) = transaction {
        writeState(vocabId, previous)
        db.exec("DELETE FROM review_log WHERE rowid=(SELECT MAX(rowid) FROM review_log WHERE vocab_id=? AND day=?)", vocabId, day)
    }

    /**
     * How many cards were reviewed for the first time on this day (they count against the daily allowance of new cards). The day is cast: on the phone a query
     * argument is TEXT (rawQuery), and MIN(day) is an expression without the column's affinity, so MIN(day)='20012' was never true and this was always 0
     * (the new cards of the day were never used up: the quiz always had 10 new cards left).
     */
    fun newCardsStartedOn(day: Int): Int =
        num(db.query("SELECT COUNT(*) FROM (SELECT vocab_id FROM review_log GROUP BY vocab_id HAVING MIN(day)=CAST(? AS INTEGER))", day)[0][0]).toInt()

    /** How many cards that had been reviewed before were reviewed on this day (they count against the daily allowance of reviews). */
    fun reviewedCardsOn(day: Int): Int = num(
        db.query(
            "SELECT COUNT(DISTINCT l.vocab_id) FROM review_log l WHERE l.day=?" +
                " AND EXISTS (SELECT 1 FROM review_log p WHERE p.vocab_id=l.vocab_id AND p.day<?)", day, day
        )[0][0]
    ).toInt()

    /** Reviews per study day since `fromDay` (the home widget and the study page). */
    fun reviewCountsByDay(fromDay: Int): Map<Int, Int> {
        val m = HashMap<Int, Int>()
        for (r in db.query("SELECT day, COUNT(*) FROM review_log WHERE day>=? GROUP BY day", fromDay)) m[num(r[0]).toInt()] = num(r[1]).toInt()
        return m
    }

    /** {reps, box, created_at in milliseconds} of every saved word (the mastery graphs). */
    fun masteryRows(): List<LongArray> {
        val out = ArrayList<LongArray>()
        for (r in db.query("SELECT r.reps, r.box, v.created_at FROM review r JOIN vocab v ON v.id=r.vocab_id")) {
            out.add(longArrayOf(num(r[0]), num(r[1]), num(r[2])))
        }
        return out
    }

    /** {reviews today, of which known} */
    fun reviewedOn(day: Int): IntArray = intArrayOf(
        num(db.query("SELECT COUNT(*) FROM review_log WHERE day=?", day)[0][0]).toInt(),
        num(db.query("SELECT COUNT(*) FROM review_log WHERE day=? AND grade=2", day)[0][0]).toInt()
    )

    private fun vocabOf(r: Array<Any?>): Vocab {
        val v = Vocab()
        v.id = num(r[0])
        v.baseForm = r[1] as String
        v.reading = r[2] as String
        v.meaning = r[3] as String
        v.pos = r[4] as String?
        v.createdAt = num(r[5])
        v.exampleCount = num(r[6]).toInt()
        v.jmdictId = if (r.size > 7) num(r[7]) else 0L
        return v
    }

    fun vocab(id: Long): Vocab? {
        val rows = db.query(
            "SELECT id, base_form, reading, meaning_en, pos, created_at," +
                " (SELECT COUNT(*) FROM example e WHERE e.vocab_id=vocab.id), jmdict_id FROM vocab WHERE id=?", id
        )
        return if (rows.isEmpty()) null else vocabOf(rows[0])
    }

    /** Saves one word from one sentence without its position (as before version 2). */
    fun save(
        sentence: String, rubyJson: String, baseForm: String, reading: String, meaning: String, pos: String?, jmdictId: Long,
        surface: String, surfaceReading: String, kanjiParts: String?, now: Long
    ): LongArray = save(sentence, rubyJson, baseForm, reading, meaning, pos, jmdictId, surface, surfaceReading, kanjiParts, -1, now)

    /** Saves one word from one sentence. `surfaceStart` is the word's start in the sentence, or -1. Returns {sentenceId, vocabId}. */
    fun save(
        sentence: String, rubyJson: String, baseForm: String, reading: String, meaning: String, pos: String?, jmdictId: Long,
        surface: String, surfaceReading: String, kanjiParts: String?, surfaceStart: Int, now: Long
    ): LongArray = transaction {
        db.exec("INSERT OR IGNORE INTO sentence(text, ruby, created_at) VALUES(?,?,?)", sentence, rubyJson, now)
        val sid = num(db.query("SELECT id FROM sentence WHERE text=?", sentence)[0][0])
        db.exec(
            "INSERT OR IGNORE INTO vocab(base_form, reading, meaning_en, pos, jmdict_id, created_at) VALUES(?,?,?,?,?,?)",
            baseForm, reading, meaning, pos, if (jmdictId == 0L) null else jmdictId, now
        )
        val vid = num(db.query("SELECT id FROM vocab WHERE base_form=? AND reading=?", baseForm, reading)[0][0])
        db.exec("INSERT OR IGNORE INTO review(vocab_id, box, due_day, reps, lapses) VALUES(?,0,0,0,0)", vid)
        db.exec(
            "INSERT OR IGNORE INTO example(sentence_id, vocab_id, surface, surface_reading, kanji_parts, created_at, surface_start) VALUES(?,?,?,?,?,?,?)",
            sid, vid, surface, surfaceReading, kanjiParts, now, if (surfaceStart < 0) null else surfaceStart.toLong()
        )
        longArrayOf(sid, vid)
    }

    /** Every (word, sentence) pair that is an example, as {base form, reading, sentence text}: tells a star whether THIS sentence is saved. */
    fun exampleRows(): List<Array<Any?>> =
        db.query("SELECT v.base_form, v.reading, s.text FROM example e JOIN vocab v ON v.id=e.vocab_id JOIN sentence s ON s.id=e.sentence_id")

    /**
     * Removes one example of a word (the word and its other examples stay) and the sentence when nothing else uses it. The snapshot is
     * empty when there is no such example.
     */
    fun unsaveExample(vocabId: Long, sentence: String): Snapshot {
        val snap = Snapshot()
        transaction {
            val ids = db.query("SELECT id FROM sentence WHERE text=?", sentence)
            if (ids.isNotEmpty()) {
                val sid = num(ids[0][0])
                snap.examples.addAll(
                    db.query(
                        "SELECT sentence_id, vocab_id, surface, surface_reading, kanji_parts, created_at, surface_start FROM example" +
                            " WHERE vocab_id=? AND sentence_id=?", vocabId, sid
                    )
                )
                if (snap.examples.isNotEmpty()) {
                    db.exec("DELETE FROM example WHERE vocab_id=? AND sentence_id=?", vocabId, sid)
                    snap.sentences.addAll(
                        db.query(
                            "SELECT id, text, ruby, created_at FROM sentence WHERE id=?" +
                                " AND id NOT IN (SELECT sentence_id FROM example)", sid
                        )
                    )
                    db.exec("DELETE FROM sentence WHERE id NOT IN (SELECT sentence_id FROM example)")
                }
            }
        }
        return snap
    }

    /** Removes the word and its examples, plus sentences no other word uses. */
    fun unsave(vocabId: Long): Snapshot {
        val snap = Snapshot()
        transaction {
            snap.vocab.addAll(db.query("SELECT id, base_form, reading, meaning_en, pos, jmdict_id, created_at FROM vocab WHERE id=?", vocabId))
            snap.examples.addAll(
                db.query("SELECT sentence_id, vocab_id, surface, surface_reading, kanji_parts, created_at, surface_start FROM example WHERE vocab_id=?", vocabId)
            )
            snap.sentences.addAll(
                db.query(
                    "SELECT id, text, ruby, created_at FROM sentence WHERE id IN (SELECT sentence_id FROM example WHERE vocab_id=?)" +
                        " AND id NOT IN (SELECT sentence_id FROM example WHERE vocab_id<>?)", vocabId, vocabId
                )
            )
            snap.reviews.addAll(db.query("SELECT vocab_id, box, due_day, reps, lapses, last_day, stability, difficulty, fstate FROM review WHERE vocab_id=?", vocabId))
            snap.logs.addAll(db.query("SELECT vocab_id, day, grade FROM review_log WHERE vocab_id=? ORDER BY rowid", vocabId))
            db.exec("DELETE FROM vocab WHERE id=?", vocabId)
            db.exec("DELETE FROM sentence WHERE id NOT IN (SELECT sentence_id FROM example)")
        }
        return snap
    }

    fun restore(s: Snapshot) = transaction {
        for (r in s.sentences) db.exec("INSERT OR IGNORE INTO sentence(id, text, ruby, created_at) VALUES(?,?,?,?)", *r)
        for (r in s.vocab) db.exec("INSERT OR IGNORE INTO vocab(id, base_form, reading, meaning_en, pos, jmdict_id, created_at) VALUES(?,?,?,?,?,?,?)", *r)
        for (r in s.examples) {
            db.exec("INSERT OR IGNORE INTO example(sentence_id, vocab_id, surface, surface_reading, kanji_parts, created_at, surface_start) VALUES(?,?,?,?,?,?,?)", *r)
        }
        for (r in s.reviews) db.exec("INSERT OR REPLACE INTO review(vocab_id, box, due_day, reps, lapses, last_day, stability, difficulty, fstate) VALUES(?,?,?,?,?,?,?,?,?)", *r)
        for (r in s.logs) db.exec("INSERT INTO review_log(vocab_id, day, grade) VALUES(?,?,?)", *r)
    }

    /** Deletes every saved word, example and sentence. */
    fun deleteAll() = transaction {
        db.exec("DELETE FROM vocab")
        db.exec("DELETE FROM sentence")
    }

    /** A saved sentence: its id, its text, its ruby (the furigana as JSON) and, for the sentence tab, the base forms of the words saved from it. */
    class SentenceRow(@JvmField val id: Long, @JvmField val text: String, @JvmField val rubyJson: String, @JvmField val words: List<String>)

    /**
     * The sentence tab of the word list: every saved sentence (or those that hold [query] in their text or their reading, the furigana: a word of the sentence
     * does not have to be a saved word), the newest first or in the order of their reading, each with the words saved from it.
     */
    fun sentences(query: String, kanaOrder: Boolean): List<SentenceRow> {
        val q = query.trim { it <= ' ' }
        val words = HashMap<Long, MutableList<String>>()
        for (r in db.query("SELECT e.sentence_id, v.base_form FROM example e JOIN vocab v ON v.id=e.vocab_id ORDER BY e.created_at, v.id")) {
            val l = words.getOrPut(num(r[0])) { ArrayList() }
            val w = r[1] as String
            if (w !in l) l.add(w)
        }
        val out = ArrayList<Pair<String, SentenceRow>>()
        for (r in db.query("SELECT id, text, ruby FROM sentence ORDER BY id DESC")) {
            val text = r[1] as String
            val ruby = r[2] as String
            val reading = RubyJson.decode(ruby, text).joinToString("") { g -> if (g[1].isEmpty()) g[0] else g[1] }
            if (q.isNotEmpty() && !text.contains(q, ignoreCase = true) && !reading.contains(q, ignoreCase = true)) continue
            val id = num(r[0])
            out.add(reading to SentenceRow(id, text, ruby, words[id] ?: emptyList()))
        }
        if (kanaOrder) out.sortBy { it.first } // stable: the same reading keeps the newest first
        return out.map { it.second }
    }

    /** The text of a saved sentence, or null when there is none with this id. */
    fun sentenceText(id: Long): String? = db.query("SELECT text FROM sentence WHERE id=?", id).firstOrNull()?.get(0) as String?

    /** word key (base|reading) -> vocab id, for the in-memory star index. */
    fun index(): Map<String, Long> {
        val m = HashMap<String, Long>()
        for (r in db.query("SELECT base_form, reading, id FROM vocab")) m[key(r[0] as String, r[1] as String)] = num(r[2])
        return m
    }

    /** The JMdict entries of the saved words: a meaning search in another language looks only at these (not at the whole dictionary). */
    fun jmdictIds(): List<Long> = db.query("SELECT DISTINCT jmdict_id FROM vocab WHERE jmdict_id > 0").map { num(it[0]) }

    /**
     * The saved words, all of them or those that have [query] in the word, the reading or the English meaning (the sentences have a tab of their own:
     * [sentences]), and (a meaning search in
     * the dictionaries of other languages, [DictLangs.searchMeanings]) the words of the JMdict entries [alsoJmdict].
     */
    @JvmOverloads
    fun list(query: String?, kanaOrder: Boolean, alsoJmdict: Collection<Long> = emptyList()): List<Vocab> {
        val order = if (kanaOrder) " ORDER BY v.reading, v.id" else " ORDER BY v.created_at DESC, v.id DESC"
        val sql = "SELECT v.id, v.base_form, v.reading, v.meaning_en, v.pos, v.created_at," +
            " (SELECT COUNT(*) FROM example e WHERE e.vocab_id=v.id), v.jmdict_id FROM vocab v"
        val rows: List<Array<Any?>> = if (query == null || query.trim { it <= ' ' }.isEmpty()) {
            db.query(sql + order)
        } else {
            val like = likeContains(query.trim { it <= ' ' })
            db.query(
                sql + " WHERE v.base_form LIKE ? ESCAPE '\\' OR v.reading LIKE ? ESCAPE '\\' OR v.meaning_en LIKE ? ESCAPE '\\'" +
                    (if (alsoJmdict.isEmpty()) "" else " OR v.jmdict_id IN (" + alsoJmdict.joinToString(",") + ")") + order,
                like, like, like
            )
        }
        return rows.map { vocabOf(it) }
    }

    fun examples(vocabId: Long): List<Example> {
        val out = ArrayList<Example>()
        for (r in db.query(
            "SELECT s.id, s.text, s.ruby, e.surface, e.surface_reading, e.kanji_parts, e.created_at, e.surface_start FROM example e" +
                " JOIN sentence s ON s.id=e.sentence_id WHERE e.vocab_id=? ORDER BY e.created_at, s.id", vocabId
        )) {
            val e = Example()
            e.sentenceId = num(r[0])
            e.sentence = r[1] as String
            e.rubyJson = r[2] as String
            e.surface = r[3] as String
            e.surfaceReading = r[4] as String
            e.kanjiParts = if (r[5] == null) "" else r[5] as String
            e.createdAt = num(r[6])
            e.surfaceStart = if (r[7] == null) -1 else num(r[7]).toInt()
            out.add(e)
        }
        return out
    }

    /** {sentence, word, reading, meaning, vocabId, sentenceId} per example, ordered by word then sentence id. */
    fun csvRows(): List<Array<String>> {
        val out = ArrayList<Array<String>>()
        for (r in db.query(
            "SELECT s.text, v.base_form, v.reading, v.meaning_en, v.id, s.id FROM example e" +
                " JOIN vocab v ON v.id=e.vocab_id JOIN sentence s ON s.id=e.sentence_id ORDER BY v.id, s.id"
        )) {
            out.add(arrayOf(r[0] as String, r[1] as String, r[2] as String, r[3] as String, num(r[4]).toString(), num(r[5]).toString()))
        }
        return out
    }

    /** Every saved sentence as {text, ruby json}, in the order they were first saved (the typing practice). */
    fun sentences(): List<Array<String>> =
        db.query("SELECT text, ruby FROM sentence ORDER BY id").map { arrayOf(it[0] as String, it[1] as String) }

    /** {words, sentences, examples} */
    /**
     * A clean copy of the whole database in a new file (VACUUM INTO: the free pages are dropped, so it is as small as it gets). The file must not
     * exist yet. Used for the backup file.
     */
    fun snapshotTo(path: String) {
        db.exec("VACUUM INTO '" + path.replace("'", "''") + "'")
    }

    /** Closes the database (before its file is replaced by a restore); the store is not usable afterwards. */
    fun close() {
        (db as? AutoCloseable)?.close()
    }

    fun counts(): IntArray = intArrayOf(
        num(db.query("SELECT COUNT(*) FROM vocab")[0][0]).toInt(),
        num(db.query("SELECT COUNT(*) FROM sentence")[0][0]).toInt(),
        num(db.query("SELECT COUNT(*) FROM example")[0][0]).toInt()
    )

    companion object {
        @JvmField
        val DDL = arrayOf(
            "CREATE TABLE IF NOT EXISTS sentence(id INTEGER PRIMARY KEY, text TEXT NOT NULL UNIQUE, ruby TEXT NOT NULL, created_at INTEGER NOT NULL)",
            "CREATE TABLE IF NOT EXISTS vocab(id INTEGER PRIMARY KEY, base_form TEXT NOT NULL, reading TEXT NOT NULL, meaning_en TEXT NOT NULL," +
                " pos TEXT, jmdict_id INTEGER, created_at INTEGER NOT NULL, UNIQUE(base_form, reading))",
            "CREATE TABLE IF NOT EXISTS example(sentence_id INTEGER NOT NULL REFERENCES sentence(id) ON DELETE CASCADE," +
                " vocab_id INTEGER NOT NULL REFERENCES vocab(id) ON DELETE CASCADE, surface TEXT NOT NULL, surface_reading TEXT NOT NULL," +
                " kanji_parts TEXT, created_at INTEGER NOT NULL, PRIMARY KEY(sentence_id, vocab_id))",
            "CREATE INDEX IF NOT EXISTS example_vocab ON example(vocab_id)"
        )

        /**
         * Schema version stored in PRAGMA user_version. 1: sentence/vocab/example. 2: example.surface_start. 3: review, review_log.
         * 4: review.stability, difficulty, fstate (FSRS, docs/FSRS_PLAN.md).
         * Every schema change raises it by one, adds a migration step in the constructor and a fixture of the old schema to the JVM checks
         * (docs/PLAN.md 4.13).
         */
        const val VERSION = 4

        /** File name of the copy kept before a database of this version is migrated. */
        @JvmStatic
        fun backupName(version: Long): String = "saved-v$version.db"

        @JvmStatic
        fun num(o: Any?): Long = if (o == null) 0 else (o as Number).toLong()

        @JvmStatic
        fun key(baseForm: String, reading: String): String = "$baseForm|$reading"
    }
}
