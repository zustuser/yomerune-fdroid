package io.github.zustuser.yomerune

import android.content.Context
import android.graphics.Insets
import android.view.ViewGroup
import android.view.WindowInsets
import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TestName
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode

/**
 * With targetSdk 35 and later (the app has 36, as Google Play needs) the system no longer moves a screen below the status bar: every screen has to pad
 * for the system bars itself. A screen that does not (the word list had no `systemBarsPadding` and its app bar slid under the status bar in 0.15.x)
 * draws texts inside the status bar. This test gives every screen a status bar of 100 px and a navigation bar of 120 px and looks for a text above
 * the status bar's lower edge.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "ko-w360dp-h2000dp-xxhdpi")
@ConscryptMode(ConscryptMode.Mode.OFF)
class SystemBarsTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    @get:Rule
    val testName = TestName()

    private val statusBar = 100
    private val navigationBar = 120

    private fun seed() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        Services.appContext = ctx
        if (Services.saved == null) {
            val st = SavedStore(TestSqlDb())
            val now = 1_700_000_000_000L
            val s1 = "予定を確認してから、学校に行きます。"
            val r1 = "[[\"予定\",\"よてい\"],[\"を\",\"\"],[\"確認\",\"かくにん\"],[\"してから、\",\"\"],[\"学校\",\"がっこう\"],[\"に行きます。\",\"\"]]"
            st.save(s1, r1, "予定", "よてい", "plans, arrangement, schedule", "명사", 0, "予定", "よてい", "", 0, now)
            st.save(s1, r1, "学校", "がっこう", "school", "명사", 0, "学校", "がっこう", "", 10, now + 2)
            Services.saved = st
            Services.reloadIndex(st)
        }
    }

    /** Draws the screen with the system bars and returns the top edge (px) of the highest text, and the number of texts. */
    private fun highestText(content: @Composable (Settings) -> Unit): Pair<Float, Int> {
        seed()
        val settings = Settings(ApplicationProvider.getApplicationContext<Context>())
        AppTheme.apply(rule.activity)
        rule.setContent { content(settings) }
        rule.runOnUiThread {
            val root = rule.activity.findViewById<ViewGroup>(android.R.id.content).getChildAt(0)
            val insets = WindowInsets.Builder()
                .setInsets(WindowInsets.Type.statusBars(), Insets.of(0, statusBar, 0, 0))
                .setInsets(WindowInsets.Type.navigationBars(), Insets.of(0, 0, 0, navigationBar))
                .build()
            root.dispatchApplyWindowInsets(insets)
        }
        for (i in 0 until 6) {
            rule.waitForIdle()
            Thread.sleep(150)
        }
        var top = Float.MAX_VALUE
        var n = 0
        offenders = ""
        for (node in rule.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.Text), useUnmergedTree = true).fetchSemanticsNodes()) {
            val text = node.config.getOrNull(SemanticsProperties.Text)?.joinToString("") { it.text } ?: continue
            if (text.isEmpty()) continue
            if (node.boundsInRoot.width <= 0f && node.boundsInRoot.height <= 0f) continue // clipped away by the scrolling page (a long page): no place on the screen
            n++
            top = minOf(top, node.boundsInRoot.top)
            if (node.boundsInRoot.top < statusBar - 1f && offenders.length < 300) offenders += " [" + text.take(30) + " @" + node.boundsInRoot.top + "," + node.boundsInRoot.bottom + "]"
        }
        return Pair(top, n)
    }

    private var offenders = ""

    private fun below(content: @Composable (Settings) -> Unit) {
        val (top, n) = highestText(content)
        assertTrue("no text on the screen", n > 0)
        assertTrue("the highest text starts at $top px, inside the status bar (" + statusBar + " px): " + offenders, top >= statusBar - 1f)
    }

    /**
     * The back button of a bar: found by its label, a tap area of at least 48 dp (144 px at xxhdpi), below the status bar, and a tap calls `onBack`.
     * (The settings page's back button was reported as still not working after the status bar fix: a 44 dp glyph at the very left edge, where the
     * system back gesture takes the touch.)
     */
    private fun backWorks(content: @Composable (Settings, () -> Unit) -> Unit) {
        var backs = 0
        seed()
        val settings = Settings(ApplicationProvider.getApplicationContext<Context>())
        AppTheme.apply(rule.activity)
        rule.setContent { content(settings) { backs++ } }
        rule.runOnUiThread {
            val root = rule.activity.findViewById<ViewGroup>(android.R.id.content).getChildAt(0)
            root.dispatchApplyWindowInsets(
                WindowInsets.Builder()
                    .setInsets(WindowInsets.Type.statusBars(), Insets.of(0, statusBar, 0, 0))
                    .setInsets(WindowInsets.Type.navigationBars(), Insets.of(0, 0, 0, navigationBar))
                    .build()
            )
        }
        for (i in 0 until 6) {
            rule.waitForIdle()
            Thread.sleep(150)
        }
        val node = rule.onNode(hasContentDescription(Tr.t("뒤로")))
        val b = node.fetchSemanticsNode().boundsInRoot
        assertTrue("the back button is " + b.width + " x " + b.height + " px, less than 48 dp (144 px)", b.width >= 143f && b.height >= 143f)
        assertTrue("the back button starts at " + b.top + " px, inside the status bar", b.top >= statusBar - 1f)
        node.performClick()
        rule.waitForIdle()
        assertTrue("a tap on the back button did not call onBack", backs == 1)
    }

    @Test fun backWords() = backWorks { s, b -> WordsScreen(s, b, { }, { }) }
    @Test fun backAddSentence() = backWorks { s, b -> SentenceAddScreen(s, "", b) }
    @Test fun backStats() = backWorks { s, b -> StatsScreen(s, b) }
    @Test fun backTyping() = backWorks { s, b -> TypingScreen(s, b, { }) }
    @Test fun backSettings() = backWorks { s, b -> SettingsScreen(s, 0, { }, { }, b) }
    @Test fun backSettingsDeck() = backWorks { s, b -> SettingsScreen(s, 1, { }, { }, b) }
    @Test fun backSettingsTyping() = backWorks { s, b -> SettingsScreen(s, 2, { }, { }, b) }
    @Test fun backAbout() = backWorks { _, b -> AboutPage(onBack = b) }
    @Test fun backDeveloper() = backWorks { s, b -> DevPage(s, b) }
    @Test fun backBackup() = backWorks { s, b -> BackupPage(s, b) }
    @Test fun backDictLang() = backWorks { s, b -> DictLangPage(s, b) }
    @Test fun backBubbleStyle() = backWorks { s, b -> BubbleStylePage(s, b) }
    @Test fun backPrivacy() = backWorks { s, b -> PrivacyPage(s, b, { }) }
    @Test fun backPolicy() = backWorks { _, b -> PolicyPage(b) }

    /** The gear of the word list is a 48 dp button, tapped as a whole, not only on its glyph. */
    @Test fun gearTapAreaIsTheWholeButton() {
        var taps = 0
        seed()
        val settings = Settings(ApplicationProvider.getApplicationContext<Context>())
        AppTheme.apply(rule.activity)
        rule.setContent { WordsScreen(settings, { }, { taps++ }, { }) }
        rule.waitForIdle()
        val node = rule.onNode(hasContentDescription(Tr.t("설정")))
        val b = node.fetchSemanticsNode().boundsInRoot
        assertTrue("the gear is " + b.width + " x " + b.height + " px, less than 48 dp (144 px)", b.width >= 143f && b.height >= 143f)
        node.performClick()
        rule.waitForIdle()
        assertTrue("a tap on the gear did not call onSettings", taps == 1)
    }

    @Test fun words() = below { s -> WordsScreen(s, { }, { }, { }) }
    @Test fun addSentence() = below { s -> SentenceAddScreen(s, "", { }) }
    @Test fun home() = below { s -> HomeScreen(s) { } }
    @Test fun kana() = below { s -> KanaHomeScreen(s, { }) { } }
    @Test fun kanaDeck() = below { s -> KanaDeckScreen(s, Kana.HIRA, { }) { } }
    @Test fun kanaQuiz() = below { s -> KanaQuizScreen(s, Kana.KATA, { }) }
    @Test fun stats() = below { s -> StatsScreen(s) { } }
    @Test fun typing() = below { s -> TypingScreen(s, { }, { }) }
    @Test fun settings() = below { s -> SettingsScreen(s, 0, { }, { }, { }) }
    @Test fun about() = below { AboutPage { } }
    @Test fun backup() = below { s -> BackupPage(s) { } }
    @Test fun dictLang() = below { s -> DictLangPage(s) { } }
    @Test fun bubbleStyle() = below { s -> BubbleStylePage(s) { } }
    @Test fun consent() = below { s -> ConsentScreen(s, { }) { } }
    @Test fun privacy() = below { s -> PrivacyPage(s, { }, { }) }
    @Test fun policy() = below { PolicyPage { } }
}
