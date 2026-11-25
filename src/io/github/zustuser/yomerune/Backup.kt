package io.github.zustuser.yomerune

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.Deflater
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * The backup file (docs/PLAN.md 4.19): everything the user made in one compressed file (a zip, deflate level 9).
 *
 * - `backup.txt`: what it is (format number, when, which app, how many words, the version of the database and the review scheme), read first to
 *   ask before restoring. A file of format 1 has no version of the database in it: [read] takes it from the header of `saved.db`;
 * - `saved.db`: a clean copy of the saved-words database (words, sentences, examples, review progress and log), made with VACUUM INTO, which
 *   also drops the free pages, so the copy is as small as it gets before it is compressed;
 * - `settings.txt`: every preference of the app (the settings, the study records of the typing practice, the words left out of the quiz ...),
 *   one line per value: type, key, value (tab separated, a backslash escapes tab, newline and backslash).
 *
 * The dictionary is not in it (it comes with the app). Android-free, so the JVM checks can test it.
 */
object Backup {
    /**
     * The number of this file format; a file with a bigger one was made by a newer app. 1: format, created, app, words, sentences, examples.
     * 2: db (the user_version of saved.db), scheduler (leitner or fsrs), algo, appcode (docs/FSRS_PLAN.md).
     */
    const val FORMAT = 2
    const val SCHEDULER_LEITNER = "leitner"
    const val SCHEDULER_FSRS = "fsrs"
    const val ALGO_FSRS = "FSRS-6"
    const val INFO_ENTRY = "backup.txt"
    const val DB_ENTRY = "saved.db"
    const val PREFS_ENTRY = "settings.txt"
    private const val MAX_DB = 256L * 1024 * 1024
    private const val MAX_TEXT = 8L * 1024 * 1024
    private val SQLITE_MAGIC = "SQLite format 3\u0000".toByteArray(Charsets.ISO_8859_1)

    class BadBackupException(message: String) : IOException(message)

    /**
     * What a backup says about itself. [dbVersion] is 0 when it is not known. [inferred] is true when the file had no version of the database in
     * `backup.txt` (a format 1 file) and [dbVersion] and [scheduler] were read from `saved.db` instead.
     */
    class Info @JvmOverloads constructor(
        @JvmField val format: Int, @JvmField val created: String, @JvmField val app: String,
        @JvmField val words: Int, @JvmField val sentences: Int, @JvmField val examples: Int,
        @JvmField val dbVersion: Int = 0, @JvmField val scheduler: String = "", @JvmField val algo: String = "", @JvmField val appCode: Int = 0,
        @JvmField val inferred: Boolean = false
    ) {
        /** The same with the version of the database filled in from the database itself. */
        fun withDb(dbVersion: Int): Info = Info(
            format, created, app, words, sentences, examples, dbVersion,
            if (dbVersion >= 4) SCHEDULER_FSRS else SCHEDULER_LEITNER, if (dbVersion >= 4) ALGO_FSRS else "", appCode, true
        )
    }

    /**
     * The `user_version` of a SQLite file from its first 100 bytes (4 bytes at offset 60, big endian), -1 when it is not an SQLite file. Nothing
     * is opened, so a damaged or foreign file cannot do any harm.
     */
    @JvmStatic
    fun dbVersionOf(head: ByteArray): Int {
        if (head.size < 64 || !head.copyOfRange(0, SQLITE_MAGIC.size).contentEquals(SQLITE_MAGIC)) return -1
        return ((head[60].toInt() and 0xFF) shl 24) or ((head[61].toInt() and 0xFF) shl 16) or ((head[62].toInt() and 0xFF) shl 8) or (head[63].toInt() and 0xFF)
    }

    class Contents(@JvmField val info: Info, @JvmField val db: ByteArray, @JvmField val prefs: Map<String, Any?>)

    // ---------------------------------------------------------------- the preferences as text
    private fun esc(s: String): String {
        val b = StringBuilder(s.length)
        for (c in s) {
            when (c) {
                '\\' -> b.append("\\\\")
                '\t' -> b.append("\\t")
                '\n' -> b.append("\\n")
                '\r' -> b.append("\\r")
                '\u0001' -> b.append("\\1")
                else -> b.append(c)
            }
        }
        return b.toString()
    }

    private fun unesc(s: String): String {
        val b = StringBuilder(s.length)
        var i = 0
        while (i < s.length) {
            val c = s[i]
            if (c == '\\' && i + 1 < s.length) {
                i++
                when (s[i]) {
                    't' -> b.append('\t')
                    'n' -> b.append('\n')
                    'r' -> b.append('\r')
                    '1' -> b.append('\u0001')
                    else -> b.append(s[i])
                }
            } else {
                b.append(c)
            }
            i++
        }
        return b.toString()
    }

    /** "type TAB key TAB value" per line; types: s string, i int, l long, f float, b boolean, set (items separated by \u0001, each escaped). */
    @JvmStatic
    fun encodePrefs(prefs: Map<String, Any?>): String {
        val b = StringBuilder()
        for (k in prefs.keys.sorted()) {
            val v = prefs[k] ?: continue
            val line = when (v) {
                is String -> "s\t${esc(k)}\t${esc(v)}"
                is Int -> "i\t${esc(k)}\t$v"
                is Long -> "l\t${esc(k)}\t$v"
                is Float -> "f\t${esc(k)}\t$v"
                is Boolean -> "b\t${esc(k)}\t$v"
                is Set<*> -> "set\t${esc(k)}\t" + v.filterIsInstance<String>().sorted().joinToString("\u0001") { esc(it) }
                else -> continue
            }
            b.append(line).append('\n')
        }
        return b.toString()
    }

    /** The reverse; a line that cannot be read is left out (a damaged line never stops a restore). */
    @JvmStatic
    fun decodePrefs(text: String): Map<String, Any?> {
        val m = LinkedHashMap<String, Any?>()
        for (line in text.split('\n')) {
            if (line.isEmpty()) continue
            val p = line.split('\t', limit = 3)
            if (p.size != 3) continue
            val key = unesc(p[1])
            val raw = p[2]
            try {
                m[key] = when (p[0]) {
                    "s" -> unesc(raw)
                    "i" -> raw.toInt()
                    "l" -> raw.toLong()
                    "f" -> raw.toFloat()
                    "b" -> raw == "true"
                    "set" -> if (raw.isEmpty()) HashSet<String>() else raw.split('\u0001').map { unesc(it) }.toHashSet()
                    else -> continue
                }
            } catch (e: NumberFormatException) {
                // leave it out
            }
        }
        return m
    }

    // ---------------------------------------------------------------- info
    private fun encodeInfo(i: Info): String =
        "format=${i.format}\ncreated=${i.created}\napp=${i.app}\nwords=${i.words}\nsentences=${i.sentences}\nexamples=${i.examples}\n" +
            "db=${i.dbVersion}\nscheduler=${i.scheduler}\nalgo=${i.algo}\nappcode=${i.appCode}\n"

    private fun decodeInfo(text: String): Info {
        val m = HashMap<String, String>()
        for (line in text.split('\n')) {
            val i = line.indexOf('=')
            if (i > 0) m[line.substring(0, i)] = line.substring(i + 1)
        }
        val format = m["format"]?.toIntOrNull() ?: throw BadBackupException("이 파일은 yomerune 백업 파일이 아닙니다.")
        return Info(
            format, m["created"] ?: "", m["app"] ?: "", m["words"]?.toIntOrNull() ?: 0, m["sentences"]?.toIntOrNull() ?: 0, m["examples"]?.toIntOrNull() ?: 0,
            m["db"]?.toIntOrNull() ?: 0, m["scheduler"] ?: "", m["algo"] ?: "", m["appcode"]?.toIntOrNull() ?: 0
        )
    }

    // ---------------------------------------------------------------- the file
    /** The bytes of a backup file. */
    @JvmStatic
    fun build(info: Info, db: ByteArray, prefs: Map<String, Any?>): ByteArray {
        val out = ByteArrayOutputStream(db.size / 3 + 4096)
        write(out, info, db, prefs)
        return out.toByteArray()
    }

    @JvmStatic
    fun write(out: OutputStream, info: Info, db: ByteArray, prefs: Map<String, Any?>) {
        val z = ZipOutputStream(out)
        z.setLevel(Deflater.BEST_COMPRESSION)
        fun put(name: String, bytes: ByteArray) {
            z.putNextEntry(ZipEntry(name))
            z.write(bytes)
            z.closeEntry()
        }
        put(INFO_ENTRY, encodeInfo(info).toByteArray(Charsets.UTF_8))
        put(PREFS_ENTRY, encodePrefs(prefs).toByteArray(Charsets.UTF_8))
        put(DB_ENTRY, db)
        z.finish()
        z.flush()
    }

    private fun readLimited(z: ZipInputStream, max: Long): ByteArray {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(64 * 1024)
        var total = 0L
        while (true) {
            val n = z.read(buf)
            if (n < 0) break
            total += n
            if (total > max) throw BadBackupException("백업 파일이 너무 큽니다.")
            out.write(buf, 0, n)
        }
        return out.toByteArray()
    }

    /** Reads and checks a backup file; throws [BadBackupException] with a text for the user when it is not a usable one. */
    @JvmStatic
    @Throws(IOException::class)
    fun read(input: InputStream): Contents {
        var info: Info? = null
        var db: ByteArray? = null
        var prefs: Map<String, Any?>? = null
        try {
            val z = ZipInputStream(input)
            while (true) {
                val e = z.nextEntry ?: break
                when (e.name) {
                    INFO_ENTRY -> info = decodeInfo(String(readLimited(z, MAX_TEXT), Charsets.UTF_8))
                    PREFS_ENTRY -> prefs = decodePrefs(String(readLimited(z, MAX_TEXT), Charsets.UTF_8))
                    DB_ENTRY -> db = readLimited(z, MAX_DB)
                    else -> {} // anything else in the zip is ignored: nothing is ever extracted by a name from the file
                }
            }
        } catch (e: BadBackupException) {
            throw e
        } catch (e: IOException) {
            throw BadBackupException("백업 파일을 읽지 못했습니다. 파일이 손상되었거나 yomerune 백업 파일이 아닙니다.")
        } catch (e: RuntimeException) {
            throw BadBackupException("백업 파일을 읽지 못했습니다. 파일이 손상되었거나 yomerune 백업 파일이 아닙니다.")
        }
        val i = info ?: throw BadBackupException("이 파일은 yomerune 백업 파일이 아닙니다.")
        if (i.format > FORMAT) throw BadBackupException("이 백업은 더 새로운 버전의 앱(백업 형식 ${i.format})에서 만들어졌습니다. 앱을 최신 버전으로 업데이트하세요.")
        val d = db ?: throw BadBackupException("백업 파일에 단어장 데이터가 없습니다.")
        val p = prefs ?: throw BadBackupException("백업 파일에 설정이 없습니다.")
        if (d.size < SQLITE_MAGIC.size || !d.copyOfRange(0, SQLITE_MAGIC.size).contentEquals(SQLITE_MAGIC)) throw BadBackupException("백업 파일의 단어장 데이터가 올바르지 않습니다.")
        // a file without the version of its database (format 1, or damaged info): it is in the header of saved.db, and the newest database is refused here
        val dbv = dbVersionOf(d)
        val full = if (i.dbVersion <= 0 && dbv > 0) i.withDb(dbv) else i
        if (maxOf(full.dbVersion, dbv) > SavedStore.VERSION) throw BadBackupException(SavedStore.TooNewException(maxOf(full.dbVersion, dbv).toLong()).message ?: "")
        return Contents(full, d, p)
    }

    @JvmStatic
    @Throws(IOException::class)
    fun read(bytes: ByteArray): Contents = read(ByteArrayInputStream(bytes))
}
