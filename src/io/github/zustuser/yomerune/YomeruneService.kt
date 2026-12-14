package io.github.zustuser.yomerune

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.content.SharedPreferences
import android.content.res.Configuration
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.RectF
import android.os.Bundle
import android.util.LruCache
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.WindowInsets
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.Toast
import java.util.concurrent.Executors

/**
 * Reads the visible LINE chat bubbles (view id chat_ui_message_text) through the accessibility tree and
 *  - draws a furigana line under each bubble while the labels are on (touch-transparent overlay),
 *  - moves a floating button along the screen edge (tap: panel, long press: labels on/off),
 *  - shows the panel: visible bubbles, and for a selected bubble its words with readings, English meanings and a star to save.
 * Everything is processed on the device; the app declares no INTERNET permission.
 */
class YomeruneService : AccessibilityService(), PanelView.Host, ButtonController.Listener {
    private class Raw(val text: String, val bounds: Rect) {
        /** On-screen rectangle of every character (docs/PLAN.md 4.9.3), or null when the node does not give them. */
        var chars: Array<FloatArray?>? = null
    }

    private val charCache = LruCache<String, Array<FloatArray?>>(200)
    private val main = Services.MAIN
    private val worker = Executors.newSingleThreadExecutor()
    private val cache = LruCache<String, List<Furigana.Word>>(300)
    private val cardCache = LruCache<String, List<WordCard>>(60)
    private val loadingCards = HashSet<String>()
    private lateinit var settings: Settings
    private lateinit var wm: WindowManager
    private var overlay: OverlayView? = null
    private var button: ButtonController? = null
    private var panel: PanelView? = null
    private val state = PanelState()
    private var lastUndo: SavedStore.Snapshot? = null
    private var panelShown = false
    private var scanQueued = false
    private var uiVisible = false
    private var gen = 0
    private var panelLift = 0

    private val scanRunnable = Runnable {
        scanQueued = false
        scan()
    }
    private val hideSnack = Runnable {
        panel?.hideSnack()
        lastUndo = null
    }
    private val prefsListener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key == Consent.KEY) {
            scheduleScan() // the answer changed: show or hide at once
        } else if (key == "labels_on" || key == "show_mine") {
            applyLabelsSetting()
        } else if (key == "bubble_style") {
            overlay?.setStyle(settings.bubbleStyle())
            overlay?.setLabels(ArrayList()) // items drawn for the old mode must not stay on screen
            gen++ // a result that is being computed for the old mode is dropped when it arrives
            charCache.evictAll()
            scanQueued = true
            main.post(scanRunnable) // a different mode needs different data from the screen: scan now
        }
    }

    // ---------------------------------------------------------------- lifecycle
    override fun onServiceConnected() {
        super.onServiceConnected()
        connected = true
        instance = this
        settings = Settings(this)
        wm = getSystemService(WINDOW_SERVICE) as WindowManager
        val ov = OverlayView(this)
        overlay = ov
        ov.visibility = View.GONE
        ov.setStyle(settings.bubbleStyle())
        wm.addView(ov, overlayParams())
        val bt = ButtonController(this, wm, settings, this)
        button = bt
        bt.attach()
        bt.setVisible(false)
        bt.setOn(settings.labelsOn())
        settings.prefs().registerOnSharedPreferenceChangeListener(prefsListener)
        Engine.ensure(applicationContext) { main.post { scheduleScan() } }
        if (!Consent.mayRead(settings.consent())) openDisclosure() // switched on without the agreement: ask, and read nothing until it is given
    }

    /** The app opens at the accessibility disclosure (docs/PLAY_UI_PROTOTYPE.md). */
    private fun openDisclosure() {
        try {
            startActivity(Intent(this, MainActivity::class.java).putExtra(MainActivity.EXTRA_SCREEN, "consent").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (e: RuntimeException) {
            // the system did not let the service start the activity: the home page of the app asks the same
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        button?.reposition()
        panelLift = 0
        relayoutPanel()
    }

    override fun onUnbind(intent: Intent?): Boolean {
        connected = false
        instance = null
        main.removeCallbacksAndMessages(null)
        settings.prefs().unregisterOnSharedPreferenceChangeListener(prefsListener)
        hidePanel()
        removeQuietly(overlay)
        button?.detach()
        worker.shutdownNow()
        return super.onUnbind(intent)
    }

    override fun onInterrupt() {}

    /**
     * The overlay panel cannot take focus (it would steal it from LINE and stop the screen reading), so it never sees the back key.
     * The service sees key events instead: while the panel is open, back closes the panel and is not passed on to LINE.
     */
    override fun onKeyEvent(e: KeyEvent): Boolean {
        if (e.keyCode != KeyEvent.KEYCODE_BACK || !panelShown) return false
        if (e.action == KeyEvent.ACTION_UP) main.post { hidePanel() }
        return true // consume both the press and the release
    }

    // ---------------------------------------------------------------- events + scanning
    override fun onAccessibilityEvent(e: AccessibilityEvent) {
        if (!Consent.mayRead(settings.consent())) return // no agreement: not even the name of the app on screen is looked at
        val pkg = e.packageName ?: return
        if (packageName.contentEquals(pkg)) {
            // our own overlay windows are ignored (they would trigger scans in a loop), but one of our activities coming or going
            // changes what is on screen
            val cls = e.className
            if (e.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED && cls != null && cls.toString().endsWith("Activity")) scheduleScan()
            return
        }
        val chat = isChatApp(pkg)
        val t = e.eventType
        if (chat && t == AccessibilityEvent.TYPE_VIEW_SCROLLED && settings.labelsOn()) {
            overlay?.setLabels(ArrayList()) // stale labels would float away from their bubbles
        }
        if (!chat && t != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return // content noise from other apps
        scheduleScan()
        scheduleSettle()
    }

    private fun scheduleScan() {
        if (!scanQueued) {
            scanQueued = true
            main.postDelayed(scanRunnable, if (inDiscord) 350 else 120) // the whole tree of Discord is walked: not on every event
        }
    }

    /**
     * The layout of a chat can move without any event that says so: the keyboard coming or going (the list is moved by the new size of the window), a bubble
     * that animates. A scan made while that happens reads positions in the middle of the move and nothing asks for another one, so the labels stay where the
     * bubbles were. After a burst of events the screen is therefore read again when it has settled (about half a second and a bit over a second later; a new
     * event starts the wait again).
     */
    private val settleScans = arrayOf(Runnable { scan() }, Runnable { scan() })

    /**
     * While labels are on screen the bubbles are looked at again every 0.8 seconds (one lookup of the bubble texts, no reading of the whole screen): a
     * layout that moves without an event (the keyboard going away on a phone whose keyboard sends none) leaves the labels where the bubbles were, and
     * only this notices. When the texts or their bounds are not the ones the labels were made for, the screen is scanned again.
     */
    @Volatile private var lastSignature = 0
    private var verifying = false
    private val verifyRunnable = Runnable { verifyLayout() }

    private fun startVerify() {
        if (verifying) return
        verifying = true
        main.postDelayed(verifyRunnable, 800)
    }

    private fun verifyLayout() {
        if (!connected || !uiVisible || inDiscord || wordListOpen || !settings.labelsOn() || !Consent.mayRead(settings.consent())) {
            verifying = false // scan() starts the check again when labels are wanted
            return
        }
        val root = rootInActiveWindow
        if (root != null && isChatApp(root.packageName)) {
            val nodes = root.findAccessibilityNodeInfosByViewId(ID_TEXT)
            if (nodes != null && nodeSignature(nodes) != lastSignature) scheduleScan()
        }
        main.postDelayed(verifyRunnable, 800)
    }

    /** A number for the bubbles on screen (their texts and their own bounds): when it changes, the labels are out of place. */
    private fun nodeSignature(nodes: List<AccessibilityNodeInfo>): Int {
        var h = 17
        val r = Rect()
        for (n in nodes) {
            val tx = n.text
            if (!n.isVisibleToUser || tx == null || tx.isEmpty()) continue
            n.getBoundsInScreen(r)
            h = 31 * h + tx.toString().hashCode()
            h = 31 * h + r.left
            h = 31 * h + r.top
            h = 31 * h + r.right
            h = 31 * h + r.bottom
        }
        return h
    }

    private fun scheduleSettle() {
        for (r in settleScans) main.removeCallbacks(r)
        main.postDelayed(settleScans[0], 500)
        if (!inDiscord) main.postDelayed(settleScans[1], 1300) // the whole tree of Discord is walked: once is enough
    }

    /** A chat app the service works in: LINE, and Discord, X and WeChat when they are switched on (docs/DISCORD_PLAN.md). */
    private fun isChatApp(pkg: CharSequence?): Boolean =
        pkg != null && (MAIN_CHAT_PKG.contentEquals(pkg) || (DISCORD_PKG.contentEquals(pkg) && settings.discordOn()) || (X_PKG.contentEquals(pkg) && settings.xOn()) ||
            (WECHAT_PKG.contentEquals(pkg) && settings.wechatOn()))

    @Volatile private var inDiscord = false

    private fun scan() {
        if (!Consent.mayRead(settings.consent())) {
            // the answer was withdrawn (or never given): nothing is read, nothing stays on screen
            overlay?.setLabels(ArrayList())
            overlay?.setHighlight(null)
            if (panelShown) hidePanel()
            setUiVisible(false)
            return
        }
        val root = rootInActiveWindow
        val inChat = root != null && isChatApp(root.packageName)
        // an app without a view id for its text (Discord, X, WeChat): its tree is walked, there are no labels under the bubbles, only the panel. WeChat has no
        // rule of its own yet: like an unknown app, every Japanese leaf counts (the screen measurement of the developer page is there to find one)
        val discord = inChat && (DISCORD_PKG.contentEquals(root!!.packageName) || X_PKG.contentEquals(root.packageName) || WECHAT_PKG.contentEquals(root.packageName))
        // Discord has a known structure: no message body on a screen means no message. X has no rule yet (docs/X_PLAN.md): every Japanese leaf counts
        val strictApp = inChat && DISCORD_PKG.contentEquals(root!!.packageName)
        val xApp = inChat && X_PKG.contentEquals(root!!.packageName)
        inDiscord = discord
        setUiVisible(LabelVisibility.overlayVisible(inChat, wordListOpen))
        if (!inChat || wordListOpen) return
        val target = measureTarget
        if (target != null && target.contentEquals(root!!.packageName)) {
            measureTarget = null
            measureScreen(root, strictApp, xApp)
        }
        // labels off and panel closed: nothing to show, so do not read the screen at all (Discord never gets labels under the bubbles: only the panel)
        if ((discord || !settings.labelsOn()) && !panelShown && !probeRequested) {
            overlay?.setLabels(ArrayList())
            overlay?.setHighlight(null)
            return
        }
        startVerify()
        val st = settings.bubbleStyle()
        val probe = probeRequested && !discord
        val wantRects = (st.needsPositions() || probe) && !discord
        val raws = ArrayList<Raw>()
        if (discord) {
            val tree = ArrayList<ChatNodes.Node>()
            walk(root!!, 0, tree, IntArray(1))
            for (p in ChatNodes.select(tree, strictApp, xApp)) raws.add(Raw(p.text, Rect(p.left, p.top, p.right, p.bottom)))
        }
        val nodes = if (discord) null else root!!.findAccessibilityNodeInfosByViewId(ID_TEXT)
        if (nodes != null) lastSignature = nodeSignature(nodes)
        if (nodes != null) {
            for (n in nodes) {
                val t = n.text
                if (!n.isVisibleToUser || t == null || t.isEmpty()) continue
                val r = Rect()
                n.getBoundsInScreen(r)
                if (r.isEmpty) continue
                var b = r
                val p = n.parent // the balloon, so the label sits under the whole bubble
                if (p != null) {
                    val pb = Rect()
                    p.getBoundsInScreen(pb)
                    if (pb.contains(r)) b = pb
                }
                val raw = Raw(t.toString(), b)
                if (wantRects) raw.chars = charRects(n, raw.text, r)
                raws.add(raw)
            }
        }
        raws.sortBy { it.bounds.top }
        val my = ++gen
        val labelsOn = settings.labelsOn() && !discord
        val showMine = settings.showMine()
        val sw = resources.displayMetrics.widthPixels
        worker.execute { compute(raws, my, labelsOn, showMine, sw, st, probe, discord) }
    }

    /**
     * The screen measurement of the developer page: the whole tree is read once and timed, then what the service would read from it (LINE: the bubbles of
     * its view id; the others: ChatNodes.select). The result waits in [lastMeasure] for the page.
     */
    private fun measureScreen(root: AccessibilityNodeInfo, strict: Boolean, xApp: Boolean) {
        val t0 = System.nanoTime()
        val tree = ArrayList<ChatNodes.Node>()
        walk(root, 0, tree, IntArray(1))
        val t1 = System.nanoTime()
        val pkg = root.packageName.toString()
        val picked = if (MAIN_CHAT_PKG == pkg) {
            root.findAccessibilityNodeInfosByViewId(ID_TEXT)?.count { it.isVisibleToUser && !it.text.isNullOrEmpty() } ?: 0
        } else {
            ChatNodes.select(tree, strict, xApp).size
        }
        val t2 = System.nanoTime()
        lastMeasure = ChatNodes.measure(pkg, tree, (t1 - t0) / 1_000_000, (t2 - t1) / 1_000_000, picked, strict, xApp)
    }

    /** Every visible node of the tree, for an app with no view id for its messages (at most 2500 nodes, 60 levels deep). */
    private fun walk(n: AccessibilityNodeInfo, depth: Int, out: MutableList<ChatNodes.Node>, count: IntArray, parent: String? = null, grand: String? = null) {
        if (count[0] >= 2500 || depth > 60 || !n.isVisibleToUser) return
        count[0]++
        val r = Rect()
        n.getBoundsInScreen(r)
        out.add(ChatNodes.Node(n.text?.toString(), n.contentDescription?.toString(), n.className?.toString(), n.isEditable, n.childCount == 0, depth, r.left, r.top, r.right, r.bottom, parent, grand, n.viewIdResourceName))
        val me = n.className?.toString()
        for (i in 0 until n.childCount) {
            val c = n.getChild(i) ?: continue
            walk(c, depth + 1, out, count, me, parent)
        }
    }

    private fun compute(raws: List<Raw>, my: Int, labelsOn: Boolean, showMine: Boolean, sw: Int, st: BubbleStyle, probe: Boolean, discord: Boolean = false) {
        if (!Furigana.isReady()) return
        val keys = BubbleItem.keys(raws.map { it.text })
        val items = ArrayList<BubbleItem>()
        val labels = ArrayList<BubbleArt.Item>()
        var probeTotal = 0
        var probeOk = 0
        for (i in raws.indices) {
            val r = raws[i]
            val mine = !discord && (sw - r.bounds.right) < r.bounds.left // right-aligned bubbles are my own (heuristic; Discord lines all start at the left)
            var ws = cache.get(r.text)
            if (ws == null) {
                ws = Furigana.analyze(r.text)
                cache.put(r.text, ws)
            }
            val item = BubbleItem(keys[i], r.text, mine, r.bounds.left, r.bounds.top, r.bounds.right, r.bounds.bottom, ws)
            items.add(item)
            // readings above the words wherever the bubble gave positions (a bubble cut off by the screen edge still gets them for its visible words)
            val marks = if (r.chars == null) ArrayList() else CharMarks.build(ws, r.chars)
            if (probe && item.hasFurigana()) {
                probeTotal++
                if (marks.isNotEmpty()) probeOk++
            }
            if (labelsOn && item.hasFurigana() && (!mine || showMine)) {
                val lines = if (st.hybrid && marks.isNotEmpty()) CharMarks.lineCount(r.chars, r.text.length) else 1 // only the hybrid looks at it
                val kind = st.kindFor(marks.isNotEmpty(), lines)
                val art = BubbleArt.forKind(kind, r.bounds, mine, item.label, if (kind == BubbleStyle.COVER) Furigana.rubySegments(ws) else null, marks)
                if (art != null) labels.add(art) // null (NONE): the chosen mode cannot be drawn for this bubble, so nothing is drawn
            }
        }
        val fTotal = probeTotal
        val fOk = probeOk
        main.post {
            if (probe && fTotal > 0) {
                probeRequested = false
                settings.setProbe(fTotal, fOk, System.currentTimeMillis())
            }
            val now = settings.bubbleStyle()
            if (now.mode != st.mode || now.hybrid != st.hybrid) {
                scheduleScan() // the mode was changed while this was being computed: never draw the old mode
            } else {
                // The panel lists the bubbles that get a furigana label (their keys were computed from ALL visible texts above). With
                // 「내가 보낸 말풍선에도 표시」 off, the bubbles I sent are left out of the panel too, in the bubble tab and the word tab.
                val panelItems = BubbleItem.listable(items).filter { !it.mine || showMine }
                applyScan(my, panelItems, labels)
            }
        }
    }

    /** Asks the bubble's text node for the rectangle of every character (cached by text and position). Null when it cannot. */
    private fun charRects(n: AccessibilityNodeInfo, text: String, textBounds: Rect): Array<FloatArray?>? {
        val key = text.length.toString() + ":" + text.hashCode() + "@" + textBounds.flattenToString()
        val cached = charCache.get(key)
        if (cached != null) return cached
        var out: Array<FloatArray?>? = null
        try {
            val avail = n.availableExtraData
            if (avail != null && avail.contains(AccessibilityNodeInfo.EXTRA_DATA_TEXT_CHARACTER_LOCATION_KEY)) {
                val args = Bundle()
                args.putInt(AccessibilityNodeInfo.EXTRA_DATA_TEXT_CHARACTER_LOCATION_ARG_START_INDEX, 0)
                args.putInt(AccessibilityNodeInfo.EXTRA_DATA_TEXT_CHARACTER_LOCATION_ARG_LENGTH, minOf(text.length, 600))
                if (n.refreshWithExtraData(AccessibilityNodeInfo.EXTRA_DATA_TEXT_CHARACTER_LOCATION_KEY, args)) {
                    @Suppress("DEPRECATION")
                    val arr = n.extras.getParcelableArray(AccessibilityNodeInfo.EXTRA_DATA_TEXT_CHARACTER_LOCATION_KEY)
                    if (arr != null) {
                        val o = arrayOfNulls<FloatArray>(text.length)
                        for (i in 0 until minOf(arr.size, o.size)) {
                            val rc = arr[i]
                            if (rc is RectF) o[i] = floatArrayOf(rc.left, rc.top, rc.right, rc.bottom)
                        }
                        out = o
                    }
                }
            }
        } catch (e: RuntimeException) {
            out = null // a node that went away or refuses: treated as "no positions"
        }
        if (out != null) charCache.put(key, out) // a failure is not remembered: the next scan asks again
        return out
    }

    private fun applyScan(my: Int, items: List<BubbleItem>, labels: List<BubbleArt.Item>) {
        if (my != gen || !uiVisible) return
        state.update(items)
        overlay?.setLabels(if (settings.labelsOn()) labels else ArrayList())
        updateHighlight()
        if (panelShown) renderPanel()
    }

    private fun updateHighlight() {
        val sel = state.framed() // the pinned bubble of the word tab; none in the bubble tab
        if (panelShown && sel != null) overlay?.setHighlight(Rect(sel.left, sel.top, sel.right, sel.bottom)) else overlay?.setHighlight(null)
    }

    private fun applyLabelsSetting() {
        val on = settings.labelsOn()
        button?.setOn(on)
        if (!on) overlay?.setLabels(ArrayList())
        if (panelShown) renderPanel()
        scheduleScan()
    }

    // ---------------------------------------------------------------- windows
    private fun setUiVisible(v: Boolean) {
        if (uiVisible == v) return
        uiVisible = v
        overlay?.visibility = if (v) View.VISIBLE else View.GONE
        button?.setVisible(v)
        if (!v) {
            overlay?.setLabels(ArrayList())
            overlay?.setHighlight(null)
            hidePanel()
        }
    }

    private fun showPanel() {
        if (panelShown) return
        state.clearSelection()
        val p = PanelView(this, this)
        panel = p
        try {
            wm.addView(p, panelParams())
        } catch (ex: RuntimeException) {
            panel = null
            return
        }
        panelShown = true
        button?.bringToFront() // keep the button reachable above the panel
        renderPanel()
        scheduleScan()
    }

    private fun hidePanel() {
        main.removeCallbacks(hideSnack)
        removeQuietly(panel)
        panel = null
        panelShown = false
        state.clearSelection()
        overlay?.setHighlight(null)
    }

    private fun renderPanel() {
        val p = panel ?: return
        val cards = HashMap<String, List<WordCard>>()
        for (b in state.items()) {
            val cs = cardCache.get(cardKey(b))
            if (cs == null) {
                if (state.tab() == PanelState.Tab.WORDS) ensureCards(b) // looked up in the background; the panel is drawn again when it arrives
            } else {
                cards[b.key] = cs
            }
        }
        p.render(state, settings.labelsOn(), settings.panelTall(), cards)
        updateHighlight()
    }

    /** The key of the resolved cards of a bubble: with the language of the meanings, so cards that were looked up in another language are not shown again. */
    private fun cardKey(b: BubbleItem): String = b.key + "\u0000" + b.text + "\u0000" + Services.glossVersion

    private fun ensureCards(item: BubbleItem) {
        val ck = cardKey(item)
        if (cardCache.get(ck) != null || !loadingCards.add(ck)) return
        Services.IO.execute {
            var cards = item.baseCards
            val d = Services.dictionary
            if (d != null) {
                try {
                    cards = d.resolve(cards)
                } catch (ignored: RuntimeException) {
                    // keep the cards without meanings
                }
            }
            val res = cards
            main.post {
                loadingCards.remove(ck)
                cardCache.put(ck, res)
                renderPanel()
            }
        }
    }

    private fun removeQuietly(v: View?) {
        if (v == null) return
        try {
            wm.removeView(v)
        } catch (ignored: RuntimeException) {
            // not attached
        }
    }

    private fun overlayParams(): WindowManager.LayoutParams {
        val p = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        )
        p.gravity = Gravity.TOP or Gravity.START
        p.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
        return p
    }

    /** Height of the area the panel may use: the screen minus the system bars. */
    private fun panelAvailableHeight(): Int {
        val m = wm.currentWindowMetrics
        val bars = m.windowInsets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
        return maxOf(1, m.bounds.height() - bars.top - bars.bottom)
    }

    private fun panelHeight(tall: Boolean): Int = (panelAvailableHeight() * (if (tall) 0.82 else 0.52)).toInt()

    private fun panelParams(): WindowManager.LayoutParams {
        val p = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT, panelHeight(settings.panelTall()),
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE, PixelFormat.TRANSLUCENT
        )
        p.gravity = Gravity.BOTTOM
        p.y = panelLift // 0 when the system keeps the window clear of the navigation bar, see onNavInset
        // keep the window out of the navigation bar so back/home stay reachable (docs/PLAN.md 4.6.4)
        p.setFitInsetsTypes(WindowInsets.Type.navigationBars())
        return p
    }

    private fun relayoutPanel() {
        val p = panel
        if (panelShown && p != null) {
            try {
                wm.updateViewLayout(p, panelParams())
            } catch (ignored: RuntimeException) {
                // window is going away
            }
        }
    }

    // ---------------------------------------------------------------- ButtonController.Listener
    override fun onTap() {
        if (panelShown) hidePanel() else showPanel()
    }

    override fun onLongPress() {
        val on = !settings.labelsOn()
        settings.setLabelsOn(on)
        applyLabelsSetting()
        TrViews.toast(this, if (on) "후리가나 켜짐" else "후리가나 꺼짐 (오버레이 패널은 그대로 쓸 수 있어요)", Toast.LENGTH_SHORT).show()
    }

    // ---------------------------------------------------------------- PanelView.Host
    override fun onClose() = hidePanel()

    override fun onOpenApp() {
        hidePanel()
        try {
            val i = Intent(this, MainActivity::class.java)
            i.putExtra(MainActivity.EXTRA_SCREEN, "home>words")
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            startActivity(i)
        } catch (e: RuntimeException) {
            TrViews.toast(this, "앱을 열 수 없습니다. 홈 화면의 yomerune 아이콘으로 열어 주세요.", Toast.LENGTH_LONG).show()
        }
    }

    override fun onLabelsToggled(on: Boolean) {
        settings.setLabelsOn(on)
        applyLabelsSetting()
    }

    override fun onSwipe(dy: Float, vy: Float) {
        if (!panelShown || panel == null) return
        val tall = settings.panelTall()
        val halfH = panelHeight(false).toFloat()
        val fullH = panelHeight(true).toFloat()
        val start = if (tall) SheetState.Level.FULL else SheetState.Level.HALF
        val now = SheetState.dragHeight(SheetState.heightOf(start, halfH, fullH), dy, fullH)
        val end = SheetState.settle(start, now, halfH, fullH, vy)
        if (end == SheetState.Level.CLOSED) {
            hidePanel()
            return
        }
        settings.setPanelTall(end == SheetState.Level.FULL)
        relayoutPanel()
        renderPanel()
    }

    override fun onNavInset(px: Int) {
        // The panel normally sits above the navigation bar already. If the system still lets it overlap (the view sees an inset),
        // lift the window by that amount once. A later zero is ignored on purpose: after lifting, the view sees none.
        if (px > 0 && px != panelLift) {
            panelLift = px
            main.post { relayoutPanel() }
        }
    }

    override fun onSelect(key: String) {
        if (state.select(key)) renderPanel() // the word tab opens scrolled to that bubble
    }

    override fun onCurrent(key: String) {
        state.setCurrent(key) // only the red frame follows: the panel itself is not rebuilt while scrolling
        updateHighlight()
    }

    override fun onTab(tab: PanelState.Tab) {
        state.showTab(tab)
        renderPanel()
    }

    override fun onStar(bubble: BubbleItem, card: WordCard) {
        Services.toggle(bubble, card, Services.Done<Services.StarResult> { res, error ->
            val p = panel
            if (p != null) {
                main.removeCallbacks(hideSnack)
                if (error != null || res == null) {
                    p.showSnack("저장하지 못했습니다: " + error?.message, false)
                } else if (res.kind == Services.StarResult.WORD_REMOVED) {
                    lastUndo = res.snapshot
                    p.showSnack("‘" + card.baseForm + "’ 저장 해제됨", true)
                } else if (res.kind == Services.StarResult.EXAMPLE_REMOVED) {
                    lastUndo = res.snapshot
                    p.showSnack("‘" + card.baseForm + "’ 이 예문을 뺐습니다", true)
                } else if (res.kind == Services.StarResult.ADDED) {
                    lastUndo = null
                    p.showSnack("예문을 추가했습니다 · " + card.baseForm + " (예문 " + res.examples + "개)", false)
                } else {
                    lastUndo = null
                    p.showSnack("저장했습니다 · " + card.baseForm + "(" + card.baseReading + ")", false)
                }
                main.postDelayed(hideSnack, 5000)
                p.invalidateWords()
                renderPanel()
            }
        })
    }

    override fun onUndo() {
        val snap = lastUndo ?: return
        lastUndo = null
        Services.undo(snap, Services.Done<Void> { _, _ ->
            val p = panel
            if (p != null) {
                main.removeCallbacks(hideSnack)
                p.hideSnack()
                p.invalidateWords()
                renderPanel()
            }
        })
    }

    companion object {
        const val MAIN_CHAT_PKG = "jp.naver.line.android"
        const val ID_TEXT = "$MAIN_CHAT_PKG:id/chat_ui_message_text"
        const val DISCORD_PKG = "com.discord"
        const val X_PKG = "com.twitter.android" // the package of X (Twitter)
        const val WECHAT_PKG = "com.tencent.mm"

        /**
         * The screen measurement of the developer page: the package to measure (the next scan of that app, when it is switched on, measures it and clears
         * this), and the last result. It replaces the structure dump of the Discord settings (docs/DISCORD_PLAN.md 5).
         */
        @JvmField @Volatile var measureTarget: String? = null
        @JvmField @Volatile var lastMeasure: ChatNodes.Measure? = null

        /** Asks the running service for a scan now (the measurement asked while the app to measure is already on screen behind the page is not waited for). */
        @JvmStatic
        fun scanSoon() {
            val s = instance
            s?.main?.post { s.scheduleScan() }
        }

        @JvmField @Volatile var connected = false

        /** True while the word list sheet is on screen: the 말풍선 패널, the selection frame and the overlay button stay hidden. */
        @Volatile private var wordListOpen = false
        private var openScreens = 0
        @Volatile private var instance: YomeruneService? = null

        /** Set by the settings screen: the next scan of a LINE chat records whether character positions are available. */
        @Volatile private var probeRequested = false

        @JvmStatic
        fun requestProbe() {
            probeRequested = true
            val s = instance
            s?.main?.post { s.scheduleScan() }
        }

        /** Called by the settings screen. */
        @JvmStatic
        fun resetButtonPosition() {
            val s = instance
            if (s != null && s.button != null) s.main.post { s.button?.resetPosition() }
        }

        /**
         * Called by the app's screens (MainActivity, QuizActivity) on onStart/onStop. Hides (or restores) the service's windows right away instead of waiting for an
         * accessibility event, because the service ignores events from its own package.
         */
        @JvmStatic
        fun setWordListOpen(open: Boolean) {
            // the word list and the quiz overlap while one starts and the other stops, so count them instead of keeping a flag
            synchronized(YomeruneService::class.java) {
                openScreens = maxOf(0, openScreens + (if (open) 1 else -1))
                wordListOpen = openScreens > 0
            }
            val s = instance
            s?.main?.post { if (open) s.setUiVisible(false) else s.scheduleScan() }
        }
    }
}
