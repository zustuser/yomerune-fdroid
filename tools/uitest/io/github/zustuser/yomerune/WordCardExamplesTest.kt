package io.github.zustuser.yomerune

import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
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
 * The card of a word on the page where a sentence is typed in (「문장으로 단어 추가」): a saved word tells how many sentences are saved as its examples,
 * as the card of the overlay panel does; a word that is not saved has no such number. A tap on a saved word shows its saved sentences, small, with the
 * furigana (the sentence view tells its sentence as its description, which is what these tests read).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "ko-w360dp-h2000dp-xxhdpi")
@ConscryptMode(ConscryptMode.Mode.OFF)
class WordCardExamplesTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private fun card(withMeaning: Boolean): WordCard {
        val w = Furigana.Word("学校", "がっこう", true, null, "学校", "がっこう")
        val c = WordCard(w)
        if (withMeaning) c.meaning = Meaning(1L, "명사", listOf("school"))
        return c
    }

    private fun texts(): List<String> =
        rule.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.Text), useUnmergedTree = true).fetchSemanticsNodes()
            .mapNotNull { n -> n.config.getOrNull(SemanticsProperties.Text)?.joinToString("") { it.text } }

    private fun show(star: Int, examples: Int, withMeaning: Boolean = true) {
        AppTheme.apply(rule.activity)
        rule.setContent { WordCardRow(card(withMeaning), star, examples) { } }
        rule.waitForIdle()
    }

    private fun example(sentence: String, ruby: String, surface: String): SavedStore.Example {
        val e = SavedStore.Example()
        e.sentence = sentence
        e.rubyJson = ruby
        e.surface = surface
        e.surfaceStart = sentence.indexOf(surface)
        return e
    }

    private val sentences = listOf("学校に行きます", "学校は楽しい", "あの学校です", "学校へ帰る", "学校の先生", "学校が好き", "学校を出る")

    private fun examples(n: Int) = sentences.take(n).map { example(it, "[[\"学校\",\"がっこう\"],[\"${it.removePrefix("学校")}\",\"\"]]", "学校") }

    /** What the small example views tell (each one is the sentence of one saved example). */
    private fun previews(): List<String> {
        val out = ArrayList<String>()
        fun walk(v: View) {
            if (v is RubyView) out.add(v.contentDescription?.toString() ?: "")
            if (v is ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i))
        }
        walk(rule.activity.window.decorView)
        return out
    }

    private fun showPreview(open: Boolean, list: List<SavedStore.Example>, current: String = "", onToggle: () -> Unit = { }, examplesCount: Int = list.size) {
        AppTheme.apply(rule.activity)
        rule.setContent { WordCardRow(card(true), Services.STAR_ADD, examplesCount, open, list, current, onToggle) { } }
        rule.waitForIdle()
    }

    @Test fun aSavedWordShowsHowManySentencesAreItsExamples() {
        show(Services.STAR_ADD, 3)
        assertTrue(texts().toString(), texts().contains("예문 3개"))
        assertTrue(texts().toString(), texts().contains("명사"))
    }

    @Test fun theCountIsThereForAWordWithoutAMeaningToo() {
        show(Services.STAR_HERE, 1, withMeaning = false)
        assertTrue(texts().toString(), texts().contains("예문 1개"))
    }

    @Test fun aTappedWordShowsItsSavedSentencesSmall() {
        showPreview(true, examples(2))
        assertEquals(listOf("学校に行きます", "学校は楽しい"), previews())
        assertFalse(texts().toString(), texts().any { it.startsWith("외 ") })
    }

    @Test fun moreThanFiveShowFiveAndTheNumberOfTheRest() {
        showPreview(true, examples(7))
        assertEquals(5, previews().size)
        assertTrue(texts().toString(), texts().contains("외 2개"))
    }

    @Test fun aCardThatIsNotOpenShowsNoSentences() {
        showPreview(false, examples(3))
        assertEquals(emptyList<String>(), previews())
    }

    @Test fun aTapOnASavedWordOpensIt() {
        var toggled = 0
        showPreview(false, examples(2), onToggle = { toggled++ })
        rule.onNodeWithText("学校", substring = true).performClick()
        assertEquals(1, toggled)
    }

    @Test fun theCardOfAWordThatIsNotSavedDoesNotReactToATap() {
        var toggled = 0
        AppTheme.apply(rule.activity)
        rule.setContent { WordCardRow(card(true), Services.STAR_NONE, 0, false, emptyList(), "", { toggled++ }) { } }
        rule.waitForIdle()
        rule.onNodeWithText("学校", substring = true).performClick()
        assertEquals(0, toggled)
    }

    @Test fun aWordThatIsNotSavedHasNoCount() {
        show(Services.STAR_NONE, 0)
        assertFalse(texts().toString(), texts().any { it.startsWith("예문") })
    }
}
