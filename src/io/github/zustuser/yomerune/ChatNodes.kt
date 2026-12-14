package io.github.zustuser.yomerune

/**
 * Reading the messages of an app that has no view id for them (Discord, docs/DISCORD_PLAN.md). The service walks the accessibility tree
 * and hands every visible node over as a [Node]; [select] picks the ones that are Japanese message text, [dump] writes the tree down for the
 * diagnostic (what the screen of that app really looks like to an accessibility service). Android-free, so the JVM checks can test it.
 *
 * What a Discord screen looks like (the diagnostic of version 353.11): the message list is a RecyclerView whose rows are RelativeLayouts; the row has
 * the label "author, time" as its text, and the body of the message is a leaf TextView inside a RecyclerView inside that row. The author name, the
 * time, the avatar, the channel header and the buttons are other nodes, and many of them are Japanese too (a display name). So the body is picked by
 * its place in the tree: leaf TextView, parent RecyclerView, grandparent RelativeLayout.
 *
 * What an X screen looks like (the diagnostic of version 12.43, docs/X_PLAN.md): the whole screen is one ComposeView, so there are no view ids and no
 * class names to go by (every container is a plain View). A post row has the author as a leaf TextView (the display name, often Japanese) with the
 * "@handle" and "· 12h" TextViews right of it on the same line, then the body as a leaf TextView, then the counts ("8", "3.4K", "3.4万") as small
 * TextViews and Buttons / Views that only have a description. When X translates a post the body is already the translation (an English text here, so
 * it is not Japanese and nothing is read) and a "Translated from Japanese" / "Show original" pair sits above it; the original comes back only after
 * "Show original" is tapped. So with [xApp] a leaf counts only when it is not the author's name, a handle, a time, a count, and a description alone
 * (an image or a button) is never a sentence.
 */
object ChatNodes {
    /** What the service knows about one visible node. [leaf]: it has no children. */
    class Node @JvmOverloads constructor(
        @JvmField val text: String?, @JvmField val desc: String?, @JvmField val cls: String?, @JvmField val editable: Boolean, @JvmField val leaf: Boolean,
        @JvmField val depth: Int, @JvmField val left: Int, @JvmField val top: Int, @JvmField val right: Int, @JvmField val bottom: Int,
        @JvmField val parentCls: String? = null, @JvmField val grandCls: String? = null, @JvmField val viewId: String? = null
    ) {
        /** The body of a message the way Discord builds it: leaf TextView in a RecyclerView in a RelativeLayout (the row). */
        fun isMessageBody(): Boolean =
            leaf && !editable && (cls ?: "").endsWith("TextView") && (parentCls ?: "").endsWith("RecyclerView") && (grandCls ?: "").endsWith("RelativeLayout")

        fun area(): Long = (right - left).toLong() * (bottom - top).toLong()
        fun contains(o: Node): Boolean = left <= o.left && top <= o.top && right >= o.right && bottom >= o.bottom
    }

    /** What a measurement of one screen found (the developer page): the time to read it, its size, what would be read, the most frequent view ids. */
    class Measure(
        @JvmField val pkg: String, @JvmField val readMs: Long, @JvmField val pickMs: Long, @JvmField val nodes: Int, @JvmField val depth: Int,
        @JvmField val japanese: Int, @JvmField val picked: Int, @JvmField val topIds: List<Pair<String, Int>>, @JvmField val dump: String
    ) {
        /** The text that is copied or saved: the numbers, then the structure (with some text of the screen). */
        fun report(at: String): String = buildString {
            append("yomerune screen measurement · ").append(pkg).append(" · ").append(at).append('\n')
            append("read ").append(readMs).append(" ms · pick ").append(pickMs).append(" ms · nodes ").append(nodes).append(" · depth ").append(depth).append('\n')
            append("japanese nodes ").append(japanese).append(" · picked ").append(picked).append('\n')
            append("view ids ").append(topIds.joinToString(" · ") { it.first + " x" + it.second }).append("\n\n")
            append(dump)
        }
    }

    /** The name of a view id without its package ("jp.naver.line.android:id/chat_ui_message_text" → "chat_ui_message_text"). */
    private fun shortId(id: String?): String = if (id.isNullOrEmpty()) "(no id)" else id.substringAfter(":id/")

    /** Measures a screen that was read into [nodes] in [readMs]; [picked] message texts were found in [pickMs]. */
    @JvmStatic
    fun measure(pkg: String, nodes: List<Node>, readMs: Long, pickMs: Long, picked: Int, strict: Boolean, xApp: Boolean): Measure {
        val ids = HashMap<String, Int>()
        for (n in nodes) ids.merge(shortId(n.viewId), 1, Int::plus)
        val top = ids.entries.sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key }).take(5).map { it.key to it.value }
        return Measure(
            pkg, readMs, pickMs, nodes.size, (nodes.maxOfOrNull { it.depth } ?: -1) + 1, nodes.count { hasJapanese(it.text ?: "") }, picked, top,
            dump(pkg, nodes, 400, strict, xApp)
        )
    }

    /** One message text with the rectangle it is on. */
    class Picked(@JvmField val text: String, @JvmField val left: Int, @JvmField val top: Int, @JvmField val right: Int, @JvmField val bottom: Int)

    /** Hiragana, katakana (also half width), the CJK ideographs: a text with none of them is not worth a reading. */
    private val JAPANESE = Regex("[\\u3040-\\u30FF\\u3400-\\u4DBF\\u4E00-\\u9FFF\\uFF66-\\uFF9F]")
    private const val MAX_TEXT = 4000

    @JvmStatic
    fun hasJapanese(s: String): Boolean = JAPANESE.containsMatchIn(s)

    /**
     * The Japanese message texts of the screen, from top to bottom.
     *  - When the screen has the Discord structure (some message body in it, whatever its language) ONLY the message bodies count: a Japanese display
     *    name, a status or the label of a row is not a message, and an English message must not make the names count instead.
     *  - Otherwise (an app or a version whose structure is not known) a leaf with Japanese text counts, and a leaf with no text but a description
     *    counts by its description unless it is an image or a button; the input field never counts.
     *  - With [strict] (Discord) there is no such second rule: a screen without any message body (the list of servers and channels, the list of direct
     *    messages, a search) has no messages, so a channel name in Japanese is not read as one. Without it every Japanese leaf of those screens was picked.
     * When a parent and a child carry the same text only the smaller one is kept; the same text in two places stays twice.
     */
    @JvmStatic
    @JvmOverloads
    fun select(nodes: List<Node>, strict: Boolean = false, xApp: Boolean = false): List<Picked> {
        class Cand(val text: String, val node: Node)
        val structured = nodes.any { it.isMessageBody() && (it.text ?: "").isNotBlank() }
        if (strict && !structured) return emptyList()
        val cands = ArrayList<Cand>()
        for (n in nodes) {
            if (n.editable || (n.cls ?: "").contains("EditText")) continue
            if (n.right <= n.left || n.bottom <= n.top) continue
            if (structured && !n.isMessageBody()) continue
            if (!structured && !n.leaf) continue
            var t = (n.text ?: "").trim { it <= ' ' }
            if (t.isEmpty() && n.leaf && !xApp) {
                val c = n.cls ?: ""
                if (!c.contains("ImageView") && !c.contains("Button")) t = (n.desc ?: "").trim { it <= ' ' }
            }
            if (t.isEmpty() || t.length > MAX_TEXT || !hasJapanese(t)) continue
            if (xApp && isXChrome(n, t, nodes)) continue
            cands.add(Cand(t, n))
        }
        val keep = ArrayList<Cand>()
        for (a in cands) {
            var nested = false
            for (b in cands) {
                if (a !== b && a.text == b.text && a.node.contains(b.node) && (a.node.area() > b.node.area())) {
                    nested = true
                    break
                }
            }
            if (!nested) keep.add(a)
        }
        keep.sortWith(compareBy({ it.node.top }, { it.node.left }))
        return keep.map { Picked(it.text, it.node.left, it.node.top, it.node.right, it.node.bottom) }
    }

    /** A count under a post: "8", "3.4K", "7.7万", "1,234". */
    private val COUNT = Regex("^[0-9][0-9.,]*\\s?[KMkm万億千]?$")

    /** What is not the body of a post on an X screen: a handle, a time, a count, and the display name (a text with a "@handle" leaf right of it on its line). */
    private fun isXChrome(n: Node, t: String, nodes: List<Node>): Boolean {
        if (t.startsWith("@") || t.startsWith("·") || COUNT.matches(t)) return true
        val h = n.bottom - n.top
        for (o in nodes) {
            if (o === n || !o.leaf) continue
            val ot = o.text ?: ""
            if (ot.startsWith("@") && o.left >= n.right - 4 && Math.abs(o.top - n.top) <= h / 2 + 10) return true
        }
        return false
    }

    /** The tree as text for the diagnostic (at most [maxLines] lines). */
    @JvmStatic
    @JvmOverloads
    fun dump(pkg: String, nodes: List<Node>, maxLines: Int = 400, strict: Boolean = false, xApp: Boolean = false): String {
        val sb = StringBuilder()
        val bodies = nodes.count { it.isMessageBody() && (it.text ?: "").isNotBlank() }
        sb.append("package=").append(pkg).append(" nodes=").append(nodes.size).append(" message-bodies=").append(bodies).append(" japanese-messages=").append(select(nodes, strict, xApp).size).append('\n')
        for ((i, n) in nodes.withIndex()) {
            if (i >= maxLines) {
                sb.append("... ").append(nodes.size - maxLines).append(" more\n")
                break
            }
            sb.append("d").append(n.depth).append(' ').append((n.cls ?: "?").substringAfterLast('.'))
            if (n.isMessageBody()) sb.append(" [message-body]")
            if (n.editable) sb.append(" [editable]")
            if (n.leaf) sb.append(" [leaf]")
            sb.append(" (").append(n.left).append(',').append(n.top).append(',').append(n.right).append(',').append(n.bottom).append(')')
            if (!n.text.isNullOrEmpty()) sb.append(" text=\"").append(cut(n.text)).append('"')
            if (!n.desc.isNullOrEmpty()) sb.append(" desc=\"").append(cut(n.desc)).append('"')
            sb.append('\n')
        }
        return sb.toString()
    }

    private fun cut(s: String): String {
        val one = s.replace("\n", "\\n")
        return if (one.length > 60) one.substring(0, 60) + "…" else one
    }
}
