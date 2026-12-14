package io.github.zustuser.yomerune

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import java.text.DateFormat
import java.util.Date

private val CD_BG_NAMES = listOf("흰색", "연회색", "연파랑", "연두", "연노랑", "어두운 회색", "어두운 초록", "검정")
private val CD_BGS = intArrayOf(0xFFFFFFFF.toInt(), 0xFFF1F3F5.toInt(), 0xFFCFE2FF.toInt(), 0xFFC8F0C8.toInt(), 0xFFFFF3B0.toInt(), 0xFF33373D.toInt(), 0xFF2F5D3C.toInt(), 0xFF000000.toInt())
private val CD_INK_NAMES = listOf("검정", "진한 회색", "흰색", "밝은 회색")
private val CD_INKS = intArrayOf(0xFF1C2127.toInt(), 0xFF3A3F47.toInt(), 0xFFFFFFFF.toInt(), 0xFFE8EAED.toInt())
private val UL_BG_NAMES = listOf("연노랑", "흰색", "연회색", "어두운 회색", "검정")
private val UL_BGS = intArrayOf(0xFFFFF7D6.toInt(), 0xFFFFFFFF.toInt(), 0xFFE9EDF2.toInt(), 0xFF33373D.toInt(), 0xFF000000.toInt())
private val UL_INK_NAMES = listOf("검정", "흰색", "진한 파랑", "빨강")
private val UL_INKS = intArrayOf(0xFF202124.toInt(), 0xFFFFFFFF.toInt(), 0xFF1B3F8F.toInt(), 0xFFC0332D.toInt())
private val MODE_DESC = listOf(
    "말풍선 아래에 단어(읽기) 한 줄을 붙입니다. 가장 안정적이라 기본값입니다.",
    "말풍선 글자 바로 위에 읽기를 얹습니다. 기기에서 글자 위치가 나올 때만 쓸 수 있습니다.",
    "말풍선 자리에 카드를 덮고 정식 루비로 보여 줍니다. 아래 말풍선을 가릴 수 있습니다."
)

/** The bubble panel style page (docs/PLAN.md 4.9.8): the mode, a pinned preview, the colours of each mode and the hybrid. */
@Composable
fun BubbleStylePage(settings: Settings, onBack: () -> Unit) {
    val context = LocalContext.current
    var rev by remember { mutableIntStateOf(0) }
    var previewDark by remember { mutableStateOf(false) }
    var folded by remember { mutableStateOf(settings.previewFolded()) }
    var colorDialog by remember { mutableStateOf<((Int) -> Unit)?>(null) }
    val style = remember { settings.bubbleStyle() }
    rev.let { }

    /** Saves the style (the service redraws over LINE at once) and redraws the preview and the settings below it. */
    fun changed() {
        settings.setBubbleStyle(style)
        rev++
    }

    val modes = if (style.hybrid) listOf(BubbleStyle.UNDER, BubbleStyle.COVER) else listOf(BubbleStyle.UNDER, BubbleStyle.ABOVE, BubbleStyle.COVER)

    @Composable
    fun quickRow(lightLabel: String, darkLabel: String, light: () -> Unit, dark: () -> Unit) {
        Row(Modifier.padding(bottom = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            TText("빠른 설정", 12f, Ui.muted)
            Chip(lightLabel) { light(); previewDark = false; changed() }
            Chip(darkLabel) { dark(); previewDark = true; changed() }
            Chip("기본값") { light(); previewDark = false; changed() } // the light preset is the default look of every mode
        }
    }

    @Composable
    fun warning(result: Int) {
        val m = ColorSetting.message(result)
        if (m != null) TText(m, 12f, Ui.warn, modifier = Modifier.padding(top = 8.dp))
    }

    @Composable
    fun readingColors() {
        quickRow("밝은 말풍선용", "어두운 말풍선용", { style.presetAbove(false) }, { style.presetAbove(true) })
        ColorRow("읽기 글자 색", "한자 위에 얹는 읽기", RT_COLORS, RT_NAMES, style.aboveInk, onCustom = { colorDialog = { c -> style.aboveInk = c; changed() } }) { style.aboveInk = it; changed() }
        ColorRow(
            "글자 뒤 배경", "읽기 뒤에 까는 색 (없음 가능)", RT_BGS, RT_BG_NAMES, style.aboveBg, withNone = true, noneSelected = style.aboveNone,
            onNone = { style.aboveNone = true; changed() }, onCustom = { colorDialog = { c -> style.aboveBg = c; style.aboveNone = false; changed() } }
        ) { style.aboveBg = it; style.aboveNone = false; changed() }
        if (!style.aboveNone) PercentRow("배경 투명도", "", 0, 100, style.aboveBgPercent) { style.aboveBgPercent = it; changed() }
        warning(ColorSetting.check(style.aboveInk, style.aboveHasBg(), style.aboveBg, style.aboveBgPercent))
    }

    @Composable
    fun fitRows() {
        CheckRow("겹치면 읽기 크기 줄이기", "옆 읽기와 겹치는 곳만 글자를 작게 맞춥니다", style.aboveFit) { style.aboveFit = it; changed() }
        if (style.aboveFit) PercentRow("가장 작은 크기", "", 40, 90, style.aboveFitMin) { style.aboveFitMin = it; changed() }
    }

    @Composable
    fun probeBlock() {
        Column(Modifier.padding(top = 12.dp)) {
            TText("글자 위치 확인", 13.5f, bold = true)
            val hy = style.hybrid
            val s = if (settings.probeTime() == 0L) {
                if (hy) "아직 확인하지 않았습니다. 「하이브리드」를 켜고 LINE 채팅방을 열어 보세요." else "아직 확인하지 않았습니다. 「글자 위 표시」를 고르고 LINE 채팅방을 열어 보세요."
            } else {
                "말풍선 " + settings.probeTotal() + "개 중 " + settings.probeOk() + "개에서 글자 위치를 받았습니다 · " +
                    DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(settings.probeTime()))
            }
            TText(s, 12f, Ui.muted)
            TText(
                if (hy) "글자 위치를 받지 못한 말풍선은 한 줄이어도 위에서 고른 방식으로 보여 줍니다."
                else "글자 위치를 받지 못한 말풍선에는 아무것도 표시하지 않습니다. 위 옵션을 켜면 그 말풍선만 아래 줄로 보여 줍니다.", 11.5f, Ui.muted
            )
            Box(Modifier.padding(top = 8.dp)) {
                Chip("글자 위치 탐침 시작") {
                    YomeruneService.requestProbe()
                    TrViews.toast(context, "LINE 채팅방을 열면 자동으로 검사합니다.", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    Column(Modifier.fillMaxSize().background(Ui.bg).systemBarsPadding()) {
        AppBar("말풍선 패널 방식", onBack)
        // pinned card: drop-down, description, preview; it stays at the top while the settings below scroll
        Column(Modifier.fillMaxWidth().padding(12.dp, 10.dp, 12.dp, 6.dp).background(Ui.card, RoundedCornerShape(12.dp)).padding(16.dp, 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                var menu by remember { mutableStateOf(false) }
                Box(Modifier.weight(1f)) {
                    Row(
                        Modifier.fillMaxWidth().border(1.dp, Ui.line, RoundedCornerShape(10.dp)).clickable { menu = true }.padding(12.dp, 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TText(BubbleStyle.MODE_NAMES[style.mode], 15f, modifier = Modifier.weight(1f))
                        Text("▾", color = Ui.muted)
                    }
                    DropdownMenu(containerColor = Ui.card, expanded = menu, onDismissRequest = { menu = false }) {
                        for (m in modes) DropdownMenuItem(text = { TText(BubbleStyle.MODE_NAMES[m], 15f) }, onClick = { menu = false; if (m != style.mode) { style.mode = m; changed() } })
                    }
                }
                Box(Modifier.clickable { folded = !folded; settings.setPreviewFolded(folded) }.padding(10.dp, 8.dp, 4.dp, 8.dp)) { TText(if (folded) "펴기 ▾" else "접기 ▴", 13f, Ui.accent, bold = true) }
            }
            if (!folded) {
                Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    TText(MODE_DESC[style.mode], 11.5f, Ui.muted, modifier = Modifier.weight(1f).padding(end = 8.dp))
                    Box(Modifier.border(1.dp, Ui.line, RoundedCornerShape(16.dp)).clickable { previewDark = !previewDark }.padding(12.dp, 6.dp)) { TText(if (previewDark) "☾ 어둡게" else "☀ 밝게", 12.5f, bold = true) }
                }
                AndroidView(
                    factory = { ctx -> PreviewView(ctx) },
                    update = { v ->
                        rev.let { }
                        v.set(style, previewDark)
                    },
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp)
                )
            }
        }
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp, 0.dp, 12.dp, 24.dp)) {
            TText("모양 설정", 13f, bold = true, modifier = Modifier.padding(start = 2.dp, top = 4.dp, bottom = 6.dp))
            CardBox {
                when (style.mode) {
                    BubbleStyle.ABOVE -> {
                        readingColors()
                        CheckRow("글자 위치를 받지 못하면 아래 줄로 대신 보이기", null, style.aboveFallback) { style.aboveFallback = it; changed() }
                        fitRows()
                        probeBlock()
                    }
                    BubbleStyle.COVER -> {
                        quickRow("밝은 카드", "어두운 카드", { style.presetCover(false) }, { style.presetCover(true) })
                        ColorRow("받은 말풍선 색", "상대가 보낸 말풍선을 덮는 카드", CD_BGS, CD_BG_NAMES, style.coverBg, onCustom = { colorDialog = { c -> style.coverBg = c; changed() } }) { style.coverBg = it; changed() }
                        ColorRow("내 말풍선 색", "내가 보낸 말풍선을 덮는 카드", CD_BGS, CD_BG_NAMES, style.coverBgMine, onCustom = { colorDialog = { c -> style.coverBgMine = c; changed() } }) { style.coverBgMine = it; changed() }
                        PercentRow("카드 투명도", "낮추면 아래 원문이 비칩니다", 40, 100, style.coverPercent) { style.coverPercent = it; changed() }
                        ColorRow("본문 글자 색", "", CD_INKS, CD_INK_NAMES, style.coverInk, onCustom = { colorDialog = { c -> style.coverInk = c; changed() } }) { style.coverInk = it; changed() }
                        ColorRow("읽기 글자 색", "", RT_COLORS, RT_NAMES, style.coverRt, onCustom = { colorDialog = { c -> style.coverRt = c; changed() } }) { style.coverRt = it; changed() }
                        var worst = ColorSetting.OK
                        for (bg in intArrayOf(style.coverBg, style.coverBgMine)) {
                            worst = maxOf(worst, maxOf(ColorSetting.check(style.coverInk, true, bg, 100), ColorSetting.check(style.coverRt, true, bg, 100)))
                        }
                        warning(worst)
                    }
                    else -> {
                        quickRow("밝은 말풍선용", "어두운 말풍선용", { style.presetUnder(false) }, { style.presetUnder(true) })
                        ColorRow("줄 배경색", "말풍선 아래 한 줄의 배경", UL_BGS, UL_BG_NAMES, style.underBg, onCustom = { colorDialog = { c -> style.underBg = c; changed() } }) { style.underBg = it; changed() }
                        ColorRow("글자 색", "단어(읽기) 글자", UL_INKS, UL_INK_NAMES, style.underInk, onCustom = { colorDialog = { c -> style.underInk = c; changed() } }) { style.underInk = it; changed() }
                        warning(ColorSetting.check(style.underInk, true, style.underBg, 100))
                    }
                }
                // the hybrid
                TText("하이브리드", 13f, bold = true, modifier = Modifier.padding(top = 18.dp, bottom = 2.dp))
                TText("한 줄 말풍선은 글자 위, 2줄 이상은 위에서 고른 방식", 11.5f, Ui.muted)
                CheckRow("하이브리드 사용", null, style.hybrid) { style.setHybrid(it); changed() } // the drop-down offers other modes now
                if (style.hybrid) {
                    CheckRow("패널 방식 색 따라가기", if (style.aboveFollow) "글자 위 읽기도 위에서 정한 색을 씁니다" else "끄면 글자 위 읽기 색을 따로 정합니다", style.aboveFollow) { style.aboveFollow = it; changed() }
                    if (!style.aboveFollow) readingColors()
                    fitRows()
                    probeBlock()
                }
            }
        }
    }
    colorDialog?.let { cb -> ColorInputDialog(onDismiss = { colorDialog = null }) { cb(it); colorDialog = null } }
}
