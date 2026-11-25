package io.github.zustuser.yomerune

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode

/** The language of the screens follows the language of the phone until the user chooses one (docs/PLAN.md 4.12): Korean and Japanese as they are, any other language shows English. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@ConscryptMode(ConscryptMode.Mode.OFF)
class LanguageFollowTest {
    private fun fresh(): Settings {
        val c = ApplicationProvider.getApplicationContext<Context>()
        c.getSharedPreferences("settings", Context.MODE_PRIVATE).edit().clear().commit()
        return Settings(c)
    }

    @Config(qualifiers = "ko") @Test fun a_korean_phone_starts_in_korean() {
        val s = fresh()
        assertEquals(Tr.AUTO, s.languageChoice())
        assertEquals("ko", s.language())
        assertEquals("ko", Tr.language())
    }

    @Config(qualifiers = "ja") @Test fun a_japanese_phone_starts_in_japanese() {
        val s = fresh()
        assertEquals("ja", s.language())
        assertEquals("ja", Tr.language()) // the texts of the screens are read through Tr
        assertEquals("閉じる", Tr.t("닫기").toString())
    }

    @Config(qualifiers = "fr") @Test fun another_language_starts_in_english() {
        val s = fresh()
        assertEquals("en", s.language())
        assertEquals("Close", Tr.t("닫기").toString())
    }

    @Config(qualifiers = "ja") @Test fun a_chosen_language_wins_until_the_phone_is_followed_again() {
        val s = fresh()
        s.setLanguage("ko")
        assertEquals("ko", s.language())
        assertEquals("ko", Settings(ApplicationProvider.getApplicationContext<Context>()).language()) // kept in the preferences
        s.setLanguage(Tr.AUTO)
        assertEquals("ja", s.language())
    }
}
