package io.github.zustuser.yomerune

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode

/**
 * The developer page: held, the version row of 「정보 · 라이선스」 opens it (a tap does not); its search timing works on the saved words; an app that is not
 * switched on cannot be measured; WeChat is a chat app of its own in the settings, off until switched on.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "ko-w360dp-h2400dp-xxhdpi")
@ConscryptMode(ConscryptMode.Mode.OFF)
class DevPageTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private fun ctx(): Context = ApplicationProvider.getApplicationContext<Context>()

    private fun texts(): List<String> =
        rule.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.Text), useUnmergedTree = true).fetchSemanticsNodes()
            .mapNotNull { n -> n.config.getOrNull(SemanticsProperties.Text)?.joinToString("") { it.text } }

    private fun seed() {
        Services.appContext = ctx()
        val st = SavedStore(TestSqlDb())
        val ruby = "[[\"予定\",\"よてい\"],[\"の\",\"\"],[\"確認\",\"かくにん\"]]"
        for (i in 0 until 5) st.save("予定の確認$i", ruby, "語$i", "ご$i", "meaning $i", "명사", 0, "語$i", "ご$i", "", 0, 1_700_000_000_000L + i)
        Services.saved = st
        Services.reloadIndex(st)
    }

    @Test fun holdingTheVersionRowOpensTheDeveloperPage() {
        var opened = 0
        AppTheme.apply(rule.activity)
        rule.setContent { AboutPage(onDeveloper = { opened++ }, onBack = { }) }
        rule.waitForIdle()
        rule.onNodeWithText("버전").performClick()
        rule.waitForIdle()
        assertEquals("a tap does nothing", 0, opened)
        rule.onNodeWithText("버전").performTouchInput { longClick() }
        rule.waitForIdle()
        assertEquals("a hold opens it", 1, opened)
    }

    @Test fun theSearchTimingIsShown() {
        seed()
        AppTheme.apply(rule.activity)
        rule.setContent { DevPage(Settings(ctx())) { } }
        rule.waitForIdle()
        assertTrue(texts().toString(), texts().containsAll(listOf("DB 자가 진단", "검색 시간 측정", "앱 화면 측정")))
        rule.onNodeWithText("측정 (검색어 「の」, 5번 평균)").performScrollTo().performClick()
        rule.waitUntil(10_000) { texts().contains("합계") }
        assertTrue("the words that were searched: " + texts(), texts().contains("단어 5개"))
        assertTrue(texts().toString(), texts().any { it.endsWith(" ms") })
    }

    @Test fun anAppThatIsOffCannotBeMeasured() {
        seed()
        val settings = Settings(ctx())
        AppTheme.apply(rule.activity)
        rule.setContent { DevPage(settings) { } }
        rule.waitForIdle()
        assertTrue("WeChat is off by default: " + texts(), texts().contains("WeChat (꺼짐)"))
        rule.onNodeWithText("WeChat (꺼짐)").performScrollTo().performClick()
        rule.onNodeWithText("측정 시작").performScrollTo().performClick()
        rule.waitForIdle()
        assertEquals("LINE stays the app to measure", YomeruneService.MAIN_CHAT_PKG, YomeruneService.measureTarget)
        YomeruneService.measureTarget = null
    }

    @Test fun weChatIsSwitchedOnInTheOtherChatApps() {
        seed()
        val settings = Settings(ctx())
        assertFalse(settings.wechatOn())
        AppTheme.apply(rule.activity)
        rule.setContent { SettingsScreen(settings, 0, { }, { }, { }) }
        rule.waitForIdle()
        rule.onNodeWithText("WeChat에서도 오버레이 패널 쓰기").performScrollTo().performClick()
        rule.waitForIdle()
        assertTrue(Settings(ctx()).wechatOn())
        assertTrue(texts().toString(), texts().contains("다른 채팅 앱"))
        assertFalse("the old structure dump is gone: " + texts(), texts().any { it.startsWith("화면 구조 진단") })
        assertNull(YomeruneService.lastMeasure)
    }
}
