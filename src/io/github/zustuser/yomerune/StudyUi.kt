package io.github.zustuser.yomerune

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.TimeZone
import kotlin.math.max

/**
 * The study widget on the home page and the study page (prototype v43, docs/PLAN.md 4.15): a grid of days coloured by how much was studied
 * (the 단어장 in lime green, the 타자연습 in blue, both in cyan), line charts per month, week and weekday with their averages, how well the
 * saved words are known, and the settings of the widget. The numbers come from [StudyStats].
 */
class StudyData(
    @JvmField val history: StudyStats.History,
    @JvmField val rows: List<StudyStats.MasteryRow>,
    @JvmField val today: Int,
    /** Cards done today and cards still in today's queue: the percent shown on the 단어장 card. */
    @JvmField val done: Int,
    @JvmField val left: Int
)

/** Reads everything the widget and the page need (call off the main thread, with the store open). */
fun loadStudyData(settings: Settings, s: SavedStore, deck: DeckOptions): StudyData {
    val today = Scheduler.today(deck)
    val tz = TimeZone.getDefault()
    val rows = s.masteryRows().map { StudyStats.MasteryRow(it[0].toInt(), it[1].toInt(), Scheduler.today(it[2], tz, deck.dayStart, deck.dayStartMin)) }
    val left = if (Services.INDEX.isEmpty()) 0 else Scheduler.leftCount(s, deck, today, settings.quizExcluded(), settings.newCardsUsed(s, today))
    return StudyData(
        StudyStats.History(s.reviewCountsByDay(today - StudyStats.KEEP_DAYS), settings.typingLog()), rows, today,
        s.newCardsStartedOn(today) + s.reviewedCardsOn(today), left
    )
}

private fun rgb(c: IntArray) = Color(c[0], c[1], c[2])

private val LIME get() = rgb(StudyStats.GREEN)
private val BLUE get() = rgb(StudyStats.BLUE)
private val CYAN get() = rgb(StudyStats.CYAN)

private fun dayColor(h: StudyStats.History, day: Int, goalV: Int, goalT: Int): Color =
    Color(StudyStats.mix(StudyStats.level(h.v(day), goalV), StudyStats.level(h.t(day), goalT), AppTheme.LINE))

private fun legendColors(): List<Pair<String, Color>> = listOf(
    "단어장" to Color(StudyStats.mix(1.0, 0.0, AppTheme.LINE)), "타자연습" to Color(StudyStats.mix(0.0, 1.0, AppTheme.LINE)),
    "둘 다" to Color(StudyStats.mix(1.0, 1.0, AppTheme.LINE))
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Legend(items: List<Pair<String, Color>>, modifier: Modifier = Modifier) {
    FlowRow(modifier, horizontalArrangement = Arrangement.spacedBy(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        for ((label, c) in items) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(10.dp).clip(RoundedCornerShape(3.dp)).background(c))
                TText(label, 11.5f, Ui.muted, modifier = Modifier.padding(start = 5.dp))
            }
        }
    }
}

@Composable
private fun DayCell(data: StudyData, day: Int, goalV: Int, goalT: Int, radius: Int, modifier: Modifier) {
    if (day > data.today) {
        Box(modifier.aspectRatio(1f))
        return
    }
    val shape = RoundedCornerShape(radius.dp)
    Box(
        modifier.aspectRatio(1f).background(dayColor(data.history, day, goalV, goalT), shape)
            .then(if (day == data.today) Modifier.border(2.dp, Ui.ink, shape) else Modifier)
    )
}

/** The widget at the top of the home page: the last 7 days, 5 weeks or a year as coloured days. A tap opens the study page. */
@Composable
fun StudyWidget(data: StudyData?, range: String, goalV: Int, goalT: Int, modifier: Modifier = Modifier, onOpen: () -> Unit) {
    Column(modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Ui.card).clickable(onClick = onOpen).padding(14.dp, 14.dp, 14.dp, 12.dp)) {
        Row(verticalAlignment = Alignment.Bottom) {
            TText("학습 기록", 15f, bold = true)
            TText(
                when (range) {
                    StudyStats.RANGE_MONTH -> "최근 5주"
                    StudyStats.RANGE_YEAR -> "최근 1년"
                    else -> "최근 7일"
                }, 12f, Ui.muted, modifier = Modifier.padding(start = 8.dp).weight(1f)
            )
            TText("›", 20f, Ui.muted)
        }
        Spacer(Modifier.height(10.dp))
        if (data == null) {
            Spacer(Modifier.height(56.dp))
        } else when (range) {
            StudyStats.RANGE_MONTH -> {
                val s0 = StudyStats.sunday(data.today) - 28
                Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        Spacer(Modifier.width(30.dp))
                        for (w in StudyStats.WEEKDAYS) TText(w, 11f, Ui.muted, align = TextAlign.Center, modifier = Modifier.weight(1f))
                    }
                    for (i in 0..4) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                            val d0 = StudyStats.date(s0 + i * 7)
                            Box(Modifier.width(30.dp)) { TText("${d0.m}/${d0.d}", 10f, Ui.muted) }
                            for (j in 0..6) DayCell(data, s0 + i * 7 + j, goalV, goalT, 5, Modifier.weight(1f))
                        }
                    }
                }
            }
            StudyStats.RANGE_YEAR -> YearGrid(data, goalV, goalT)
            else -> Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                for (i in -6..0) {
                    val day = data.today + i
                    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                        DayCell(data, day, goalV, goalT, 7, Modifier.fillMaxWidth())
                        TText(StudyStats.WEEKDAYS[StudyStats.weekday(day)], 11f, Ui.muted, modifier = Modifier.padding(top = 4.dp))
                    }
                }
            }
        }
        Legend(legendColors(), Modifier.padding(top = 11.dp))
    }
}

/** A year like GitHub's: a column per week, a row per weekday (Sunday on top), the month names above. */
@Composable
private fun YearGrid(data: StudyData, goalV: Int, goalT: Int) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val gap = 2.dp
        val cs = (maxWidth - gap * 52) / 53
        val s1 = StudyStats.sunday(data.today) - 7 * 52
        Column {
            Box(Modifier.fillMaxWidth().height(14.dp)) {
                var last = -1
                for (i in 0 until 49) {
                    val m = StudyStats.date(s1 + i * 7).m
                    if (m != last) {
                        TText("${m}월", 9.5f, Ui.muted, modifier = Modifier.offset(x = (cs + gap) * i), maxLines = 1)
                        last = m
                    }
                }
            }
            val line = AppTheme.LINE
            val ink = Ui.ink
            Canvas(Modifier.fillMaxWidth().height(cs * 7 + gap * 6)) {
                val c = cs.toPx()
                val g = gap.toPx()
                for (i in 0 until 53) for (j in 0..6) {
                    val day = s1 + i * 7 + j
                    if (day > data.today) continue
                    val at = Offset(i * (c + g), j * (c + g))
                    drawRoundRect(dayColor(data.history, day, goalV, goalT), at, Size(c, c), CornerRadius(2.dp.toPx()))
                    if (day == data.today) drawRoundRect(ink, at, Size(c, c), CornerRadius(2.dp.toPx()), style = Stroke(1.5.dp.toPx()))
                }
            }
        }
    }
}

// ---------------------------------------------------------------- the study page
/** The study page: today at a glance, line charts with their averages, how well the words are known, and the widget settings. */
@Composable
fun StatsScreen(settings: Settings, onBack: () -> Unit) {
    var data by remember { mutableStateOf<StudyData?>(null) }
    var range by remember { mutableStateOf(settings.statsRange()) }
    var chart by remember { mutableStateOf(settings.statsChart()) }
    var goalV by remember { mutableIntStateOf(settings.statsGoalVocab()) }
    var goalT by remember { mutableIntStateOf(settings.statsGoalTyping()) }
    LaunchedEffect(Unit) {
        data = withContext(Dispatchers.IO) {
            try {
                Services.ensureSaved()
                loadStudyData(settings, Services.saved!!, settings.deckOptions())
            } catch (e: Exception) {
                null
            }
        }
    }
    Column(Modifier.fillMaxSize().background(Ui.bg).systemBarsPadding()) {
        AppBar("학습량", onBack)
        val d = data
        if (d == null) {
            TText("불러오는 중…", 14f, Ui.muted, modifier = Modifier.padding(24.dp))
            return@Column
        }
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(start = 16.dp, top = 6.dp, end = 16.dp, bottom = 28.dp)) {
            val h = d.history
            val pct = StudyStats.todayPercent(d.done, d.left)
            Row(Modifier.fillMaxWidth().padding(bottom = 14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Tile("단어장 오늘", if (pct == null) "—" else "$pct%", "${d.done} / ${d.done + d.left}장", LIME, Modifier.weight(1f))
                Tile("타자연습 오늘", "${h.t(d.today)}문장", "목표 ${goalT}문장", BLUE, Modifier.weight(1f))
                Tile("연속 학습", Tr.k("@study.streak.days", "n", StudyStats.streak(d.today, h).toString()), "오늘 포함", Ui.line, Modifier.weight(1f))
            }

            val sr = StudyStats.series(chart, d.today, h)
            Card("학습 추이", when (chart) {
                StudyStats.CHART_MONTH -> "월별 합계. 점선은 평균입니다."
                StudyStats.CHART_WEEK -> "주별 합계(일요일 시작). 점선은 평균입니다."
                else -> "요일별 하루 평균(최근 12주). 점선은 평균입니다."
            }) {
                val kinds = listOf(StudyStats.CHART_MONTH, StudyStats.CHART_WEEK, StudyStats.CHART_WEEKDAY)
                Segmented(listOf("월별", "주별", "요일별"), kinds.indexOf(chart), Modifier.padding(bottom = 12.dp)) {
                    chart = kinds[it]
                    settings.setStatsChart(chart)
                }
                LineChart(sr)
                Legend(listOf("단어장 복습(장)" to LIME, "타자연습(문장)" to BLUE, "— — 평균" to Color.Transparent), Modifier.padding(top = 8.dp))
            }

            val ms = StudyStats.mastery(d.rows, d.today)
            val total = ms.counts.sum()
            Card("단어 숙련도", if (total > 0) "저장한 단어 ${total}개 중 ${ms.counts[4]}개(${Math.round(100.0 * ms.counts[4] / total)}%)가 30일 이상 간격으로 기억되고 있습니다." else "저장한 단어가 없습니다.") {
                if (total > 0) {
                    Row(Modifier.fillMaxWidth().height(22.dp).clip(RoundedCornerShape(7.dp)).background(Ui.line)) {
                        for (i in 0..4) if (ms.counts[i] > 0) Box(Modifier.weight(ms.counts[i].toFloat()).fillMaxHeight().background(Color(StudyStats.LEVEL_COLORS[i])))
                    }
                    Column(Modifier.padding(top = 10.dp)) {
                        for (i in 0..4) {
                            Row(Modifier.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                                Box(Modifier.size(11.dp).clip(RoundedCornerShape(3.dp)).background(Color(StudyStats.LEVEL_COLORS[i])))
                                TText(StudyStats.LEVELS[i], 13f, modifier = Modifier.padding(start = 8.dp).weight(1f))
                                TText("${ms.counts[i]}개", 13f, bold = true)
                                TText("${Math.round(100.0 * ms.counts[i] / total)}%", 13f, Ui.muted, align = TextAlign.End, modifier = Modifier.width(44.dp))
                            }
                        }
                    }
                }
            }

            val addN = ms.added.sum()
            val addM = ms.addedMature.sum()
            Card("월별로 추가한 단어", "최근 12개월에 ${addN}개를 추가했고, 그중 ${addM}개(${if (addN > 0) Math.round(100.0 * addM / addN) else 0}%)가 지금 30일 이상 간격입니다.") {
                AddedChart(ms)
                Legend(
                    listOf("추가한 단어" to Color(StudyStats.LEVEL_COLORS[0]).copy(alpha = 0.55f), "그중 30일 이상 간격" to Color(StudyStats.LEVEL_COLORS[4])),
                    Modifier.padding(top = 8.dp)
                )
            }

            Header("위젯 설정")
            CardBox {
                TText("홈 화면 위쪽의 학습 기록 위젯입니다. 색은 하루 목표 대비 학습량으로 진해집니다.", 12.5f, Ui.muted, lineHeight = 17f, modifier = Modifier.padding(bottom = 10.dp))
                val ranges = listOf(StudyStats.RANGE_WEEK, StudyStats.RANGE_MONTH, StudyStats.RANGE_YEAR)
                Segmented(listOf(Tr.k("@study.range.7d"), Tr.k("@study.range.month"), Tr.k("@study.range.year")), ranges.indexOf(range)) {
                    range = ranges[it]
                    settings.setStatsRange(range)
                }
            }
            Group {
                row {
                    StepRow("단어장 하루 목표", "이만큼 복습하면(장) 가장 진한 연두 · 가운데 숫자는 직접 입력", goalV, StudyStats.R_GOAL_VOCAB) {
                        goalV = it
                        settings.setStatsGoalVocab(it)
                    }
                }
                row {
                    StepRow("타자연습 하루 목표", "이만큼 입력하면(문장) 가장 진한 파랑", goalT, StudyStats.R_GOAL_TYPING) {
                        goalT = it
                        settings.setStatsGoalTyping(it)
                    }
                }
            }
            Legend(legendColors(), Modifier.padding(start = 16.dp, top = 10.dp))
        }
    }
}

@Composable
private fun Tile(title: String, value: String, sub: String, accent: Color, modifier: Modifier) {
    Column(modifier.clip(RoundedCornerShape(14.dp)).background(Ui.card)) {
        Box(Modifier.fillMaxWidth().height(3.dp).background(accent))
        Column(Modifier.padding(11.dp, 8.dp, 11.dp, 11.dp)) {
            TText(title, 11.5f, Ui.muted, maxLines = 1)
            TText(value, 19f, bold = true, maxLines = 1)
            TText(sub, 11.5f, Ui.muted, maxLines = 1)
        }
    }
}

@Composable
private fun Card(title: String, hint: String, content: @Composable () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(bottom = 14.dp).clip(RoundedCornerShape(16.dp)).background(Ui.card).padding(14.dp)) {
        TText(title, 15f, bold = true)
        TText(hint, 12.5f, Ui.muted, lineHeight = 17f, modifier = Modifier.padding(top = 3.dp, bottom = 10.dp))
        content()
    }
}

// ---------------------------------------------------------------- charts (drawn in a 320-wide design space, scaled to the width)
private fun DrawScope.label(m: TextMeasurer, s: String, x: Float, yCenter: Float, style: TextStyle, anchor: Int) {
    val r = m.measure(Tr.t(s), style)
    val left = when (anchor) {
        0 -> x
        1 -> x - r.size.width / 2f
        else -> x - r.size.width
    }
    drawText(r, topLeft = Offset(left, yCenter - r.size.height / 2f))
}

@Composable
private fun LineChart(sr: StudyStats.Series) {
    val measurer = rememberTextMeasurer()
    val muted = Ui.muted
    val grid = Ui.line
    val cg = LIME
    val cb = BLUE
    Canvas(Modifier.fillMaxWidth().aspectRatio(320f / 170f)) {
        val sc = size.width / 320f
        val w = 320f
        val h = 170f
        val l = 30f
        val r = 46f
        val top = 14f
        val bottom = 24f
        val n = sr.labels.size
        val ymax = StudyStats.niceMax(max(1.0, max(sr.v.maxOrNull() ?: 0.0, sr.t.maxOrNull() ?: 0.0))).toFloat()
        val av = StudyStats.average(sr.v).toFloat()
        val at = StudyStats.average(sr.t).toFloat()
        fun x(i: Int) = (l + (if (n < 2) (w - l - r) / 2 else i * (w - l - r) / (n - 1))) * sc
        fun y(v: Float) = (top + (h - top - bottom) * (1 - v / ymax)) * sc
        val small = TextStyle(color = muted, fontSize = (9f * sc).toSp())
        for (f in listOf(0f, 0.5f, 1f)) {
            val yy = y(ymax * f)
            drawLine(grid, Offset(l * sc, yy), Offset((w - r) * sc, yy), strokeWidth = sc)
            label(measurer, StudyStats.fmt((ymax * f).toDouble()), (l - 4) * sc, yy, small, 2)
        }
        sr.labels.forEachIndexed { i, lb -> if (n <= 8 || i % 2 == (n - 1) % 2) label(measurer, lb, x(i), (h - 8) * sc, small, 1) }
        val dash = PathEffect.dashPathEffect(floatArrayOf(4f * sc, 3f * sc))
        for ((avg, c) in listOf(av to cg, at to cb)) drawLine(c.copy(alpha = 0.8f), Offset(l * sc, y(avg)), Offset((w - r) * sc, y(avg)), strokeWidth = 1.2f * sc, pathEffect = dash)
        for ((vals, c) in listOf(sr.v to cg, sr.t to cb)) {
            val p = Path()
            vals.forEachIndexed { i, v -> if (i == 0) p.moveTo(x(i), y(v.toFloat())) else p.lineTo(x(i), y(v.toFloat())) }
            drawPath(p, c, style = Stroke(2f * sc, cap = StrokeCap.Round, join = StrokeJoin.Round))
            vals.forEachIndexed { i, v -> drawCircle(c, 2.4f * sc, Offset(x(i), y(v.toFloat()))) }
        }
        // the averages are written to the right of the plot; two labels that would touch are kept apart
        var yv = y(av)
        var yt = y(at)
        if (Math.abs(yv - yt) < 11f * sc) {
            if (yv <= yt) yt = yv + 11f * sc else yv = yt + 11f * sc
        }
        label(measurer, "평균 " + StudyStats.fmt(av.toDouble()), (w - r + 4) * sc, yv, small.copy(color = cg, fontWeight = FontWeight.Bold), 0)
        label(measurer, "평균 " + StudyStats.fmt(at.toDouble()), (w - r + 4) * sc, yt, small.copy(color = cb, fontWeight = FontWeight.Bold), 0)
    }
}

@Composable
private fun AddedChart(ms: StudyStats.Mastery) {
    val measurer = rememberTextMeasurer()
    val muted = Ui.muted
    val all = Color(StudyStats.LEVEL_COLORS[0]).copy(alpha = 0.55f)
    val mature = Color(StudyStats.LEVEL_COLORS[4])
    Canvas(Modifier.fillMaxWidth().aspectRatio(320f / 140f)) {
        val sc = size.width / 320f
        val w = 320f
        val h = 140f
        val l = 8f
        val r = 8f
        val top = 16f
        val bottom = 20f
        val mx = max(1, ms.added.maxOrNull() ?: 0).toFloat()
        val bw = (w - l - r) / 12f
        val small = TextStyle(color = muted, fontSize = (9f * sc).toSp())
        for (i in 0 until 12) {
            val x0 = (l + i * bw + bw * 0.18f) * sc
            val bwid = bw * 0.64f * sc
            val hn = (h - top - bottom) * ms.added[i] / mx * sc
            val hm = (h - top - bottom) * ms.addedMature[i] / mx * sc
            val base = (h - bottom) * sc
            drawRoundRect(all, Offset(x0, base - hn), Size(bwid, hn), CornerRadius(2f * sc))
            drawRoundRect(mature, Offset(x0, base - hm), Size(bwid, hm), CornerRadius(2f * sc))
            if (ms.added[i] > 0) label(measurer, ms.added[i].toString(), x0 + bwid / 2, base - hn - 7f * sc, small, 1)
            label(measurer, "${ms.months[i].m}월", x0 + bwid / 2, (h - 8) * sc, small, 1)
        }
    }
}
