package io.github.zustuser.yomerune

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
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
 * The text selection menu and the share menu (SelectTextActivity): the system lists the app for a selected text and for a shared text, the text of both
 * intents is read, and the switch in the settings really lists and unlists the app (the user found the switch dead and the menu missing in 0.17.x).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "ko-w360dp-h2000dp-xxhdpi")
@ConscryptMode(ConscryptMode.Mode.OFF)
class SelectMenuTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private fun listedFor(action: String, extra: (Intent) -> Unit = { }): Boolean {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val i = Intent(action).setType("text/plain")
        extra(i)
        return ctx.packageManager.queryIntentActivities(i, 0).any { it.activityInfo.name == SelectTextActivity::class.java.name && it.activityInfo.exported }
    }

    @Test fun theSelectionMenuListsTheApp() = assertTrue("PROCESS_TEXT is not answered by SelectTextActivity", listedFor(Intent.ACTION_PROCESS_TEXT))

    @Test fun theShareMenuListsTheApp() = assertTrue("SEND text/plain is not answered by SelectTextActivity", listedFor(Intent.ACTION_SEND))

    @Test fun theTextOfBothIntentsIsRead() {
        assertEquals("予定", SelectTextActivity.textOf(Intent(Intent.ACTION_PROCESS_TEXT).putExtra(Intent.EXTRA_PROCESS_TEXT, "予定")))
        assertEquals("学校", SelectTextActivity.textOf(Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_TEXT, "学校")))
        assertEquals("", SelectTextActivity.textOf(Intent(Intent.ACTION_MAIN)))
    }

    @Test fun theSwitchListsAndUnlistsTheApp() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        Services.appContext = ctx
        val settings = Settings(ctx)
        settings.setSelectMenuOn(true)
        SelectTextActivity.sync(ctx, true)
        AppTheme.apply(rule.activity)
        rule.setContent { SettingsScreen(settings, 0, { }, { }, { }) }
        val label = Tr.t("다른 앱의 글자 선택 메뉴에 표시")
        assertTrue("listed at the start", listedFor(Intent.ACTION_PROCESS_TEXT))

        rule.onNodeWithText(label).performScrollTo().performClick()
        rule.waitForIdle()
        assertFalse("the setting did not change", settings.selectMenuOn())
        assertEquals(PackageManager.COMPONENT_ENABLED_STATE_DISABLED, ctx.packageManager.getComponentEnabledSetting(android.content.ComponentName(ctx, SelectTextActivity::class.java)))
        assertFalse("still listed after the switch was turned off", listedFor(Intent.ACTION_PROCESS_TEXT))
        assertFalse("the share menu still lists it", listedFor(Intent.ACTION_SEND))

        rule.onNodeWithText(label).performScrollTo().performClick()
        rule.waitForIdle()
        assertTrue("the setting did not change back", settings.selectMenuOn())
        assertTrue("not listed after the switch was turned on", listedFor(Intent.ACTION_PROCESS_TEXT))
    }

    /** The other switches of the page work the same way: each tap flips the value, not only the first one. */
    @Test fun everySwitchOfThePageFlipsOnEveryTap() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        Services.appContext = ctx
        val settings = Settings(ctx)
        AppTheme.apply(rule.activity)
        rule.setContent { SettingsScreen(settings, 0, { }, { }, { }) }
        val cases = listOf(
            Pair("앱을 열면 단어장부터 보기", { settings.openWordsFirst() }),
            Pair("X에서도 오버레이 패널 쓰기", { settings.xOn() }),
            Pair("다른 앱의 글자 선택 메뉴에 표시", { settings.selectMenuOn() })
        )
        for ((label, read) in cases) {
            val start = read()
            for (n in 1..4) {
                rule.onNodeWithText(Tr.t(label)).performScrollTo().performClick()
                rule.waitForIdle()
                assertEquals("tap $n on 「$label」", if (n % 2 == 1) !start else start, read())
            }
        }
    }

    @Test fun theComponentFollowsTheSettingAtStart() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        SelectTextActivity.setListed(ctx, false)
        SelectTextActivity.sync(ctx, true) // the setting says on (the default): an update that left the entry off is corrected
        assertTrue(SelectTextActivity.isListed(ctx))
        SelectTextActivity.sync(ctx, false)
        assertFalse(SelectTextActivity.isListed(ctx))
        SelectTextActivity.sync(ctx, true)
    }
}
