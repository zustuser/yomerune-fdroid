package io.github.zustuser.yomerune

/**
 * The answer of the user to the accessibility disclosure (docs/PLAY_STORE.md section 2, docs/PLAY_UI_PROTOTYPE.md) and what follows from it.
 * Pure logic, so that it can be tested on the JVM: the service reads the screen only after the user agreed, and the home page tells the next step.
 */
object Consent {
    const val NONE = ""
    const val AGREED = "agreed"
    const val DECLINED = "declined"

    /** The privacy policy as a public web page (docs/PRIVACY_POLICY.md; Play Console asks for this address). */
    const val POLICY_URL = "https://zustuser.github.io/yomerune-privacy/"

    /** The keys in the preferences (Settings keeps them; a backup never carries them). */
    const val KEY = "a11y_consent"
    const val KEY_AT = "a11y_consent_at"

    /** A stored value that is not one of the answers counts as not asked yet. */
    @JvmStatic
    fun normalize(v: String?): String = if (v == AGREED || v == DECLINED) v else NONE

    /** The accessibility service may read the text on the screen only after the user agreed. */
    @JvmStatic
    fun mayRead(consent: String): Boolean = consent == AGREED

    enum class Notice { NONE, ADVANCED_PROTECTION, ASK, OPEN_SETTINGS, DECLINED }

    /** What the home page says about the accessibility service: the first thing that applies. */
    @JvmStatic
    fun notice(consent: String, serviceOn: Boolean, advancedProtection: Boolean): Notice = when {
        advancedProtection -> Notice.ADVANCED_PROTECTION
        consent == NONE -> Notice.ASK
        consent == DECLINED -> Notice.DECLINED
        !serviceOn -> Notice.OPEN_SETTINGS
        else -> Notice.NONE
    }
}
