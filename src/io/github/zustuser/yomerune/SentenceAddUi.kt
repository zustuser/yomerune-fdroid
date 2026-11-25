package io.github.zustuser.yomerune

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/**
 * 「문장으로 단어 추가」: type or paste a Japanese sentence (or arrive from the text selection menu of another app with [initial]) and, as the text changes
 * (a short pause after the last key), the sentence is shown as a bubble would be (readings above the words) with the word cards under it; the star of a card saves the word with this sentence
 * as an example, the same star as in LINE (☆ save, ★ saved with this sentence, ＋ saved, add this sentence as one more example).
 */
@Composable
fun SentenceAddScreen(settings: Settings, initial: String, onBack: () -> Unit, locked: Boolean = false) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    var input by remember { mutableStateOf(initial.take(SentenceAnalyzer.MAX)) }
    var first by remember { mutableStateOf(true) } // the text that comes with the page is analysed at once, typing waits for a pause
    var ready by remember { mutableStateOf(Furigana.isReady() && Services.dictionary != null && Services.saved != null) }
    var loadError by remember { mutableStateOf("") }
    var analysis by remember { mutableStateOf<SentenceAnalysis?>(null) }
    var tick by remember { mutableIntStateOf(0) } // the stars are read from Services: they are drawn again after a tap
    var note by remember { mutableStateOf("") }
    var undo by remember { mutableStateOf<SavedStore.Snapshot?>(null) }

    LaunchedEffect(Unit) {
        if (!ready) {
            Engine.ensure(context, null)
            while (!(Furigana.isReady() && Services.dictionary != null && Services.saved != null)) {
                if (Engine.state == "error") {
                    loadError = Engine.error
                    return@LaunchedEffect
                }
                delay(200)
            }
            ready = true
        }
    }
    // every change of the text analyses it again (the pause cancels the analysis of a text that is already out of date: LaunchedEffect restarts on a new key)
    LaunchedEffect(input, ready) {
        val text = input.trim()
        if (!ready || text.isEmpty()) {
            analysis = null
            note = ""
            undo = null
            return@LaunchedEffect
        }
        if (!first) delay(250)
        first = false
        analysis = withContext(Dispatchers.IO) { SentenceAnalyzer.analyze(text, Services.dictionary) }
        note = ""
        undo = null
    }
    LaunchedEffect(undo) {
        if (undo != null) {
            delay(6000)
            undo = null
        }
    }

    Column(Modifier.fillMaxSize().background(Ui.bg).systemBarsPadding().imePadding()) {
        AppBar("문장으로 단어 추가", onBack)
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, bottom = 32.dp)) {
            // a sentence that comes from the word list (an example, a found sentence) cannot be changed: a changed sentence would be saved as one more, almost
            // equal example of the same words
            SentenceField(input, Modifier.fillMaxWidth(), onClear = { input = "" }, readOnly = locked) { input = it.take(SentenceAnalyzer.MAX) }
            if (locked) {
                TText(
                    "단어장에 저장한 문장입니다. 문장은 고칠 수 없습니다(고치면 거의 같은 예문이 겹쳐 저장될 수 있어서). 빠뜨린 단어는 ☆로 저장하고, 이미 저장한 단어는 ＋로 이 문장을 예문으로 더하세요.",
                    12.5f, Ui.muted, modifier = Modifier.padding(top = 8.dp), lineHeight = 18f
                )
            } else {
                Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Chip("붙여넣기") { clipboard.getText()?.text?.let { input = it.take(SentenceAnalyzer.MAX) } }
                }
            }

            val a = analysis
            when {
                loadError.isNotEmpty() -> TText("읽기 사전을 불러오지 못했습니다: $loadError", 13f, Ui.danger, modifier = Modifier.padding(top = 24.dp))
                !ready -> TText("읽기 사전을 불러오는 중입니다", 13f, Ui.muted, modifier = Modifier.fillMaxWidth().padding(top = 32.dp), align = TextAlign.Center)
                input.isBlank() -> TText(
                    "일본어 문장을 입력하면 말풍선처럼 읽기와 단어 목록이 바로 나옵니다. 단어의 ☆를 누르면 이 문장을 예문으로 단어장에 저장합니다.",
                    13.5f, Ui.muted, modifier = Modifier.fillMaxWidth().padding(top = 28.dp), align = TextAlign.Center, lineHeight = 20f
                )
                a == null -> TText("분석하는 중", 13f, Ui.muted, modifier = Modifier.fillMaxWidth().padding(top = 32.dp), align = TextAlign.Center)
                !ChatNodes.hasJapanese(a.text) -> TText("이 문장에는 일본어가 없습니다", 14f, Ui.muted, modifier = Modifier.fillMaxWidth().padding(top = 28.dp), align = TextAlign.Center)
                else -> {
                    val shape = RoundedCornerShape(12.dp)
                    val segs = remember(a) { Furigana.rubySegments(a.item.words) }
                    Box(Modifier.fillMaxWidth().padding(top = 16.dp).background(Ui.card, shape).border(1.dp, Ui.line, shape).padding(14.dp)) {
                        AndroidView(
                            factory = { ctx -> RubyView(ctx) },
                            update = { v ->
                                v.setTextSizeSp(17f)
                                v.setContent(segs, -1, -1, true, a.text)
                            },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    if (note.isNotEmpty()) {
                        Row(Modifier.fillMaxWidth().padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                            TText(note, 13f, Ui.accent, modifier = Modifier.weight(1f))
                            val snap = undo
                            if (snap != null) {
                                Chip("되돌리기") {
                                    undo = null
                                    Services.undo(snap, Services.Done<Void> { _, err ->
                                        note = if (err == null) "되돌렸습니다" else "되돌리지 못했습니다"
                                        tick++
                                    })
                                }
                            }
                        }
                    }
                    if (a.cards.isEmpty()) {
                        TText(
                            "이 문장에는 저장할 단어가 없습니다. 한자가 든 단어만 단어장에 저장됩니다.", 13.5f, Ui.muted,
                            modifier = Modifier.fillMaxWidth().padding(top = 24.dp), align = TextAlign.Center, lineHeight = 20f
                        )
                    } else {
                        tick.let { }
                        // a tap on a saved word shows its saved examples, small, with the furigana: they are read again after a star (tick)
                        val opened = remember { mutableStateListOf<String>() }
                        val previews = remember { mutableStateMapOf<String, List<SavedStore.Example>>() }
                        LaunchedEffect(tick, opened.toList()) {
                            for (k in opened.toList()) {
                                val id = Services.INDEX[k]
                                if (id == null) {
                                    previews.remove(k)
                                } else {
                                    previews[k] = withContext(Dispatchers.IO) { Services.saved!!.examples(id).reversed() } // the newest first
                                }
                            }
                        }
                        Column(Modifier.fillMaxWidth().padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            for (c in a.cards) {
                                val key = c.key()
                                val open = opened.contains(key)
                                WordCardRow(
                                    c, Services.starState(key, a.text), Services.exampleCount(key), open, previews[key] ?: emptyList(), a.text,
                                    onToggle = { if (open) opened.remove(key) else opened.add(key) }
                                ) {
                                    Services.toggle(a.item, c, Services.Done<Services.StarResult> { res, err ->
                                        if (err != null || res == null) {
                                            note = "저장하지 못했습니다"
                                            undo = null
                                        } else {
                                            note = when (res.kind) {
                                                Services.StarResult.SAVED -> "단어장에 저장했습니다"
                                                Services.StarResult.ADDED -> "이 문장을 예문으로 더했습니다"
                                                Services.StarResult.EXAMPLE_REMOVED -> "이 문장을 예문에서 뺐습니다"
                                                else -> "단어를 단어장에서 뺐습니다"
                                            }
                                            undo = res.snapshot
                                        }
                                        tick++
                                    })
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SentenceField(value: String, modifier: Modifier, onClear: () -> Unit, readOnly: Boolean = false, onChange: (String) -> Unit) {
    val clear = Tr.t("지우기")
    BasicTextField(
        value = value, onValueChange = onChange, readOnly = readOnly, minLines = 3, maxLines = 8, modifier = modifier,
        textStyle = TextStyle(color = if (readOnly) Ui.muted else Ui.ink, fontSize = 17.sp, lineHeight = 26.sp), cursorBrush = SolidColor(Ui.accent),
        decorationBox = { inner ->
            Box(Modifier.fillMaxWidth().background(if (readOnly) Ui.soft else Ui.card, RoundedCornerShape(12.dp)).border(1.dp, Ui.line, RoundedCornerShape(12.dp))) {
                // the text keeps clear of the ✕ (borderless, at the top right of the box; a 48 dp tap area), which is there while there is a text
                Box(Modifier.fillMaxWidth().padding(start = 14.dp, end = if (value.isEmpty() || readOnly) 14.dp else 44.dp, top = 12.dp, bottom = 12.dp)) {
                    if (value.isEmpty()) TText("일본어 문장을 입력하거나 붙여넣으세요", 16f, Ui.muted)
                    inner()
                }
                if (value.isNotEmpty() && !readOnly) {
                    Box(
                        Modifier.align(Alignment.TopEnd).size(48.dp).semantics { contentDescription = clear; role = Role.Button }.clickable(onClick = onClear),
                        contentAlignment = Alignment.Center
                    ) { TText("✕", 17f, Ui.muted) }
                }
            }
        }
    )
}

/** How many saved examples a tap on a word shows (then "외 N개"). */
private const val PREVIEW_MAX = 5

/**
 * One word of the sentence: the dictionary form with its reading, the part of speech, how many sentences are saved as examples of the word (a saved
 * word, as on the card of the overlay panel), the meanings, and the star. A saved word that is tapped ([open]) shows its saved sentences ([preview],
 * newest first) small with the furigana; the one that is on the page ([current]) is dimmed.
 */
@Composable
internal fun WordCardRow(
    c: WordCard, star: Int, examples: Int, open: Boolean = false, preview: List<SavedStore.Example> = emptyList(), current: String = "",
    onToggle: () -> Unit = { }, onStar: () -> Unit
) {
    val shape = RoundedCornerShape(12.dp)
    val m = c.meaning
    val glyph = when (star) {
        Services.STAR_HERE -> "★"
        Services.STAR_ADD -> "＋"
        else -> "☆"
    }
    val label = Tr.t(
        when (star) {
            Services.STAR_HERE -> "이 문장으로 저장됨, 누르면 뺍니다"
            Services.STAR_ADD -> "저장된 단어, 누르면 이 문장을 예문으로 더합니다"
            else -> "단어장에 저장"
        }
    )
    Row(Modifier.fillMaxWidth().background(Ui.card, shape).border(1.dp, Ui.line, shape).padding(start = 14.dp, top = 8.dp, bottom = 8.dp, end = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).then(if (examples > 0) Modifier.clickable(onClick = onToggle) else Modifier)) {
            val reading = if (c.baseReading.isNotEmpty() && c.baseReading != c.baseForm) "   " + c.baseReading else ""
            TText(c.baseForm + reading, 18f, bold = true)
            if (c.inflected()) TText(c.surface, 12f, Ui.muted)
            val pos = m?.pos ?: ""
            if (pos.isNotEmpty() || examples > 0) {
                Row(Modifier.padding(top = 2.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (pos.isNotEmpty()) TText(pos, 11.5f, Ui.accent)
                    if (examples > 0) TText("예문 ${examples}개", 11.5f, Ui.accent) // only a saved word has examples
                }
            }
            if (m == null) {
                TText("(뜻 없음)", 13f, Ui.muted, modifier = Modifier.padding(top = 2.dp))
            } else {
                TText(m.senses.joinToString("; "), 13.5f, modifier = Modifier.padding(top = 2.dp), lineHeight = 19f)
            }
            if (open && preview.isNotEmpty()) {
                Row(Modifier.padding(top = 8.dp).height(IntrinsicSize.Min)) {
                    Box(Modifier.width(2.dp).fillMaxHeight().background(Ui.accent))
                    Column(Modifier.padding(start = 10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        for (e in preview.take(PREVIEW_MAX)) {
                            RubySentence(e, true, Modifier.alpha(if (e.sentence == current) 0.6f else 1f), 12f)
                        }
                        if (preview.size > PREVIEW_MAX) TText("외 ${preview.size - PREVIEW_MAX}개", 11.5f, Ui.muted)
                    }
                }
            }
        }
        Box(
            Modifier.size(56.dp).semantics { contentDescription = label; role = Role.Button }.clickable(onClick = onStar),
            contentAlignment = Alignment.Center
        ) { TText(glyph, 26f, Ui.accent) }
    }
}
