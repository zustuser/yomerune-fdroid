package io.github.zustuser.yomerune

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.provider.Settings as AndroidSettings
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/**
 * The app (docs/PLAN.md 4.14, prototype v37), all in Jetpack Compose: the home page (word list and typing practice), the word list, the
 * typing practice, the settings with three tabs and their sub pages. One activity; the pages are a path such as "home>settings:2>lang" that
 * survives a recreate (a language or theme change). The overlay over LINE and the word sheet it opens stay View-based (they are windows of the
 * accessibility service).
 */
class MainActivity : ComponentActivity() {
    private lateinit var settings: Settings
    private var trVersion = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        AppTheme.apply(this) // the colours and the window theme (light or dark) before anything is built
        setTheme(AppTheme.plainTheme(this))
        super.onCreate(savedInstanceState)
        settings = Settings(this)
        SelectTextActivity.sync(this, settings.selectMenuOn()) // the menu entry follows the setting (a restore or an update may have left it otherwise)
        Services.appContext = applicationContext
        trVersion = Tr.version()
        title = Tr.t("yomerune 설정")
        var start = "home"
        if (savedInstanceState == null) {
            val screen = intent.getStringExtra(EXTRA_SCREEN)
            if (screen != null) {
                start = screen
            } else if (settings.openWordsFirst() && Intent.ACTION_MAIN == intent.action && intent.hasCategory(Intent.CATEGORY_LAUNCHER) &&
                (isServiceEnabled(this) || hasSavedWords())
            ) {
                start = "home>words" // a fresh start from the launcher: the word list first, back returns to the home page
            }
            if (settings.consent() == Consent.NONE) start = "consent" // the accessibility disclosure comes first until the user has answered
        }
        setContent { App(start) }
        Engine.ensure(this, null)
    }

    override fun onResume() {
        super.onResume()
        if (trVersion != Tr.version()) recreate() // the language was changed
    }

    override fun onStart() {
        super.onStart()
        YomeruneService.setWordListOpen(true) // one of our screens is on screen: keep the overlay windows away
    }

    override fun onStop() {
        super.onStop()
        YomeruneService.setWordListOpen(false)
    }

    /** The text of a saved sentence (the database is opened if it is not yet), or null. */
    private fun savedSentence(id: Long): String? = try {
        Services.ensureSaved()
        Services.saved!!.sentenceText(id)
    } catch (e: java.io.IOException) {
        null
    } catch (e: RuntimeException) {
        null
    }

    /** Whether any word is saved: opens the database (a few milliseconds) if it is not open yet. */
    private fun hasSavedWords(): Boolean = try {
        Services.ensureSaved()
        Services.INDEX.isNotEmpty()
    } catch (e: java.io.IOException) {
        false
    } catch (e: RuntimeException) {
        false
    }

    @Composable
    private fun App(start: String) {
        var path by rememberSaveable { mutableStateOf(start) }
        val stack = path.split(">")
        val top = stack.last()
        val page = top.substringBefore(":")
        fun push(s: String) {
            path = "$path>$s"
        }
        fun pop() {
            path = stack.dropLast(1).joinToString(">")
        }
        BackHandler(enabled = stack.size > 1) { pop() }
        Box(Modifier.fillMaxSize().background(Ui.bg)) {
            when (page) {
                "words" -> WordsScreen(
                    settings, ::pop, { push("settings:1") }, { startActivity(Intent(this@MainActivity, QuizActivity::class.java)) }, { push("add") },
                    onOpenSentence = { id -> push("add:s$id") } // a saved sentence (an example, a found sentence): its words can be added once more
                )
                "add" -> {
                    // "add:s12" = the page with the saved sentence 12 in it, locked; "add" = free input
                    val given = top.substringAfter(":", "").removePrefix("s").toLongOrNull()?.let { savedSentence(it) }
                    SentenceAddScreen(settings, given ?: "", ::pop, locked = given != null)
                }
                "typing" -> TypingScreen(settings, ::pop, { push("settings:2") })
                "kana" -> KanaHomeScreen(settings, ::pop) { script -> push("kdeck:$script") }
                "kdeck" -> top.substringAfter(":", Kana.HIRA).let { script -> KanaDeckScreen(settings, script, ::pop) { more -> push("kquiz:$script" + if (more) ":more" else "") } }
                "kquiz" -> top.substringAfter(":", Kana.HIRA).split(":").let { a -> KanaQuizScreen(settings, a[0], ::pop, more = a.getOrNull(1) == "more") }
                "stats" -> StatsScreen(settings, ::pop)
                "settings" -> SettingsScreen(
                    settings, top.substringAfter(":", "0").toIntOrNull() ?: 0,
                    { t -> path = (stack.dropLast(1) + "settings:$t").joinToString(">") }, ::push, ::pop
                )
                "mode" -> BubbleStylePage(settings, ::pop)
                "bracket" -> BracketPage(settings, ::pop)
                "lang" -> LanguagePage(settings, ::pop)
                "backup" -> BackupPage(settings, ::pop)
                "dictlang" -> DictLangPage(settings, ::pop)
                "about" -> AboutPage(onDeveloper = { push("dev") }, onBack = ::pop)
                "dev" -> DevPage(settings, ::pop)
                "consent" -> ConsentScreen(settings, { push("policy") }) { if (stack.size > 1) pop() else path = "home" }
                "privacy" -> PrivacyPage(settings, ::pop, ::push)
                "policy" -> PolicyPage(::pop)
                else -> HomeScreen(settings, ::push)
            }
        }
    }

    companion object {
        /** An extra of the intent that opens the app at a page: "words", "typing", "settings:1" … */
        const val EXTRA_SCREEN = "screen"
    }
}

/** Whether the accessibility service of the app is switched on (its entry in the system's list of enabled services). */
fun isServiceEnabled(c: Context): Boolean {
    val s = AndroidSettings.Secure.getString(c.contentResolver, AndroidSettings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
    return s != null && s.contains(c.packageName + "/")
}

private class HomeData(val words: Int, val due: Int, val pool: Int, val today: Int, val a11y: Boolean, val study: StudyData, val kana: KanaSummary)

/** The home page: the word list and the typing practice as two cards (the typing card shows the sentences typed today). */
@Composable
fun HomeScreen(settings: Settings, nav: (String) -> Unit) {
    val context = LocalContext.current
    var data by remember { mutableStateOf<HomeData?>(null) }
    // the numbers are read again whenever the page is shown again (back from the background the next day, back from the quiz) and when
    // the day of the deck turns while the page stays on screen; before, they were read once and the 단어장 card kept yesterday's 100 %
    var tick by remember { mutableIntStateOf(0) }
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner) {
        var replay = owner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) // an observer added to a resumed page is told about that resume at once
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                if (replay) replay = false else tick++
            }
        }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }
    LaunchedEffect(data) {
        val shown = data?.study?.today ?: return@LaunchedEffect
        while (true) {
            delay(60_000L)
            if (Scheduler.today(settings.deckOptions()) != shown) {
                tick++
                break
            }
        }
    }
    LaunchedEffect(tick) {
        data = withContext(Dispatchers.IO) {
            try {
                Services.ensureSaved()
                val s = Services.saved!!
                val study = loadStudyData(settings, s, settings.deckOptions())
                val opts = settings.typingOptions()
                val excluded = settings.typingExcluded()
                val pool = typingPool(s.typingSentences(), excluded, opts).size
                HomeData(Services.INDEX.size, study.left, pool, study.history.t(study.today), isServiceEnabled(context), study, kanaSummary(settings))
            } catch (e: Exception) {
                null
            }
        }
    }
    val d = data
    Column(Modifier.fillMaxSize().systemBarsPadding().verticalScroll(rememberScrollState()).padding(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TText("yomerune", 28f, bold = true, modifier = Modifier.weight(1f))
            Box(Modifier.padding(8.dp)) { GearButton(22f) { nav("settings:0") } }
        }
        val notice = if (d == null) Consent.Notice.NONE else Consent.notice(settings.consent(), d.a11y, AdvancedProtection.isOn(context))
        when (notice) {
            Consent.Notice.ADVANCED_PROTECTION -> HomeNotice("고급 보호 모드가 켜져 있습니다", "Android 17의 고급 보호 모드에서는 접근성 서비스를 켤 수 없어 후리가나를 표시할 수 없습니다. 단어장·퀴즈·타자연습은 쓸 수 있습니다.", null, true, null)
            Consent.Notice.ASK -> HomeNotice("접근성 서비스 사용 안내를 먼저 확인해 주세요", "접근성 서비스를 켜기 전에 이 앱이 무엇을 읽고 어디에 쓰는지 확인하고 동의해야 합니다.", "안내 보기 ›", false) { nav("consent") }
            Consent.Notice.OPEN_SETTINGS -> HomeNotice("먼저 접근성 서비스를 켜 주세요", "LINE 채팅방의 말풍선에 후리가나를 붙이려면 접근성 서비스가 필요합니다.", "접근성 설정 열기 ›", false) {
                context.startActivity(Intent(AndroidSettings.ACTION_ACCESSIBILITY_SETTINGS)) // only after the user agreed (the notice says so)
            }
            else -> {}
        }
        StudyWidget(d?.study, settings.statsRange(), settings.statsGoalVocab(), settings.statsGoalTyping(), Modifier.padding(top = 12.dp)) { nav("stats") }
        val pct = if (d == null || d.words == 0) null else StudyStats.todayPercent(d.study.done, d.study.left)
        HomeCard(
            "📖", "단어장", if (pct == null) null else "오늘 $pct%",
            if (d == null || d.words == 0) "저장한 단어가 없습니다" else "저장한 단어 ${d.words}개 · 오늘 복습 ${d.due}장", Modifier.padding(top = 14.dp), highlightBadge = (pct ?: 0) > 0
        ) { nav("words") }
        HomeCard(
            "⌨", "타자연습", if (d == null) null else "오늘 ${d.today}문장",
            if (d == null || d.pool == 0) "연습할 문장이 없습니다" else "저장한 문장으로 연습 · 연습할 문장 ${d.pool}개", Modifier.padding(top = 12.dp), highlightBadge = (d?.today ?: 0) > 0
        ) { nav("typing") }
        // 기초문자 (docs/KANA_PLAN.md): the two kana decks, third below the typing practice; a thin あ like the line icons of the other cards.
        // No 「오늘 N장」 badge (user decision 2026-12-14): the two rates are enough here, the page inside shows today's cards.
        HomeCard(
            "あ", "기초문자", null,
            if (d == null) "" else "히라가나 ${d.kana.hira}% · 가타카나 ${d.kana.kata}%", Modifier.padding(top = 12.dp), iconWeight = FontWeight.Light
        ) { nav("kana") }
        TText(
            if (settings.consent() == Consent.DECLINED) "접근성 서비스 사용에 동의하지 않음 · 단어장만 사용 중" else if (d != null && d.a11y) "접근성 서비스 켜짐" else "접근성 서비스 꺼짐", 12.5f, Ui.muted,
            modifier = Modifier.padding(start = 4.dp, top = 16.dp)
        )
    }
}

/** A notice at the top of the home page about the accessibility service (docs/PLAY_UI_PROTOTYPE.md). */
@Composable
private fun HomeNotice(title: String, text: String, action: String?, warning: Boolean, onAction: (() -> Unit)?) {
    Column(Modifier.fillMaxWidth().padding(top = 12.dp).background(if (warning) Ui.warn.copy(alpha = 0.25f) else Ui.tint, RoundedCornerShape(14.dp)).padding(14.dp)) {
        TText(title, 15f, bold = true)
        TText(text, 13f, Ui.muted, modifier = Modifier.padding(top = 4.dp))
        if (action != null && onAction != null) Box(Modifier.padding(top = 8.dp).clickable(onClick = onAction)) { TText(action, 14f, Ui.accent, bold = true) }
    }
}

@Composable
fun HomeCard(icon: String, title: String, badge: String?, subtitle: String, modifier: Modifier, highlightBadge: Boolean = false, iconWeight: FontWeight? = null, onClick: () -> Unit) {
    Row(
        modifier.fillMaxWidth().background(Ui.card, RoundedCornerShape(16.dp)).clickable(onClick = onClick).padding(16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(48.dp).background(Ui.tint, RoundedCornerShape(14.dp)), contentAlignment = Alignment.Center) { Text(icon, fontSize = 24.sp, color = Ui.accent, fontWeight = iconWeight) }
        Column(Modifier.weight(1f).padding(start = 14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TText(title, 18f, bold = true)
                if (badge != null) {
                    Box(Modifier.padding(start = 8.dp).background(if (highlightBadge) Ui.tint else Ui.bg, RoundedCornerShape(10.dp)).padding(horizontal = 9.dp, vertical = 2.dp)) {
                        TText(badge, 12f, if (highlightBadge) Ui.accent else Ui.muted, bold = true)
                    }
                }
            }
            TText(subtitle, 13f, Ui.muted, modifier = Modifier.padding(top = 2.dp))
        }
        Text("›", fontSize = 22.sp, color = Ui.muted, modifier = Modifier.width(18.dp))
    }
}
