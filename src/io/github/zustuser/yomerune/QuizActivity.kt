package io.github.zustuser.yomerune

import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.delay

/**
 * The in-app quiz (docs/PLAN.md 4.8, 4.18), in Jetpack Compose: front = the newest example with the saved word in brackets. Two ways to take it
 * over ONE session (the same queue, progress and undo): flash cards (the card is turned, three grades schedule the next review, see [Scheduler])
 * and typing the word (right = 알았음 and on to the next card at once; the furigana and, in the romaji way, the romaji are a help that makes the
 * card count as not known). The card is swiped: left = 다시 보지 않기 (flash cards) / 몰랐음 (typing), right = undo.
 */
class QuizActivity : ComponentActivity() {
    private class Loaded(val vocab: SavedStore.Vocab, val examples: List<SavedStore.Example>)

    /** What a session is made of: what is left for today, or a bonus session of [Scheduler.MORE_CARDS] new cards / reviews that are not due yet. */
    private enum class Kind { TODAY, NEW_MORE, REVIEW_AHEAD }

    private lateinit var settings: Settings
    private lateinit var opts: AnkiOptions
    private var today = 0
    private var deckOpts = DeckOptions()
    private var fsrsCfg = Fsrs.Config.DEFAULT
    private var session: Scheduler.Session? = null
    private val loaded = HashMap<Long, Loaded>()
    private var trVersion = 0
    private var excluded: Set<Long> = emptySet()

    // What the screen shows. The session is a plain object, so every change of it bumps `rev` to make the screen read it again.
    private var rev by mutableIntStateOf(0)
    private var loading by mutableStateOf(true)
    private var revealed by mutableStateOf(false)
    private var endText by mutableStateOf("")
    private var endLeft by mutableIntStateOf(0) // the cards that are still left for today when a session ends
    private var endNext by mutableIntStateOf(0) // the size of the session that "이어서 풀기" starts
    private var endMore by mutableIntStateOf(0) // the cards that "새 카드 더 하기" would ask (0: no button)
    private var endAhead by mutableIntStateOf(0) // the cards that "복습 미리 더 하기" would ask (0: no button)
    private var mode by mutableIntStateOf(MODE_FLASH)
    private var tOpts by mutableStateOf(TypingOptions())
    private var furi by mutableStateOf(false)
    private var hinted by mutableStateOf(false)
    private var finished by mutableStateOf(false)
    private var typed by mutableStateOf(TextFieldValue(""))
    private var answerOf by mutableStateOf<Long?>(null) // after "몰랐음" in the typing way: the card whose answer is shown
    private var swiped by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        AppTheme.apply(this)
        setTheme(AppTheme.plainTheme(this))
        super.onCreate(savedInstanceState)
        settings = Settings(this)
        opts = settings.exportOptions() // the front follows the same choices as the Anki export
        mode = settings.quizMode()
        tOpts = settings.typingOptions() // what is typed (as it stands / reading / romaji) is the same setting as in the typing practice
        swiped = settings.quizSwiped()
        title = Tr.t("퀴즈")
        trVersion = Tr.version()
        setContent { QuizScreen() }
        Engine.ensureStorage(this, Services.Done<Void> { _, error ->
            if (error != null) {
                TrViews.toast(this, "저장소를 열지 못했습니다: " + error.message, Toast.LENGTH_LONG).show()
                finish()
            } else {
                start()
            }
        })
    }

    override fun onResume() {
        super.onResume()
        if (trVersion != Tr.version()) recreate() // the language was changed
        else newDayReload()
    }

    /**
     * The study day moved on while the quiz stayed open (left in the background over the start of a day, 4:00 by default): the session of the old day is
     * not answered any more, the quiz of the new day is loaded instead. Before, the answers went on being stored under the old day, so the new day counted
     * no new card as started and coming back to the quiz gave all of the day's new cards again. True when it reloaded.
     */
    private fun newDayReload(): Boolean {
        if (session == null || loading) return false
        if (Scheduler.today(deckOpts) == today) return false
        toast("날짜가 바뀌어 오늘의 퀴즈를 새로 불러왔습니다")
        start()
        return true
    }

    override fun onStart() {
        super.onStart()
        YomeruneService.setWordListOpen(true) // one of our screens is on screen: keep the overlay windows away
    }

    override fun onStop() {
        super.onStop()
        YomeruneService.setWordListOpen(false)
    }

    // ---------------------------------------------------------------- session
    private fun start(kind: Kind = Kind.TODAY) {
        val s = Services.saved!!
        val deck = settings.deckOptions()
        today = Scheduler.today(deck)
        deckOpts = deck
        fsrsCfg = settings.fsrsConfig()
        excluded = settings.quizExcluded()
        loading = true
        Services.IO.execute {
            val reviews = s.reviews()
            val data = HashMap<Long, Loaded>()
            // a card can be asked when its word and an example are there
            fun load(c: Scheduler.Card): Boolean {
                val v = s.vocab(c.vocabId)
                val ex = s.examples(c.vocabId)
                if (v == null || ex.isEmpty()) return false
                data[c.vocabId] = Loaded(v, ex)
                return true
            }
            val usable = if (kind == Kind.TODAY) {
                // reviews() gives only words that can be asked; load() only guards against a word deleted in the meantime
                Scheduler.queue(reviews, today, deck, 0, settings.newCardsUsed(s, today), s.reviewedCardsOn(today), excluded).filter { load(it) }
            } else {
                // a bonus session: the next cards of its kind, whatever today allows; a card that cannot be asked is passed over, so the number is real
                val next = if (kind == Kind.NEW_MORE) Scheduler.freshOrdered(reviews, today, deck, excluded) else Scheduler.aheadOrdered(reviews, today, excluded)
                val out = ArrayList<Scheduler.Card>()
                for (c in next) {
                    if (out.size >= Scheduler.MORE_CARDS) break
                    if (load(c)) out.add(c)
                }
                out
            }
            runOnUiThread {
                loaded.clear()
                loaded.putAll(data)
                session = Scheduler.Session(usable, deck.retryGap, fsrsCfg)
                shown()
            }
        }
    }

    /** The card in front is a new one (or the session changed): nothing turned, nothing typed, furigana off (it starts off on every card). */
    private fun cardReset() {
        revealed = false
        furi = false
        hinted = false
        finished = false
        answerOf = null
        typed = TextFieldValue("")
    }

    /** The session changed: show the current card, or the end screen. */
    private fun shown() {
        val sess = session ?: return
        cardReset()
        loading = false
        rev++
        if (sess.finished()) loadEnd(sess)
    }

    /** Grades the current card and stores the review; the screen is not touched (see [shown]). */
    private fun applyGrade(grade: Int): Scheduler.Card? {
        if (newDayReload()) return null // an answer is never stored under a day that is over
        val sess = session ?: return null
        if (sess.finished()) return null
        val c = sess.answer(grade, today)
        val saved = c.state.copy()
        Services.IO.execute {
            try {
                Services.saved!!.saveReview(c.vocabId, saved, today, grade)
            } catch (e: RuntimeException) {
                toast("진도를 저장하지 못했습니다: " + e.message)
            }
        }
        return c
    }

    private fun grade(grade: Int) {
        if (!revealed) return
        if (applyGrade(grade) != null) shown()
    }

    /** Swiped to the left in the flash cards: the word is left out of the quiz for good (the word and its examples stay). */
    private fun never() {
        if (newDayReload()) return
        val sess = session ?: return
        if (sess.finished()) return
        val wasNew = Scheduler.isNew(sess.current()!!.state)
        val c = sess.drop()
        excluded = excluded + c.vocabId
        settings.setQuizExcluded(excluded)
        // a new card left out today is one of today's new cards: another one must not take its place when the quiz is opened again
        if (wasNew) settings.setDroppedNew(today, settings.droppedNew(today) + c.vocabId)
        toast("이 단어를 퀴즈에서 뺐습니다 · 단어장 설정에서 다시 쓸 수 있습니다")
        shown()
    }

    /** Swiped to the left in the typing way: not known; the answer is shown, then the next card. */
    private fun notKnown() {
        val c = applyGrade(Scheduler.AGAIN) ?: return
        shown()
        answerOf = c.vocabId
    }

    private fun undo() {
        val sess = session ?: return
        if (!sess.canUndo()) return
        val wasDrop = sess.nextUndoIsDrop()
        val c = sess.undo()
        if (wasDrop) {
            excluded = excluded - c.vocabId // nothing was stored for it but the list of words left out
            settings.setQuizExcluded(excluded)
            settings.setDroppedNew(today, settings.droppedNew(today) - c.vocabId)
        } else {
            val previous = c.state.copy()
            Services.IO.execute {
                try {
                    Services.saved!!.undoReview(c.vocabId, previous, today)
                } catch (e: RuntimeException) {
                    toast("되돌리지 못했습니다: " + e.message)
                }
            }
        }
        shown()
    }

    private fun switchMode(m: Int) {
        mode = m
        settings.setQuizMode(m)
        cardReset()
        rev++
    }

    private fun setTypedWay(way: Int) {
        if (way == tOpts.mode) return
        val n = tOpts.copy()
        n.mode = way
        settings.setTypingOptions(n)
        tOpts = n
        typed = TextFieldValue("")
        finished = false
    }

    private fun markSwiped() {
        if (!swiped) {
            swiped = true
            settings.setQuizSwiped(true)
        }
    }

    private fun toast(msg: String) = runOnUiThread { TrViews.toast(this, msg, Toast.LENGTH_LONG).show() }

    /** How many of the first cards of [cands] can be asked, up to the size of a bonus session (a word without an example is passed over). */
    private fun usableCount(s: SavedStore, cands: List<Scheduler.Card>): Int {
        var n = 0
        for (c in cands) {
            if (n >= Scheduler.MORE_CARDS) break
            if (s.vocab(c.vocabId) != null && s.examples(c.vocabId).isNotEmpty()) n++
        }
        return n
    }

    private fun loadEnd(sess: Scheduler.Session) {
        Services.IO.execute {
            val saved = Services.saved!!
            val r = saved.reviewedOn(today)
            var tomorrow = 0
            var fresh = 0
            val reviews = saved.reviews()
            for (c in reviews) {
                if (excluded.contains(c.vocabId)) continue
                if (Scheduler.isNew(c.state)) fresh++ else if (c.state.dueDay == today + 1) tomorrow++
            }
            // a session holds at most "한 번에 풀 카드 수": reviews that are still due (also those left over from yesterday) are not "done"
            val left = Scheduler.leftToday(reviews, today, deckOpts, 0, settings.newCardsUsed(saved, today), saved.reviewedCardsOn(today), excluded)
            val more = usableCount(saved, Scheduler.freshOrdered(reviews, today, deckOpts, excluded))
            val ahead = usableCount(saved, Scheduler.aheadOrdered(reviews, today, excluded))
            val head = if (left > 0) "이번 세션을 마쳤습니다!" else if (sess.total() == 0) "오늘 복습할 카드가 없습니다." else "수고하셨습니다!"
            val state = if (left > 0) "오늘 아직 ${left}장이 남아 있습니다\n" else if (sess.total() > 0) "오늘 분량을 모두 끝냈습니다\n" else ""
            val text = "$head\n\n${state}오늘 복습 ${r[0]}번 · 알았음 ${r[1]}번\n내일 복습 예정 ${tomorrow}장 · 아직 안 본 새 카드 ${fresh}장"
            runOnUiThread {
                endLeft = left
                endNext = if (deckOpts.cap > 0) minOf(left, deckOpts.cap) else left
                endMore = more
                endAhead = ahead
                endText = Tr.t(text)
            }
        }
    }

    // ---------------------------------------------------------------- screen
    @Composable
    private fun QuizScreen() {
        @Suppress("UNUSED_VARIABLE") val subscribe = rev
        val sess = session
        Column(Modifier.fillMaxSize().background(Color(AppTheme.BG)).systemBarsPadding()) {
            TopBar(sess)
            val answer = answerOf
            when {
                loading || sess == null -> Box(Modifier.weight(1f).fillMaxWidth())
                answer != null -> AnswerArea(answer, Modifier.weight(1f))
                sess.finished() -> EndBox(sess, Modifier.weight(1f))
                else -> CardArea(sess, Modifier.weight(1f))
            }
        }
    }

    @Composable
    private fun TopBar(sess: Scheduler.Session?) {
        // the session is a plain object: these functions only redraw when they read `rev` themselves (their arguments do not change, so Compose
        // would skip them and keep showing the card that is gone)
        @Suppress("UNUSED_VARIABLE") val subscribe = rev
        // the cards still to come: new ones to learn / ones to review (the card on screen is counted until it is answered)
        val progress = when {
            sess == null -> ""
            sess.total() == 0 -> Tr.t("퀴즈")
            else -> "${sess.remainingNew()}/${sess.remainingReview()}"
        }
        Row(
            Modifier.fillMaxWidth().background(Color(AppTheme.CARD)).padding(start = 6.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TextButton(onClick = { finish() }) { Text("✕", fontSize = 20.sp, color = Color(AppTheme.INK)) }
            Text(progress, Modifier.weight(1f), fontSize = 15.sp, fontWeight = FontWeight.Bold, color = Color(AppTheme.INK))
            // the way of the quiz: a word and two dots (one over the other) that say there are two; a tap turns to the other one
            Row(
                Modifier.clickable { switchMode(if (mode == MODE_TYPE) MODE_FLASH else MODE_TYPE) }.padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TText(if (mode == MODE_TYPE) "입력" else "플래시", 17f, Ui.ink, bold = true)
                Spacer(Modifier.width(8.dp))
                Box(Modifier.offset(y = 4.dp)) { ModeDots(second = mode == MODE_TYPE) }
            }
        }
    }

    /** What has to be typed for a card: the word as it stands in the sentence, its reading or the romaji (the way chosen in the card). */
    private fun wordBuild(front: SavedStore.Example): TypingEngine.Build {
        val rd = if (front.surfaceReading.isNotEmpty() && front.surfaceReading != front.surface) front.surfaceReading else ""
        return TypingEngine.build(front.surface, listOf(arrayOf(front.surface, rd)), tOpts)
    }

    @Composable
    private fun CardArea(sess: Scheduler.Session, modifier: Modifier) {
        // the session is a plain object: these functions only redraw when they read `rev` themselves (their arguments do not change, so Compose
        // would skip them and keep showing the card that is gone)
        @Suppress("UNUSED_VARIABLE") val subscribe = rev
        val l = loaded[sess.current()!!.vocabId] ?: return
        val front = CardFormat.latest(l.examples) ?: return
        val build = if (mode == MODE_TYPE) wordBuild(front) else null
        if (build != null && build.target.isNotEmpty()) TypeArea(sess, l, front, build, modifier) else FlashArea(sess, l, front, modifier)
    }

    // ---------------------------------------------------------------- flash cards
    @Composable
    private fun FlashArea(sess: Scheduler.Session, l: Loaded, front: SavedStore.Example, modifier: Modifier) {
        Column(modifier) {
            // a new card starts at the top again: the scroll state belongs to the card
            key(rev) {
                val scroll = rememberScrollState()
                SwipeCard(
                    leftLabel = "다시 보지 않기", onLeft = { never() },
                    rightLabel = "되돌리기", rightEnabled = sess.canUndo(), onRight = { undo() },
                    onSwipe = { markSwiped() },
                    modifier = Modifier.weight(1f).fillMaxWidth().padding(12.dp)
                ) {
                    Column(
                        // the width is the screen's (less the margin) whatever the length of the sentence is
                        Modifier.fillMaxSize().verticalScroll(scroll)
                            .background(Color(AppTheme.CARD), RoundedCornerShape(14.dp))
                            .border(BorderStroke(1.dp, Color(AppTheme.LINE)), RoundedCornerShape(14.dp))
                            .clickable(enabled = !revealed) { revealed = true }
                            .padding(16.dp)
                    ) {
                        FrontText(l, front, opts.front)
                        if (revealed) BackBox(l, front)
                    }
                }
            }
            if (!swiped) TText("← 다시 보지 않기 · 되돌리기 →", 11.5f, Ui.muted, modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp), align = TextAlign.Center)
            if (!revealed) {
                Button(
                    onClick = { revealed = true },
                    Modifier.fillMaxWidth().height(56.dp),
                    shape = RoundedCornerShape(0.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Color(AppTheme.ACCENT), contentColor = Color(AppTheme.ON_ACCENT))
                ) { Text(Tr.t("답 보기")) }
            } else {
                GradeRow(sess)
            }
        }
    }

    @Composable
    private fun FrontText(l: Loaded, front: SavedStore.Example, mode: Int) {
        val text = CardFormat.front(l.vocab, front, mode, opts.bracket)
        val from = CardFormat.start(front)
        val annotated = buildAnnotatedString {
            append(text)
            if (mode != CardFormat.FRONT_WORD && from >= 0) {
                val base = if (mode == CardFormat.FRONT_BOTH) l.vocab.baseForm.length + 1 else 0
                val a = base + from
                val e = minOf(text.length, a + front.surface.length + 2)
                addStyle(SpanStyle(color = Color(AppTheme.ACCENT), fontWeight = FontWeight.Bold), a, e)
            }
        }
        Text(annotated, fontSize = 24.sp, lineHeight = 30.sp, color = Color(AppTheme.INK))
    }

    @Composable
    private fun BackBox(l: Loaded, front: SavedStore.Example) {
        Column {
            HorizontalDivider(Modifier.padding(top = 14.dp, bottom = 12.dp), color = Color(AppTheme.LINE))
            Text(Tr.t(l.vocab.baseForm + "  【" + l.vocab.reading + "】"), Modifier.padding(top = 4.dp), fontSize = 22.sp, fontWeight = FontWeight.Bold, color = Color(AppTheme.INK))
            Text(Tr.t(Services.meaningOf(l.vocab)), Modifier.padding(top = 4.dp), fontSize = 15.sp, color = Color(AppTheme.MUTED))
            if (front.surface != l.vocab.baseForm) {
                Text(Tr.t("문장 속 형태: " + front.surface + " (" + front.surfaceReading + ")"), Modifier.padding(top = 4.dp), fontSize = 12.5.sp, color = Color(AppTheme.MUTED))
            }
            RubyLine(front)
            val others = CardFormat.others(l.examples, front, opts.others)
            if (others.isNotEmpty()) {
                var open by remember { mutableStateOf(false) }
                Text(
                    Tr.t("다른 예문 " + others.size + if (open) " ▴" else " ▾"),
                    Modifier.clickable { open = !open }.padding(top = 14.dp, bottom = 4.dp),
                    fontSize = 13.5.sp, fontWeight = FontWeight.Bold, color = Color(AppTheme.ACCENT)
                )
                if (open) for (e in others) RubyLine(e)
            }
        }
    }

    /** A sentence with ruby: the existing custom view, shown inside Compose. */
    @Composable
    private fun RubyLine(e: SavedStore.Example) {
        val from = CardFormat.start(e)
        AndroidView(
            factory = { ctx -> RubyView(ctx) },
            update = { v ->
                v.setTextSizeSp(17f)
                v.setContent(RubyJson.decode(e.rubyJson, e.sentence), from, if (from < 0) -1 else from + e.surface.length, true, e.sentence)
            },
            modifier = Modifier.fillMaxWidth().padding(top = 10.dp)
        )
    }

    @Composable
    private fun GradeRow(sess: Scheduler.Session) {
        val st = sess.current()!!.state
        val names = listOf("몰랐음", "애매함", "알았음")
        val colors = listOf(AppTheme.GRADE0, AppTheme.GRADE1, AppTheme.GRADE2)
        Row(Modifier.fillMaxWidth().height(64.dp), horizontalArrangement = Arrangement.spacedBy(0.dp)) {
            for (g in 0..2) {
                TextButton(
                    onClick = { grade(g) },
                    Modifier.weight(1f).height(64.dp),
                    shape = RoundedCornerShape(0.dp)
                ) {
                    Text(
                        Tr.t(names[g] + "\n" + Scheduler.intervalLabel(Scheduler.daysAfter(st, g, today, fsrsCfg, sess.current()!!.vocabId), deckOpts.retryGap, deckOpts.detail)),
                        color = Color(colors[g]), textAlign = TextAlign.Center
                    )
                }
            }
        }
    }

    // ---------------------------------------------------------------- typing the word
    private fun hintText(): String {
        val rom = tOpts.mode == TypingOptions.MODE_ROMAJI
        return if (furi) {
            if (rom) "후리가나·로마자를 본 카드는 맞게 입력해도 몰랐음 처리됩니다" else "후리가나를 본 카드는 맞게 입력해도 몰랐음 처리됩니다"
        } else {
            if (rom) "카드를 누르면 후리가나·로마자가 나옵니다 (보면 몰랐음 처리)" else "카드를 누르면 후리가나가 나옵니다 (보면 몰랐음 처리)"
        }
    }

    @Composable
    private fun TypeArea(sess: Scheduler.Session, l: Loaded, front: SavedStore.Example, build: TypingEngine.Build, modifier: Modifier) {
        val judge = remember(build, typed.text, tOpts) { TypingEngine.judge(build, typed.text, tOpts) }
        val focus = remember { FocusRequester() }
        LaunchedEffect(rev) { runCatching { focus.requestFocus() } }
        // typed right: a card that was helped (furigana, romaji) counts as not known; on to the next card at once (there is no time limit before)
        LaunchedEffect(judge.done, rev) {
            if (judge.done && !finished) {
                finished = true
                val helped = hinted || furi
                hinted = helped
                val mine = rev
                delay(if (helped) 1100 else 450)
                if (rev == mine && applyGrade(if (helped) Scheduler.AGAIN else Scheduler.GOOD) != null) shown()
            }
        }
        Column(modifier) {
            SwipeCard(
                leftLabel = "몰랐음", onLeft = { notKnown() },
                rightLabel = "되돌리기", rightEnabled = sess.canUndo(), onRight = { undo() },
                enabled = !finished, onSwipe = { markSwiped() },
                modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 12.dp)
            ) {
                Column(
                    Modifier.fillMaxWidth()
                        .background(Color(AppTheme.CARD), RoundedCornerShape(14.dp))
                        .border(BorderStroke(1.dp, Color(AppTheme.LINE)), RoundedCornerShape(14.dp))
                        .clickable(enabled = !finished && !furi) {
                            furi = true
                            hinted = true
                        }
                        .padding(start = 16.dp, end = 12.dp, top = 6.dp, bottom = 14.dp)
                ) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) { TypedWayMenu() }
                    Column(Modifier.padding(end = 4.dp)) {
                        if (furi) RubyFront(front) else FrontText(l, front, CardFormat.FRONT_SENTENCE)
                        if (furi && tOpts.mode == TypingOptions.MODE_ROMAJI) {
                            TText(
                                build.targetString(), 19f, Ui.accent, bold = true,
                                modifier = Modifier.fillMaxWidth().padding(top = 8.dp), align = TextAlign.Center
                            )
                        }
                        TText(hintText(), 12f, Ui.muted, modifier = Modifier.fillMaxWidth().padding(top = 14.dp), align = TextAlign.Center)
                    }
                }
            }
            if (!swiped) TText("← 몰랐음 · 되돌리기 →", 11.5f, Ui.muted, modifier = Modifier.fillMaxWidth().padding(top = 8.dp), align = TextAlign.Center)
            val ink = when {
                finished && hinted -> Ui.warn
                finished -> Color(AppTheme.GRADE2)
                judge.bad > 0 -> Ui.danger
                else -> Ui.ink
            }
            val line = if (finished || judge.bad > 0) ink else Ui.accent
            BasicTextField(
                value = typed,
                onValueChange = { if (!finished) typed = it },
                modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 30.dp).focusRequester(focus)
                    .drawBehind { drawLine(line, Offset(0f, size.height), Offset(size.width, size.height), strokeWidth = 2.5.dp.toPx()) },
                textStyle = TextStyle(color = ink, fontSize = 36.sp, fontWeight = FontWeight.Medium, textAlign = TextAlign.Center),
                singleLine = true,
                cursorBrush = SolidColor(Ui.accent),
                keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, imeAction = ImeAction.Done), // a corrected word would never match
                decorationBox = { inner ->
                    Box(Modifier.padding(vertical = 10.dp), contentAlignment = Alignment.Center) {
                        if (typed.text.isEmpty() && tOpts.mode == TypingOptions.MODE_ROMAJI) TText("romaji", 36f, Ui.muted.copy(alpha = 0.5f))
                        inner()
                    }
                }
            )
            if (finished) {
                if (hinted) {
                    TText("후리가나를 보고 입력해서 몰랐음으로 기록합니다", 13.5f, Ui.muted, modifier = Modifier.fillMaxWidth().padding(top = 10.dp), align = TextAlign.Center)
                } else {
                    TText("✓", 26f, Color(AppTheme.GRADE2), bold = true, modifier = Modifier.fillMaxWidth().padding(top = 10.dp), align = TextAlign.Center)
                }
            }
        }
    }

    /** The sentence with the furigana over it, the saved word in brackets (the card was tapped). */
    @Composable
    private fun RubyFront(front: SavedStore.Example) {
        val br = CardFormat.BRACKETS[opts.bracket]
        val segs = CardFormat.marked(front, br[0], br[1])
        val from = CardFormat.start(front)
        AndroidView(
            factory = { ctx -> RubyView(ctx) },
            update = { v ->
                v.setTextSizeSp(24f)
                v.setContent(segs, from, if (from < 0) -1 else from + br[0].length + front.surface.length + br[1].length, true, CardFormat.plain(segs))
            },
            modifier = Modifier.fillMaxWidth()
        )
    }

    /** What is typed (as it stands / reading / romaji): a small word with a thin arrow in the corner of the card; tapped, a light list opens. */
    @Composable
    private fun TypedWayMenu() {
        var open by remember { mutableStateOf(false) }
        val labels = listOf("원문", "읽기(히라가나)", "로마자")
        Box {
            Row(Modifier.clickable { open = true }.padding(start = 8.dp, top = 6.dp, bottom = 6.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                TText(labels[tOpts.mode], 13.5f, if (open) Ui.accent else Ui.muted, bold = true)
                Spacer(Modifier.width(6.dp))
                val c = if (open) Ui.accent else Ui.muted
                Canvas(Modifier.size(9.dp, 5.dp)) {
                    val w = 1.6.dp.toPx()
                    drawLine(c, Offset(0.5.dp.toPx(), 0.5.dp.toPx()), Offset(size.width / 2, size.height - 0.5.dp.toPx()), w, StrokeCap.Round)
                    drawLine(c, Offset(size.width / 2, size.height - 0.5.dp.toPx()), Offset(size.width - 0.5.dp.toPx(), 0.5.dp.toPx()), w, StrokeCap.Round)
                }
            }
            DropdownMenu(containerColor = Ui.card, expanded = open, onDismissRequest = { open = false }) {
                labels.forEachIndexed { i, label ->
                    DropdownMenuItem(
                        text = { TText(label, 14.5f, if (i == tOpts.mode) Ui.accent else Ui.ink, bold = i == tOpts.mode) },
                        onClick = {
                            open = false
                            setTypedWay(i)
                        }
                    )
                }
            }
        }
    }

    /** After "몰랐음" in the typing way: the answer of the card, then the next one. */
    @Composable
    private fun AnswerArea(vid: Long, modifier: Modifier) {
        // the session is a plain object: these functions only redraw when they read `rev` themselves (their arguments do not change, so Compose
        // would skip them and keep showing the card that is gone)
        @Suppress("UNUSED_VARIABLE") val subscribe = rev
        val l = loaded[vid] ?: return
        val front = CardFormat.latest(l.examples) ?: return
        Column(modifier.verticalScroll(rememberScrollState()).padding(12.dp)) {
            Column(
                Modifier.fillMaxWidth().background(Color(AppTheme.CARD), RoundedCornerShape(14.dp))
                    .border(BorderStroke(1.dp, Color(AppTheme.LINE)), RoundedCornerShape(14.dp)).padding(16.dp)
            ) {
                FrontText(l, front, CardFormat.FRONT_SENTENCE)
                BackBox(l, front)
            }
            TText("몰랐음으로 기록했습니다 · 같은 세션에서 다시 나옵니다", 12f, Ui.muted, modifier = Modifier.fillMaxWidth().padding(top = 12.dp), align = TextAlign.Center)
            Button(
                onClick = { answerOf = null },
                Modifier.fillMaxWidth().padding(top = 12.dp).height(52.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Color(AppTheme.ACCENT), contentColor = Color(AppTheme.ON_ACCENT))
            ) { Text(Tr.t("다음 →")) }
        }
    }

    @Composable
    private fun EndBox(sess: Scheduler.Session, modifier: Modifier) {
        Column(modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            Text(endText, Modifier.padding(16.dp), fontSize = 16.sp, lineHeight = 21.sp, textAlign = TextAlign.Center, color = Color(AppTheme.INK))
            if (endLeft > 0) Button(onClick = { start() }) { Text(Tr.t("이어서 풀기 (${endNext}장)")) }
            if (endMore > 0) Button(onClick = { start(Kind.NEW_MORE) }) { Text(Tr.t("새 카드 더 하기 (${endMore}개 카드)")) }
            if (endAhead > 0) Button(onClick = { start(Kind.REVIEW_AHEAD) }) { Text(Tr.t("복습 미리 더 하기 (${endAhead}개 카드)")) }
            TextButton(onClick = { finish() }) { Text(Tr.t("닫기")) }
        }
    }

    private companion object {
        const val MODE_FLASH = 0
        const val MODE_TYPE = 1
    }
}
