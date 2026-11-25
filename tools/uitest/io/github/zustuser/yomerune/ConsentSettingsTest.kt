package io.github.zustuser.yomerune

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode

/** The answer to the accessibility disclosure is kept in the settings, but a backup neither carries it away nor brings one in (docs/PLAY_UI_PROTOTYPE.md). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "ko")
@ConscryptMode(ConscryptMode.Mode.OFF)
class ConsentSettingsTest {
    private fun settings() = Settings(ApplicationProvider.getApplicationContext<Context>())

    @Test fun starts_unanswered() {
        val s = settings()
        assertEquals(Consent.NONE, s.consent())
        assertFalse(Consent.mayRead(s.consent()))
    }

    @Test fun answer_is_kept_with_its_day() {
        val s = settings()
        s.setConsent(Consent.AGREED, "2026-11-15")
        assertEquals(Consent.AGREED, settings().consent()) // a new Settings object reads the same preferences
        assertEquals("2026-11-15", settings().consentAt())
        assertTrue(Consent.mayRead(settings().consent()))
        s.setConsent(Consent.DECLINED, "")
        assertEquals(Consent.DECLINED, s.consent())
        assertEquals("", s.consentAt())
        assertFalse(Consent.mayRead(s.consent()))
    }

    @Test fun something_else_counts_as_not_asked() {
        val s = settings()
        s.setConsent("maybe", "x")
        assertEquals(Consent.NONE, s.consent())
    }

    @Test fun backup_does_not_carry_the_answer() {
        val s = settings()
        s.setConsent(Consent.AGREED, "2026-11-15")
        s.setLanguage("ja")
        val values = s.allValues()
        assertFalse(values.containsKey(Consent.KEY))
        assertFalse(values.containsKey(Consent.KEY_AT))
        assertEquals("ja", values["language"])
    }

    @Test fun restore_keeps_the_answer_of_this_installation_and_ignores_the_one_of_the_file() {
        val s = settings()
        s.setConsent(Consent.DECLINED, "")
        s.replaceAll(mapOf("language" to "en", Consent.KEY to Consent.AGREED, Consent.KEY_AT to "2020-01-01"))
        assertEquals("en", s.language())
        assertEquals(Consent.DECLINED, s.consent())
        assertEquals("", s.consentAt())
        s.setConsent(Consent.AGREED, "2026-11-15")
        s.replaceAll(mapOf("language" to "ko"))
        assertEquals(Consent.AGREED, s.consent()) // a file without the keys does not erase it either
        assertEquals("2026-11-15", s.consentAt())
    }
}
