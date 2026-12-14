package io.github.zustuser.yomerune

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode

/**
 * The size of a quiz session. The user had 40 reviews and the quiz gave 30 at a time ("한 번에 풀 카드 수" was 30): now the default is no limit (0), a number can be set,
 * the 30 that the old versions stored is not taken for a choice, and the button of the word list tells only how many cards today has.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "ko-w360dp-h2000dp-xxhdpi")
@ConscryptMode(ConscryptMode.Mode.OFF)
class QuizCapTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private fun ctx(): Context = ApplicationProvider.getApplicationContext<Context>()

    private fun texts(): List<String> =
        rule.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.Text), useUnmergedTree = true).fetchSemanticsNodes()
            .mapNotNull { n -> n.config.getOrNull(SemanticsProperties.Text)?.joinToString("") { it.text } }

    private fun seed(words: Int) {
        Services.appContext = ctx()
        val st = SavedStore(TestSqlDb())
        val now = 1_700_000_000_000L
        val sentence = "予定を確認してから、学校に行きます。"
        val ruby = "[[\"予定\",\"よてい\"],[\"を\",\"\"],[\"確認\",\"かくにん\"],[\"してから、\",\"\"],[\"学校\",\"がっこう\"],[\"に行きます。\",\"\"]]"
        for (i in 0 until words) st.save(sentence, ruby, "語$i", "ご$i", "meaning $i", "명사", 0, "語$i", "ご$i", "", 0, now + i)
        Services.saved = st
        Services.reloadIndex(st)
    }

    private fun prefs() = ctx().getSharedPreferences("settings", Context.MODE_PRIVATE)

    @Test fun aNewInstallHasNoLimit() {
        assertEquals(0, Settings(ctx()).deckOptions().cap)
    }

    @Test fun theOldDefaultOf30IsNotAChoiceAndBecomesNoLimit() {
        prefs().edit().putString("deck_options", "10,0,30,3,0,0,4").commit() // what the old versions stored
        assertEquals(0, Settings(ctx()).deckOptions().cap)
    }

    @Test fun aLimitThatWasSetInAnOldVersionStays() {
        prefs().edit().putString("deck_options", "10,0,50,3,0,0,4").commit()
        assertEquals(50, Settings(ctx()).deckOptions().cap)
    }

    @Test fun aLimitOf30SetOnPurposeStays() {
        val s = Settings(ctx())
        val o = s.deckOptions()
        o.cap = 30
        s.setDeckOptions(o) // the settings screen saves: from now on 30 is a choice
        assertEquals(30, Settings(ctx()).deckOptions().cap)
    }

    @Test fun whereTheNewCardsComeIsKeptInAPreferenceOfItsOwn() {
        val s = Settings(ctx())
        assertEquals(DeckOptions.NEW_AFTER, s.deckOptions().newPlace)
        val o = s.deckOptions()
        o.newPlace = DeckOptions.NEW_MIXED
        s.setDeckOptions(o)
        assertEquals(DeckOptions.NEW_MIXED, Settings(ctx()).deckOptions().newPlace)
        // the string an older version reads keeps the number of values it knows (it ignores the whole string otherwise)
        assertEquals(6, prefs().getString("deck_extra", "")!!.split(",").size)
    }

    @Test fun theButtonOfTheWordListTellsOnlyHowManyCardsTodayHas() {
        seed(45)
        val settings = Settings(ctx())
        val o = settings.deckOptions()
        o.newPerDay = 50 // all 45 new cards of the day
        settings.setDeckOptions(o)
        AppTheme.apply(rule.activity)
        rule.setContent { WordsScreen(settings, { }, { }, { }, { }) }
        for (i in 0 until 25) {
            rule.waitForIdle()
            Thread.sleep(100)
        }
        val quiz = texts().filter { it.startsWith(Tr.t("퀴즈")) }
        assertTrue("the button: $quiz", quiz.contains(Tr.t("퀴즈 (오늘 45장)")))
        assertFalse("no second number: $quiz", quiz.any { it.contains("·") })
        assertEquals("the session is as big as the day: all 45 cards", 45, Scheduler.dueCount(Services.saved!!, settings.deckOptions(), Scheduler.today(settings.deckOptions())))
    }
}
