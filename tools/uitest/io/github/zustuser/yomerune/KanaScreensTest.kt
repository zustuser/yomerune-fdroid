package io.github.zustuser.yomerune

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode

/**
 * 기초문자 (docs/KANA_PLAN.md): the home card (third, below the typing practice), the page of the two scripts, a deck and its quiz.
 * The quiz is answered with real taps and the progress it keeps is read back from the settings.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "ko-w360dp-h2000dp-xxhdpi")
@ConscryptMode(ConscryptMode.Mode.OFF)
class KanaScreensTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private fun settings(): Settings {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        Services.appContext = ctx
        val st = SavedStore(TestSqlDb())
        Services.saved = st
        Services.reloadIndex(st)
        val s = Settings(ctx)
        s.setKanaProgress(Kana.HIRA, Kana.Progress())
        s.setKanaProgress(Kana.KATA, Kana.Progress())
        return s
    }

    private fun texts(): List<String> =
        rule.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.Text), useUnmergedTree = true).fetchSemanticsNodes()
            .mapNotNull { n -> n.config.getOrNull(SemanticsProperties.Text)?.joinToString("") { it.text } }

    private fun settle(n: Int = 10) {
        for (i in 0 until n) {
            rule.waitForIdle()
            Thread.sleep(80)
        }
    }

    @Test fun theHomeCardIsThirdBelowTheTypingPractice() {
        val s = settings()
        AppTheme.apply(rule.activity)
        rule.setContent { HomeScreen(s) { } }
        settle(20)
        val all = texts()
        val words = all.indexOf("단어장")
        val typing = all.indexOf("타자연습")
        val kana = all.indexOf("기초문자")
        assertTrue("cards in order: $all", words in 0 until typing && typing < kana)
        assertTrue("the rates on the card: $all", all.contains("히라가나 0% · 가타카나 0%"))
        assertTrue("no 「오늘 N장」 badge on this card (2026-12-14): $all", all.none { Regex("^오늘 \\d+장$").matches(it) })
    }

    @Test fun theTwoScriptsShowTheirRate() {
        val s = settings()
        val p = Kana.Progress()
        val today = Scheduler.today(s.deckOptions())
        for (id in 0 until 52) { // half the deck at 14 days or more
            val st = Scheduler.State()
            st.reps = 4; st.fstate = Fsrs.REVIEW; st.lastDay = today; st.dueDay = today + 20; st.stability = 25.0; st.difficulty = 5.0
            p.entries[id] = Kana.Entry(st, today - 40)
        }
        s.setKanaProgress(Kana.KATA, p)
        AppTheme.apply(rule.activity)
        var opened = ""
        rule.setContent { KanaHomeScreen(s, { }) { opened = it } }
        settle()
        val all = texts()
        assertTrue("both cards: $all", all.contains("히라가나") && all.contains("가타카나"))
        assertTrue("the katakana rate: $all", all.contains("학습률 50%"))
        assertTrue("the hiragana rate: $all", all.contains("학습률 0%"))
        rule.onNodeWithText("가타카나").performClick()
        assertEquals(Kana.KATA, opened)
    }

    @Test fun fiveMoreNewCharactersOnceTheDaysAreUsedUp() {
        val s = settings()
        val p = Kana.Progress()
        val today = Scheduler.today(s.deckOptions())
        for (id in 0 until Kana.NEW_PER_DAY) Kana.answer(p, Kana.HIRA, id, Scheduler.GOOD, today) // today's five new characters are learned
        s.setKanaProgress(Kana.HIRA, p)
        AppTheme.apply(rule.activity)
        var page by mutableStateOf("deck")
        rule.setContent {
            if (page == "deck") KanaDeckScreen(s, Kana.HIRA, { }) { more -> page = if (more) "more" else "quiz" } else KanaQuizScreen(s, Kana.HIRA, { page = "deck" }, more = page == "more")
        }
        settle()
        assertTrue("nothing left today: ${texts()}", texts().contains("오늘 할 카드가 없습니다"))
        rule.onNodeWithText("새 글자 더 하기 (5장)").performClick()
        settle()
        assertTrue("the next character of the table: ${texts()}", texts().contains("か") && texts().contains("히라가나 · 0 / 5"))
        repeat(5) {
            rule.onNodeWithText("답 보기").performClick()
            settle(3)
            rule.onNodeWithText("알았음", substring = true).performClick()
            settle(3)
        }
        assertTrue("done, and five more again: ${texts()}", texts().contains("수고하셨습니다!") && texts().contains("새 글자 더 하기 (5장)"))
        assertEquals("ten characters learned today", 10, s.kanaProgress(Kana.HIRA).entries.size)
    }

    @Test fun theDeckStartsTheQuizAndTheQuizKeepsTheAnswers() {
        val s = settings()
        AppTheme.apply(rule.activity)
        var page by mutableStateOf("deck")
        rule.setContent {
            if (page == "deck") KanaDeckScreen(s, Kana.HIRA, { }) { page = "quiz" } else KanaQuizScreen(s, Kana.HIRA, { page = "deck" })
        }
        settle()
        assertTrue("the start button: ${texts()}", texts().contains("퀴즈 시작 (5장)"))
        assertTrue("the table: ${texts()}", texts().contains("あ") && texts().contains("ぴょ") && texts().contains("14일 이상 간격 0 / 104자"))
        rule.onNodeWithText("퀴즈 시작 (5장)").performClick()
        settle()
        assertTrue("the first card: ${texts()}", texts().contains("あ") && texts().contains("히라가나 · 0 / 5"))
        rule.onNodeWithText("답 보기").performClick()
        settle(4)
        assertTrue("the back of the card: ${texts()}", texts().contains("a") && texts().contains("가타카나 ア"))
        rule.onNodeWithText("알았음", substring = true).performClick()
        settle(4)
        assertTrue("the next card: ${texts()}", texts().contains("い") && texts().contains("히라가나 · 1 / 5"))
        val kept = s.kanaProgress(Kana.HIRA)
        assertEquals("the answer is kept", 1, kept.entries.size)
        assertEquals(Kana.REVIEW, Kana.stateOf(kept.entries[0]))
    }
}
