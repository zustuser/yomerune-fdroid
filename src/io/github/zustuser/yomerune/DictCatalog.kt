package io.github.zustuser.yomerune

import java.io.IOException
import java.io.StringReader
import java.net.URI

/** One dictionary of the catalog: where the file is, what it must hash to, and what it is. */
class DictEntry(
    @JvmField val id: String,
    /** "official": a jmdict-simplified file of the JMdict project; "community": a dictionary somebody else made from JMdict (Yomitan zip). */
    @JvmField val kind: String,
    /** The code of the pack (the language of [GlossPack], with a suffix when a language has two dictionaries: "kor-wty"). */
    @JvmField val code: String,
    @JvmField val name: String, @JvmField val project: String,
    @JvmField val url: String, @JvmField val sha256: String, @JvmField val size: Long,
    @JvmField val license: String, @JvmField val ai: Boolean
) {
    fun community(): Boolean = kind == DictCatalog.KIND_COMMUNITY
}

/**
 * The list of dictionaries the app can download (docs/DICT_AUTODOWNLOAD_PLAN.md, way B). It comes from the app itself (`assets/dict_catalog.json`) and,
 * when the user asks for it, from the repository zustuser/yomerune-dicts ([CATALOG_URL]). The list is data from the network, so nothing in it is trusted:
 * an entry is used only when its address is https on one of [HOSTS], its hash is 64 hex digits and its size is within [MAX_BYTES]; the file is checked
 * against that hash and size after it is downloaded ([DictDownloader]). Android-free.
 */
class DictCatalog(@JvmField val updated: String, @JvmField val entries: List<DictEntry>, @JvmField val skipped: Int) {
    companion object {
        const val FORMAT = 1
        const val KIND_OFFICIAL = "official"
        const val KIND_COMMUNITY = "community"
        const val CATALOG_URL = "https://raw.githubusercontent.com/zustuser/yomerune-dicts/main/catalog.json"

        /** The biggest dictionary file the app takes (the biggest one today is 37 MB) and the biggest catalog. */
        const val MAX_BYTES = 150L * 1024 * 1024
        const val MAX_CATALOG_BYTES = 256 * 1024

        /**
         * The only hosts the app connects to: GitHub (the pages of the repositories and the release files, which GitHub hands over to its own file hosts)
         * and raw.githubusercontent.com (the catalog). Nothing else, whatever a catalog says.
         */
        @JvmField
        val HOSTS: Set<String> = setOf("github.com", "raw.githubusercontent.com", "objects.githubusercontent.com", "release-assets.githubusercontent.com")

        private val ID = Regex("[a-z0-9._-]{1,40}")
        /** The 3 letter code of a language, with an optional suffix when there are two dictionaries of a language ("kor" is JMdict-ko, "kor-wty" the Korean of WTY). */
        private val CODE = Regex("[a-z]{3}(-[a-z0-9]{1,8})?")
        private val SHA = Regex("[0-9a-f]{64}")

        /** Whether the app may connect to this address: https, no user name, the usual port, a host of [HOSTS]. */
        @JvmStatic
        fun allowedUrl(u: String): Boolean {
            val uri = try {
                URI(u)
            } catch (e: java.net.URISyntaxException) {
                return false
            }
            val host = uri.host?.lowercase() ?: return false
            return uri.scheme == "https" && uri.userInfo == null && (uri.port == -1 || uri.port == 443) && host in HOSTS
        }

        /** Reads a catalog. Entries that are not valid are left out (and counted in [skipped]); a catalog with no valid entry, or of a newer format, is refused. */
        @JvmStatic
        @Throws(IOException::class)
        fun parse(text: String): DictCatalog {
            if (text.length > MAX_CATALOG_BYTES) throw IOException("사전 목록이 너무 큽니다")
            val root = try {
                JsonStream(StringReader(text)).readValue()
            } catch (e: JsonStream.JsonException) {
                throw IOException("사전 목록을 읽을 수 없습니다: " + e.message)
            }
            val m = root as? Map<*, *> ?: throw IOException("사전 목록의 모양이 맞지 않습니다")
            val format = (m["format"] as? Number)?.toInt() ?: 0
            if (format != FORMAT) throw IOException(if (format > FORMAT) "더 새로운 형식의 목록입니다. 앱을 업데이트해 주세요" else "사전 목록의 모양이 맞지 않습니다")
            val list = m["dictionaries"] as? List<*> ?: throw IOException("사전 목록의 모양이 맞지 않습니다")
            val out = ArrayList<DictEntry>()
            val seen = HashSet<String>()
            var skipped = 0
            for (x in list) {
                val e = entry(x as? Map<*, *>)
                if (e != null && seen.add(e.id)) out.add(e) else skipped++
            }
            if (out.isEmpty()) throw IOException("쓸 수 있는 사전이 없는 목록입니다")
            return DictCatalog((m["updated"] as? String).orEmpty().take(10), out, skipped)
        }

        private fun entry(m: Map<*, *>?): DictEntry? {
            if (m == null) return null
            fun s(k: String, max: Int): String? = (m[k] as? String)?.takeIf { it.length <= max }
            val id = s("id", 40)?.takeIf { ID.matches(it) } ?: return null
            val kind = s("kind", 12)?.takeIf { it == KIND_OFFICIAL || it == KIND_COMMUNITY } ?: return null
            val code = s("code", 12)?.takeIf { CODE.matches(it) } ?: return null
            val name = s("name", 40)?.takeIf { it.isNotBlank() } ?: return null
            val project = s("project", 60) ?: return null
            val url = s("url", 400)?.takeIf { allowedUrl(it) } ?: return null
            val sha = s("sha256", 64)?.lowercase()?.takeIf { SHA.matches(it) } ?: return null
            val size = (m["size"] as? Number)?.toLong()?.takeIf { it in 1..MAX_BYTES } ?: return null
            return DictEntry(id, kind, code, name, project, url, sha, size, s("license", 60).orEmpty(), m["ai"] == true)
        }
    }
}
