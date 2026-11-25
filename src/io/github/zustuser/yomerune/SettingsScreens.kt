package io.github.zustuser.yomerune

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings as AndroidSettings
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import androidx.compose.runtime.produceState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

private val LANG_CODES = listOf(Tr.KO, Tr.JA, Tr.EN)
private val LANG_NAMES = listOf("한국어", "日本語", "English")

/** The settings page: three tabs (기본 앱 설정, 단어장 설정, 타자연습 설정). `nav` opens a sub page, `onBack` leaves. */
@Composable
fun SettingsScreen(settings: Settings, tab: Int, onTab: (Int) -> Unit, nav: (String) -> Unit, onBack: () -> Unit) {
    val titles = listOf("기본 앱 설정", "단어장 설정", "타자연습 설정")
    Column(Modifier.fillMaxSize().background(Ui.bg).systemBarsPadding()) {
        AppBar("설정", onBack)
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, bottom = 32.dp)) {
            LargeTitle(titles[tab])
            SettingsTabs(listOf("기본 앱", "단어장", "타자연습"), tab, onTab) // the bar says 설정 already: the tabs are the three parts
            when (tab) {
                1 -> DeckSettingsTab(settings)
                2 -> TypingSettingsTab(settings)
                else -> AppSettingsTab(settings, nav)
            }
        }
    }
}

private fun versionLabel(c: Context): String = try {
    "v" + c.packageManager.getPackageInfo(c.packageName, 0).versionName
} catch (e: android.content.pm.PackageManager.NameNotFoundException) {
    ""
}

// ---------------------------------------------------------------- 기본 앱 설정
@Composable
private fun AppSettingsTab(settings: Settings, nav: (String) -> Unit) {
    val context = LocalContext.current
    var rev by remember { mutableIntStateOf(0) }
    rev.let { }
    val style = settings.bubbleStyle()

    Group { row { LinkRow("LANGUAGE", value = LANG_NAMES[maxOf(0, LANG_CODES.indexOf(settings.language()))]) { nav("lang") } } }
    Group {
        row {
            CheckRow("다크 테마", "설정·단어장·퀴즈 화면을 어두운 색으로 보입니다. LINE 위 오버레이와 말풍선 패널은 그대로입니다", AppTheme.dark) { on ->
                settings.setDarkTheme(on)
                (context as? Activity)?.recreate() // the screen is built again with the other colours
            }
        }
        row {
            CheckRow("앱을 열면 단어장부터 보기", "접근성이 켜져 있거나 저장한 단어가 있을 때. 그 밖에는 홈 화면이 첫 화면입니다", settings.openWordsFirst()) {
                settings.setOpenWordsFirst(it)
                rev++
            }
        }
    }

    // the service and the dictionaries: the status is read again while the dictionaries are being prepared
    var status by remember { mutableStateOf("") }
    LaunchedEffect(Unit) {
        while (true) {
            val eng = when (Engine.state) {
                "ready" -> "읽기 사전: 준비됨 · 영어 뜻 사전(JMdict): 준비됨"
                "loading" -> "준비 중: " + Engine.detail + (if (Services.dictionaryPreparing) "\n(처음 한 번만 걸립니다)" else "")
                "error" -> "준비 오류: " + Engine.error
                else -> "사전: 대기"
            }
            status = "접근성 서비스: " + (if (isServiceEnabled(context)) "켜짐" else "꺼짐") + "\n" + eng + "\n저장한 단어: " + Services.INDEX.size + "개"
            if (Engine.state != "loading" && Engine.state != "idle") {
                delay(3000)
            } else {
                delay(700)
            }
        }
    }
    Group {
        row { TText(status, 14f, modifier = Modifier.padding(16.dp, 12.dp)) }
        row { ActionRow("단어장 열기") { nav("words") } }
        row {
            ActionRow("접근성 설정 열기") {
                if (settings.consent() == Consent.AGREED) {
                    context.startActivity(Intent(AndroidSettings.ACTION_ACCESSIBILITY_SETTINGS))
                } else {
                    TrViews.toast(context, "먼저 접근성 서비스 사용 안내에 동의해 주세요", Toast.LENGTH_LONG).show() // the disclosure comes first
                    nav("consent")
                }
            }
        }
        row {
            ActionRow("앱 정보 열기 (제한된 설정 허용)") {
                context.startActivity(Intent(AndroidSettings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + context.packageName)))
            }
        }
    }
    Footer(
        "직접 설치한 앱은 접근성을 켜기 전에 앱 정보의 ⋮ 메뉴에서 '제한된 설정 허용'이 필요할 수 있습니다.\n" +
            "서비스를 켠 뒤 LINE 채팅방을 열면 말풍선 아래에 후리가나가 나타납니다.\n" +
            "「あ」 버튼을 누르면 오버레이 패널, 길게 누르면 후리가나 켜기/끄기, 끌면 좌우 가장자리로 옮겨집니다.\n" +
            "서비스를 켜 두면 LINE Pay를 쓸 수 없을 수 있습니다."
    )

    Header("후리가나")
    Group {
        row { CheckRow("후리가나 표시", "끄면 말풍선 패널만 사라집니다", settings.labelsOn()) { settings.setLabelsOn(it); rev++ } }
        row { CheckRow("내가 보낸 말풍선에도 표시", "좌우 위치로 구분하는 추정이라 가끔 틀릴 수 있습니다. 끄면 오버레이 패널에서도 내가 보낸 말풍선이 빠집니다", settings.showMine()) { settings.setShowMine(it); rev++ } }
        row {
            CheckRow("하이브리드", "한 줄 말풍선은 글자 위 표시, 2줄 이상은 선택한 방식", style.hybrid) { on ->
                val s = settings.bubbleStyle()
                s.setHybrid(on)
                settings.setBubbleStyle(s)
                rev++
            }
        }
        row { LinkRow("말풍선 패널 방식", "말풍선에 붙는 후리가나를 보여 주는 방법과 색", BubbleStyle.MODE_NAMES[style.mode]) { nav("mode") } }
        row { LinkRow("단어 표시 괄호", "퀴즈와 Anki 앞면에서 저장한 단어를 감쌈", CardFormat.BRACKET_NAMES[settings.exportOptions().bracket]) { nav("bracket") } }
        row {
            ActionRow("버튼 위치 초기화") {
                settings.resetButton()
                YomeruneService.resetButtonPosition()
            }
        }
    }

    Header("읽기 시험")
    var testText by remember { mutableStateOf("今日は学校に行きます。2026年11月9日の予定を確認してください。") }
    var testResult by remember { mutableStateOf("") }
    Group {
        row {
            BasicTextField(
                value = testText, onValueChange = { testText = it }, textStyle = TextStyle(color = Ui.ink, fontSize = 16.sp), cursorBrush = SolidColor(Ui.accent),
                modifier = Modifier.fillMaxWidth().padding(16.dp, 12.dp)
            )
        }
        row {
            ActionRow("읽기 보기") {
                if (!Furigana.isReady()) {
                    testResult = "사전을 불러오는 중입니다…"
                } else {
                    val text = testText
                    Thread {
                        val ws = Furigana.analyze(text)
                        val sb = StringBuilder(Furigana.inline(ws)).append("\n\n")
                        val seen = HashSet<String>()
                        for (w in ws) {
                            if (Furigana.isFuriganaWord(w) && seen.add(w.surface)) {
                                sb.append(w.surface).append("   ").append(w.reading)
                                val parts = w.parts
                                if (parts == null) sb.append("   ").append(Tr.t("(한자별 분해 불가: 단어 단위 읽기)"))
                                else if (parts.count { it.isKanji } > 1) sb.append("   ").append(parts.filter { it.isKanji }.joinToString("  ") { it.text + "=" + it.reading })
                                sb.append('\n')
                            }
                        }
                        (context as? Activity)?.runOnUiThread { testResult = sb.toString() }
                    }.start()
                }
            }
        }
        if (testResult.isNotEmpty()) row { TText(testResult, 15f, modifier = Modifier.padding(16.dp, 12.dp)) }
    }

    Header("Discord")
    Group {
        row { CheckRow("Discord에서도 오버레이 패널 쓰기", "Discord 채팅의 일본어 문장을 패널에 모아 단어장을 만듭니다. 말풍선 아래 후리가나는 LINE에서만 나옵니다", settings.discordOn()) { settings.setDiscordOn(it); rev++ } }
        row {
            ActionRow("화면 구조 진단 시작 (Discord · X)") {
                YomeruneService.lastDump = ""
                YomeruneService.dumpRequested = true
                TrViews.toast(context, "Discord나 X를 열어 읽을 화면(채팅, 게시물, DM)을 잠깐 보여 준 뒤 돌아와서 「진단 결과 복사」를 누르세요", Toast.LENGTH_LONG).show()
            }
        }
        row {
            ActionRow("진단 결과 복사") {
                val d = YomeruneService.lastDump
                if (d.isEmpty()) {
                    TrViews.toast(context, "진단 결과가 아직 없습니다. 진단을 시작하고 Discord나 X 화면을 잠깐 보여 주세요", Toast.LENGTH_LONG).show()
                } else {
                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                    cm.setPrimaryClip(android.content.ClipData.newPlainText("discord-tree", d))
                    TrViews.toast(context, "복사했습니다. 메시지에 붙여 넣어 보내 주세요", Toast.LENGTH_LONG).show()
                }
            }
        }
    }
    Footer("진단 결과에는 지금 Discord나 X 화면에 보이는 글자(메시지·게시물 일부)가 들어 있으니, 보내기 전에 한 번 읽어 보세요. 복사만 하고 어디로도 보내지 않습니다")

    Header("글자 선택 메뉴")
    Group {
        row {
            // the setting is kept like the others (the box answers at once); the menu entry follows it
            CheckRow(
                "다른 앱의 글자 선택 메뉴에 표시", "어느 앱에서든 일본어 문장을 선택하고 나오는 메뉴(⋮ 더보기 안에 있을 수 있음)나 공유 메뉴에서 yomerune를 고르면, 그 문장이 말풍선처럼 읽기와 단어 목록으로 열립니다. 선택하거나 공유해서 넘긴 글자만 읽고 접근성 서비스는 쓰지 않습니다",
                settings.selectMenuOn()
            ) { on ->
                settings.setSelectMenuOn(on)
                SelectTextActivity.sync(context, on)
                rev++
            }
        }
    }

    Header("X (Twitter)")
    Group {
        row {
            CheckRow(
                "X에서도 오버레이 패널 쓰기", "X의 게시물과 DM에 보이는 일본어 문장을 패널에 모아 단어장을 만듭니다. 번역해서 보이는 문장도 읽습니다. 아직 시험 단계라 읽는 규칙이 틀릴 수 있습니다",
                settings.xOn()
            ) {
                settings.setXOn(it)
                rev++
            }
        }
    }
    Footer("X는 일본어가 든 글자를 모두 읽는 기본 규칙으로 읽습니다. 이름 같은 것이 섞이면 위의 「화면 구조 진단」을 보내 주세요. 읽는 앱이 늘어나므로 켜기 전에 「개인정보와 접근성」의 안내를 읽어 주세요")

    Header("")
    Group {
        row {
            LinkRow(
                "개인정보와 접근성", "접근성 서비스가 읽는 것, 동의 상태, 개인정보처리방침", when (settings.consent()) { Consent.AGREED -> "동의함"; Consent.DECLINED -> "동의 안 함"; else -> "확인 전" }
            ) { nav("privacy") }
        }
        row { LinkRow("다른 언어 사전", "단어의 뜻을 영어 대신 다른 나라 말로 보기 (JMdict)", GlossPack.nameOf(settings.glossLang())) { nav("dictlang") } }
        row { LinkRow("백업 · 복원", "저장한 단어와 앱 설정을 압축한 파일로 보관하고 되돌립니다") { nav("backup") } }
        row { LinkRow("정보 · 라이선스", "zustuser가 만든 앱 · 코드 Apache-2.0 · 사전 CC BY-SA 4.0", versionLabel(context)) { nav("about") } }
    }
}

// ---------------------------------------------------------------- 단어장 설정
private fun studyDayLabel(o: DeckOptions): String {
    val day = Scheduler.today(o)
    val d = java.time.LocalDate.ofEpochDay(day.toLong())
    return "오늘의 학습일: " + d.monthValue + "월 " + d.dayOfMonth + "일"
}

@Composable
private fun DeckSettingsTab(settings: Settings) {
    val context = LocalContext.current
    var rev by remember { mutableIntStateOf(0) }
    rev.let { }
    val o = settings.deckOptions()
    val scope = rememberCoroutineScope()
    var askDelete by remember { mutableLongStateOf(-1L) }
    // the words swiped away in the quiz ("다시 보지 않기"): given back to the quiz, or deleted
    val exWords by produceState(emptyList<SavedStore.Vocab>(), rev) {
        value = withContext(Dispatchers.IO) {
            try {
                Services.ensureSaved()
                val s = Services.saved!!
                settings.quizExcluded().mapNotNull { s.vocab(it) }.sortedBy { it.reading }
            } catch (e: Exception) {
                emptyList()
            }
        }
    }
    var exporting by remember { mutableStateOf(false) }
    var askReschedule by remember { mutableStateOf(false) }
    fun save() {
        settings.setDeckOptions(o)
        rev++
    }

    @Composable
    fun step(title: String, hint: String, range: IntArray, get: () -> Int, set: (Int) -> Unit) {
        StepRow(title, hint, get(), range, if (range === DeckOptions.R_REVIEWS || range === DeckOptions.R_CAP) "제한 없음" else null) {
            set(it)
            save()
        }
    }

    Header("하루 한도")
    Group {
        row { step("하루 새 카드 수", "하루에 처음 보는 카드 수 (0이면 새 카드 없음)", DeckOptions.R_NEW, { o.newPerDay }, { o.newPerDay = it }) }
        row { step("하루 복습 최대", "하루에 복습할 카드 수의 상한", DeckOptions.R_REVIEWS, { o.maxReviews }, { o.maxReviews = it }) }
    }
    Header("세션")
    Group { row { step("한 번에 풀 카드 수", "제한 없음이면 오늘 할 카드가 한 번에 모두 나옵니다. 숫자를 정하면 한 번 시작할 때 푸는 카드 수(복습 + 새 카드)의 상한이 되고, 복습이 많이 밀려 있어도 새 카드는 이 수의 3분의 1까지 자리를 남겨 둡니다", DeckOptions.R_CAP, { o.cap }, { o.cap = it }) } }
    Header("틀렸을 때")
    Group { row { step("다시 나오기까지 건너뛸 카드 수", "「모름」을 누른 카드가 다시 나오기까지 사이에 낄 다른 카드 수 (「애매함」은 그 2배)", DeckOptions.R_RETRY, { o.retryGap }, { o.retryGap = it }) } }
    Header("표시 순서")
    Group {
        row { ChoiceRow("새 카드", "새 카드를 내는 순서", listOf("저장한 순서", "무작위"), o.newOrder) { o.newOrder = it; save() } }
        row { ChoiceRow("복습 카드", "복습 카드를 내는 순서", listOf("기한 지난 순", "무작위"), o.reviewOrder) { o.reviewOrder = it; save() } }
    }
    Header("복습 알고리즘 (FSRS)")
    Group {
        row { step("목표 기억률 (%)", "카드를 다시 볼 때 기억하고 있을 확률. 높이면 더 자주 복습합니다 (기본 90)", DeckOptions.R_RETENTION, { o.retention }, { o.retention = it }) }
        row { step("최대 간격 (일)", "한 카드를 다시 보기까지 최대로 벌어지는 일수 (기본 36500)", DeckOptions.R_MAX_INTERVAL, { o.maxInterval }, { o.maxInterval = it }) }
        row { CheckRow("간격 분산", "같은 날 배운 카드가 한꺼번에 돌아오지 않도록 간격을 조금씩 어긋나게 합니다 (같은 카드는 늘 같은 날)", o.fuzz) { o.fuzz = it; save() } }
        row {
            ActionRow(if (askReschedule) "정말 다시 계산" else "모든 카드 일정 다시 계산", destructive = askReschedule) {
                if (!askReschedule) {
                    askReschedule = true
                } else {
                    askReschedule = false
                    scope.launch {
                        val n = withContext(Dispatchers.IO) {
                            try {
                                Services.ensureSaved()
                                Services.saved!!.fsrs = settings.fsrsConfig()
                                Services.saved!!.rescheduleAll()
                            } catch (e: RuntimeException) {
                                -1
                            }
                        }
                        TrViews.toast(context, if (n < 0) "일정을 다시 계산하지 못했습니다" else Tr.k("fsrs.reschedule.done", "n", n.toString()), Toast.LENGTH_LONG).show()
                    }
                }
            }
        }
    }
    Footer("복습 일정은 Anki와 같은 FSRS-6으로 정해집니다. 목표 기억률이나 최대 간격을 바꾼 뒤 「일정 다시 계산」을 누르면 지금까지의 복습 기록으로 모든 카드의 다음 날짜를 새 설정에 맞춰 다시 정합니다")
    Header("카드 표시")
    Group {
        row {
            CheckRow(
                "복습 간격 자세히 보기",
                "켜면 퀴즈 버튼에 「몰랐음」은 <10분, 그 밖에는 1일 · 3일 · 1개월처럼 분·시간·일·개월로 나눠 보여 줍니다. 끄면 「지금 다시」 · 「1일 뒤」로 보입니다",
                o.detail
            ) { o.detail = it; save() }
        }
    }
    Header("하루 기준")
    Group { row { StartTimeRow(o, studyDayLabel(o)) { save() } } }

    Header(if (exWords.isEmpty()) "다시 보지 않는 단어" else "다시 보지 않는 단어 (${exWords.size}개)")
    Group {
        if (exWords.isEmpty()) row { RowItem("없습니다", "플래시 카드에서 카드를 왼쪽으로 밀면 여기에 모입니다") }
        for (v in exWords) {
            row {
                RowItem(v.baseForm + "  " + v.reading, Services.meaningOf(v), trailing = {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Chip("다시 보기") {
                            settings.setQuizExcluded(settings.quizExcluded() - v.id)
                            rev++
                        }
                        if (askDelete == v.id) {
                            Chip("정말 삭제", danger = true) {
                                askDelete = -1L
                                scope.launch {
                                    withContext(Dispatchers.IO) {
                                        try {
                                            // the word and its examples; a sentence no other word refers to goes with them (SavedStore.unsave)
                                            Services.saved!!.unsave(v.id)
                                            Services.reloadIndex(Services.saved!!)
                                        } catch (e: RuntimeException) {
                                            // the word stays in the list
                                        }
                                    }
                                    settings.setQuizExcluded(settings.quizExcluded() - v.id)
                                    rev++
                                }
                            }
                        } else {
                            Chip("삭제", danger = true) { askDelete = v.id }
                        }
                    }
                })
            }
        }
    }
    if (exWords.isNotEmpty()) {
        Group {
            row {
                ActionRow("모두 다시 보기 (${exWords.size}개)") {
                    settings.setQuizExcluded(emptySet())
                    rev++
                }
            }
        }
    }
    Footer("다시 보지 않는 단어는 플래시 카드와 단어 입력에서 모두 빠집니다. 단어장에는 그대로 있고, 여기서 삭제하면 단어와 예문이 지워집니다 (다른 단어가 쓰지 않는 예문 문장은 함께)")

    Header("내보내기")
    Group { row { ActionRow("내보내기 (CSV · Anki)") { exporting = true } } }
    Footer("저장한 단어와 예문을 파일로 내보냅니다 (CSV · Anki). 앱을 지우면 단어도 사라지니 가끔 내보내 두세요")
    if (exporting) ExportDialog(settings) { exporting = false }

    Column(Modifier.padding(top = 24.dp)) {
        Group {
            row {
                ActionRow("기본값으로 되돌리기", destructive = true) {
                    settings.setDeckOptions(DeckOptions())
                    TrViews.toast(context, "단어장 설정을 처음 값으로 되돌렸습니다", Toast.LENGTH_SHORT).show()
                    rev++
                }
            }
        }
        Footer("이 탭의 설정을 모두 처음 값으로 되돌립니다")
    }
}

// ---------------------------------------------------------------- 타자연습 설정
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TypingSettingsTab(settings: Settings) {
    var o by remember { mutableStateOf(settings.typingOptions()) }
    var excluded by remember { mutableStateOf(settings.typingExcluded()) }
    var colorDialog by remember { mutableStateOf<((Int) -> Unit)?>(null) }
    fun change(f: (TypingOptions) -> Unit) {
        val n = o.copy()
        f(n)
        settings.setTypingOptions(n)
        o = n
    }

    Header("입력할 글자")
    Group {
        row { ChoiceRow("무엇을 입력하나요", "원문은 한자를 포함한 문장 그대로, 읽기는 히라가나, 로마자는 읽기를 알파벳으로 보여 주고 알파벳으로 입력합니다", listOf("원문", "읽기(히라가나)", "로마자"), o.mode) { m -> change { it.mode = m } } }
        if (o.mode == TypingOptions.MODE_READING) {
            // the explanation names the state: 가나가키 (katakana as written) or 히라가나가키 (katakana typed as hiragana)
            row {
                CheckRow(
                    "히라가나만",
                    if (o.hiraOnly) "히라가나가키: 가타카나도 히라가나로 입력합니다 (コーヒー → こーひー). 장음 ー는 그대로입니다"
                    else "가나가키: 가타카나는 가타카나 그대로 입력합니다 (コーヒー → コーヒー). 켜면 히라가나가키가 됩니다",
                    o.hiraOnly
                ) { v -> change { it.hiraOnly = v } }
            }
        }
        if (o.mode == TypingOptions.MODE_ROMAJI) {
            row { ChoiceRow("표시할 철자", "입력은 어느 철자든 인정합니다 (shi/si, tsu/tu, kya/kixya …)", listOf("헵번식 (shi, tsu)", "훈령식 (si, tu)"), if (o.kunrei) 1 else 0) { i -> change { it.kunrei = i == 1 } } }
            row { ChoiceRow("표시할 장음 (ー)", "카타카나의 ー를 화면에 이렇게 보여 줍니다", listOf("하이픈 (ko-hi-)", "모음 반복 (koohii)"), if (o.lvShowRepeat) 1 else 0) { i -> change { it.lvShowRepeat = i == 1 } } }
            row {
                Column(Modifier.fillMaxWidth().padding(16.dp, 12.dp)) {
                    TText("장음 (ー)으로 인정할 입력", 16f)
                    TText("화면에 보이는 방식은 항상 정답입니다. 아래에서 더 고르면 그것도 정답이 됩니다 (koohii, kohi …)", 12.5f, Ui.muted, modifier = Modifier.padding(top = 2.dp))
                    FlowRow(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Chip("하이픈 ( - )", selected = !o.lvShowRepeat || o.lvHyphen) { if (o.lvShowRepeat) change { it.lvHyphen = !it.lvHyphen } }
                        Chip("앞 모음 반복", selected = o.lvShowRepeat || o.lvRepeat) { if (!o.lvShowRepeat) change { it.lvRepeat = !it.lvRepeat } }
                        Chip("ー 생략", selected = o.lvSkip) { change { it.lvSkip = !it.lvSkip } }
                    }
                }
            }
            row { CheckRow("단어마다 띄어 보이기", "띄어쓰기는 입력하지 않아도 됩니다", o.gap) { v -> change { it.gap = v } } }
        }
        row { ChoiceRow("문장 순서", null, listOf("저장한 순서", "무작위"), if (o.random) 1 else 0) { i -> change { it.random = i == 1 } } }
        row { CheckRow("정답이면 바로 다음 문장으로", "오타 없이 입력하면 ✓를 잠깐 보인 뒤 바로 넘어갑니다. 끄면 「다음 문장」 버튼을 눌러야 합니다", o.auto) { v -> change { it.auto = v } } }
        if (o.mode != TypingOptions.MODE_TEXT) {
            row { CheckRow("입력할 글자 가리기", "연습을 시작할 때 입력할 글자를 형광펜으로 지운 것처럼 가립니다. 연습 화면에서 그 글자를 눌러 켜고 끌 수 있습니다", o.hide) { v -> change { it.hide = v } } }
        }
        row { CheckRow("전각·반각을 같게 보기", "１０과 10, ！과 !를 같은 글자로 판정합니다", o.fold) { v -> change { it.fold = v } } }
    }

    Header("기호 숨기기")
    Group {
        row { CheckRow("괄호와 괄호 안의 글자", "(笑)나 【お知らせ】처럼 괄호로 감싼 부분을 괄호째 입력하지 않습니다", o.brackets) { v -> change { it.brackets = v } } }
        if (o.brackets) {
            row {
                Column(Modifier.fillMaxWidth().padding(16.dp, 12.dp)) {
                    TText("괄호의 종류", 16f)
                    TText("고른 괄호만 빼고, 나머지(예: 대사의 「 」)는 그대로 입력합니다", 12.5f, Ui.muted, modifier = Modifier.padding(top = 2.dp))
                    FlowRow(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        for (p in TypingEngine.PAIRS) {
                            Chip(p[0] + " " + p[1], selected = o.open.contains(p[0])) { change { n -> if (n.open.contains(p[0])) n.open.remove(p[0]) else n.open.add(p[0]) } }
                        }
                    }
                }
            }
        }
        row { CheckRow("이모지·특수 기호", "😊 ♪ ★ 같은 그림 글자를 입력하지 않습니다", o.emoji) { v -> change { it.emoji = v } } }
        row { CheckRow("문장부호", "。、！？… 같은 부호를 입력하지 않습니다", o.punct) { v -> change { it.punct = v } } }
        row { CheckRow("공백", "띄어쓰기를 입력하지 않습니다", o.space) { v -> change { it.space = v } } }
    }
    // how the sample sentence looks with these settings
    val sample = TypingEngine.build("今日は楽しかったです(笑)😊", listOf(arrayOf("今日", "きょう"), arrayOf("は", ""), arrayOf("楽", "たの"), arrayOf("しかったです(笑)😊", "")), o)
    Column(Modifier.padding(top = 8.dp).fillMaxWidth().background(Ui.card, RoundedCornerShape(12.dp)).padding(14.dp)) {
        Text(sample.disp.joinToString("") { it.text }, color = Ui.ink, fontSize = 18.sp)
        TText("입력할 글자: " + sample.targetString(), 12f, Ui.muted)
    }
    Footer("위 설정으로 이 문장은 이렇게 보입니다")

    Header("후리가나")
    Group {
        row {
            Column(Modifier.fillMaxWidth().padding(16.dp, 4.dp)) {
                ColorRow("후리가나 글자 색", "", RT_COLORS, RT_NAMES, ColorSetting.parse(o.rtColor) ?: 0, onCustom = { colorDialog = { c -> change { it.rtColor = ColorSetting.hex(c) } } }) { c -> change { it.rtColor = ColorSetting.hex(c) } }
                ColorRow(
                    "후리가나 배경 색", "없음도 고를 수 있습니다", RT_BGS, RT_BG_NAMES, ColorSetting.parse(o.rtBg) ?: 0, withNone = true, noneSelected = o.rtBg == "none",
                    onNone = { change { it.rtBg = "none" } }, onCustom = { colorDialog = { c -> change { it.rtBg = ColorSetting.hex(c) } } }
                ) { c -> change { it.rtBg = ColorSetting.hex(c) } }
                if (o.rtBg != "none") PercentRow("배경 투명도", "", 0, 100, o.rtAlpha) { v -> change { it.rtAlpha = v } }
            }
        }
    }

    Footer("연습 화면에서는 카드를 누르면 후리가나가 나옵니다. 여기서는 그 색을 정합니다")

    Header("사용하지 않는 문장 관리")
    Group {
        if (excluded.isEmpty()) {
            row { RowItem("보지 않기로 한 문장이 없습니다", "타자연습 화면에서 문장을 왼쪽으로 밀어 뺀 문장이 여기에 모입니다") }
        }
        for (text in excluded.sorted()) {
            row {
                Row(Modifier.fillMaxWidth().padding(16.dp, 8.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    Text(text, color = Ui.ink, fontSize = 14.sp, modifier = Modifier.weight(1f), maxLines = 2)
                    Chip("다시 사용") {
                        excluded = excluded - text
                        settings.setTypingExcluded(excluded)
                    }
                }
            }
        }
    }
    if (excluded.isNotEmpty()) {
        Group { row { ActionRow("모두 다시 사용 (${excluded.size}개)") { excluded = emptySet(); settings.setTypingExcluded(excluded) } } }
    }
    Footer("단어장의 단어와 예문은 지워지지 않습니다. 타자연습에서만 빠집니다")
    colorDialog?.let { cb -> ColorInputDialog(onDismiss = { colorDialog = null }) { cb(it); colorDialog = null } }
}

// ---------------------------------------------------------------- sub pages
@Composable
fun LanguagePage(settings: Settings, onBack: () -> Unit) {
    val context = LocalContext.current
    SubPage("LANGUAGE", onBack) {
        val pick = { code: String ->
            if (settings.languageChoice() != code) {
                settings.setLanguage(code)
                (context as? Activity)?.recreate() // redraws every text in the new language
            }
        }
        CardBox {
            RadioRow("기기 언어 따르기", settings.languageChoice() == Tr.AUTO) { pick(Tr.AUTO) }
            LANG_CODES.forEachIndexed { i, code -> RadioRow(LANG_NAMES[i], settings.languageChoice() == code) { pick(code) } }
        }
        TText("앱 화면에 쓰는 언어입니다. 「기기 언어 따르기」는 휴대폰 언어가 한국어나 일본어면 그 언어로, 그 밖의 언어면 영어로 보여 줍니다. 단어의 뜻 언어는 「다른 언어 사전」에서 따로 고릅니다.", 12f, Ui.muted, modifier = Modifier.padding(horizontal = 4.dp))
    }
}

@Composable
fun BracketPage(settings: Settings, onBack: () -> Unit) {
    var rev by remember { mutableIntStateOf(0) }
    rev.let { }
    val o = settings.exportOptions()
    SubPage("단어 표시 괄호", onBack) {
        CardBox {
            CardFormat.BRACKET_NAMES.forEachIndexed { i, name ->
                RadioRow(name, o.bracket == i) {
                    val n = settings.exportOptions() // read again so that other export choices made meanwhile are kept
                    n.bracket = i
                    settings.setExportOptions(n)
                    rev++
                }
            }
        }
        Text("傘を" + CardFormat.BRACKETS[o.bracket][0] + "持っ" + CardFormat.BRACKETS[o.bracket][1] + "て行ってください。", color = Ui.ink, fontSize = 18.sp, modifier = Modifier.padding(4.dp, 4.dp, 4.dp, 0.dp))
    }
}

@Composable
fun AboutPage(onBack: () -> Unit) {
    val context = LocalContext.current
    SubPage("정보 · 라이선스", onBack) {
        Header("yomerune")
        Group {
            row { RowItem("만든 사람", "zustuser · zustuser@proton.me") }
            row { RowItem("버전", versionLabel(context).removePrefix("v")) }
            row { RowItem("라이선스", "앱의 코드는 Apache License 2.0, 사전 데이터는 CC BY-SA 4.0입니다") }
        }
        Footer("LINE · LY Corporation · Discord · X와 무관한 비공식 개인용 도구입니다.")
        Header("사용한 자료")
        BulletList(Licenses.CREDITS)
        Footer("제3자 고지문의 전문(영어)은 이 화면 아래쪽에 이어서 나옵니다.")
        CardBox { Text(Licenses.thirdParty(context), color = Ui.ink, fontSize = 11.sp, fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace) }
    }
}

/** A sub page: the bar with a back chevron, then scrolling content. */
@Composable
fun SubPage(title: String, onBack: () -> Unit, content: @Composable () -> Unit) {
    Column(Modifier.fillMaxSize().background(Ui.bg).systemBarsPadding()) {
        AppBar(title, onBack)
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(start = 12.dp, top = 12.dp, end = 12.dp, bottom = 24.dp)) { content() }
    }
}

// ---------------------------------------------------------------- shared colour palettes and the hex input
val RT_NAMES = listOf("진한 파랑", "검정", "빨강", "초록", "보라", "흰색", "연한 파랑")
val RT_COLORS = intArrayOf(0xFF1B3F8F.toInt(), 0xFF000000.toInt(), 0xFFC0332D.toInt(), 0xFF1E7F3F.toInt(), 0xFF7A3FB5.toInt(), 0xFFFFFFFF.toInt(), 0xFF8AB4F8.toInt())
val RT_BG_NAMES = listOf("흰색", "연노랑", "연파랑", "연두", "검정", "어두운 회색")
val RT_BGS = intArrayOf(0xFFFFFFFF.toInt(), 0xFFFFF3B0.toInt(), 0xFFCFE2FF.toInt(), 0xFFC8F0C8.toInt(), 0xFF000000.toInt(), 0xFF33373D.toInt())

/** "직접 입력": a #RRGGBB value. */
@Composable
fun ColorInputDialog(onDismiss: () -> Unit, onColor: (Int) -> Unit) {
    val context = LocalContext.current
    var text by remember { mutableStateOf("") }
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        title = { TText("색 입력", 18f, bold = true) },
        text = {
            BasicTextField(
                value = text, onValueChange = { text = it }, singleLine = true, textStyle = TextStyle(color = Ui.ink, fontSize = 16.sp), cursorBrush = SolidColor(Ui.accent),
                modifier = Modifier.fillMaxWidth().border(1.dp, Ui.line, RoundedCornerShape(8.dp)).padding(12.dp),
                decorationBox = { inner -> Box { if (text.isEmpty()) TText("#RRGGBB 형식으로 입력하세요", 14f, Ui.muted); inner() } }
            )
        },
        confirmButton = {
            Box(Modifier.clickable {
                val c = ColorSetting.parse(text)
                if (c == null) TrViews.toast(context, "#RRGGBB 형식으로 입력하세요", Toast.LENGTH_SHORT).show() else onColor(c)
            }.padding(12.dp)) { TText("확인", 15f, Ui.accent, bold = true) }
        },
        dismissButton = { Box(Modifier.clickable(onClick = onDismiss).padding(12.dp)) { TText("취소", 15f, Ui.muted) } }
    )
}
