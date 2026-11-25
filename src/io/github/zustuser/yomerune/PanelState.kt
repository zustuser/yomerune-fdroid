package io.github.zustuser.yomerune

/**
 * State of the panel (docs/PLAN.md 4.1): the bubbles visible in LINE and which tab is shown. The word tab shows every listed bubble as a
 * section (its sentence, then its word cards); `currentKey` is the bubble whose sentence is pinned at the top while the user scrolls
 * (it gets the red frame), `focusKey` is a bubble the word tab must scroll to once (the one tapped in the bubble tab). Android-free.
 */
class PanelState {
    enum class Tab { WORDS, LIST }

    private var items: List<BubbleItem> = ArrayList()
    private var currentKey: String? = null
    private var focusKey: String? = null
    private var tab = Tab.WORDS

    fun items(): List<BubbleItem> = items

    fun tab(): Tab = tab

    fun update(visible: List<BubbleItem>) {
        items = visible
    }

    /** The bubble tapped in the bubble tab: the word tab opens scrolled to its section. False for a bubble that is not listed. */
    fun select(key: String): Boolean {
        for (b in items) {
            if (b.key == key && b.listable()) {
                focusKey = key
                currentKey = key
                tab = Tab.WORDS
                return true
            }
        }
        return false
    }

    /** A scroll target is waiting (the word tab must be rebuilt and scrolled even if nothing else changed). */
    fun hasFocus(): Boolean = focusKey != null

    /** The scroll target, once: returns it and forgets it. Null when nothing is to be scrolled to. */
    fun takeFocus(): String? {
        val k = focusKey
        focusKey = null
        return k
    }

    /** The bubble whose sentence is pinned now (reported by the word tab while it scrolls). */
    fun setCurrent(key: String?) {
        currentKey = key
    }

    fun currentKey(): String? = currentKey

    /** The current bubble when it is among the bubbles visible in LINE (fresh geometry), else null. */
    fun current(): BubbleItem? {
        val k = currentKey ?: return null
        return items.firstOrNull { it.key == k }
    }

    fun showTab(t: Tab) {
        tab = t
    }

    fun clearSelection() {
        currentKey = null
        focusKey = null
        tab = Tab.WORDS
    }

    /** The bubble that gets the red frame in LINE: the pinned one while the word tab is shown, none in the bubble tab. */
    fun framed(): BubbleItem? = if (tab == Tab.WORDS) current() else null

    /** Changes whenever the list must be rebuilt (keys or tab). Geometry changes and scrolling alone do not count. */
    fun signature(): String {
        val sb = StringBuilder()
        for (b in items) sb.append(b.key).append('\u0001')
        return sb.append('\u0002').append(tab).toString()
    }
}
