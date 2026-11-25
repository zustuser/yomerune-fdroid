package io.github.zustuser.yomerune

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createAndroidComposeRule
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
 * The typing practice goes on from sentence to sentence. The user reported that after typing only three sentences the page said that everything was done.
 * This types sentences one after the other on a page with more saved sentences and reads the counter (「문장 N / M」) and the end message.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "ko-w360dp-h2000dp-xxhdpi")
@ConscryptMode(ConscryptMode.Mode.OFF)
class TypingFlowTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val sentences = listOf("あいうえお", "かきくけこ", "さしすせそ", "たちつてと", "なにぬねの", "はひふへほ")

    private fun seed(): Settings {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        Services.appContext = ctx
        val st = SavedStore(TestSqlDb())
        val now = 1_700_000_000_000L
        for ((i, s) in sentences.withIndex()) {
            val ruby = "[[\"$s\",\"\"]]"
            st.save(s, ruby, "語$i", "ご$i", "meaning $i", "명사", 0, "語$i", "ご$i", "", 0, now + i)
        }
        Services.saved = st
        Services.reloadIndex(st)
        return Settings(ctx).also { warmUp(it) }
    }

    /**
     * Reads the saved sentences and builds the practice list once on the test thread before the page is drawn. The page reads them on another thread; in the
     * whole suite (not when this class runs alone) that first read now and then came back empty on this machine, which is a matter of the test sandbox
     * (the classes are loaded for the first time on that thread), not of the page. The check also says that the list the test types from is not empty.
     */
    private fun warmUp(settings: Settings) {
        val rows = Services.saved!!.typingSentences()
        val pool = typingPool(rows, settings.typingExcluded(), settings.typingOptions())
        assertTrue("the practice list of the test is empty: rows=${rows.size}", pool.isNotEmpty())
    }

    private fun texts(): List<String> =
        rule.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.Text), useUnmergedTree = true).fetchSemanticsNodes()
            .mapNotNull { n -> n.config.getOrNull(SemanticsProperties.Text)?.joinToString("") { it.text } }

    /** The page reads the saved sentences on another thread: wait until the counter (or a message) is on the page before the test looks at it. */
    private fun loaded() {
        rule.waitForIdle()
        rule.waitUntil(10_000) { counter() != null || todayShown() != null || texts().any { it.contains("연습할 문장이 없습니다") || it.contains("모두 끝냈습니다") } }
    }

    private fun counter(): String? = texts().firstOrNull { it.startsWith("문장 ") && it.contains(" / ") }

    /** A random order shows only the number of sentences typed today, as a plain number (nothing else on the page is a number alone). */
    private fun todayShown(): Int? = texts().firstOrNull { it.matches(Regex("\\d+")) }?.toInt()

    private fun typeAndWait(text: String) {
        rule.onNode(hasSetTextAction()).performTextInput(text)
        rule.mainClock.advanceTimeBy(2000) // the ✓ is shown for a moment, then the next sentence comes
        rule.waitForIdle()
    }

    @Test fun threeSentencesTypedLeaveTheOtherThreeToGo() {
        val settings = seed()
        AppTheme.apply(rule.activity)
        rule.setContent { TypingScreen(settings, { }, { }) }
        loaded()
        assertEquals("문장 1 / 6", counter())
        for (k in 0 until 3) {
            typeAndWait(sentences[k])
            assertFalse("after sentence ${k + 1}: " + texts(), texts().any { it.contains("모두 끝냈습니다") })
            assertEquals("문장 ${k + 2} / 6", counter())
        }
    }

    @Test fun everythingTypedEndsTheListWithTheCount() {
        val settings = seed()
        AppTheme.apply(rule.activity)
        rule.setContent { TypingScreen(settings, { }, { }) }
        loaded()
        for (k in sentences.indices) typeAndWait(sentences[k])
        assertTrue(texts().toString(), texts().any { it.contains("모두 끝냈습니다") })
        assertTrue(texts().toString(), texts().any { it.contains("문장 6개를 끝냈습니다") })
    }

    /** Sentences with kanji, katakana and punctuation, as they come from a chat: the reading and the romaji modes have to count them one by one too. */
    private val real = listOf(
        "今日は学校に行きます。" to "[[\"今日\",\"きょう\"],[\"は\",\"\"],[\"学校\",\"がっこう\"],[\"に行きます。\",\"\"]]",
        "コーヒーを飲みます。" to "[[\"コーヒーを\",\"\"],[\"飲\",\"の\"],[\"みます。\",\"\"]]",
        "私は猫が好きです。" to "[[\"私\",\"わたし\"],[\"は\",\"\"],[\"猫\",\"ねこ\"],[\"が\",\"\"],[\"好\",\"す\"],[\"きです。\",\"\"]]",
        "明日は雨ですね(笑)" to "[[\"明日\",\"あした\"],[\"は\",\"\"],[\"雨\",\"あめ\"],[\"ですね(笑)\",\"\"]]",
        "ありがとうございます!" to "[[\"ありがとうございます!\",\"\"]]",
        "ビールをください。" to "[[\"ビールをください。\",\"\"]]"
    )

    private fun seedReal(mode: Int): Settings {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        Services.appContext = ctx
        val st = SavedStore(TestSqlDb())
        val now = 1_700_000_000_000L
        for ((i, r) in real.withIndex()) st.save(r.first, r.second, "語$i", "ご$i", "meaning $i", "명사", 0, "語$i", "ご$i", "", 0, now + i)
        Services.saved = st
        Services.reloadIndex(st)
        val settings = Settings(ctx)
        val o = TypingOptions()
        o.mode = mode
        settings.setTypingOptions(o)
        return settings
    }

    private fun whatToType(k: Int, mode: Int): String {
        val o = TypingOptions()
        o.mode = mode
        val b = TypingEngine.build(real[k].first, RubyJson.decode(real[k].second, real[k].first), o)
        return if (b.rom != null) b.rom!!.joinToString("") { it.alts[0] } else b.target.joinToString("")
    }

    private fun threeInMode(mode: Int) {
        val settings = seedReal(mode)
        warmUp(settings)
        AppTheme.apply(rule.activity)
        rule.setContent { TypingScreen(settings, { }, { }) }
        loaded()
        assertEquals("mode $mode: " + texts(), "문장 1 / 6", counter())
        for (k in 0 until 3) {
            typeAndWait(whatToType(k, mode))
            assertFalse("mode $mode after sentence ${k + 1}: " + texts(), texts().any { it.contains("모두 끝냈습니다") })
            assertEquals("mode $mode after sentence ${k + 1}", "문장 ${k + 2} / 6", counter())
        }
    }

    @Test fun threeSentencesInTheReadingMode() = threeInMode(TypingOptions.MODE_READING)

    @Test fun threeSentencesInTheRomajiMode() = threeInMode(TypingOptions.MODE_ROMAJI)

    /** The sentence that is on the card now (reading mode shows what has to be typed as one text: for kana sentences it is the sentence itself). */
    private fun shown(): String? = texts().firstOrNull { sentences.contains(it) }

    @Test fun randomOrderShowsEverySentenceOnceAndEndsAfterTheLastOne() {
        val settings = seed()
        val o = TypingOptions()
        o.mode = TypingOptions.MODE_READING
        o.random = true
        settings.setTypingOptions(o)
        settings.setTypingResume(sentences[5]) // an old position of a saved-order session: a random order does not use it
        AppTheme.apply(rule.activity)
        rule.setContent { TypingScreen(settings, { }, { }) }
        loaded()
        assertEquals("a random order shows no place in a list: " + texts(), null, counter())
        assertEquals("nothing typed today yet: " + texts(), 0, todayShown())
        val seen = ArrayList<String>()
        for (k in 0 until 6) {
            val s = shown()
            assertTrue("sentence ${k + 1} not on the card: " + texts(), s != null)
            seen.add(s!!)
            assertFalse("early end before sentence ${k + 1}: " + texts(), texts().any { it.contains("모두 끝냈습니다") })
            assertEquals("the number of today after $k sentences: " + texts(), k, todayShown())
            typeAndWait(s)
        }
        assertEquals("every sentence exactly once", sentences.toSet(), seen.toSet())
        assertEquals(6, seen.size)
        assertTrue(texts().toString(), texts().any { it.contains("문장 6개를 끝냈습니다") })
        // the random session left the old saved-order position alone, and finishing did not clear what a saved-order session had stored
        assertEquals(sentences[5], settings.typingResume())
    }

    @Test fun aSentenceSavedWhilePractisingJoinsTheListOnTheNextVisit() {
        val settings = seed()
        AppTheme.apply(rule.activity)
        rule.setContent { TypingScreen(settings, { }, { }) }
        loaded()
        typeAndWait(sentences[0])
        typeAndWait(sentences[1])
        // a new sentence is saved (the practice page is open in the background)
        val st = Services.saved!!
        st.save("ほげほげ", "[[\"ほげほげ\",\"\"]]", "語9", "ご9", "meaning 9", "명사", 0, "語9", "ご9", "", 0, 1_700_000_000_000L + 99)
        assertEquals("the page does not jump: " + texts(), "문장 3 / 6", counter())
        for (k in 2 until 6) typeAndWait(sentences[k])
        assertTrue(texts().toString(), texts().any { it.contains("모두 끝냈습니다") })
    }

    @Test fun theSavedPositionIsNotMovedByNewSentencesAtTheEnd() {
        val settings = seed()
        settings.setTypingResume(sentences[1])
        val st = Services.saved!!
        st.save("ほげほげ", "[[\"ほげほげ\",\"\"]]", "語9", "ご9", "meaning 9", "명사", 0, "語9", "ご9", "", 0, 1_700_000_000_000L + 99)
        AppTheme.apply(rule.activity)
        rule.setContent { TypingScreen(settings, { }, { }) }
        loaded()
        assertEquals("문장 2 / 7", counter())
    }

    /** Changing what is typed (the menu above the card) in a random order must not turn the list into the saved order: the sentences that are left stay the same ones. */
    @Test fun changingTheModeInARandomOrderKeepsTheNumberOfSentencesToGo() {
        val settings = seed()
        val o = TypingOptions()
        o.mode = TypingOptions.MODE_TEXT
        o.random = true
        settings.setTypingOptions(o)
        AppTheme.apply(rule.activity)
        rule.setContent { TypingScreen(settings, { }, { }) }
        loaded()
        assertEquals("nothing typed today yet: " + texts(), 0, todayShown())
        rule.onNodeWithText("원문").performClick() // the menu of what is typed
        rule.waitForIdle()
        rule.onNodeWithText("읽기(히라가나)").performClick()
        rule.waitForIdle()
        assertEquals("the menu really changed the mode", TypingOptions.MODE_READING, settings.typingOptions().mode)
        assertEquals("the number of today stays after the change: " + texts(), 0, todayShown())
        assertEquals("still no place in a list: " + texts(), null, counter())
        val seen = ArrayList<String>()
        for (k in 0 until 6) {
            val s = texts().firstOrNull { sentences.contains(it) }
            assertTrue("sentence ${k + 1} not on the card: " + texts(), s != null)
            seen.add(s!!)
            assertFalse("early end before sentence ${k + 1}: " + texts(), texts().any { it.contains("모두 끝냈습니다") })
            typeAndWait(s)
        }
        assertEquals("every sentence exactly once", sentences.toSet(), seen.toSet())
        assertTrue(texts().toString(), texts().any { it.contains("문장 6개를 끝냈습니다") })
    }

    /** In the original mode the card shows the sentence one character at a time: the sentence is the one whose characters are all on the page. */
    private fun shownByCharacters(): String? = sentences.firstOrNull { s -> s.all { ch -> texts().contains(ch.toString()) } }

    @Test fun changingTheModeHalfwayInARandomOrderNeverRepeatsADoneSentence() {
        val settings = seed()
        val o = TypingOptions()
        o.mode = TypingOptions.MODE_READING
        o.random = true
        settings.setTypingOptions(o)
        AppTheme.apply(rule.activity)
        rule.setContent { TypingScreen(settings, { }, { }) }
        loaded()
        val seen = ArrayList<String>()
        for (k in 0 until 2) {
            val s = shown()
            assertTrue("sentence ${k + 1}: " + texts(), s != null)
            seen.add(s!!)
            typeAndWait(s)
        }
        rule.onNodeWithText("읽기(히라가나)").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("원문").performClick()
        rule.waitForIdle()
        assertEquals(TypingOptions.MODE_TEXT, settings.typingOptions().mode)
        assertEquals("the number of today stays after the change: " + texts(), 2, todayShown())
        for (k in 2 until 6) {
            val s = shownByCharacters()
            assertTrue("sentence ${k + 1}: " + texts(), s != null)
            assertFalse("a sentence that was done came again: $s", seen.contains(s!!))
            assertFalse("early end before sentence ${k + 1}: " + texts(), texts().any { it.contains("모두 끝냈습니다") })
            seen.add(s)
            typeAndWait(s)
        }
        assertEquals(sentences.toSet(), seen.toSet())
        assertTrue(texts().toString(), texts().any { it.contains("문장 6개를 끝냈습니다") })
    }

    @Test fun aRandomOrderShowsTheSentencesTypedTheWholeDay() {
        val settings = seed()
        val day = Scheduler.today(settings.deckOptions())
        repeat(5) { settings.addTypingCount(day) } // five sentences were typed earlier today (other visits)
        val o = TypingOptions()
        o.random = true
        settings.setTypingOptions(o)
        AppTheme.apply(rule.activity)
        rule.setContent { TypingScreen(settings, { }, { }) }
        loaded()
        assertEquals("the number of the whole day: " + texts(), 5, todayShown())
        // the original mode shows the sentence one character at a time: the sentence on the card is the one whose characters are all on the page
        typeAndWait(shownByCharacters()!!)
        assertEquals("one more after a sentence: " + texts(), 6, todayShown())
    }

    @Test fun resumedNearTheEndTheCounterSaysWhereItStarted() {
        val settings = seed()
        settings.setTypingResume(sentences[3]) // stopped at the fourth sentence last time
        AppTheme.apply(rule.activity)
        rule.setContent { TypingScreen(settings, { }, { }) }
        loaded()
        assertEquals("문장 4 / 6", counter())
    }
}
