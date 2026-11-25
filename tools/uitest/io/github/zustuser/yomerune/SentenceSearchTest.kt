package io.github.zustuser.yomerune

import android.content.Context
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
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
 * The search of the word list finds the saved sentences too, also by a word of the sentence that is not saved (the user searched such a word and found nothing),
 * and a sentence (found, or an example of a word) opens the page where a sentence is typed in, with the sentence locked.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "ko-w360dp-h2000dp-xxhdpi")
@ConscryptMode(ConscryptMode.Mode.OFF)
class SentenceSearchTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val sentence = "明日の予定を確認してください。"
    private val ruby = "[[\"明日\",\"あした\"],[\"の\",\"\"],[\"予定\",\"よてい\"],[\"を\",\"\"],[\"確認\",\"かくにん\"],[\"してください。\",\"\"]]"

    /** Only 予定 is a saved word: 明日 is a word of the sentence that is not. */
    private fun seed(): Settings {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        Services.appContext = ctx
        val st = SavedStore(TestSqlDb())
        st.save(sentence, ruby, "予定", "よてい", "plan", "명사", 0, "予定", "よてい", "", 1_700_000_000_000L)
        Services.saved = st
        Services.reloadIndex(st)
        return Settings(ctx)
    }

    private fun texts(): List<String> =
        rule.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.Text), useUnmergedTree = true).fetchSemanticsNodes()
            .mapNotNull { n -> n.config.getOrNull(SemanticsProperties.Text)?.joinToString("") { it.text } }

    private fun rubyViews(): List<String> {
        val out = ArrayList<String>()
        fun walk(v: View) {
            if (v is RubyView) out.add(v.contentDescription?.toString() ?: "")
            if (v is ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i))
        }
        walk(rule.activity.window.decorView)
        return out
    }

    private fun search(query: String, onOpen: (Long) -> Unit = { }): Settings {
        val settings = seed()
        AppTheme.apply(rule.activity)
        rule.setContent { WordsScreen(settings, { }, { }, { }, { }, onOpen) }
        rule.waitForIdle()
        rule.onNode(hasSetTextAction()).performTextInput(query)
        rule.waitUntil(10_000) { texts().any { it.startsWith("검색된 문장") || it.contains("검색 결과가 없습니다") } }
        return settings
    }

    @Test fun aWordOfASentenceThatIsNotASavedWordFindsTheSentence() {
        search("明日")
        assertTrue(texts().toString(), texts().contains("검색된 문장 1개"))
        assertTrue(rubyViews().toString(), rubyViews().contains(sentence))
    }

    @Test fun theReadingOfTheSentenceFindsItToo() {
        search("あした")
        assertTrue(texts().toString(), texts().contains("검색된 문장 1개"))
    }

    @Test fun aSearchWithNoSentenceAndNoWordSaysSo() {
        search("存在しない語")
        assertTrue(texts().toString(), texts().contains("검색 결과가 없습니다."))
        assertFalse(texts().toString(), texts().any { it.startsWith("검색된 문장") })
    }

    @Test fun aTapOnAFoundSentenceOpensItsPage() {
        var opened = -1L
        search("明日") { opened = it }
        rule.onNodeWithTag("sentence-result").performClick()
        assertEquals(Services.saved!!.sentencesLike("明日", 5).rows[0].id, opened)
    }

    @Test fun aTapOnTheExampleOfAWordOpensItsPage() {
        var opened = -1L
        val settings = seed()
        AppTheme.apply(rule.activity)
        rule.setContent { WordsScreen(settings, { }, { }, { }, { }) { opened = it } }
        rule.waitForIdle()
        rule.waitUntil(10_000) { texts().any { it.startsWith("予定") } }
        rule.onNodeWithText("予定", substring = true).performClick() // the card opens
        rule.waitUntil(10_000) { texts().any { it.contains("빠뜨린 단어") } }
        rule.onNodeWithTag("example-sentence").performClick()
        assertTrue(opened > 0L)
    }

    @Test fun aGivenSentenceIsLockedAndAFreeOneIsNot() {
        val settings = seed()
        AppTheme.apply(rule.activity)
        rule.setContent { SentenceAddScreen(settings, sentence, { }, locked = true) }
        rule.waitForIdle()
        assertTrue(texts().toString(), texts().any { it.contains("문장은 고칠 수 없습니다") })
        assertFalse(texts().toString(), texts().contains("붙여넣기"))
        // the field shows the sentence but cannot be typed into: it has the text and no action that sets one
        rule.onNode(SemanticsMatcher.keyIsDefined(SemanticsProperties.EditableText)).assertExists()
        rule.onAllNodes(hasSetTextAction()).assertCountEquals(0)
    }

    @Test fun aFreeInputKeepsThePasteButtonAndHasNoLockNote() {
        val settings = seed()
        AppTheme.apply(rule.activity)
        rule.setContent { SentenceAddScreen(settings, "", { }) }
        rule.waitForIdle()
        assertTrue(texts().toString(), texts().contains("붙여넣기"))
        assertFalse(texts().toString(), texts().any { it.contains("문장은 고칠 수 없습니다") })
        rule.onAllNodes(hasSetTextAction()).assertCountEquals(1)
    }
}
