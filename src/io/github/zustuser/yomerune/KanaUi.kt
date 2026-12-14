package io.github.zustuser.yomerune

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/*
 * 기초문자 (docs/KANA_PLAN.md, prototype v106): the page with the two scripts, the deck of one script (its 학습률, today's cards and the table of
 * the characters coloured by their state) and its quiz (the character in front, the romaji and the other script behind it). The logic is [Kana].
 */

private val KANA_GREEN = Color(0xFF2E8B57)
private val KANA_LEARN = Color(0x38F5B000)
private val KANA_LEARN_LINE = Color(0x80F5B000)
private val KANA_REVIEW = Color(0x2E2E8B57)
private val KANA_REVIEW_LINE = Color(0x732E8B57)

fun kanaName(script: String): String = if (script == Kana.KATA) "가타카나" else "히라가나"

/** The 기초문자 card of the home page: today's cards of both decks and the two 학습률. */
class KanaSummary(@JvmField val left: Int, @JvmField val hira: Int, @JvmField val kata: Int)

fun kanaSummary(settings: Settings): KanaSummary {
    val today = Scheduler.today(settings.deckOptions())
    val h = settings.kanaProgress(Kana.HIRA)
    val k = settings.kanaProgress(Kana.KATA)
    return KanaSummary(Kana.queue(h, today).size + Kana.queue(k, today).size, Kana.ratePercent(h), Kana.ratePercent(k))
}

/** The page with the two scripts: a card each, like the home page, with its 학습률. */
@Composable
fun KanaHomeScreen(settings: Settings, onBack: () -> Unit, onOpen: (String) -> Unit) {
    val today = remember { Scheduler.today(settings.deckOptions()) }
    val decks = remember { listOf(Kana.HIRA, Kana.KATA).map { it to settings.kanaProgress(it) } }
    Column(Modifier.fillMaxSize().background(Ui.bg).systemBarsPadding()) {
        AppBar("기초문자", onBack)
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp)) {
            for ((script, p) in decks) {
                val pct = Kana.ratePercent(p)
                val left = Kana.queue(p, today).size
                HomeCard(
                    if (script == Kana.KATA) "ア" else "あ", kanaName(script), "학습률 $pct%",
                    if (left > 0) "${Kana.HIRAGANA.size}자 · 오늘 ${left}장" else "${Kana.HIRAGANA.size}자 · 오늘 할 카드 없음",
                    Modifier.padding(bottom = 12.dp), highlightBadge = pct > 0, iconWeight = FontWeight.Light
                ) { onOpen(script) }
            }
            TText(
                "학습률은 복습 간격이 14일 이상이 된 글자의 비율입니다. 기초문자는 저장한 단어의 단어장과 따로 기록됩니다.", 12.5f, Ui.muted,
                modifier = Modifier.padding(start = 4.dp, top = 4.dp), lineHeight = 17f
            )
        }
    }
}

/** The deck of one script: the 학습률, the start of the quiz and the table of the characters. */
@Composable
fun KanaDeckScreen(settings: Settings, script: String, onBack: () -> Unit, onQuiz: (more: Boolean) -> Unit) {
    val context = LocalContext.current
    val today = remember { Scheduler.today(settings.deckOptions()) }
    val p = remember { settings.kanaProgress(script) }
    val chars = Kana.chars(script)
    val learned = Kana.learned(p)
    val pct = Kana.ratePercent(p)
    val queue = Kana.queue(p, today)
    val reviews = queue.count { p.entries[it]?.state?.let { s -> s.reps > 0 } == true }
    Column(Modifier.fillMaxSize().background(Ui.bg).systemBarsPadding()) {
        AppBar(kanaName(script) + " 단어장", onBack)
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp, 4.dp, 16.dp, 28.dp)) {
            Column(Modifier.fillMaxWidth().background(Ui.card, RoundedCornerShape(16.dp)).padding(16.dp)) {
                Row(verticalAlignment = Alignment.Bottom) {
                    Text("$pct%", fontSize = 30.sp, fontWeight = FontWeight.Bold, color = Ui.ink)
                    TText("학습률", 13f, Ui.muted, modifier = Modifier.padding(start = 8.dp, bottom = 4.dp))
                }
                Box(Modifier.padding(top = 10.dp, bottom = 8.dp).fillMaxWidth().height(8.dp).background(Ui.bg, RoundedCornerShape(4.dp))) {
                    if (pct > 0) Box(Modifier.fillMaxWidth(pct / 100f).fillMaxHeight().background(KANA_GREEN, RoundedCornerShape(4.dp)))
                }
                TText("14일 이상 간격 $learned / ${chars.size}자", 12.5f, Ui.muted)
                TText("오늘 복습 $reviews · 새 글자 ${queue.size - reviews}", 12.5f, Ui.muted)
            }
            val canStart = queue.isNotEmpty()
            Box(
                Modifier.padding(top = 12.dp, bottom = 14.dp).fillMaxWidth().height(50.dp)
                    .background(if (canStart) Ui.accent else Ui.line, RoundedCornerShape(12.dp))
                    .then(if (canStart) Modifier.clickable { onQuiz(false) } else Modifier),
                contentAlignment = Alignment.Center
            ) {
                TText(if (canStart) "퀴즈 시작 (${queue.size}장)" else "오늘 할 카드가 없습니다", 16f, if (canStart) Color.White else Ui.muted, bold = true)
            }
            // the day's new characters are used up: five more at a time, when the user wants to learn more
            val more = Kana.more(p).size
            if (queue.size == reviews && more > 0) {
                Box(
                    Modifier.padding(bottom = 14.dp).fillMaxWidth().height(46.dp).border(1.dp, Ui.accent, RoundedCornerShape(12.dp)).clickable { onQuiz(true) },
                    contentAlignment = Alignment.Center
                ) { TText("새 글자 더 하기 (${more}장)", 15f, Ui.accent, bold = true) }
            }
            Row(Modifier.padding(start = 2.dp, bottom = 4.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Legend(Ui.card, Ui.line, "새 글자")
                Legend(KANA_LEARN, KANA_LEARN_LINE, "배우는 중")
                Legend(KANA_REVIEW, KANA_REVIEW_LINE, "복습 중")
                Legend(KANA_GREEN, KANA_GREEN, "14일 이상")
            }
            for (g in Kana.GROUPS.indices) {
                Row(Modifier.padding(start = 4.dp, top = 14.dp, bottom = 8.dp), verticalAlignment = Alignment.Bottom) {
                    TText(Kana.GROUPS[g], 14f, bold = true)
                    TText("${chars.count { it.group == g }}자", 12.5f, Ui.muted, modifier = Modifier.padding(start = 8.dp))
                }
                for (row in Kana.ROWS.filter { it.group == g }) {
                    Row(Modifier.fillMaxWidth().padding(bottom = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        for (id in row.cells) {
                            if (id == null) {
                                Spacer(Modifier.weight(1f))
                                continue
                            }
                            val c = chars[id]
                            val e = p.entries[id]
                            val st = Kana.stateOf(e)
                            val (bg, line) = when (st) {
                                Kana.LEARNING -> KANA_LEARN to KANA_LEARN_LINE
                                Kana.REVIEW -> KANA_REVIEW to KANA_REVIEW_LINE
                                Kana.LONG -> KANA_GREEN to KANA_GREEN
                                else -> Ui.card to Ui.line
                            }
                            val ink = if (st == Kana.LONG) Color.White else Ui.ink
                            Column(
                                Modifier.weight(1f).background(bg, RoundedCornerShape(10.dp)).border(1.dp, line, RoundedCornerShape(10.dp))
                                    .clickable {
                                        val what = when (st) {
                                            Kana.NEW -> Tr.t("새 글자")
                                            Kana.LEARNING -> Tr.t("배우는 중")
                                            else -> Tr.t("복습 간격 ${Kana.interval(e)}일")
                                        }
                                        Toast.makeText(context, c.ch + " " + c.romaji + " · " + what, Toast.LENGTH_SHORT).show()
                                    }
                                    .padding(top = 7.dp, bottom = 5.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Text(c.ch, fontSize = 21.sp, color = ink, fontWeight = FontWeight.Medium, maxLines = 1)
                                Text(c.romaji, fontSize = 10.5.sp, color = if (st == Kana.LONG) Color.White.copy(alpha = 0.85f) else Ui.muted, maxLines = 1)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Legend(fill: Color, line: Color, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(11.dp).background(fill, RoundedCornerShape(3.dp)).border(1.dp, line, RoundedCornerShape(3.dp)))
        TText(label, 12f, Ui.muted, modifier = Modifier.padding(start = 5.dp))
    }
}

/** The quiz of one script: today's cards one by one; "not known" and "unsure" (while learning) come back a few cards later, like the word quiz. */
@Composable
fun KanaQuizScreen(settings: Settings, script: String, onBack: () -> Unit, more: Boolean = false) {
    val deck = remember { settings.deckOptions() }
    val cfg = remember { settings.fsrsConfig() }
    val today = remember { Scheduler.today(deck) }
    val p = remember { settings.kanaProgress(script) }
    val queue = remember { mutableStateListOf<Int>().apply { addAll(if (more) Kana.more(p) else Kana.queue(p, today)) } }
    var total by remember { mutableIntStateOf(queue.size) }
    var done by remember { mutableIntStateOf(0) }
    var revealed by remember { mutableStateOf(false) }
    val chars = Kana.chars(script)
    fun answer(grade: Int) {
        val id = queue.removeAt(0)
        val s = Kana.answer(p, script, id, grade, today, cfg)
        settings.setKanaProgress(script, p)
        if (s.dueDay <= today) queue.add(minOf(queue.size, Scheduler.RETRY_GAP * (if (grade == Scheduler.HARD) 2 else 1)), id) else done++
        revealed = false
    }
    Column(Modifier.fillMaxSize().background(Ui.bg).systemBarsPadding()) {
        AppBar(if (queue.isEmpty()) kanaName(script) else Tr.t(kanaName(script)) + " · $done / $total", onBack)
        if (queue.isEmpty()) {
            val pct = Kana.ratePercent(p)
            val left = Kana.queue(p, today).size
            Column(Modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                TText(if (total > 0) "수고하셨습니다!" else "오늘 할 카드가 없습니다", 18f, bold = true, align = TextAlign.Center)
                TText("학습률 $pct%", 14f, Ui.muted, modifier = Modifier.padding(top = 8.dp))
                TText("14일 이상 간격 ${Kana.learned(p)} / ${chars.size}자", 14f, Ui.muted)
                if (left > 0) TText("오늘 아직 ${left}장이 남아 있습니다", 14f, Ui.muted)
                val next = Kana.more(p)
                if (left == 0 && next.isNotEmpty()) {
                    Box(
                        Modifier.padding(top = 20.dp).fillMaxWidth().height(48.dp).border(1.dp, Ui.accent, RoundedCornerShape(12.dp)).clickable {
                            queue.addAll(next)
                            total = next.size
                            done = 0
                        },
                        contentAlignment = Alignment.Center
                    ) { TText("새 글자 더 하기 (${next.size}장)", 16f, Ui.accent, bold = true) }
                }
                Box(
                    Modifier.padding(top = 20.dp).fillMaxWidth().height(48.dp).background(Ui.accent, RoundedCornerShape(12.dp)).clickable(onClick = onBack),
                    contentAlignment = Alignment.Center
                ) { TText("닫기", 16f, Color.White, bold = true) }
            }
            return@Column
        }
        val c = chars[queue[0]]
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp)) {
            Column(
                Modifier.fillMaxWidth().background(Ui.card, RoundedCornerShape(14.dp)).border(1.dp, Ui.line, RoundedCornerShape(14.dp))
                    .clickable { revealed = true }.padding(vertical = 18.dp, horizontal = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(c.ch, fontSize = if (c.ch.length > 1) 72.sp else 88.sp, color = Ui.ink, fontWeight = FontWeight.Medium)
                if (!revealed) {
                    TText("카드를 누르면 읽는 법이 나옵니다", 12f, Ui.muted, modifier = Modifier.padding(top = 14.dp))
                } else {
                    Box(Modifier.padding(vertical = 12.dp).fillMaxWidth().height(1.dp).background(Ui.line))
                    Text(c.romaji, fontSize = 30.sp, color = Ui.ink, fontWeight = FontWeight.Bold)
                    Text(Tr.t(kanaName(if (script == Kana.KATA) Kana.HIRA else Kana.KATA)) + " " + c.other, fontSize = 14.sp, color = Ui.muted, modifier = Modifier.padding(top = 10.dp))
                }
            }
        }
        Row(Modifier.fillMaxWidth().background(Ui.card).height(64.dp)) {
            if (!revealed) {
                TextButton(onClick = { revealed = true }, Modifier.fillMaxWidth().height(64.dp), shape = RoundedCornerShape(0.dp)) {
                    TText("답 보기", 16f, Ui.accent, bold = true)
                }
            } else {
                val st = p.entries[queue[0]]?.state ?: Scheduler.State()
                val names = listOf("몰랐음", "애매함", "알았음")
                val colors = listOf(AppTheme.GRADE0, AppTheme.GRADE1, AppTheme.GRADE2)
                for (g in 0..2) {
                    TextButton(onClick = { answer(g) }, Modifier.weight(1f).height(64.dp), shape = RoundedCornerShape(0.dp)) {
                        Text(
                            Tr.t(names[g] + "\n" + Scheduler.intervalLabel(Scheduler.daysAfter(st, g, today, cfg, Kana.seed(script, queue[0])), Scheduler.RETRY_GAP, deck.detail)),
                            color = Color(colors[g]), textAlign = TextAlign.Center
                        )
                    }
                }
            }
        }
    }
}
