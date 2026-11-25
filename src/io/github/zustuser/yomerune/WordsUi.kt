package io.github.zustuser.yomerune

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private class WordsData(val rows: List<SavedStore.Vocab>, val sentences: SavedStore.SentenceHits = SavedStore.SentenceHits(emptyList(), 0))

/** How many found sentences the list shows (then "외 N개"). */
private const val SENTENCE_RESULTS = 30

/** A sentence with ruby: the existing custom view, shown inside Compose. */
@Composable
fun RubySentence(e: SavedStore.Example, rubyOn: Boolean, modifier: Modifier = Modifier, sizeSp: Float = 15f) {
    val from = CardFormat.start(e)
    RubyText(e.sentence, e.rubyJson, from, if (from < 0) -1 else from + e.surface.length, rubyOn, modifier, sizeSp)
}

/** A sentence with ruby, a part of it marked (from until to, or -1): the view that draws the example, the found sentence... */
@Composable
fun RubyText(text: String, rubyJson: String, from: Int, to: Int, rubyOn: Boolean, modifier: Modifier = Modifier, sizeSp: Float = 15f) {
    AndroidView(
        factory = { ctx -> RubyView(ctx) },
        update = { v ->
            v.setTextSizeSp(sizeSp)
            v.setContent(RubyJson.decode(rubyJson, text), from, to, rubyOn, text)
        },
        modifier = modifier.fillMaxWidth()
    )
}

/** The word list page of the app (docs/PLAN.md 4.5.3): saved words with their examples drawn with ruby, search, delete with undo. */
@Composable
fun WordsScreen(settings: Settings, onBack: () -> Unit, onSettings: () -> Unit, onQuiz: () -> Unit, onAdd: () -> Unit = { }, onOpenSentence: (Long) -> Unit = { }) {
    var query by remember { mutableStateOf("") }
    var kana by remember { mutableStateOf(settings.kanaOrder()) }
    var rubyOn by remember { mutableStateOf(settings.rubyOn()) }
    var ids by remember { mutableStateOf(settings.idView()) }
    var tick by remember { mutableIntStateOf(0) }
    var data by remember { mutableStateOf<WordsData?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var stats by remember { mutableStateOf<Triple<IntArray, Int, Int>?>(null) } // {words, sentences, examples}, the cards of the next session and what is left for today
    val expanded = remember { mutableStateListOf<Long>() }
    var confirm by remember { mutableLongStateOf(-1L) }
    var undo by remember { mutableStateOf<SavedStore.Snapshot?>(null) }
    var undoText by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()

    // the quiz is a screen of its own: when this page is shown again the counts are read again (they showed the numbers of before the quiz)
    var statsTick by remember { mutableIntStateOf(0) }
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner) {
        var replay = owner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) // an observer added to a resumed page is told about that resume at once
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                if (replay) replay = false else statsTick++
            }
        }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }
    LaunchedEffect(tick, statsTick) {
        stats = withContext(Dispatchers.IO) {
            try {
                Services.ensureSaved()
                val s = Services.saved!!
                val deck = settings.deckOptions()
                val day = Scheduler.today(deck)
                val out = settings.quizExcluded()
                Triple(s.counts(), Scheduler.dueCount(s, deck, day, out), Scheduler.leftCount(s, deck, day, out))
            } catch (e: Exception) {
                null
            }
        }
    }
    LaunchedEffect(query, kana, tick) {
        if (query.isNotEmpty()) delay(250)
        val r = withContext(Dispatchers.IO) {
            try {
                Services.ensureSaved()
                WordsData(Services.saved!!.list(query, kana), Services.saved!!.sentencesLike(query, SENTENCE_RESULTS))
            } catch (e: Exception) {
                error = e.message
                null
            }
        }
        if (r != null) {
            data = r
            error = null
        }
    }
    LaunchedEffect(undo) {
        if (undo != null) {
            delay(5000)
            undo = null
        }
    }

    // the padding for the status and navigation bar is needed since targetSdk 35: the system no longer moves the screen (like every other screen of the app)
    Box(Modifier.fillMaxSize().background(Ui.bg).systemBarsPadding()) {
        Column(Modifier.fillMaxSize()) {
            AppBar("단어장", onBack, trailing = { GearButton(onClick = onSettings) })
            val d = data
            val st = stats
            Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 12.dp, top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                TText(if (st == null) "" else "단어 ${st.first[0]} · 문장 ${st.first[1]} · 예문 ${st.first[2]}", 12f, Ui.muted, modifier = Modifier.weight(1f))
                MiniCheck("예문 후리가나", rubyOn) { rubyOn = it; settings.setRubyOn(it) }
                MiniCheck("ID 보기", ids) { ids = it; settings.setIdView(it) }
            }
            val has = st != null && st.first[0] > 0
            Box(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp).heightIn(min = 44.dp).background(if (has) Ui.accent else Ui.seg, RoundedCornerShape(10.dp))
                    .clickable(enabled = has, onClick = onQuiz),
                contentAlignment = Alignment.Center
            ) { TText(if (st == null) "퀴즈" else "퀴즈 (오늘 ${st.third}장)", 15f, if (has) Ui.onAccent else Ui.muted, bold = true) }
            // a sentence typed or pasted becomes a bubble-like word list whose stars save the words (SentenceAddScreen)
            Box(
                Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 8.dp).heightIn(min = 44.dp)
                    .background(Ui.card, RoundedCornerShape(10.dp)).border(1.dp, Ui.line, RoundedCornerShape(10.dp)).clickable(onClick = onAdd),
                contentAlignment = Alignment.Center
            ) { TText("＋ 문장으로 단어 추가", 15f, Ui.accent, bold = true) }
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                SearchField(query, Modifier.weight(1f)) { query = it }
                Chip(if (kana) "가나순" else "최근순", modifier = Modifier.padding(start = 8.dp)) {
                    kana = !kana
                    settings.setKanaOrder(kana)
                }
            }
            if (error != null && d == null) {
                TText("저장소를 열지 못했습니다: $error", 13f, Ui.danger, modifier = Modifier.padding(24.dp))
            } else if (d != null && d.rows.isEmpty() && d.sentences.rows.isEmpty()) {
                TText(
                    if (query.isBlank()) "저장한 단어가 없습니다.\nLINE에서 오버레이 패널의 단어 탭에서 ☆를 누르거나, 위의 「문장으로 단어 추가」로 저장하세요." else "검색 결과가 없습니다.",
                    14f, Ui.muted,
                    modifier = Modifier.fillMaxWidth().padding(24.dp, 40.dp), align = androidx.compose.ui.text.style.TextAlign.Center
                )
            } else if (d != null) {
                LazyColumn(Modifier.fillMaxSize().padding(top = 4.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    // the sentences that hold the search (a word of such a sentence does not have to be saved)
                    if (d.sentences.rows.isNotEmpty()) {
                        item(key = "sentences") { SentenceResults(d.sentences, query.trim(), rubyOn, onOpenSentence) }
                    }
                    items(d.rows, key = { it.id }) { v ->
                        val open = expanded.contains(v.id)
                        // one way to delete (the button of the open card and the swipe to the left): the word and its examples go, and a sentence
                        // that no other word refers to goes with them (SavedStore.unsave); the snapshot undoes it
                        val delete: () -> Unit = {
                            confirm = -1L
                            scope.launch {
                                val snap = withContext(Dispatchers.IO) {
                                    try {
                                        Services.saved!!.unsave(v.id).also { Services.reloadIndex(Services.saved!!) }
                                    } catch (e: RuntimeException) {
                                        null
                                    }
                                }
                                undo = snap
                                undoText = "‘" + v.baseForm + "’ 삭제됨"
                                tick++
                            }
                        }
                        SwipeCard(leftLabel = "삭제", onLeft = delete, modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp), shape = RoundedCornerShape(12.dp)) {
                            VocabCard(
                                v, open, ids, rubyOn, confirm == v.id,
                                onToggle = {
                                    if (!expanded.remove(v.id)) expanded.add(v.id)
                                    confirm = -1L
                                },
                                onAskDelete = { confirm = v.id },
                                onDelete = delete,
                                onOpenSentence = onOpenSentence
                            )
                        }
                    }
                }
            }
        }
        val u = undo
        if (u != null) {
            Row(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(10.dp).background(androidx.compose.ui.graphics.Color(0xFF3C4043), RoundedCornerShape(10.dp))
                    .padding(start = 14.dp, top = 6.dp, end = 8.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TText(undoText, 13f, androidx.compose.ui.graphics.Color.White, modifier = Modifier.weight(1f))
                Box(Modifier.clickable {
                    undo = null
                    scope.launch {
                        withContext(Dispatchers.IO) {
                            Services.saved!!.restore(u)
                            Services.reloadIndex(Services.saved!!)
                        }
                        tick++
                    }
                }.padding(10.dp, 8.dp)) { TText("실행 취소", 13f, androidx.compose.ui.graphics.Color(0xFF8AB4F8), bold = true) }
            }
        }
    }
}

/** The saved sentences that hold the search: the found part is marked, a tap opens the page where words of the sentence are added. */
@Composable
private fun SentenceResults(hits: SavedStore.SentenceHits, query: String, rubyOn: Boolean, onOpen: (Long) -> Unit) {
    val shape = RoundedCornerShape(12.dp)
    Column(Modifier.fillMaxWidth().padding(horizontal = 10.dp).background(Ui.card, shape).border(1.dp, Ui.line, shape).padding(12.dp, 8.dp, 12.dp, 10.dp)) {
        TText("검색된 문장 ${hits.total}개", 12.5f, Ui.accent, bold = true)
        for (s in hits.rows) {
            val at = s.text.indexOf(query, ignoreCase = true) // a match in the reading only has nothing to mark in the text
            Box(Modifier.fillMaxWidth().testTag("sentence-result").clickable { onOpen(s.id) }.padding(vertical = 4.dp)) {
                RubyText(s.text, s.rubyJson, at, if (at < 0) -1 else at + query.length, rubyOn)
            }
        }
        if (hits.total > hits.rows.size) TText("외 ${hits.total - hits.rows.size}개", 11.5f, Ui.muted)
        TText("문장을 누르면 그 문장으로 단어를 더 추가할 수 있습니다", 11.5f, Ui.muted, modifier = Modifier.padding(top = 4.dp))
    }
}

@Composable
private fun MiniCheck(label: String, on: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.clickable { onChange(!on) }.padding(start = 8.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        TickBox(on, 18.dp)
        TText(label, 12f, Ui.muted, modifier = Modifier.padding(start = 4.dp))
    }
}

@Composable
private fun SearchField(value: String, modifier: Modifier, onChange: (String) -> Unit) {
    BasicTextField(
        value = value, onValueChange = onChange, singleLine = true, modifier = modifier,
        textStyle = TextStyle(color = Ui.ink, fontSize = 14.sp), cursorBrush = SolidColor(Ui.accent),
        decorationBox = { inner ->
            Box(Modifier.fillMaxWidth().border(1.dp, Ui.line, RoundedCornerShape(10.dp)).padding(horizontal = 12.dp, vertical = 10.dp)) {
                if (value.isEmpty()) TText("단어·읽기·뜻·문장 검색", 14f, Ui.muted)
                inner()
            }
        }
    )
}

@Composable
private fun VocabCard(
    v: SavedStore.Vocab, open: Boolean, ids: Boolean, rubyOn: Boolean, confirming: Boolean,
    onToggle: () -> Unit, onAskDelete: () -> Unit, onDelete: () -> Unit, onOpenSentence: (Long) -> Unit
) {
    val shape = RoundedCornerShape(12.dp)
    Column(Modifier.fillMaxWidth().background(Ui.card, shape).border(1.dp, Ui.line, shape)) {
        Row(Modifier.fillMaxWidth().clickable(onClick = onToggle).padding(12.dp, 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                TText(v.baseForm + "   " + v.reading + (if (ids) "   v#" + v.id else ""), 17f, bold = true)
                TText(Services.meaningOf(v), 12.5f, Ui.muted, maxLines = 1)
            }
            TText("예문 " + v.exampleCount, 11f, Ui.accent)
        }
        if (open) {
            val examples by produceState(emptyList<SavedStore.Example>(), v.id) {
                value = withContext(Dispatchers.IO) { Services.saved?.examples(v.id) ?: emptyList() }
            }
            Column(Modifier.fillMaxWidth().background(Ui.soft).padding(12.dp, 4.dp, 12.dp, 10.dp)) {
                if (examples.isNotEmpty()) TText("예문을 누르면 그 문장으로 빠뜨린 단어를 추가할 수 있습니다", 11.5f, Ui.muted, modifier = Modifier.padding(top = 4.dp))
                for (e in examples) {
                    // a tap on an example opens the page where a sentence is typed in, with this sentence (locked): the words that were forgotten can be added
                    Column(Modifier.fillMaxWidth().testTag("example-sentence").clickable { onOpenSentence(e.sentenceId) }) {
                        RubySentence(e, rubyOn)
                        TText(
                            "문장 속 형태 " + e.surface + "(" + e.surfaceReading + ")" + (if (e.kanjiParts.isEmpty()) "" else " · " + e.kanjiParts) +
                                (if (ids) "   s#" + e.sentenceId else ""),
                            11.5f, Ui.muted, modifier = Modifier.padding(bottom = 8.dp)
                        )
                    }
                }
                Box(Modifier.clickable(onClick = if (confirming) onDelete else onAskDelete).padding(vertical = 8.dp)) {
                    TText(if (confirming) "정말 삭제 (단어와 예문)" else "단어 삭제", 14f, Ui.danger)
                }
            }
        }
    }
}
