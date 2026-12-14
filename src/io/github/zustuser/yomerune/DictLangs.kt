package io.github.zustuser.yomerune

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.util.concurrent.ConcurrentHashMap

/**
 * The dictionaries of other languages (docs/JMDICT_LANGS_PLAN.md): the packs of [GlossPack] kept in the app's files (`gloss-<lang>.db`), made from
 * a zip of jmdict-simplified (downloaded by [DictDownloader] when the user taps 「받기」, or picked from a file), and the one that is in use
 * for the meanings. Everything that touches files or SQLite is here; the format and the reading are in [GlossPack].
 */
object DictLangs {

    private fun file(app: Context, lang: String) = File(app.filesDir, "gloss-$lang.db")

    private val openDb = HashMap<String, AndroidSqlDb>()

    /** meanings already looked up for the active pack, by JMDict id (a word list asks for every card again on every redraw). */
    private val cache = ConcurrentHashMap<Long, String>()
    private const val NO_GLOSS = "\u0000"

    /** The packs that are installed, by language code. */
    @JvmStatic
    fun installed(app: Context): List<GlossPack.Info> {
        val out = ArrayList<GlossPack.Info>()
        for (l in GlossPack.LANGS) {
            val f = file(app, l.code)
            if (!f.exists()) continue
            readInfo(f)?.let { out.add(it) }
        }
        // a pack of a language the list does not know (made from a jmdict-all file)
        val known = GlossPack.LANGS.map { it.code }.toSet()
        for ((code, f) in packFiles(app)) if (code !in known) readInfo(f)?.let { out.add(it) }
        return out
    }

    private fun readInfo(f: File): GlossPack.Info? = try {
        val db = SQLiteDatabase.openDatabase(f.path, null, SQLiteDatabase.OPEN_READONLY)
        try {
            GlossPack.Reader(AndroidSqlDb(db)).info()
        } finally {
            db.close()
        }
    } catch (e: RuntimeException) {
        null
    }

    /** The size of the file of a pack, 0 when it is not installed. */
    @JvmStatic
    fun sizeOf(app: Context, lang: String): Long = file(app, lang).length()

    /** Makes the pack of [lang] the one the meanings come from ("eng", or a language that is not installed, means the dictionary of the app). */
    @JvmStatic
    @Synchronized
    fun apply(app: Context, lang: String) {
        cache.clear()
        var reader: GlossPack.Reader? = null
        if (lang != "eng") {
            val f = file(app, lang)
            if (f.exists()) {
                try {
                    openDb.remove(lang)?.close()
                    val db = AndroidSqlDb(SQLiteDatabase.openDatabase(f.path, null, SQLiteDatabase.OPEN_READONLY))
                    openDb[lang] = db
                    reader = GlossPack.Reader(db)
                } catch (e: RuntimeException) {
                    reader = null
                }
            }
        }
        for ((code, db) in openDb.entries.toList()) {
            if (reader == null || code != lang) {
                db.close()
                openDb.remove(code)
            }
        }
        Services.glossPack = reader
        Services.dictionary?.pack = reader
        Services.glossVersion++
    }

    /** The meaning of a saved word in the chosen language (the pack's), or null when English is chosen or the pack has no gloss. */
    @JvmStatic
    fun meaningOf(jmdictId: Long): String? {
        val p = Services.glossPack ?: return null
        if (jmdictId <= 0) return null
        val hit = cache[jmdictId]
        if (hit != null) return if (hit == NO_GLOSS) null else hit
        val m = try {
            p.snapshot(jmdictId)
        } catch (e: RuntimeException) {
            null
        }
        if (cache.size > 20000) cache.clear()
        cache[jmdictId] = m ?: NO_GLOSS
        return m
    }

    // ---------------------------------------------------------------- meaning search
    /** Which packs a meaning search reads ([Settings.meaningSearch]): all installed ones (the one in use first), only the one in use, or none (English only). */
    @JvmStatic
    fun searchLangs(app: Context, mode: Int, active: String): List<String> = when (mode) {
        Settings.SEARCH_ENGLISH -> emptyList()
        Settings.SEARCH_ACTIVE -> if (active == "eng") emptyList() else listOf(active)
        else -> installedCodes(app).sortedBy { if (it == active) 0 else 1 }
    }

    /** The codes of the packs there is a file of (no file is opened: a search runs on every typed letter). */
    @JvmStatic
    fun installedCodes(app: Context): List<String> = packFiles(app).filter { it.second.length() > 0 }.map { it.first }.sorted()

    /** The pack files in the app's files, with their language codes. */
    private fun packFiles(app: Context): List<Pair<String, File>> =
        (app.filesDir.listFiles { x -> x.name.startsWith("gloss-") && x.name.endsWith(".db") } ?: emptyArray())
            .map { it.name.removePrefix("gloss-").removeSuffix(".db") to it }

    /** Opens a pack read-only for the meaning search (the screen tests put a JDBC database here: Robolectric has no SQLite of its own on every machine). */
    @JvmField
    var openPack: (File) -> SqlDb = { f -> AndroidSqlDb(SQLiteDatabase.openDatabase(f.path, null, SQLiteDatabase.OPEN_READONLY)) }


    /**
     * A meaning search in the dictionaries of other languages: of [ids] (the JMdict entries of the saved words), the ones whose meaning in one of [langs] has
     * [query], with that language and the meaning (the first language that has it wins). Off the main thread.
     */
    @JvmStatic
    fun searchMeanings(app: Context, query: String, langs: List<String>, ids: List<Long>): Map<Long, Pair<String, String>> {
        val q = query.trim()
        if (q.isEmpty() || ids.isEmpty() || langs.isEmpty()) return emptyMap()
        val like = likeContains(q)
        val out = LinkedHashMap<Long, Pair<String, String>>()
        for (lang in langs) {
            val f = file(app, lang)
            if (!f.exists()) continue
            val db = try {
                openPack(f)
            } catch (e: RuntimeException) {
                continue
            }
            try {
                val r = GlossPack.Reader(db)
                for (chunk in ids.chunked(500)) for ((id, m) in r.search(chunk, like)) if (id !in out) out[id] = lang to m
            } catch (e: RuntimeException) {
                // a pack that cannot be read is left out of the search
            } finally {
                db.close()
            }
        }
        return out
    }

    @JvmStatic
    @Synchronized
    fun delete(app: Context, lang: String, active: String) {
        if (active == lang) apply(app, "eng")
        openDb.remove(lang)?.close()
        file(app, lang).delete()
    }

    // ---------------------------------------------------------------- the catalog (what can be downloaded)
    private const val CATALOG_FILE = "dict_catalog.json"

    /** The catalog the app uses: the one it brings, or the newer one that was got with 「목록 새로고침」 (kept in the app's files). */
    @JvmStatic
    fun catalog(app: Context): DictCatalog {
        val bundled = app.assets.open(CATALOG_FILE).use { DictCatalog.parse(it.readBytes().toString(Charsets.UTF_8)) }
        val f = File(app.filesDir, CATALOG_FILE)
        if (f.exists()) {
            try {
                val c = DictCatalog.parse(f.readText())
                if (c.updated >= bundled.updated) return c
            } catch (e: IOException) {
                f.delete() // a file that cannot be read as a catalog is not kept
            }
        }
        return bundled
    }

    /** Keeps a catalog that [DictCatalog.parse] has accepted. */
    @JvmStatic
    fun saveCatalog(app: Context, text: String) {
        File(app.filesDir, CATALOG_FILE).writeText(text)
    }

    // ---------------------------------------------------------------- making packs
    /**
     * Makes the packs of a jmdict-simplified file ([input]: its zip or its bare JSON; [only] limits the languages) and puts them in place of the
     * ones that were installed. A pack is written to a temporary file first, so a file that fails halfway leaves the installed ones as they were.
     * Returns what was installed. Runs for a while (the file is read in one pass): call it off the main thread.
     */
    @JvmStatic
    @Throws(IOException::class)
    fun importPacks(app: Context, input: InputStream, only: Set<String>?, activeLang: String, progress: ((Int) -> Unit)? = null): List<GlossPack.Info> {
        val tmpDir = File(app.cacheDir, "gloss-build")
        tmpDir.mkdirs()
        val written = HashMap<String, File>()
        val opened = ArrayList<AndroidSqlDb>()
        val infos: Map<String, GlossPack.Info>
        try {
            infos = GlossPack.build(input, { lang ->
                val f = File(tmpDir, "gloss-$lang.db")
                f.delete()
                val db = AndroidSqlDb(SQLiteDatabase.openOrCreateDatabase(f, null))
                opened.add(db)
                written[lang] = f
                db
            }, only, progress)
        } catch (e: IOException) {
            for (d in opened) closeQuietly(d)
            for (f in written.values) f.delete()
            throw e
        } catch (e: RuntimeException) {
            for (d in opened) closeQuietly(d)
            for (f in written.values) f.delete()
            throw IOException(e.message ?: e.toString(), e)
        }
        for (d in opened) closeQuietly(d)
        synchronized(this) {
            for ((lang, f) in written) {
                openDb.remove(lang)?.close()
                val dest = file(app, lang)
                dest.delete()
                if (!f.renameTo(dest)) {
                    f.copyTo(dest, overwrite = true)
                    f.delete()
                }
            }
        }
        if (activeLang in written) apply(app, activeLang) // the pack in use was replaced: read the new one
        return infos.values.toList()
    }

    private fun closeQuietly(d: AndroidSqlDb) {
        try {
            d.close()
        } catch (e: RuntimeException) {
            // already closed
        }
    }
}
