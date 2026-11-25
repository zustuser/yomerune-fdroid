package io.github.zustuser.yomerune

import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.security.MessageDigest

/**
 * The only place of the app that talks to the network (docs/DICT_AUTODOWNLOAD_PLAN.md, way B; `tools/net_check.py` makes sure of it). It runs only when the
 * user taps 「받기」 or 「목록 새로고침」: no background work, no check on its own. What it sends is the address of a file, with a fixed `User-Agent`; no
 * cookie, no identifier of the phone or the app's user, nothing that was read from the screen. It connects only to the hosts of [DictCatalog.HOSTS], over
 * https, every hop of a redirect included, and a file is kept only when its size and its SHA-256 are the ones of the catalog.
 */
object DictDownloader {
    const val USER_AGENT = "yomerune-dictionary-download"
    private const val MAX_HOPS = 5

    class DownloadException(message: String) : IOException(message)

    /** What the server answered: the status, where to go on a redirect, the length when it is told, the body when there is one. */
    class Response(@JvmField val code: Int, @JvmField val location: String?, @JvmField val length: Long, @JvmField val body: InputStream?, private val onClose: () -> Unit) {
        fun close() = onClose()
    }

    /** One request to an address. The checks (host, size, hash) are made by the callers; the real one is [real], the checks use a fake. */
    fun interface Http {
        @Throws(IOException::class)
        fun open(url: String): Response
    }

    /** The connection of the app: no automatic redirect (each hop is checked here), no cache, fixed headers. */
    @JvmField
    val real: Http = Http { u ->
        val c = URL(u).openConnection() as HttpURLConnection
        c.instanceFollowRedirects = false
        c.useCaches = false
        c.connectTimeout = 15_000
        c.readTimeout = 30_000
        c.setRequestProperty("User-Agent", USER_AGENT)
        c.setRequestProperty("Accept-Encoding", "identity") // the bytes are counted and hashed as they are
        val code = c.responseCode
        Response(code, c.getHeaderField("Location"), c.contentLengthLong, if (code in 200..299) c.inputStream else null) { c.disconnect() }
    }

    /**
     * Gets the file at [url] into [out] and returns its length and SHA-256 (hex). Follows at most [MAX_HOPS] redirects, each to an allowed address;
     * stops (with an exception) when the answer is not a success, when the file is longer than [maxBytes] (by its Content-Length or by what arrives) or
     * when [cancelled] says so. [progress] gets the bytes so far and the length told by the server (-1: not told).
     */
    @JvmStatic
    @Throws(IOException::class)
    fun fetch(http: Http, url: String, maxBytes: Long, out: OutputStream, cancelled: () -> Boolean = { false }, progress: (Long, Long) -> Unit = { _, _ -> }): Pair<Long, String> {
        var at = url
        for (hop in 0..MAX_HOPS) {
            if (!DictCatalog.allowedUrl(at)) throw DownloadException("허용되지 않은 주소입니다")
            val r = http.open(at)
            try {
                if (r.code in 300..399) {
                    val next = r.location ?: throw DownloadException("이동할 주소가 없는 응답입니다")
                    at = try {
                        URI(at).resolve(next).toString()
                    } catch (e: IllegalArgumentException) {
                        throw DownloadException("잘못된 주소로 이동하라는 응답입니다")
                    }
                    continue
                }
                if (r.code !in 200..299 || r.body == null) throw DownloadException("HTTP " + r.code)
                if (r.length > maxBytes) throw DownloadException("파일이 예상보다 큽니다")
                val md = MessageDigest.getInstance("SHA-256")
                val buf = ByteArray(1 shl 16)
                var n = 0L
                while (true) {
                    if (cancelled()) throw DownloadException("취소했습니다")
                    val k = r.body.read(buf)
                    if (k < 0) break
                    n += k
                    if (n > maxBytes) throw DownloadException("파일이 예상보다 큽니다")
                    md.update(buf, 0, k)
                    out.write(buf, 0, k)
                    progress(n, r.length)
                }
                return Pair(n, md.digest().joinToString("") { "%02x".format(it) })
            } finally {
                r.close()
            }
        }
        throw DownloadException("이동 응답이 너무 많습니다")
    }

    /**
     * Downloads the dictionary of [e] to [dest] and keeps it only when the size and the SHA-256 are the catalog's.
     * A failure or a cancel leaves no file behind.
     */
    @JvmStatic
    @Throws(IOException::class)
    fun download(http: Http, e: DictEntry, dest: File, cancelled: () -> Boolean = { false }, progress: (Long, Long) -> Unit = { _, _ -> }) {
        dest.parentFile?.mkdirs()
        var kept = false
        try {
            val got = dest.outputStream().buffered().use { out -> fetch(http, e.url, minOf(DictCatalog.MAX_BYTES, e.size + 1024), out, cancelled, progress) }
            if (got.first != e.size) throw DownloadException("파일 크기가 목록과 다릅니다")
            if (got.second != e.sha256) throw DownloadException("받은 파일이 목록의 파일과 다릅니다 (SHA-256)")
            kept = true
        } finally {
            if (!kept) dest.delete()
        }
    }

    /** Gets the text of the catalog at [url] (at most [DictCatalog.MAX_CATALOG_BYTES]) and checks it reads as a catalog. */
    @JvmStatic
    @Throws(IOException::class)
    fun fetchCatalog(http: Http, url: String = DictCatalog.CATALOG_URL): Pair<String, DictCatalog> {
        val bytes = java.io.ByteArrayOutputStream()
        fetch(http, url, DictCatalog.MAX_CATALOG_BYTES.toLong(), bytes)
        val text = bytes.toString("UTF-8")
        return Pair(text, DictCatalog.parse(text))
    }
}
