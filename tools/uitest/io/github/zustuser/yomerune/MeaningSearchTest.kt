package io.github.zustuser.yomerune

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createAndroidComposeRule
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
import java.io.File

/**
 * The meaning search of the word list reads the dictionaries of other languages (2026-11-27): words are saved with their English meaning, so a Korean meaning
 * ("계획") found nothing even with the Korean dictionary downloaded. Now the installed packs are read for the saved words' JMdict entries.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "ko-w360dp-h2000dp-xxhdpi")
@ConscryptMode(ConscryptMode.Mode.OFF)
class MeaningSearchTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private fun ctx(): Context = ApplicationProvider.getApplicationContext<Context>()

    private val yotei = 1522150L
    private val gakkou = 1206900L

    private fun texts(): List<String> =
        rule.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.Text), useUnmergedTree = true).fetchSemanticsNodes()
            .mapNotNull { n -> n.config.getOrNull(SemanticsProperties.Text)?.joinToString("") { it.text } }

    /** Two saved words, and a Korean pack (as DictLangs keeps it: gloss-kor.db) that has a meaning for one of them. */
    private fun seed(): SavedStore {
        Services.appContext = ctx()
        val st = SavedStore(TestSqlDb())
        val now = 1_700_000_000_000L
        val sentence = "予定を確認してから、学校に行きます。"
        val ruby = "[[\"予定\",\"よてい\"],[\"を\",\"\"],[\"確認\",\"かくにん\"],[\"してから、\",\"\"],[\"学校\",\"がっこう\"],[\"に行きます。\",\"\"]]"
        st.save(sentence, ruby, "予定", "よてい", "plans, arrangement", "명사", yotei, "予定", "よてい", "", 0, now)
        st.save(sentence, ruby, "学校", "がっこう", "school", "명사", gakkou, "学校", "がっこう", "", 7, now + 1)
        Services.saved = st
        Services.reloadIndex(st)
        val f = File(ctx().filesDir, "gloss-kor.db")
        f.delete()
        val db = TestSqlDb("jdbc:sqlite:" + f.path)
        db.exec("CREATE TABLE gloss(id INTEGER PRIMARY KEY, gloss TEXT NOT NULL)")
        db.exec("CREATE TABLE meta(k TEXT PRIMARY KEY, v TEXT)")
        db.exec("INSERT INTO meta VALUES('lang','kor'),('entries','2')")
        db.exec("INSERT INTO gloss VALUES($yotei, '1. 예정, 계획 | 2. 일정'), (9999999, '1. 계획된 다른 말')")
        db.close()
        DictLangs.openPack = { file -> TestSqlDb("jdbc:sqlite:" + file.path) }
        return st
    }

    @Test fun theKoreanPackFindsTheSavedWord() {
        val st = seed()
        val langs = DictLangs.searchLangs(ctx(), Settings.SEARCH_ALL, "eng")
        assertEquals(listOf("kor"), langs)
        val hits = DictLangs.searchMeanings(ctx(), "계획", langs, st.jmdictIds())
        assertEquals("only the saved word's entry (not every entry of the pack)", mapOf(yotei to ("kor" to "예정, 계획; 일정")), hits)
        assertEquals(listOf("予定"), st.list("계획", false, hits.keys).map { it.baseForm })
        assertEquals("without the pack the English meaning finds nothing", emptyList<String>(), st.list("계획", false).map { it.baseForm })
        assertEquals("English only reads no pack", emptyList<String>(), DictLangs.searchLangs(ctx(), Settings.SEARCH_ENGLISH, "kor"))
        assertEquals("the language in use only", listOf("kor"), DictLangs.searchLangs(ctx(), Settings.SEARCH_ACTIVE, "kor"))
        assertEquals("the language in use is English: no pack", emptyList<String>(), DictLangs.searchLangs(ctx(), Settings.SEARCH_ACTIVE, "eng"))
    }

    private fun search(settings: Settings, q: String) {
        AppTheme.apply(rule.activity)
        rule.setContent { WordsScreen(settings, { }, { }, { }, { }) }
        rule.waitForIdle()
        rule.onNode(hasSetTextAction()).performTextInput(q)
        // the list is filtered when one of the two words is gone (or nothing is left)
        rule.waitUntil(10_000) {
            val t = texts()
            t.contains("검색 결과가 없습니다.") || t.any { it.startsWith("学校") } != t.any { it.startsWith("予定") }
        }
    }

    @Test fun theWordListShowsTheLanguageItWasFoundIn() {
        seed()
        val settings = Settings(ctx())
        search(settings, "계획")
        val t = texts()
        assertTrue("the word: $t", t.any { it.startsWith("予定") })
        assertTrue("the language and its meaning: $t", t.contains("한국어") && t.contains("예정, 계획; 일정"))
        assertFalse("not the other word: $t", t.any { it.startsWith("学校") })
    }

    @Test fun englishOnlyFindsNothingInKorean() {
        seed()
        val settings = Settings(ctx())
        settings.setMeaningSearch(Settings.SEARCH_ENGLISH)
        search(settings, "계획")
        assertFalse(texts().any { it.startsWith("予定") })
    }

    @Test fun anEnglishMatchNeedsNoLanguageName() {
        seed()
        val settings = Settings(ctx())
        search(settings, "school")
        val t = texts()
        assertTrue("found: $t", t.any { it.startsWith("学校") })
        assertFalse("no language name: $t", t.contains("한국어"))
    }
}
