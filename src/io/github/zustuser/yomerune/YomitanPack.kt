package io.github.zustuser.yomerune

import java.io.IOException
import java.io.InputStream
import java.io.InputStreamReader
import java.util.zip.ZipInputStream

/**
 * Language packs from a community dictionary in the Yomitan format (docs/JMDICT_LANGS_PLAN.md section 9): a zip with `index.json` first and then
 * `term_bank_N.json`. Only dictionaries built from JMdict can be used: the number of the entry (`sequence`, the 7th value of a term) has to be the
 * JMdict id, because the pack is found by that number like the official ones. Android-free.
 *
 * A term is `[term, reading, tags, rules, score, definitions, sequence, termTags]`; the definitions are "structured content" (a tree of
 * `{tag, lang, content, data}`) or plain texts. Two ways to write a sense are known, tried in this order:
 *  - Jitendex style (the Chinese Jitendex): a list `<ul data-content="glossary">` per sense, one `<li>` per gloss. The language is not marked on the
 *    glosses (`index.json` says it); `lang` is only on the example sentences, which are not meanings and are never read (`extra-info`).
 *  - `<span lang="ko">` per sense (jmdict-ko): the nodes of the target language.
 * A node marked `data.jako = "note"` is the translator's note that the translation is not sure (jmdict-ko says 「신뢰도 낮음」), kept as a flag.
 */
object YomitanPack {
    private const val MAX_SENSES = 4
    private const val MAX_GLOSSES = 4
    private const val BATCH = 4000

    /** Yomitan names a language with a 2 letter code; the packs (like jmdict-simplified) use 3 letters. */
    private val CODES = mapOf(
        "ko" to "kor", "zh" to "chi", "fr" to "fre", "de" to "ger", "es" to "spa", "ru" to "rus", "nl" to "dut", "hu" to "hun", "sl" to "slv",
        "sv" to "swe", "vi" to "vie", "th" to "tha", "id" to "ind", "it" to "ita", "pt" to "por", "pl" to "pol", "tr" to "tur", "ar" to "ara"
    )

    /** The 3 letter code of the language of a Yomitan dictionary's `targetLanguage` ("ko" -> "kor"); a code that is not in the table stays as it is. */
    @JvmStatic
    fun langCode(target: String): String = CODES[target.lowercase()] ?: target.lowercase()

    /** Whether the start of a file is a zip whose first entry is `index.json` (a Yomitan dictionary), read from [head] (at least 30 + 10 bytes). */
    @JvmStatic
    fun isYomitanZip(head: ByteArray, length: Int): Boolean {
        if (length < 40 || head[0] != 'P'.code.toByte() || head[1] != 'K'.code.toByte() || head[2].toInt() != 3 || head[3].toInt() != 4) return false
        val nameLen = (head[26].toInt() and 0xFF) or ((head[27].toInt() and 0xFF) shl 8)
        if (nameLen != 10 || 30 + nameLen > length) return false
        return String(head, 30, nameLen, Charsets.US_ASCII).equals("index.json", ignoreCase = true)
    }

    private val AI_WORDS = Regex("(?i)\\b(llm|ai|gpt|claude|gemini|chatgpt|qwen)\\b|machine[- ]translat|기계 ?번역|자동 ?번역|機械翻訳|AI翻訳|AI 번역|模型|机器翻译|機器翻譯|人工智能翻译")

    /** What [build] reads from a zip stream: [input] has to be the zip (see [isYomitanZip]); the pack is written to the database [sink] gives. */
    @JvmStatic
    @JvmOverloads
    @Throws(IOException::class)
    fun build(input: InputStream, sink: GlossPack.Sink, progress: ((Int) -> Unit)? = null): Map<String, GlossPack.Info> {
        val z = ZipInputStream(input)
        var index: Map<String, Any?>? = null
        var target = ""
        var lang = ""
        var db: SqlDb? = null
        var read = 0
        var low = 0
        try {
            while (true) {
                val e = z.nextEntry ?: break
                if (e.isDirectory) continue
                val name = e.name.substringAfterLast('/')
                if (name.equals("index.json", ignoreCase = true)) {
                    @Suppress("UNCHECKED_CAST")
                    val idx = JsonStream(InputStreamReader(z, Charsets.UTF_8)).readValue() as? Map<String, Any?>
                        ?: throw GlossPack.BadPackException("index.json을 읽지 못했습니다.")
                    index = idx
                    target = (idx["targetLanguage"] as? String)?.trim().orEmpty()
                    check(idx, target)
                    lang = langCode(target)
                    db = sink.open(lang)
                    db.exec("CREATE TABLE IF NOT EXISTS gloss(id INTEGER PRIMARY KEY, gloss TEXT NOT NULL)")
                    db.exec("CREATE TABLE IF NOT EXISTS meta(k TEXT PRIMARY KEY, v TEXT)")
                    db.exec("CREATE TABLE IF NOT EXISTS flag(id INTEGER PRIMARY KEY)")
                    db.begin()
                } else if (Regex("term_bank_\\d+\\.json", RegexOption.IGNORE_CASE).matches(name)) {
                    val d = db ?: throw GlossPack.BadPackException("index.json이 zip 파일의 맨 앞에 있지 않습니다.")
                    val js = JsonStream(InputStreamReader(z, Charsets.UTF_8))
                    js.beginArray()
                    var first = true
                    while (js.hasNext(first)) {
                        first = false
                        val term = js.readValue() as? List<*> ?: throw GlossPack.BadPackException("term_bank 파일의 형식이 올바르지 않습니다.")
                        read++
                        if (read % 2000 == 0) progress?.invoke(read)
                        low += addTerm(term, target, d)
                        if (read % BATCH == 0) {
                            d.commit()
                            d.begin()
                        }
                    }
                }
            }
        } catch (e: JsonStream.JsonException) {
            rollbackQuietly(db)
            throw GlossPack.BadPackException("사전 파일을 읽지 못했습니다. 파일이 손상되었거나 Yomitan 사전이 아닙니다.")
        } catch (e: GlossPack.BadPackException) {
            rollbackQuietly(db)
            throw e
        } catch (e: IOException) {
            rollbackQuietly(db)
            throw e
        }
        progress?.invoke(read)
        val idx = index
        val d = db
        if (idx == null || d == null) throw GlossPack.BadPackException("Yomitan 사전이 아닙니다. (index.json이 없습니다)")
        val entries = (d.query("SELECT COUNT(*) FROM gloss")[0][0] as Number).toInt()
        if (entries == 0) {
            rollbackQuietly(d)
            throw GlossPack.BadPackException("이 사전에는 가져올 뜻이 없습니다. (JMdict의 항목 번호와, 뜻의 언어가 맞는 span이 있는 사전이어야 합니다)")
        }
        val source = listOf(idx["title"], idx["author"]).filterIsInstance<String>().filter { it.isNotBlank() }.joinToString(" · ")
        val license = ((idx["attribution"] as? String) ?: "").replace(Regex("\\s+"), " ").trim().take(200)
        val unofficialUrl = (idx["url"] as? String).orEmpty()
        val ai = isAi(idx)
        val version = (idx["revision"] as? String).orEmpty()
        val meta = linkedMapOf("lang" to lang, "version" to version, "dict_date" to version.take(10), "entries" to entries.toString(), "format" to GlossPack.FORMAT.toString())
        for ((k, v) in meta) d.exec("INSERT OR REPLACE INTO meta(k, v) VALUES(?, ?)", k, v)
        GlossPack.writeUnofficialMeta(d, ai, source, license, unofficialUrl, low)
        d.commit()
        return mapOf(lang to GlossPack.Info(lang, version, version.take(10), entries, true, ai, source, license, low))
    }

    private fun isAi(idx: Map<String, Any?>): Boolean {
        val url = (idx["url"] as? String).orEmpty()
        if (GlossPack.SOURCES.any { it.ai && url.startsWith(it.projectUrl) }) return true
        return AI_WORDS.containsMatchIn((idx["description"] as? String).orEmpty()) || AI_WORDS.containsMatchIn((idx["title"] as? String).orEmpty())
    }

    /** Refuses what cannot be used, before anything is read: not Japanese to another language, not made from JMdict, or English (the app has it). */
    private fun check(idx: Map<String, Any?>, target: String) {
        val title = (idx["title"] as? String).orEmpty()
        if (target.isEmpty()) throw GlossPack.BadPackException("이 사전에는 뜻의 언어(targetLanguage)가 적혀 있지 않습니다.")
        val source = ((idx["sourceLanguage"] as? String) ?: "ja").lowercase()
        if (source != "ja" && source != "jpn") throw GlossPack.BadPackException("일본어 사전이 아닙니다. (sourceLanguage가 ja가 아닙니다)")
        if (target.lowercase().let { it == "ja" || it == "jpn" }) throw GlossPack.BadPackException("일본어 풀이의 사전은 가져오지 않습니다. (일본어 → 다른 언어 사전만 가져옵니다)")
        if (target.lowercase().let { it == "en" || it == "eng" }) throw GlossPack.BadPackException("영어 뜻은 앱에 이미 들어 있어서 가져오지 않습니다.")
        val about = listOf(title, idx["description"], idx["attribution"]).filterIsInstance<String>().joinToString(" ")
        if (!about.contains("jmdict", ignoreCase = true)) {
            throw GlossPack.BadPackException("JMdict 기반 사전인지 알 수 없습니다. 항목 번호가 JMdict와 같은 사전만 가져옵니다. (index.json의 title이나 description에 JMdict가 적혀 있어야 합니다)")
        }
    }

    /** Adds one term to the pack; 1 when it is flagged as not sure, else 0. Terms of one entry (other spellings) have the same sequence: the first one counts. */
    private fun addTerm(term: List<*>, target: String, db: SqlDb): Int {
        if (term.size < 7) return 0
        val id = (term[6] as? Number)?.toLong() ?: return 0
        if (id <= 0) return 0
        val senses = ArrayList<String>()
        val flagged = BooleanArray(1)
        val defs = term[5] as? List<*> ?: return 0
        val plain = ArrayList<String>()
        for (d in defs) {
            if (d is String) plain.add(d)
            else collect(d, target, senses, flagged)
        }
        if (plain.isNotEmpty() && senses.isEmpty()) senses.add(plain.joinToString("; "))
        val parts = ArrayList<String>()
        for (s in senses) {
            val glosses = ArrayList<String>()
            for (g in s.split(';', '；')) {
                val t = g.replace('|', '/').replace(Regex("\\s+"), " ").trim()
                if (t.isNotEmpty() && t !in glosses && glosses.size < MAX_GLOSSES) glosses.add(t)
            }
            if (glosses.isNotEmpty()) parts.add(glosses.joinToString(", "))
            if (parts.size == MAX_SENSES) break
        }
        if (parts.isEmpty()) return 0
        val text = parts.withIndex().joinToString(" | ") { (i, g) -> "${i + 1}. $g" }
        val before = (db.query("SELECT COUNT(*) FROM gloss WHERE id=?", id)[0][0] as Number).toInt()
        if (before > 0) return 0
        db.exec("INSERT INTO gloss(id, gloss) VALUES(?,?)", id, text)
        if (flagged[0]) {
            db.exec("INSERT OR IGNORE INTO flag(id) VALUES(?)", id)
            return 1
        }
        return 0
    }

    /** Parts of a term that are not the meaning: example sentences (their `lang` is the target language too), attribution, spelling variants. */
    private val NOT_MEANING = setOf("extra-info", "example-sentence", "attribution", "forms")

    private fun collect(node: Any?, target: String, out: MutableList<String>, flagged: BooleanArray) {
        // Jitendex style first: every glossary list is one sense; only when the term has none, the spans of the target language are the senses
        collectGlossary(node, out, flagged)
        if (out.isEmpty()) collectSpans(node, target, out)
    }

    private fun contentKind(node: Map<*, *>): Any? = (node["data"] as? Map<*, *>)?.get("content")

    private fun collectGlossary(node: Any?, out: MutableList<String>, flagged: BooleanArray) {
        when (node) {
            is Map<*, *> -> {
                val data = node["data"] as? Map<*, *>
                if (data != null && data["jako"] == "note") flagged[0] = true
                val kind = contentKind(node)
                if (kind in NOT_MEANING) return
                if (kind == "glossary") {
                    val items = ArrayList<String>()
                    listItems(node["content"], items)
                    if (items.isNotEmpty()) out.add(items.joinToString("; "))
                    return
                }
                collectGlossary(node["content"], out, flagged)
            }
            is List<*> -> for (n in node) collectGlossary(n, out, flagged)
        }
    }

    /** The texts of the `<li>` items of a list (the content of a `ul` is one `li` or a list of them). */
    private fun listItems(content: Any?, out: MutableList<String>) {
        when (content) {
            is Map<*, *> -> if (content["tag"] == "li") textOf(content["content"]).trim().takeIf { it.isNotEmpty() }?.let { out.add(it) } else listItems(content["content"], out)
            is List<*> -> for (c in content) listItems(c, out)
        }
    }

    private fun collectSpans(node: Any?, target: String, out: MutableList<String>) {
        when (node) {
            is Map<*, *> -> {
                if (contentKind(node) in NOT_MEANING) return
                if (node["tag"] == "span" && (node["lang"] as? String)?.equals(target, ignoreCase = true) == true) {
                    val t = textOf(node["content"]).trim()
                    if (t.isNotEmpty()) out.add(t)
                } else {
                    collectSpans(node["content"], target, out)
                }
            }
            is List<*> -> for (n in node) collectSpans(n, target, out)
        }
    }

    private fun textOf(c: Any?): String = when (c) {
        is String -> c
        is List<*> -> c.joinToString("") { textOf(it) }
        is Map<*, *> -> textOf(c["content"])
        else -> ""
    }

    private fun rollbackQuietly(d: SqlDb?) {
        try {
            d?.rollback()
        } catch (e: RuntimeException) {
            // the database is thrown away anyway
        }
    }
}
