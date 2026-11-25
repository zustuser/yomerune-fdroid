package io.github.zustuser.yomerune

import androidx.test.core.app.ApplicationProvider
import android.content.Context
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode

/** The language files really are in the app's assets and Settings hands them to Tr (the way the activities and the service get them). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "ko")
@ConscryptMode(ConscryptMode.Mode.OFF)
class LanguageAssetsTest {
    @Test
    fun settingsInstallsTheFilesFromTheAssets() {
        val c = ApplicationProvider.getApplicationContext<Context>()
        val files = listOf("ko", "ja", "en").map { n -> c.assets.open("lang/$n.txt").use { String(it.readBytes(), Charsets.UTF_8) } }
        assertTrue("ko.txt has texts", LangFile.parse(files[0]).size > 500)
        assertEquals("ja.txt and ko.txt have the same ids", LangFile.parse(files[0]).keys, LangFile.parse(files[1]).keys)

        val s = Settings(c)
        assertTrue(Tr.installed())
        s.setLanguage("ja")
        assertEquals("単語帳", Tr.t("단어장"))
        assertEquals("クイズ (今日 6枚)", Tr.t("퀴즈 (오늘 6장)"))
        s.setLanguage("en")
        assertEquals("Word list", Tr.t("단어장"))
        assertEquals("Today: 3", Tr.t("오늘 3문장"))
        s.setLanguage("ko")
        assertEquals("단어장", Tr.t("단어장"))
    }
}
