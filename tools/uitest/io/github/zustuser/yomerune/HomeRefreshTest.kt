package io.github.zustuser.yomerune

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode

/**
 * The percent on the 단어장 card of the home page. The user reported that after finishing the deck the card still said 100 % the next day, and today's
 * numbers came only after opening the word list and coming back: the home page read its numbers once. This studies cards while the home page is
 * hidden (as the quiz or a night in the background does) and checks that the page reads them again when it is shown again.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "ko-w360dp-h2000dp-xxhdpi")
@ConscryptMode(ConscryptMode.Mode.OFF)
class HomeRefreshTest {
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

    private fun badge(): List<String> = texts().filter { it.endsWith("%") }

    private fun settle(n: Int) {
        for (i in 0 until n) {
            rule.waitForIdle()
            Thread.sleep(100)
        }
    }

    @Test fun thePercentIsReadAgainWhenTheHomePageIsShownAgain() {
        seed(4)
        val settings = Settings(ApplicationProvider.getApplicationContext<Context>())
        AppTheme.apply(rule.activity)
        rule.setContent { HomeScreen(settings) { } }
        settle(15)
        val first = badge()
        assertTrue("first: $first; all: ${texts()}", first.any { it.contains("0%") && !it.contains("50%") })
        // two of the four cards are studied while the page is hidden; nothing else touches the home page
        val store = Services.saved!!
        val today = Scheduler.today(settings.deckOptions())
        for (row in store.list("", false).take(2)) store.saveReview(row.id, Scheduler.grade(Scheduler.State(), Scheduler.GOOD, today), today, Scheduler.GOOD)
        rule.activityRule.scenario.moveToState(Lifecycle.State.STARTED)
        rule.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        settle(30)
        val after = badge()
        assertTrue("after studying: $after (first: $first)", after.isNotEmpty() && after != first)
    }
}
