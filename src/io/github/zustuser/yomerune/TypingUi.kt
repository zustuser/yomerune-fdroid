package io.github.zustuser.yomerune

import android.widget.Toast
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.graphics.SolidColor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.roundToInt

/** A saved sentence prepared for practice: its text and its ruby segments. */
class TySentence(val text: String, val ruby: List<Array<String>>)

/** Every saved sentence prepared for practice (the ruby of each decoded once). */
fun SavedStore.typingSentences(): List<TySentence> = sentences().map { TySentence(it[0], RubyJson.decode(it[1], it[0])) }

/** The practice sentences of the saved words: saved order, without the excluded ones and those with nothing to type in the chosen mode. */
fun typingPool(all: List<TySentence>, excluded: Set<String>, o: TypingOptions): List<TySentence> {
    val pool = all.filter { !excluded.contains(it.text) && TypingEngine.build(it.text, it.ruby, o).target.isNotEmpty() }
    return if (o.random) pool.shuffled() else pool
}

/** The colours of a unit of the sentence while it is typed: busy (being typed), done, bad (a wrong letter in it). */
private fun unitColor(state: Int): Color = when (state) {
    1 -> if (AppTheme.dark) Color(0xFF3F3510) else Color(0xFFFFE27A)
    2 -> if (AppTheme.dark) Color(0xFF1B2F55) else Color(0xFFBBD6FF)
    3 -> if (AppTheme.dark) Color(0xFF4A1F1F) else Color(0xFFFFC2BD)
    else -> Color.Transparent
}

/**
 * The text of a lit unit in the dark theme: a light colour of its own on the quiet ground (the light text and the blue furigana were lost on the strong
 * blue and yellow grounds). Null: the usual colours (the light theme, a unit that is not lit).
 */
private fun unitText(state: Int): Color? = if (!AppTheme.dark) null else when (state) {
    1 -> Color(0xFFFFE58A)
    2 -> Color(0xFFA9C8FF)
    3 -> Color(0xFFFFB3AB)
    else -> null
}

private val MODE_LABELS = listOf("원문", "읽기(히라가나)", "로마자")

/**
 * The typing practice page (prototype v28-v37): the saved sentences, typed as they are, as their reading or as romaji. A sentence typed right
 * goes on at once (no speed, no accuracy); the card is swiped to the left to leave the sentence out for good, to the right to skip it.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TypingScreen(settings: Settings, onBack: () -> Unit, onSettings: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var opts by remember { mutableStateOf(settings.typingOptions()) }
    var all by remember { mutableStateOf<List<TySentence>?>(null) }
    var excluded by remember { mutableStateOf(settings.typingExcluded()) }
    var pool by remember { mutableStateOf<List<TySentence>>(emptyList()) }
    var idx by remember { mutableIntStateOf(0) }
    var doneCount by remember { mutableIntStateOf(0) }
    // the sentences typed today (all visits of the day): what the counter shows in a random order, which has no place in a list to show
    var today by remember { mutableIntStateOf(settings.typingCount(Scheduler.today(settings.deckOptions()))) }
    var input by remember { mutableStateOf(TextFieldValue("")) }
    var finished by remember { mutableStateOf(false) }
    var furi by remember { mutableStateOf(false) } // a tap on the card shows the furigana, another hides it; the choice stays for the next sentences until it is tapped again
    var hide by remember { mutableStateOf(opts.hide) }
    var swiped by remember { mutableStateOf(settings.typingSwiped()) }
    val focus = remember { FocusRequester() }
    val offsetX = remember { Animatable(0f) }

    // the saved sentences, once
    LaunchedEffect(Unit) {
        val rows = withContext(Dispatchers.IO) {
            try {
                Services.ensureSaved()
                Services.saved!!.typingSentences()
            } catch (e: Exception) {
                emptyList()
            }
        }
        all = rows
        pool = typingPool(rows, excluded, opts)
        // in saved order the practice goes on from the sentence it stopped at (a random order starts anew)
        if (!opts.random) idx = maxOf(0, pool.indexOfFirst { it.text == settings.typingResume() })
    }

    // remember where the practice is; finishing the last sentence clears it, so the next visit starts from the first
    LaunchedEffect(all, idx, pool, opts.random) {
        if (all == null || opts.random) return@LaunchedEffect
        if (pool.isNotEmpty()) settings.setTypingResume(pool.getOrNull(idx)?.text)
    }

    val cur = pool.getOrNull(idx)
    val build = remember(cur, opts) { if (cur == null) null else TypingEngine.build(cur.text, cur.ruby, opts) }
    val judge = remember(build, input.text, opts) { if (build == null) null else TypingEngine.judge(build, input.text, opts) }

    fun resetInput() {
        input = TextFieldValue("")
        finished = false
    }

    fun advance() {
        idx++
        resetInput()
    }

    // typed right: count it, then go on at once (or wait for the button)
    LaunchedEffect(judge?.done, cur) {
        if (judge != null && judge.done && !finished) {
            finished = true
            doneCount++
            val day = Scheduler.today(settings.deckOptions())
            settings.addTypingCount(day)
            today = settings.typingCount(day)
            if (opts.auto) {
                delay(450)
                advance()
            }
        }
    }
    LaunchedEffect(idx, pool.size) { if (cur != null) runCatching { focus.requestFocus() } }

    Column(Modifier.fillMaxSize().background(Ui.bg).systemBarsPadding()) {
        AppBar("타자연습", onBack, trailing = { GearButton(onClick = onSettings) })
        val rows = all
        if (rows == null) return@Column
        if (pool.isEmpty() && idx == 0) {
            TText(
                "연습할 문장이 없습니다.\n패널의 단어 탭에서 ☆를 눌러 단어를 저장하면 그 문장으로 연습할 수 있어요." +
                    (if (excluded.isNotEmpty()) "\n왼쪽으로 밀어 뺀 문장은 타자연습 설정에서 다시 사용할 수 있습니다." else ""),
                14f, Ui.muted, modifier = Modifier.fillMaxWidth().padding(24.dp, 40.dp), align = TextAlign.Center
            )
            return@Column
        }
        if (cur == null || build == null || judge == null) {
            Column(Modifier.fillMaxWidth().padding(16.dp)) {
                Column(Modifier.fillMaxWidth().background(Ui.tint, RoundedCornerShape(12.dp)).padding(14.dp)) {
                    TText("모두 끝냈습니다!", 16f, Ui.accent, bold = true)
                    TText("문장 ${doneCount}개를 끝냈습니다", 14f)
                }
                Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Chip("처음부터 다시", selected = true) {
                        pool = typingPool(rows, excluded, opts)
                        idx = 0
                        doneCount = 0
                                        resetInput()
                    }
                    Chip("홈으로", onClick = onBack)
                }
            }
            return@Column
        }

        // counter + the mode (what is typed)
        Row(Modifier.fillMaxWidth().padding(start = 18.dp, end = 16.dp, top = 2.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            TText(if (opts.random) today.toString() else "문장 ${idx + 1} / ${pool.size}", 13f, Ui.muted, modifier = Modifier.weight(1f))
            var menu by remember { mutableStateOf(false) }
            Box {
                Row(
                    Modifier.border(1.dp, Ui.line, RoundedCornerShape(10.dp)).background(Ui.card, RoundedCornerShape(10.dp)).clickable { menu = true }.padding(12.dp, 7.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TText(MODE_LABELS[opts.mode], 13.5f, bold = true)
                    Text(" ▾", color = Ui.muted, fontSize = 12.sp)
                }
                DropdownMenu(containerColor = Ui.card, expanded = menu, onDismissRequest = { menu = false }) {
                    MODE_LABELS.forEachIndexed { m, label ->
                        DropdownMenuItem(text = { TText(label, 14f) }, onClick = {
                            menu = false
                            if (m != opts.mode) {
                                val keep = cur
                                val n = opts.copy()
                                n.mode = m
                                settings.setTypingOptions(n)
                                opts = n
                                // a sentence that cannot be typed in the new mode is skipped, the one in progress stays
                                if (n.random) {
                                    // a random order keeps its place: what was done stays behind the counter, the sentence in progress stays where it is, and only
                                    // the sentences still to come are drawn again (the list is not turned into the saved order: the position of a random sentence in the
                                    // saved order would put the counter next to the end, and the newest sentences would be all that is left)
                                    val behind = pool.take(idx)
                                    val used = HashSet<String>().also { s -> behind.forEach { b -> s.add(b.text) }; s.add(keep.text) }
                                    val rest = rows.filter { !used.contains(it.text) && !excluded.contains(it.text) && TypingEngine.build(it.text, it.ruby, n).target.isNotEmpty() }.shuffled()
                                    pool = behind + keep + rest
                                    // idx stays: the sentences behind it are the same ones
                                } else {
                                    val np = rows.filter { !excluded.contains(it.text) && (it.text == keep.text || TypingEngine.build(it.text, it.ruby, n).target.isNotEmpty()) }
                                    pool = np
                                    idx = maxOf(0, np.indexOfFirst { it.text == keep.text })
                                }
                                resetInput()
                            }
                        })
                    }
                }
            }
        }
        // the sentence card: swipe left = 다시 보지 않기, right = 건너뛰기
        val density = LocalDensity.current
        val limit = with(density) { 132.dp.toPx() }
        val labelShift = with(density) { 130.dp.toPx() }
        val cardWidth = with(density) { 400.dp.toPx() }
        fun release() {
            val v = offsetX.value
            scope.launch {
                if (abs(v) >= limit) {
                    val left = v < 0
                    offsetX.animateTo(if (left) -cardWidth else cardWidth, tween(190))
                    if (left) {
                        excluded = excluded + cur.text
                        settings.setTypingExcluded(excluded)
                        pool = pool.filterNot { it.text == cur.text }
                                        resetInput()
                        TrViews.toast(context, "이 문장을 연습에서 뺐습니다 · 타자연습 설정에서 다시 쓸 수 있습니다", Toast.LENGTH_LONG).show()
                    } else {
                        advance()
                    }
                    offsetX.snapTo(0f)
                } else {
                    offsetX.animateTo(0f, tween(190))
                }
            }
        }
        Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
            val f = minOf(1f, abs(offsetX.value) / limit)
            val ready = f >= 1f
            if (offsetX.value > 0f) {
                Box(
                    Modifier.matchParentSize().background(
                        Brush.horizontalGradient(listOf(Ui.accent.copy(alpha = (if (ready) 0.42f else 0.26f) * f), Color.Transparent)), RoundedCornerShape(14.dp)
                    ).padding(horizontal = 12.dp),
                    contentAlignment = Alignment.CenterStart
                ) {
                    Row(Modifier.offset { IntOffset(-maxOf(0f, labelShift - offsetX.value).roundToInt(), 0) }, verticalAlignment = Alignment.CenterVertically) {
                        Text("→", color = Ui.accent, fontSize = 18.sp)
                        Spacer(Modifier.width(8.dp))
                        TText("건너뛰기", 14f, Ui.accent, bold = true)
                    }
                }
            } else if (offsetX.value < 0f) {
                Box(
                    Modifier.matchParentSize().background(
                        Brush.horizontalGradient(listOf(Color.Transparent, Ui.danger.copy(alpha = (if (ready) 0.42f else 0.26f) * f))), RoundedCornerShape(14.dp)
                    ).padding(horizontal = 12.dp),
                    contentAlignment = Alignment.CenterEnd
                ) {
                    Row(Modifier.offset { IntOffset(maxOf(0f, labelShift + offsetX.value).roundToInt(), 0) }, verticalAlignment = Alignment.CenterVertically) {
                        Text("✕", color = Ui.danger, fontSize = 18.sp)
                        Spacer(Modifier.width(8.dp))
                        TText("다시 보지 않기", 14f, Ui.danger, bold = true)
                    }
                }
            }
            Column(
                Modifier.fillMaxWidth().offset { IntOffset(offsetX.value.roundToInt(), 0) }.background(Ui.card, RoundedCornerShape(14.dp))
                    .clickable { furi = !furi }
                    .pointerInput(cur) {
                        detectHorizontalDragGestures(
                            onDragStart = {
                                if (!swiped) {
                                    swiped = true
                                    settings.setTypingSwiped(true)
                                }
                            },
                            onDragEnd = { release() },
                            onDragCancel = { release() },
                            onHorizontalDrag = { change, amount ->
                                change.consume()
                                scope.launch { offsetX.snapTo(offsetX.value + amount) }
                            }
                        )
                    }.padding(16.dp, 14.dp)
            ) {
                // the sentence with furigana; each unit gets its background from how far the typing is
                val rtColor = ColorSetting.parse(opts.rtColor)?.let { Color(it) } ?: Ui.accent
                val rtBg = ColorSetting.parse(opts.rtBg)?.let { Color(it).copy(alpha = opts.rtAlpha / 100f) } ?: Color.Transparent
                FlowRow(Modifier.fillMaxWidth()) {
                    for (u in build.disp) {
                        val st = TypingEngine.unitState(judge.st, u.a, u.b)
                        Column(
                            Modifier.padding(vertical = 2.dp).background(unitColor(st), RoundedCornerShape(6.dp)),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            val lit = unitText(st)
                            if (furi && u.reading.isNotEmpty()) {
                                Text(u.reading, color = lit ?: rtColor, fontSize = 11.sp, fontWeight = FontWeight.Bold, modifier = Modifier.background(rtBg, RoundedCornerShape(3.dp)).padding(horizontal = 2.dp))
                            } else if (furi) {
                                Spacer(Modifier.height(14.dp))
                            }
                            Text(u.text, color = lit ?: Ui.ink, fontSize = 20.sp)
                        }
                    }
                }
                // what is typed, small and grey under the sentence (reading and romaji modes); a tap wipes it out like with a highlighter
                if (opts.mode != TypingOptions.MODE_TEXT) {
                    val hideNow = hide && !finished
                    val s = build.targetString()
                    Text(
                        buildAnnotatedString {
                            if (hideNow) withStyle(SpanStyle(color = Color.Transparent, background = if (AppTheme.dark) Color(0xFF4B5563) else Color(0xFFCDD2DA))) { append(s) } else append(s)
                        },
                        color = Ui.muted.copy(alpha = 0.85f), fontSize = 11.sp, lineHeight = 17.sp,
                        modifier = Modifier.padding(top = 2.dp).clickable { hide = !hide }
                    )
                }
            }
        }
        if (!swiped) TText("← 다시 보지 않기 · 건너뛰기 →", 11.5f, Ui.muted, modifier = Modifier.fillMaxWidth().padding(top = 8.dp), align = TextAlign.Center)

        // the input
        BasicTextField(
            value = input,
            onValueChange = { if (!finished) input = it },
            modifier = Modifier.fillMaxWidth().padding(16.dp, 12.dp, 16.dp, 0.dp).focusRequester(focus).heightIn(min = 76.dp)
                .background(Ui.card, RoundedCornerShape(12.dp)).border(1.dp, Ui.line, RoundedCornerShape(12.dp)).padding(12.dp),
            textStyle = TextStyle(color = Ui.ink, fontSize = 18.sp, lineHeight = 27.sp), cursorBrush = SolidColor(Ui.accent),
            keyboardOptions = KeyboardOptions(autoCorrectEnabled = false), // a corrected word would never match
            decorationBox = { inner ->
                Box {
                    if (input.text.isEmpty()) TText(if (!furi) "카드를 누르면 후리가나가 나옵니다" else if (opts.mode == TypingOptions.MODE_ROMAJI) "로마자로 입력하세요 (예: kyou wa)" else "여기에 입력하세요", 18f, Ui.muted)
                    inner()
                }
            }
        )
        if (finished) {
            Column(Modifier.padding(16.dp, 12.dp)) {
                if (opts.auto) {
                    TText("✓", 26f, Color(AppTheme.GRADE2), bold = true, modifier = Modifier.fillMaxWidth(), align = TextAlign.Center)
                } else {
                    Column(Modifier.fillMaxWidth().background(Ui.tint, RoundedCornerShape(12.dp)).padding(14.dp)) {
                        TText("✓ 정확히 입력했습니다", 14f, Color(AppTheme.GRADE2), bold = true)
                    }
                    Box(Modifier.padding(top = 10.dp)) { Chip("다음 문장 →", selected = true) { advance() } }
                }
            }
        }
    }
}
