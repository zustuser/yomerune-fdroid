package io.github.zustuser.yomerune

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.core.app.ApplicationProvider
import androidx.lifecycle.Lifecycle
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode

/**
 * What the word list page says about today's quiz. The user reported that the number of the cards to learn is not there at first and appears only after some
 * studying. This draws the page with saved words that were never studied and reads the text of the quiz button.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "ko-w360dp-h2000dp-xxhdpi")
@ConscryptMode(ConscryptMode.Mode.OFF)
class QuizCountTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private fun seed(words: Int) {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        Services.appContext = ctx
        val st = SavedStore(TestSqlDb())
        val now = 1_700_000_000_000L
        val sentence = "予定を確認してから、学校に行きます。"
        val ruby = "[[\"予定\",\"よてい\"],[\"を\",\"\"],[\"確認\",\"かくにん\"],[\"してから、\",\"\"],[\"学校\",\"がっこう\"],[\"に行きます。\",\"\"]]"
        for (i in 0 until words) st.save(sentence, ruby, "語$i", "ご$i", "meaning $i", "명사", 0, "語$i", "ご$i", "", 0, now + i)
        Services.saved = st
        Services.reloadIndex(st)
    }

    private fun texts(): List<String> =
        rule.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.Text), useUnmergedTree = true).fetchSemanticsNodes()
            .mapNotNull { n -> n.config.getOrNull(SemanticsProperties.Text)?.joinToString("") { it.text } }

    @Test fun theQuizButtonShowsTheCountOfTheNewCardsFromTheStart() {
        seed(3)
        val settings = Settings(ApplicationProvider.getApplicationContext<Context>())
        AppTheme.apply(rule.activity)
        rule.setContent { WordsScreen(settings, { }, { }, { }, { }) }
        for (i in 0 until 20) {
            rule.waitForIdle()
            Thread.sleep(100)
        }
        val quiz = texts().filter { it.startsWith(Tr.t("퀴즈")) }
        assertTrue("texts of the quiz button: $quiz; all: ${texts()}", quiz.any { it.contains("3") })
    }

    @Test fun theCountIsReadAgainWhenThePageComesBackFromTheQuiz() {
        seed(3)
        val settings = Settings(ApplicationProvider.getApplicationContext<Context>())
        AppTheme.apply(rule.activity)
        rule.setContent { WordsScreen(settings, { }, { }, { }, { }) }
        for (i in 0 until 15) {
            rule.waitForIdle()
            Thread.sleep(100)
        }
        assertTrue("first: " + texts().filter { it.startsWith(Tr.t("퀴즈")) }, texts().any { it.startsWith(Tr.t("퀴즈")) && it.contains("3") })
        // two cards are studied in the quiz (a screen of its own): they leave today's list, the page is shown again
        val store = Services.saved!!
        val deck = settings.deckOptions()
        val today = Scheduler.today(deck)
        for (row in store.list("", false).take(2)) store.saveReview(row.id, Scheduler.grade(Scheduler.State(), Scheduler.GOOD, today), today, Scheduler.GOOD)
        rule.activityRule.scenario.moveToState(Lifecycle.State.STARTED)
        rule.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        for (i in 0 until 30) {
            rule.waitForIdle()
            Thread.sleep(100)
        }
        val after = texts().filter { it.startsWith(Tr.t("퀴즈")) }
        assertTrue("after the quiz: $after", after.any { it.contains("1") && !it.contains("3") })
    }
}
