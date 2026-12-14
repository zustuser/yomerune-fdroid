package io.github.zustuser.yomerune

import java.io.IOException
import java.io.InputStream
import java.io.InputStreamReader
import java.io.PushbackInputStream
import java.util.zip.ZipInputStream

/**
 * Meanings of JMdict in other languages (docs/JMDICT_LANGS_PLAN.md). The dictionary of the app has the English meanings; a language pack is a small
 * SQLite file with the glosses of one language, keyed by the id of the JMdict entry:
 *
 *   gloss(id INTEGER PRIMARY KEY, gloss TEXT)    "1. a, b | 2. c" like the entry table of the main dictionary (tools/make_jmdict_db.py)
 *   meta(k TEXT PRIMARY KEY, v TEXT)             lang, version, dict_date, entries, format
 *
 * A pack is made from a file of jmdict-simplified (https://github.com/scriptin/jmdict-simplified), `jmdict-<lang>-<version>.json.zip` or the
 * `jmdict-all` file, which has every language; a single zip is read in one pass and gives one pack for every language in it. Android-free.
 */
object GlossPack {
    const val FORMAT = 1
    private const val MAX_SENSES = 4
    private const val MAX_GLOSSES = 4
    private const val BATCH = 4000

    class BadPackException(message: String) : IOException(message)

    /**
     * What a pack says about itself. [unofficial]: made by someone else than the JMdict project (a Yomitan dictionary, [YomitanPack]); [ai]: its
     * meanings were written by an AI (machine translation), and it says so; [lowConfidence]: how many entries the translator marked as not sure.
     */
    class Info @JvmOverloads constructor(
        @JvmField val lang: String, @JvmField val version: String, @JvmField val dictDate: String, @JvmField val entries: Int,
        @JvmField val unofficial: Boolean = false, @JvmField val ai: Boolean = false, @JvmField val source: String = "",
        @JvmField val license: String = "", @JvmField val lowConfidence: Int = 0
    ) {
        /** What is put after a meaning of this pack: "AI" for AI made meanings, "비공식" for other unofficial ones, "" for the official. */
    }

    /** A community dictionary the app knows to be AI made: the language it is for, its name, and the address of its project (a Yomitan file names it as its `url`). */
    class Source(@JvmField val code: String, @JvmField val name: String, @JvmField val projectUrl: String, @JvmField val ai: Boolean)

    /** The unofficial dictionaries the app knows (the list to download from is the catalog: [DictCatalog]). Any other Yomitan dictionary made from JMdict can be imported from a zip too. */
    @JvmField
    val SOURCES: List<Source> = listOf(
        Source("kor", "한국어", "https://github.com/kongchu2/jmdict-ko", true), // JMdict-ko
        // Jitendex (made from JMdict) with Chinese meanings: first translated by a local model, then revised by models; not a human proofreading
        Source("chi", "中文", "https://github.com/greyindex/jitendex-yomitan-zh", true)
    )

    /** Gives the database a pack of [lang] is written to (an empty one; the tables are created by [build]). */
    fun interface Sink {
        fun open(lang: String): SqlDb
    }

    /** The languages jmdict-simplified publishes: code and the name in the language itself. */
    class Lang(@JvmField val code: String, @JvmField val name: String)

    @JvmField
    val LANGS: List<Lang> = listOf(
        Lang("dut", "Nederlands"), Lang("fre", "Français"), Lang("ger", "Deutsch"), Lang("hun", "Magyar"),
        Lang("rus", "Русский"), Lang("slv", "Slovenščina"), Lang("spa", "Español"), Lang("swe", "Svenska")
    )

    /** The name of a language in itself; the code when it is not one of [LANGS]. */
    @JvmStatic
    fun nameOf(code: String): String {
        // a second dictionary of a language has the code of the language and a suffix ("kor-wty"): 한국어 (WTY)
        val dash = code.indexOf('-')
        if (dash > 0) return nameOf(code.substring(0, dash)) + " (" + code.substring(dash + 1).uppercase() + ")"
        return if (code == "eng") "English" else LANGS.firstOrNull { it.code == code }?.name ?: SOURCES.firstOrNull { it.code == code }?.name ?: OTHER_NAMES[code] ?: code
    }

    private val OTHER_NAMES = mapOf(
        "jpn" to "日本語", "chi" to "中文", "vie" to "Tiếng Việt", "tha" to "ไทย", "ind" to "Bahasa Indonesia", "ita" to "Italiano", "por" to "Português", "pol" to "Polski",
        "tur" to "Türkçe", "ara" to "العربية"
    )

    // ---------------------------------------------------------------- building a pack from a jmdict-simplified file
    /**
     * Reads a jmdict-simplified file ([input]: the zip as downloaded, or the bare JSON) and writes the glosses of every language in it, but English
     * (the app has it already), to the databases [sink] gives; [only] limits the languages. Returns the packs written, by language code.
     * [progress] is told how many entries were read. Throws [BadPackException] with a text for the user when the file is not a JMdict file or has
     * no gloss of the languages asked for.
     */
    @JvmStatic
    @JvmOverloads
    @Throws(IOException::class)
    fun build(input: InputStream, sink: Sink, only: Set<String>? = null, progress: ((Int) -> Unit)? = null): Map<String, Info> {
        val pb = PushbackInputStream(input, 64)
        val big = ByteArray(64)
        var got = 0
        while (got < big.size) {
            val r = pb.read(big, got, big.size - got)
            if (r <= 0) break
            got += r
        }
        if (got > 0) pb.unread(big, 0, got)
        // a zip that starts with index.json is a Yomitan dictionary (a community dictionary made from JMdict)
        if (YomitanPack.isYomitanZip(big, got)) {
            if (only != null && only.isEmpty()) throw BadPackException("가져올 언어가 없습니다.")
            val infos = YomitanPack.build(pb, sink, progress)
            if (only != null && infos.keys.none { it in only }) throw BadPackException("이 사전의 언어가 가져올 언어에 없습니다.")
            return infos
        }
        val head = big
        val n = minOf(got, 2)
        val isZip = n == 2 && head[0] == 'P'.code.toByte() && head[1] == 'K'.code.toByte()
        val stream: InputStream
        if (isZip) {
            val z = ZipInputStream(pb)
            var found = false
            while (true) {
                val e = z.nextEntry ?: break
                if (!e.isDirectory && e.name.endsWith(".json")) {
                    found = true
                    break
                }
            }
            if (!found) throw BadPackException("zip 파일에 JMdict의 json 파일이 없습니다.")
            stream = z
        } else {
            stream = pb
        }
        val dbs = LinkedHashMap<String, SqlDb>()
        val counts = HashMap<String, Int>()
        var version = ""
        var dictDate = ""
        var about: Map<*, *>? = null // the optional `yomerune` object of the file: {unofficial, ai, source, license, url}
        var sawWords = false
        var entriesRead = 0
        try {
            val js = JsonStream(InputStreamReader(stream, Charsets.UTF_8))
            js.beginObject()
            var first = true
            while (true) {
                val key = js.nextKey(first) ?: break
                first = false
                if (key == "words" && js.nextIsArray()) {
                    sawWords = true
                    js.beginArray()
                    var firstWord = true
                    while (js.hasNext(firstWord)) {
                        firstWord = false
                        @Suppress("UNCHECKED_CAST")
                        val w = js.readValue() as? Map<String, Any?> ?: throw BadPackException("JMdict 파일의 형식이 올바르지 않습니다.")
                        entriesRead++
                        if (entriesRead % 2000 == 0) progress?.invoke(entriesRead)
                        add(w, only, sink, dbs, counts)
                    }
                } else {
                    val v = js.readValue()
                    if (key == "version" && v is String) version = v
                    if (key == "dictDate" && v is String) dictDate = v
                    if (key == "yomerune" && v is Map<*, *>) about = v
                }
            }
        } catch (e: JsonStream.JsonException) {
            for (d in dbs.values) rollbackQuietly(d)
            throw BadPackException("JMdict 파일을 읽지 못했습니다. 파일이 손상되었거나 JMdict 파일이 아닙니다.")
        } catch (e: BadPackException) {
            for (d in dbs.values) rollbackQuietly(d)
            throw e
        } catch (e: IOException) {
            for (d in dbs.values) rollbackQuietly(d)
            throw e
        }
        progress?.invoke(entriesRead)
        if (!sawWords) {
            for (d in dbs.values) rollbackQuietly(d)
            throw BadPackException("JMdict 사전 파일이 아닙니다. (jmdict-<언어>-….json.zip 파일을 고르세요)")
        }
        if (dbs.isEmpty()) throw BadPackException("이 파일에는 가져올 언어의 뜻이 없습니다.")
        val out = LinkedHashMap<String, Info>()
        val unofficial = about?.get("unofficial") == true
        val ai = unofficial && about?.get("ai") == true
        fun aboutText(key: String, max: Int) = (about?.get(key) as? String).orEmpty().take(max)
        val source = aboutText("source", 120)
        val license = aboutText("license", 200)
        val url = aboutText("url", 200)
        for ((lang, db) in dbs) {
            val entries = counts[lang] ?: 0
            db.exec("INSERT OR REPLACE INTO meta(k, v) VALUES('lang', ?)", lang)
            db.exec("INSERT OR REPLACE INTO meta(k, v) VALUES('version', ?)", version)
            db.exec("INSERT OR REPLACE INTO meta(k, v) VALUES('dict_date', ?)", dictDate)
            db.exec("INSERT OR REPLACE INTO meta(k, v) VALUES('entries', ?)", entries.toString())
            db.exec("INSERT OR REPLACE INTO meta(k, v) VALUES('format', ?)", FORMAT.toString())
            if (unofficial) writeUnofficialMeta(db, ai, source, license, url, 0)
            db.commit()
            out[lang] = if (unofficial) Info(lang, version, dictDate, entries, true, ai, source, license, 0) else Info(lang, version, dictDate, entries)
        }
        return out
    }

    /** Writes what an unofficial pack says about itself: the rows of `meta` that [Reader.info] reads back (a Yomitan pack and a pack with the `yomerune` header). */
    @JvmStatic
    fun writeUnofficialMeta(db: SqlDb, ai: Boolean, source: String, license: String, url: String, lowConfidence: Int) {
        val rows = listOf("origin" to "unofficial", "ai" to if (ai) "1" else "0", "source" to source, "license" to license, "url" to url, "lowconf" to lowConfidence.toString())
        for ((k, v) in rows) db.exec("INSERT OR REPLACE INTO meta(k, v) VALUES(?, ?)", k, v)
    }

    private fun rollbackQuietly(d: SqlDb) {
        try {
            d.rollback()
        } catch (e: RuntimeException) {
            // the database is thrown away anyway
        }
    }

    private fun add(w: Map<String, Any?>, only: Set<String>?, sink: Sink, dbs: MutableMap<String, SqlDb>, counts: MutableMap<String, Int>) {
        val id = (w["id"] as? String)?.toLongOrNull() ?: (w["id"] as? Long) ?: return
        val senses = w["sense"] as? List<*> ?: return
        // language -> one text per sense that has a gloss in it
        val per = LinkedHashMap<String, MutableList<String>>()
        for (s in senses) {
            val glosses = (s as? Map<*, *>)?.get("gloss") as? List<*> ?: continue
            val byLang = LinkedHashMap<String, MutableList<String>>()
            for (g in glosses) {
                val gm = g as? Map<*, *> ?: continue
                val lang = (gm["lang"] as? String) ?: "eng"
                val text = (gm["text"] as? String)?.trim { it <= ' ' } ?: continue
                if (lang == "eng" || text.isEmpty() || (only != null && lang !in only)) continue
                val l = byLang.getOrPut(lang) { ArrayList() }
                if (l.size < MAX_GLOSSES && text !in l) l.add(text)
            }
            for ((lang, l) in byLang) per.getOrPut(lang) { ArrayList() }.add(l.joinToString(", "))
        }
        for ((lang, parts) in per) {
            var db = dbs[lang]
            if (db == null) {
                db = sink.open(lang)
                db.exec("CREATE TABLE IF NOT EXISTS gloss(id INTEGER PRIMARY KEY, gloss TEXT NOT NULL)")
                db.exec("CREATE TABLE IF NOT EXISTS meta(k TEXT PRIMARY KEY, v TEXT)")
                db.begin()
                dbs[lang] = db
            }
            val text = parts.take(MAX_SENSES).withIndex().joinToString(" | ") { (i, g) -> "${i + 1}. $g" }
            db.exec("INSERT OR REPLACE INTO gloss(id, gloss) VALUES(?,?)", id, text)
            val c = (counts[lang] ?: 0) + 1
            counts[lang] = c
            if (c % BATCH == 0) {
                db.commit()
                db.begin()
            }
        }
    }

    // ---------------------------------------------------------------- reading a pack
    /** The glosses of one language, by JMdict entry id. */
    class Reader(private val db: SqlDb) {
        /** What the pack says about itself; null when it is not a pack. */
        fun info(): Info? {
            val m = HashMap<String, String>()
            try {
                for (r in db.query("SELECT k, v FROM meta")) m[r[0] as String] = (r[1] as String?) ?: ""
            } catch (e: RuntimeException) {
                return null
            }
            val lang = m["lang"] ?: return null
            return Info(
                lang, m["version"] ?: "", m["dict_date"] ?: "", m["entries"]?.toIntOrNull() ?: 0, m["origin"] == "unofficial", m["ai"] == "1",
                m["source"] ?: "", m["license"] ?: "", m["lowconf"]?.toIntOrNull() ?: 0
            )
        }

        /** Up to three senses like [Meaning.parseSenses], or null when the pack has no gloss for the entry. */
        fun senses(id: Long): List<String>? {
            if (id <= 0) return null
            val rows = db.query("SELECT gloss FROM gloss WHERE id=?", id)
            if (rows.isEmpty()) return null
            return Meaning.parseSenses(rows[0][0] as String).ifEmpty { null }
        }

        /** What a saved word shows: the first two senses, like [Meaning.snapshot]. */
        fun snapshot(id: Long): String? = senses(id)?.let(::shown)

        /** The meaning as a saved word shows it: the first two senses, like [Meaning.snapshot]. */
        private fun shown(senses: List<String>) = senses.take(2).joinToString("; ")

        /** Of [ids], the entries whose meaning has [like] (a LIKE pattern, `\` escapes): the entry and its meaning as a saved word shows it. */
        fun search(ids: List<Long>, like: String): List<Pair<Long, String>> {
            if (ids.isEmpty()) return emptyList()
            val out = ArrayList<Pair<Long, String>>()
            for (r in db.query("SELECT id, gloss FROM gloss WHERE id IN (" + ids.joinToString(",") + ") AND gloss LIKE ? ESCAPE '\\'", like)) {
                out.add((r[0] as Number).toLong() to shown(Meaning.parseSenses(r[1] as String)))
            }
            return out
        }
    }
}
