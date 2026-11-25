package io.github.zustuser.yomerune

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.text.TextLayoutResult
import androidx.test.core.app.ApplicationProvider
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TestName
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode
import java.io.File

/**
 * Every screen drawn in Korean, Japanese and English, and every text of it looked at: is a Korean letter left in the Japanese or English screen
 * (a text nobody translated, or one that does not go through Tr). Robolectric measures text as one pixel per character, so this test can NOT
 * tell whether a text fits its box; that is what tools/lang_width.py estimates (docs/PLAN.md 4.21). The report of each screen is written to
 * app/build/lang-layout/layout_<screen>.txt.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "ko-w360dp-h2000dp-xxhdpi")
@ConscryptMode(ConscryptMode.Mode.OFF)
class LanguageLayoutTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    @get:Rule
    val testName = TestName()

    private val report = File(System.getProperty("lang.report", "build/lang-layout"))

    private class Item(val text: String, val lines: Int, val overflow: Boolean, val left: Float, val right: Float, val top: Float, val bottom: Float, val rootW: Int)

    private fun items(): List<Item> {
        val rootW = 0
        val out = ArrayList<Item>()
        for (n in rule.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.Text), useUnmergedTree = true).fetchSemanticsNodes()) {
            val text = n.config.getOrNull(SemanticsProperties.Text)?.joinToString("") { it.text } ?: continue
            val res = ArrayList<TextLayoutResult>()
            n.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(res)
            val l = res.firstOrNull()
            val b = n.boundsInRoot
            out.add(Item(text, l?.lineCount ?: 1, l?.hasVisualOverflow ?: false, b.left, b.right, b.top, b.bottom, rootW))
        }
        return out
    }

    /** The Korean name of the language itself stays as it is in every language (the language list shows each language in its own letters). */
    private val ALLOWED = setOf("한국어") // (the license text of the About page names the app in Korean as well and stays as it is)

    /** The name of a language in itself is not translated, with the short name of its source after it when there are two dictionaries of the language: 한국어 (WTY). */
    private val LANGUAGE_NAME = Regex("^한국어( \\([A-Za-z0-9-]+\\))?$")

    private var lang by mutableStateOf("ko")

    /** Draws [content] in each language and returns the texts that still have Korean letters in ja or en. */
    private fun audit(content: @Composable (Settings) -> Unit, settle: Int = 6): List<String> {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        Services.appContext = ctx
        if (Services.saved == null) {
            val st = SavedStore(TestSqlDb())
            val now = 1_700_000_000_000L
            val s1 = "予定を確認してから、学校に行きます。"
            val r1 = "[[\"予定\",\"よてい\"],[\"を\",\"\"],[\"確認\",\"かくにん\"],[\"してから、\",\"\"],[\"学校\",\"がっこう\"],[\"に行きます。\",\"\"]]"
            st.save(s1, r1, "予定", "よてい", "plans, arrangement, schedule", "명사", 0, "予定", "よてい", "", 0, now)
            st.save(s1, r1, "確認", "かくにん", "affirmation, confirmation", "する동사", 0, "確認", "かくにん", "", 4, now + 1)
            st.save(s1, r1, "学校", "がっこう", "school", "명사", 0, "学校", "がっこう", "", 10, now + 2)
            Services.saved = st
            Services.reloadIndex(st)
        }
        val settings = Settings(ctx)
        AppTheme.apply(rule.activity)
        rule.setContent { key(lang) { content(settings) } }
        val per = HashMap<String, List<Item>>()
        for (l in listOf("ko", "ja", "en")) {
            settings.setLanguage(l)
            rule.runOnUiThread { lang = l }
            for (i in 0 until settle) {
                rule.waitForIdle()
                Thread.sleep(150)
            }
            rule.waitForIdle()
            per[l] = items()
        }
        settings.setLanguage("ko")
        report.mkdirs()
        val sb = StringBuilder()
        val problems = ArrayList<String>()
        for (l in listOf("ko", "ja", "en")) {
            sb.append("== ").append(l).append(" (").append(per[l]!!.size).append(" texts)\n")
            for ((i, it) in per[l]!!.withIndex()) {
                val flags = ArrayList<String>()
                if (l != "ko" && Regex("[가-힣]").containsMatchIn(it.text) && it.text !in ALLOWED && !LANGUAGE_NAME.matches(it.text) && !it.text.startsWith("THIRD-PARTY NOTICES")) flags.add("KOREAN LEFT")
                sb.append(String.format("%3d %-12s %s\n", i, flags.joinToString(","), it.text.replace("\n", "\\n").take(90)))
                if (flags.isNotEmpty()) problems.add(l + " #" + i + " " + flags.joinToString(",") + " | " + it.text.replace("\n", "\\n").take(60))
            }
        }
        File(report, "layout_" + testName.methodName + ".txt").writeText(sb.toString())
        return problems
    }

    private fun noProblems(p: List<String>) {
        if (p.isNotEmpty()) throw AssertionError(p.size.toString() + " problems:\n" + p.joinToString("\n"))
    }

    @Test fun home() = noProblems(audit({ s -> HomeScreen(s) { } }))
    @Test fun settingsApp() = noProblems(audit({ s -> SettingsScreen(s, 0, { }, { }, { }) }))
    @Test fun settingsDeck() = noProblems(audit({ s -> SettingsScreen(s, 1, { }, { }, { }) }))
    @Test fun settingsTyping() = noProblems(audit({ s -> SettingsScreen(s, 2, { }, { }, { }) }))
    @Test fun language() = noProblems(audit({ s -> LanguagePage(s) { } }))
    @Test fun bracket() = noProblems(audit({ s -> BracketPage(s) { } }))
    @Test fun about() = noProblems(audit({ AboutPage { } }))
    @Test fun backup() = noProblems(audit({ s -> BackupPage(s) { } }))
    @Test fun dictLang() = noProblems(audit({ s -> DictLangPage(s) { } }))
    @Test fun bubbleStyle() = noProblems(audit({ s -> BubbleStylePage(s) { } }))
    @Test fun consent() = noProblems(audit({ s -> ConsentScreen(s, { }) { } }))
    @Test fun privacy() = noProblems(audit({ s -> PrivacyPage(s, { }, { }) }))
    @Test fun policy() = noProblems(audit({ PolicyPage { } }))
    @Test fun stats() = noProblems(audit({ s -> StatsScreen(s) { } }))
    @Test fun words() = noProblems(audit({ s -> WordsScreen(s, { }, { }, { }, { }) }))
    @Test fun addSentence() = noProblems(audit({ s -> SentenceAddScreen(s, "", { }) }))
    @Test fun typing() = noProblems(audit({ s -> TypingScreen(s, { }, { }) }))
    @Test fun exportDialog() = noProblems(audit({ s -> ExportDialog(s) { } }))
}
