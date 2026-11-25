package io.github.zustuser.yomerune

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.os.Handler
import android.os.Looper
import java.io.File
import java.io.FileInputStream
import java.io.FileNotFoundException
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.zip.GZIPInputStream

/** Process-wide storage: the JMdict lookup, the saved-words database and the in-memory star index. */
object Services {
    private const val DICT_FILE = "jmdict_full_3.6.2.db"
    private const val OLD_DICT_FILE = "jmdict_common_3.6.2.db" // the common-words dictionary of the earlier builds

    @JvmField val IO = Executors.newSingleThreadExecutor()
    @JvmField val MAIN = Handler(Looper.getMainLooper())

    @JvmField @Volatile var dictionary: Dictionary? = null

    /** The pack of the language chosen for the meanings (docs/JMDICT_LANGS_PLAN.md); null: English, the dictionary of the app. */
    @JvmField @Volatile var glossPack: GlossPack.Reader? = null

    /** Counts the changes of [glossPack] (another language, a pack that came or went): cards that were given their meanings before are out of date. */
    @JvmField @Volatile var glossVersion = 0
    @JvmField @Volatile var saved: SavedStore? = null

    /** word key (base|reading) -> vocab id; read on the main thread for the star icons, changed only through toggle()/undo(). */
    @JvmField val INDEX: MutableMap<String, Long> = ConcurrentHashMap()

    /** word key -> how many sentences are saved as its examples (the number after the part of speech on a card). */
    @JvmField val EXAMPLE_COUNT: MutableMap<String, Int> = ConcurrentHashMap()

    /** word key + NUL + sentence text, for every saved example: tells whether THIS sentence is saved for the word. */
    @JvmField val EXAMPLE_PAIRS: MutableSet<String> = Collections.newSetFromMap(ConcurrentHashMap<String, Boolean>())

    /** The star of a card: not saved / this sentence is an example / the word is saved but this sentence is not an example yet. */
    const val STAR_NONE = 0
    const val STAR_HERE = 1
    const val STAR_ADD = 2

    @JvmField @Volatile var storageError = ""
    @JvmField @Volatile var dictionaryPreparing = false

    /** The context the storage was last opened with, so that a star can open it again if the first attempt failed. */
    @JvmField @Volatile var appContext: Context? = null

    private val SAVED_LOCK = Any()
    private val DICT_LOCK = Any()

    fun interface Done<T> {
        fun done(result: T?, error: Exception?)
    }

    /** Opens the saved-words database and the dictionary (copies it out of the APK the first time). Idempotent. */
    @JvmStatic
    @Throws(IOException::class)
    fun initStorage(ctx: Context) {
        val app = ctx.applicationContext
        appContext = app
        openSaved(app)
        DictLangs.apply(app, Settings(app).glossLang())
        openDictionary(app)
    }

    /** The meaning of a saved word to show: in the chosen language when its pack has the word, else the English one that was saved with it. */
    @JvmStatic
    fun meaningOf(v: SavedStore.Vocab): String = DictLangs.meaningOf(v.jmdictId) ?: v.meaning

    /**
     * Opens the saved-words database if it is not open yet. Called by the star and the undo when the storage is missing (an earlier open
     * failed, for instance), so that the real cause comes back as the error text instead of a null reference.
     */
    @JvmStatic
    @Throws(IOException::class)
    fun ensureSaved() {
        if (saved != null) return // the usual case takes no lock (the dictionary copy of the first run may hold the other one for seconds)
        val app = appContext ?: throw IOException("the saved-words storage has not been started yet")
        openSaved(app)
    }

    /**
     * A database of an older schema is copied to saved-v<version>.db (next to it, kept once) before it is migrated: the migration to version 4
     * works every card out again with FSRS (docs/FSRS_PLAN.md). When the copy cannot be made the database is not touched.
     */
    private fun keepBeforeMigration(f: File) {
        if (!f.exists() || f.length() < 100) return
        val head = ByteArray(100)
        val n = FileInputStream(f).use { it.read(head) }
        val ver = Backup.dbVersionOf(if (n == 100) head else head.copyOf(maxOf(n, 0)))
        if (ver < 1 || ver >= SavedStore.VERSION) return
        val keep = File(f.parentFile, SavedStore.backupName(ver.toLong()))
        if (!keep.exists()) f.copyTo(keep)
    }

    private fun openSaved(app: Context) {
        synchronized(SAVED_LOCK) {
            if (saved == null) {
                // Not a SQLiteOpenHelper: it keeps its own version number in PRAGMA user_version and refuses to open a database whose version is
                // higher ("Can't downgrade database from version 3 to 1"), but SavedStore owns that number (docs/PLAN.md 4.13).
                val dbFile = app.getDatabasePath("saved.db")
                val dir = dbFile.parentFile
                if (dir != null && !dir.exists() && !dir.mkdirs()) throw IOException("could not create the database folder")
                keepBeforeMigration(dbFile)
                val sdb = SQLiteDatabase.openDatabase(dbFile.path, null, SQLiteDatabase.CREATE_IF_NECESSARY)
                sdb.setForeignKeyConstraintsEnabled(true)
                val s = SavedStore(AndroidSqlDb(sdb), Settings(app).fsrsConfig())
                reloadIndex(s)
                saved = s
                storageError = ""
            }
        }
    }

    /**
     * The dictionary asset. The build by tools/build.sh keeps it as jmdict_full.db.gz; the Gradle build unpacks .gz assets and
     * drops the extension (jmdict_full.db), so both are accepted.
     */
    private fun dictionaryAsset(app: Context): InputStream = try {
        GZIPInputStream(app.assets.open("jmdict_full.db.gz"))
    } catch (e: FileNotFoundException) {
        app.assets.open("jmdict_full.db")
    }

    private fun openDictionary(app: Context) {
        synchronized(DICT_LOCK) {
            if (dictionary != null) return
            val f = File(app.filesDir, DICT_FILE)
            if (!f.exists() || f.length() == 0L) {
                dictionaryPreparing = true
                try {
                    val tmp = File(app.filesDir, "$DICT_FILE.tmp")
                    dictionaryAsset(app).use { input -> FileOutputStream(tmp).use { out -> input.copyTo(out, 64 * 1024) } }
                    if (!tmp.renameTo(f)) throw IOException("could not move the dictionary into place")
                } finally {
                    dictionaryPreparing = false
                }
            }
            File(app.filesDir, OLD_DICT_FILE).delete() // the copy of the earlier builds is not needed any more
            val d = SQLiteDatabase.openDatabase(f.path, null, SQLiteDatabase.OPEN_READONLY)
            val dict = Dictionary(AndroidSqlDb(d))
            dict.pack = glossPack
            dictionary = dict
            Furigana.compounds = Furigana.Compounds { dict.readingsOf(it) } // from now on the analysis joins nouns that are one word (加湿 + 器)
        }
    }

    /** A clean copy of the saved-words database as bytes, for the backup file. */
    @JvmStatic
    @Throws(IOException::class)
    fun snapshotSaved(app: Context): ByteArray {
        ensureSaved()
        val tmp = File(app.cacheDir, "backup-" + System.nanoTime() + ".db")
        try {
            saved!!.snapshotTo(tmp.path)
            return tmp.readBytes()
        } finally {
            tmp.delete()
        }
    }

    /**
     * Replaces the saved-words database with the one of a backup file (its words keep their numbers, so the settings that point at them, such
     * as the words left out of the quiz, stay right). The file is opened again by [SavedStore], which migrates an older schema and refuses a
     * newer one; when anything fails the database as it was comes back and the error is thrown.
     */
    @JvmStatic
    @Throws(IOException::class)
    fun restoreSaved(app: Context, bytes: ByteArray) {
        synchronized(SAVED_LOCK) {
            ensureSaved()
            val f = app.getDatabasePath("saved.db")
            val keep = File(app.cacheDir, "saved-before-restore.db")
            f.copyTo(keep, overwrite = true)
            fun clear() {
                f.delete()
                File(f.path + "-wal").delete()
                File(f.path + "-shm").delete()
                File(f.path + "-journal").delete()
            }
            saved?.close()
            saved = null
            try {
                clear()
                f.writeBytes(bytes)
                openSaved(app)
            } catch (e: Exception) {
                saved = null
                clear()
                keep.copyTo(f, overwrite = true)
                openSaved(app)
                throw if (e is IOException) e else IOException(e.message ?: e.toString(), e)
            } finally {
                keep.delete()
            }
        }
    }

    /** Reads the word index and the example index again from the database (after anything that changed the saved words). */
    @JvmStatic
    fun reloadIndex(s: SavedStore) {
        INDEX.clear()
        INDEX.putAll(s.index())
        EXAMPLE_COUNT.clear()
        EXAMPLE_PAIRS.clear()
        for (r in s.exampleRows()) {
            val key = SavedStore.key(r[0] as String, r[1] as String)
            EXAMPLE_COUNT[key] = (EXAMPLE_COUNT[key] ?: 0) + 1
            EXAMPLE_PAIRS.add(key + "\u0000" + r[2])
        }
    }

    @JvmStatic
    fun isSaved(key: String): Boolean = INDEX.containsKey(key)

    /** The star of a card in the bubble with this sentence. */
    @JvmStatic
    fun starState(key: String, sentence: String): Int {
        if (!INDEX.containsKey(key)) return STAR_NONE
        return if (EXAMPLE_PAIRS.contains(key + "\u0000" + sentence)) STAR_HERE else STAR_ADD
    }

    @JvmStatic
    fun exampleCount(key: String): Int = EXAMPLE_COUNT[key] ?: 0

    /** What a tap on a star did. */
    class StarResult(
        @JvmField val kind: Int,
        /** For undo (the two removals); null otherwise. */
        @JvmField val snapshot: SavedStore.Snapshot?,
        /** Examples of the word after the tap. */
        @JvmField val examples: Int
    ) {
        companion object {
            const val SAVED = 0
            const val ADDED = 1
            const val EXAMPLE_REMOVED = 2
            const val WORD_REMOVED = 3
        }
    }

    /**
     * Tap on the star of a card in a bubble (runs on the IO thread, result on the main thread). The star is per sentence: a word that is not
     * saved is saved with this sentence; a saved word whose example is not this sentence gets this sentence as one more example (the word
     * stays); a sentence that is an example is removed from the word, and the word goes with its last example.
     */
    @JvmStatic
    fun toggle(bubble: BubbleItem, card: WordCard, done: Done<StarResult>) {
        IO.execute {
            var res: StarResult? = null
            var err: Exception? = null
            try {
                ensureSaved()
                val store = saved!!
                val id = INDEX[card.key()]
                val here = EXAMPLE_PAIRS.contains(card.key() + "\u0000" + bubble.text)
                if (id != null && here && exampleCount(card.key()) > 1) {
                    val snap = store.unsaveExample(id, bubble.text)
                    reloadIndex(store)
                    res = StarResult(StarResult.EXAMPLE_REMOVED, snap, exampleCount(card.key()))
                } else if (id != null && here) {
                    val snap = store.unsave(id)
                    reloadIndex(store)
                    res = StarResult(StarResult.WORD_REMOVED, snap, 0)
                } else {
                    val m = card.meaning
                    val meaning = m?.snapshot() ?: "(뜻 없음)"
                    val pos = if (m != null) m.pos else ""
                    val jm = m?.jmdictId ?: 0L
                    val segs = Furigana.rubySegments(bubble.words)
                    store.save(
                        bubble.text, RubyJson.encode(segs), card.baseForm, card.baseReading, meaning, pos, jm,
                        card.surface, card.reading, card.partsText(), card.offset, System.currentTimeMillis()
                    )
                    val existed = id != null
                    reloadIndex(store)
                    res = StarResult(if (existed) StarResult.ADDED else StarResult.SAVED, null, exampleCount(card.key()))
                }
            } catch (e: Exception) {
                err = e
            }
            val fr = res
            val fe = err
            MAIN.post { done.done(fr, fe) }
        }
    }

    @JvmStatic
    fun undo(snap: SavedStore.Snapshot, done: Done<Void>) {
        IO.execute {
            var err: Exception? = null
            try {
                ensureSaved()
                val store = saved!!
                store.restore(snap)
                reloadIndex(store)
            } catch (e: Exception) {
                err = e
            }
            val fe = err
            MAIN.post { done.done(null, fe) }
        }
    }
}
