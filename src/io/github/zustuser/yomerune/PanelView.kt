package io.github.zustuser.yomerune

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.TextUtils
import android.text.style.ForegroundColorSpan
import android.text.style.RelativeSizeSpan
import android.text.style.StyleSpan
import android.view.Gravity
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.WindowInsets
import android.widget.BaseAdapter
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.ScrollView
import android.widget.TextView

/**
 * The bottom sheet (docs/PLAN.md 4.1): a switch for the labels, buttons for the word list app screen / close, and two tabs: the words
 * (every bubble visible in LINE as a section: its sentence, pinned at the top while its words scroll, then its word cards with readings,
 * English meaning and a star to save) and the bubble list. Tapping a bubble in the list opens the word tab at that bubble's section.
 */
class PanelView(c: Context, private val host: Host) : FrameLayout(c) {
    interface Host {
        fun onClose()

        fun onOpenApp()

        fun onLabelsToggled(on: Boolean)

        fun onSelect(key: String)

        /** The bubble whose sentence is pinned in the word tab changed (it gets the red frame in LINE). */
        fun onCurrent(key: String)

        fun onTab(tab: PanelState.Tab)

        fun onStar(bubble: BubbleItem, card: WordCard)

        fun onUndo()

        /** The handle row was dragged: dy > 0 is downward (px), vy is the release velocity (px/s, positive = down). */
        fun onSwipe(dy: Float, vy: Float)

        /** The navigation bar inset this window still sees (0 when the system already keeps the window clear of it). */
        fun onNavInset(px: Int)
    }

    /** One bubble of the word tab: its view, its pinned sentence and its last word card (null without cards). */
    private class Section(val key: String, val view: View, val head: View, val last: View?)

    private val labelSwitch = SwitchView(c)
    private val tabs = arrayOfNulls<TextView>(2)
    private val tabBars = arrayOfNulls<View>(2)
    private val list = ListView(c)
    private val emptyList: TextView
    private val wordsScroll = ScrollView(c)
    private val wordsBox = LinearLayout(c)
    private val snack = LinearLayout(c)
    private val snackText: TextView
    private val snackUndo: TextView
    private val adapter = BubbleAdapter()
    private var state: PanelState? = null
    private var listSig = ""
    private var wordsSig = ""
    private var reportedCurrent: String? = null
    private val expanded = HashSet<String>()
    private val openSentences = HashSet<String>()

    private val secs = ArrayList<Section>()
    private var binding = false
    private var lastLabelsOn = true
    private var lastTall = false
    private var lastCards: Map<String, List<WordCard>>? = null

    private var dragDownY = 0f
    private var dragRaw = 0f
    private var swiping = false
    private var swipeVelocity: VelocityTracker? = null

    @SuppressLint("ClickableViewAccessibility")
    private fun installSwipe(head: View) {
        val slop = ViewConfiguration.get(context).scaledTouchSlop
        head.setOnTouchListener { _, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    dragDownY = e.rawY
                    swiping = false
                    swipeVelocity?.recycle()
                    val v = VelocityTracker.obtain()
                    v.addMovement(e)
                    swipeVelocity = v
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val v = swipeVelocity
                    if (v == null) {
                        false
                    } else {
                        v.addMovement(e)
                        dragRaw = e.rawY - dragDownY
                        if (!swiping && Math.abs(dragRaw) > slop) swiping = true
                        if (swiping) translationY = maxOf(0f, dragRaw) // visual feedback for the downward part only
                        true
                    }
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    var vy = 0f
                    val v = swipeVelocity
                    if (v != null) {
                        v.addMovement(e)
                        v.computeCurrentVelocity(1000)
                        vy = v.yVelocity
                        v.recycle()
                        swipeVelocity = null
                    }
                    val was = swiping
                    swiping = false
                    translationY = 0f
                    if (was && e.actionMasked == MotionEvent.ACTION_UP) host.onSwipe(e.rawY - dragDownY, vy)
                    true
                }
                else -> true
            }
        }
    }

    override fun onApplyWindowInsets(insets: WindowInsets): WindowInsets {
        host.onNavInset(insets.getInsets(WindowInsets.Type.navigationBars()).bottom)
        return super.onApplyWindowInsets(insets)
    }

    /** Redraws with the parameters of the last render() (used after a purely local change such as expanding a card). */
    private fun rerender() {
        val st = state ?: return
        wordsSig = ""
        render(st, lastLabelsOn, lastTall, lastCards)
    }

    init {
        val bg = GradientDrawable()
        bg.setColor(C_BG)
        val r = Format.dp(c, 14f).toFloat()
        bg.cornerRadii = floatArrayOf(r, r, r, r, 0f, 0f, 0f, 0f)
        background = bg

        val root = LinearLayout(c)
        root.orientation = LinearLayout.VERTICAL
        addView(root, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))

        // top row
        val top = LinearLayout(c)
        top.orientation = LinearLayout.HORIZONTAL
        top.gravity = Gravity.CENTER_VERTICAL
        top.setPadding(Format.dp(c, 12f), Format.dp(c, 8f), Format.dp(c, 10f), Format.dp(c, 4f))
        labelSwitch.setOnChange(object : SwitchView.OnChange {
            override fun changed(on: Boolean) {
                if (!binding) host.onLabelsToggled(on)
            }
        })
        top.addView(labelSwitch)
        val title = text(c, "후리가나", 13.5f, C_MAIN)
        title.typeface = Typeface.DEFAULT_BOLD
        title.setPadding(Format.dp(c, 8f), 0, 0, 0)
        top.addView(title, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val words = button(c, "단어장", true)
        words.setOnClickListener { host.onOpenApp() }
        top.addView(words, margin(c, 6))
        // close: a borderless x icon (the panel is enlarged and shrunk by dragging the handle row, there is no size button)
        val close = text(c, "✕", 19f, C_SUB)
        close.gravity = Gravity.CENTER
        close.contentDescription = Tr.t("닫기")
        close.setOnClickListener { host.onClose() }
        top.addView(close, LinearLayout.LayoutParams(Format.dp(c, 40f), Format.dp(c, 40f)))

        // drag handle + top row: dragging up enlarges, down shrinks or closes (docs/PLAN.md 4.6.4); the window is resized once on release
        val head = LinearLayout(c)
        head.orientation = LinearLayout.VERTICAL
        val handle = View(c)
        val hb = GradientDrawable()
        hb.setColor(0xFF5F6368.toInt())
        hb.cornerRadius = Format.dp(c, 2f).toFloat()
        handle.background = hb
        val hlp = LinearLayout.LayoutParams(Format.dp(c, 40f), Format.dp(c, 4f))
        hlp.gravity = Gravity.CENTER_HORIZONTAL
        hlp.topMargin = Format.dp(c, 8f)
        head.addView(handle, hlp)
        head.addView(top)
        installSwipe(head)
        root.addView(head)

        // tabs
        val tabRow = LinearLayout(c)
        tabRow.orientation = LinearLayout.HORIZONTAL
        tabRow.setPadding(Format.dp(c, 10f), 0, Format.dp(c, 10f), 0)
        for (i in 0 until 2) {
            val tab = if (i == 0) PanelState.Tab.WORDS else PanelState.Tab.LIST
            val cell = LinearLayout(c)
            cell.orientation = LinearLayout.VERTICAL
            val t = text(c, if (i == 0) "단어" else "말풍선", 13.5f, C_SUB)
            t.gravity = Gravity.CENTER
            t.setPadding(0, Format.dp(c, 9f), 0, Format.dp(c, 9f))
            tabs[i] = t
            val bar = View(c)
            tabBars[i] = bar
            cell.addView(t, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            cell.addView(bar, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Format.dp(c, 2f)))
            cell.setOnClickListener { host.onTab(tab) }
            tabRow.addView(cell, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        }
        root.addView(tabRow)
        val sep = View(c)
        sep.setBackgroundColor(C_LINE)
        root.addView(sep, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 1))

        // body
        val body = FrameLayout(c)
        list.divider = null
        list.adapter = adapter
        list.setPadding(Format.dp(c, 10f), 0, Format.dp(c, 10f), Format.dp(c, 12f))
        list.clipToPadding = false
        list.setOnItemClickListener { _, _, pos, _ -> state?.let { host.onSelect(it.items()[pos].key) } }
        body.addView(list, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        emptyList = text(
            c, "후리가나가 붙는 말풍선이 화면에 없습니다.\n한자가 있는 말풍선이 보이면 여기에 나타납니다. " +
                "한자가 있는데도 말풍선 패널까지 안 보인다면 LINE 업데이트로 말풍선 식별자가 바뀌었을 수 있습니다.", 13f, C_DIM
        )
        emptyList.gravity = Gravity.CENTER
        emptyList.setPadding(Format.dp(c, 24f), Format.dp(c, 24f), Format.dp(c, 24f), Format.dp(c, 24f))
        body.addView(emptyList, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER))
        wordsBox.orientation = LinearLayout.VERTICAL
        wordsBox.setPadding(Format.dp(c, 10f), 0, Format.dp(c, 10f), Format.dp(c, 14f))
        wordsScroll.addView(wordsBox)
        wordsScroll.setOnScrollChangeListener { _, _, _, _, _ -> onWordsScrolled() }
        body.addView(wordsScroll, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        root.addView(body, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        // undo bar
        snack.orientation = LinearLayout.HORIZONTAL
        snack.gravity = Gravity.CENTER_VERTICAL
        val sb = GradientDrawable()
        sb.setColor(0xFF3C4043.toInt())
        sb.cornerRadius = Format.dp(c, 10f).toFloat()
        snack.background = sb
        snack.setPadding(Format.dp(c, 12f), Format.dp(c, 8f), Format.dp(c, 6f), Format.dp(c, 8f))
        snackText = text(c, "", 12.5f, C_MAIN)
        snack.addView(snackText, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        snackUndo = text(c, "실행 취소", 12.5f, C_READ)
        snackUndo.typeface = Typeface.DEFAULT_BOLD
        snackUndo.setPadding(Format.dp(c, 10f), Format.dp(c, 6f), Format.dp(c, 10f), Format.dp(c, 6f))
        snackUndo.setOnClickListener { host.onUndo() }
        snack.addView(snackUndo)
        snack.visibility = View.GONE
        val slp = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM)
        slp.setMargins(Format.dp(c, 10f), 0, Format.dp(c, 10f), Format.dp(c, 10f))
        addView(snack, slp)
    }

    // ---------------------------------------------------------------- state -> views
    /**
     * @param cards the cards of every bubble by key (dictionary resolved); a bubble that is still being looked up has no entry or null
     */
    fun render(st: PanelState, labelsOn: Boolean, tall: Boolean, cards: Map<String, List<WordCard>>?) {
        state = st
        lastLabelsOn = labelsOn
        lastTall = tall
        lastCards = cards
        binding = true
        labelSwitch.setChecked(labelsOn)
        binding = false
        val wordsTab = st.tab() == PanelState.Tab.WORDS
        for (i in 0 until 2) {
            val sel = (i == 0) == wordsTab
            tabs[i]!!.setTextColor(if (sel) C_MAIN else C_SUB)
            tabs[i]!!.typeface = if (sel) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
            tabBars[i]!!.setBackgroundColor(if (sel) C_BTN else 0x00000000)
        }
        var total = 0
        var loading = false
        val sigb = if (wordsTab) StringBuilder() else null // what the word tab shows: rebuilt only when this changes
        for (b in st.items()) {
            val cs = cards?.get(b.key)
            if (cs == null) loading = true else total += cs.size
            sigb?.append(b.key)?.append(':')?.append(if (cs == null) "loading" else cs.hashCode().toString() + ":" + savedBits(b, cs))?.append('|')
        }
        tabs[0]!!.text = if (st.items().isEmpty()) "단어" else "단어 " + (if (loading) "…" else total.toString())
        tabs[1]!!.text = "말풍선 " + st.items().size
        val noBubbles = st.items().isEmpty()
        list.visibility = if (!wordsTab && !noBubbles) View.VISIBLE else View.GONE
        emptyList.visibility = if (noBubbles) View.VISIBLE else View.GONE
        wordsScroll.visibility = if (wordsTab && !noBubbles) View.VISIBLE else View.GONE
        if (!wordsTab) {
            val sig = st.signature() + Services.INDEX.size + "|" + st.currentKey()
            if (sig != listSig) {
                listSig = sig
                adapter.notifyDataSetChanged()
            }
        } else if (!noBubbles) {
            val sig = sigb!!.append(openSentences.hashCode()).toString()
            if (sig != wordsSig || st.hasFocus()) {
                wordsSig = sig
                buildWords(st, cards)
            }
        } else {
            wordsSig = ""
        }
    }

    fun showSnack(message: String, undoable: Boolean) {
        snackText.text = message
        snackUndo.visibility = if (undoable) View.VISIBLE else View.GONE
        snack.visibility = View.VISIBLE
    }

    fun hideSnack() {
        snack.visibility = View.GONE
    }

    /** Forces the word tab to be rebuilt (star state changed). */
    fun invalidateWords() {
        wordsSig = ""
    }

    // ---------------------------------------------------------------- word tab
    /**
     * Every bubble as a section: its sentence (pinned at the top while its words scroll, see [SectionPin]), then its word cards. The
     * scroll position is kept when the tab is rebuilt (a star, an opened card, a new scan); a bubble tapped in the list is scrolled to.
     */
    private fun buildWords(st: PanelState, cards: Map<String, List<WordCard>>?) {
        val c = context
        val keep = wordsScroll.scrollY
        val focus = st.takeFocus()
        wordsBox.removeAllViews()
        secs.clear()
        reportedCurrent = null
        for (item in st.items()) {
            val cs = cards?.get(item.key)
            val sec = LinearLayout(c)
            sec.orientation = LinearLayout.VERTICAL
            val head = sentenceHead(c, item)
            sec.addView(head, headParams(c))
            var last: View? = null
            if (cs == null) {
                val t = text(c, "뜻을 찾는 중…", 13f, C_DIM)
                t.setPadding(Format.dp(c, 4f), Format.dp(c, 12f), 0, Format.dp(c, 8f))
                sec.addView(t)
            } else if (cs.isEmpty()) {
                val none = text(c, "이 말풍선에는 단어 카드로 만들 단어가 없습니다.\n날짜·시각처럼 숫자 뒤에 오는 단위는 말풍선 패널에만 표시하고 카드에서는 뺍니다.", 13f, C_DIM)
                none.setPadding(Format.dp(c, 4f), Format.dp(c, 12f), 0, Format.dp(c, 8f))
                sec.addView(none)
            } else {
                for (card in cs) {
                    last = cardView(c, item, card)
                    sec.addView(last)
                }
            }
            val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            lp.bottomMargin = Format.dp(c, 8f)
            wordsBox.addView(sec, lp)
            secs.add(Section(item.key, sec, head, last))
        }
        val link = text(c, "저장한 단어 " + Services.INDEX.size + "개 ›", 13f, C_READ)
        link.gravity = Gravity.CENTER
        link.setPadding(0, Format.dp(c, 14f), 0, Format.dp(c, 6f))
        link.setOnClickListener { host.onOpenApp() }
        wordsBox.addView(link)
        wordsScroll.post {
            var at = keep
            for (s in secs) if (s.key == focus) at = maxOf(0, s.view.top - Format.dp(context, 4f))
            wordsScroll.scrollTo(0, at)
            onWordsScrolled()
        }
    }

    private fun headParams(c: Context): LinearLayout.LayoutParams {
        val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        lp.leftMargin = -Format.dp(c, 10f) // the sentence spans the whole width of the panel
        lp.rightMargin = -Format.dp(c, 10f)
        lp.bottomMargin = Format.dp(c, 4f)
        return lp
    }

    /** The sentence of a bubble: who sent it and the text (two lines, tap for all). It is moved while scrolling so that it stays at the top. */
    private fun sentenceHead(c: Context, item: BubbleItem): View {
        val head = LinearLayout(c)
        head.orientation = LinearLayout.HORIZONTAL
        head.gravity = Gravity.TOP
        head.setPadding(Format.dp(c, 14f), Format.dp(c, 9f), Format.dp(c, 14f), Format.dp(c, 9f))
        val g = GradientDrawable()
        g.setColor(0xFF2B2F36.toInt())
        g.setStroke(Format.dp(c, 1f), C_LINE)
        head.background = g
        head.translationZ = Format.dp(c, 2f).toFloat() // above the cards it slides over
        head.addView(whoChip(c, item.mine), LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        val t = text(c, item.text, 14.5f, C_MAIN)
        t.setPadding(Format.dp(c, 10f), 0, 0, 0)
        val open = openSentences.contains(item.key)
        if (!open) {
            t.maxLines = 2
            t.ellipsize = TextUtils.TruncateAt.END
        }
        head.addView(t, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        head.setOnClickListener {
            if (open) openSentences.remove(item.key) else openSentences.add(item.key)
            rerender()
        }
        return head
    }

    /** While the word tab scrolls: each sentence follows the top edge down to just above its last word, and the pinned bubble is reported. */
    private fun onWordsScrolled() {
        val n = secs.size
        if (n == 0) return
        val scrollY = wordsScroll.scrollY.toFloat()
        val tops = FloatArray(n)
        for (i in 0 until n) {
            val s = secs[i]
            val top = s.view.top.toFloat()
            tops[i] = top
            val lastTop = if (s.last == null) top + s.head.height else top + s.last.top
            s.head.translationY = SectionPin.offset(scrollY, top, lastTop, s.head.height.toFloat())
        }
        val cur = SectionPin.current(tops, scrollY, Format.dp(context, 6f).toFloat())
        val key = if (cur < 0) null else secs[cur].key
        if (key != null && key != reportedCurrent) {
            reportedCurrent = key
            host.onCurrent(key)
        }
    }

    private fun cardView(c: Context, item: BubbleItem, card: WordCard): View {
        val row = LinearLayout(c)
        row.orientation = LinearLayout.HORIZONTAL
        row.setPadding(0, Format.dp(c, 8f), 0, Format.dp(c, 8f))
        val star = StarView(c)
        val starState = Services.starState(card.key(), item.text)
        star.setChecked(starState == Services.STAR_HERE)
        star.setAdd(starState == Services.STAR_ADD)
        star.contentDescription = Tr.t(card.baseForm + (if (starState == Services.STAR_ADD) " 예문 추가" else " 저장"))
        star.setOnClickListener { host.onStar(item, card) }
        row.addView(star, LinearLayout.LayoutParams(Format.dp(c, 38f), Format.dp(c, 38f)))

        val col = LinearLayout(c)
        col.orientation = LinearLayout.VERTICAL
        col.setPadding(Format.dp(c, 4f), 0, 0, 0)
        val head = SpannableStringBuilder()
        append(head, card.baseForm, ForegroundColorSpan(C_MAIN), StyleSpan(Typeface.BOLD), RelativeSizeSpan(1.35f))
        head.append("   ")
        append(head, card.baseReading, ForegroundColorSpan(C_READ))
        val meaning = card.meaning
        if (meaning != null && !meaning.pos.isNullOrEmpty()) {
            head.append("   ")
            append(head, Tr.t(meaning.pos), ForegroundColorSpan(C_SUB), RelativeSizeSpan(0.8f))
        }
        val examples = Services.exampleCount(card.key()) // saved word: how many sentences are saved as its examples
        if (examples > 0) {
            head.append("   ")
            append(head, Tr.t("예문 " + examples + "개"), ForegroundColorSpan(C_STAR), RelativeSizeSpan(0.8f))
        }
        val h = text(c, "", 15f, C_MAIN)
        h.text = head
        col.addView(h)

        val open = expanded.contains(card.key())
        val mean: TextView
        if (meaning == null) {
            mean = text(c, "뜻 없음 (일반어 사전에 없음)", 13f, C_DIM)
        } else {
            val sb = StringBuilder()
            val n = if (open) meaning.senses.size else 1
            for (i in 0 until n) {
                if (i > 0) sb.append('\n')
                sb.append(i + 1).append(". ").append(meaning.senses[i])
            }
            if (!open && meaning.senses.size > 1) sb.append("  ").append(Tr.t("… 더 보기")) // the English meaning before it must not hide it from the translation
            mean = text(c, sb.toString(), 13f, 0xFFE6E8EB.toInt())
        }
        col.addView(mean)

        if (card.inflected()) col.addView(text(c, "문장 속 형태 " + card.surface + "(" + card.reading + ")", 11.5f, C_DIM))
        if (card.kanjiCount > 1) {
            col.addView(text(c, "한자별 읽기  " + card.partsText().replace(" ", "  "), 11.5f, C_SUB))
        } else if (card.parts == null) {
            col.addView(text(c, "한자별 분해 불가 · 단어 단위 읽기", 11.5f, C_SUB))
        }
        col.setOnClickListener {
            if (open) expanded.remove(card.key()) else expanded.add(card.key())
            rerender()
        }
        row.addView(col, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val sep = View(c)
        sep.setBackgroundColor(C_LINE)
        val wrap = LinearLayout(c)
        wrap.orientation = LinearLayout.VERTICAL
        wrap.addView(row)
        wrap.addView(sep, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 1))
        return wrap
    }

    // ---------------------------------------------------------------- bubble list
    private inner class BubbleAdapter : BaseAdapter() {
        override fun getCount(): Int = state?.items()?.size ?: 0

        override fun getItem(i: Int): Any = state!!.items()[i]

        override fun getItemId(i: Int): Long = i.toLong()

        override fun getView(i: Int, convert: View?, parent: ViewGroup): View {
            val c = parent.context
            val st = state!!
            val b = st.items()[i]
            val row = LinearLayout(c)
            row.orientation = LinearLayout.HORIZONTAL
            row.gravity = Gravity.CENTER_VERTICAL
            row.setPadding(Format.dp(c, 6f), Format.dp(c, 10f), Format.dp(c, 6f), Format.dp(c, 10f))
            if (b.key == st.currentKey()) {
                val g = GradientDrawable()
                g.setColor(0x208AB4F8)
                g.cornerRadius = Format.dp(c, 8f).toFloat()
                row.background = g
            }
            row.addView(whoChip(c, b.mine))
            val t = text(c, b.text, 14.5f, C_MAIN)
            t.maxLines = 2
            t.ellipsize = TextUtils.TruncateAt.END
            t.setPadding(Format.dp(c, 10f), 0, Format.dp(c, 8f), 0)
            row.addView(t, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            val meta: String
            if (b.cardCount == 0) {
                meta = "단어 카드 없음" // furigana only on counters such as 11月9日
            } else {
                // words whose example is this sentence
                val saved = b.baseCards.count { Services.starState(it.key(), b.text) == Services.STAR_HERE }
                meta = (if (saved > 0) "★$saved " else "") + "단어 " + b.cardCount
            }
            val m = text(c, meta, 11.5f, C_READ)
            m.typeface = Typeface.MONOSPACE
            row.addView(m)
            return row
        }
    }

    private companion object {
        val C_BG = 0xF2202124L.toInt()
        val C_MAIN = 0xFFFFFFFFL.toInt()
        val C_READ = 0xFF8AB4F8L.toInt()
        val C_SUB = 0xFFBDC1C6L.toInt()
        val C_DIM = 0xFF8C939BL.toInt()
        val C_LINE = 0xFF3A3D42L.toInt()
        val C_BTN = 0xFF3B82F6L.toInt()
        val C_STAR = 0xFFFFC83DL.toInt()

        /** The star state and the number of examples of every card: when this changes the word tab is drawn again. */
        fun savedBits(b: BubbleItem, cards: List<WordCard>): String {
            val sb = StringBuilder()
            for (c in cards) sb.append(Services.starState(c.key(), b.text)).append(Services.exampleCount(c.key())).append(',')
            return sb.toString()
        }

        fun text(c: Context, s: String, sp: Float, color: Int): TextView {
            val t = TrTextView(c)
            t.text = s
            t.textSize = sp
            t.setTextColor(color)
            return t
        }

        fun button(c: Context, s: String, primary: Boolean): TextView {
            val t = text(c, s, 12.5f, if (primary) C_MAIN else C_READ)
            t.gravity = Gravity.CENTER
            t.setPadding(Format.dp(c, 9f), Format.dp(c, 6f), Format.dp(c, 9f), Format.dp(c, 6f))
            t.isSingleLine = true
            val g = GradientDrawable()
            g.cornerRadius = Format.dp(c, 8f).toFloat()
            if (primary) {
                g.setColor(C_BTN)
            } else {
                g.setColor(0x00000000)
                g.setStroke(Format.dp(c, 1f), C_LINE)
            }
            t.background = g
            return t
        }

        /** The small "나" / "상대" tag in front of a sentence. */
        fun whoChip(c: Context, mine: Boolean): TextView {
            val who = text(c, if (mine) "나" else "상대", 10.5f, C_DIM)
            val chip = GradientDrawable()
            chip.setStroke(Format.dp(c, 1f), C_LINE)
            chip.cornerRadius = Format.dp(c, 4f).toFloat()
            who.background = chip
            who.setPadding(Format.dp(c, 5f), Format.dp(c, 1f), Format.dp(c, 5f), Format.dp(c, 1f))
            return who
        }

        fun margin(c: Context, leftDp: Int): LinearLayout.LayoutParams {
            val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            lp.leftMargin = Format.dp(c, leftDp.toFloat())
            return lp
        }

        fun append(sb: SpannableStringBuilder, s: String, vararg spans: Any) {
            val start = sb.length
            sb.append(s)
            for (o in spans) sb.setSpan(o, start, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
    }
}
