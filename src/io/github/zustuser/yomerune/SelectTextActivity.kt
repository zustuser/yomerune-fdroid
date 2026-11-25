package io.github.zustuser.yomerune

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent

/**
 * The entry of the text selection menu of Android (ACTION_PROCESS_TEXT) and of the share menu (ACTION_SEND, text/plain): in any app, select a Japanese
 * sentence and pick this app in the menu that comes up with the selection (on many phones under the three dots of that menu), or share a text to it, and the
 * sentence opens in [SentenceAddScreen] like a chat bubble (readings, word cards, the star that saves the word with this sentence). It reads only the text
 * the user selected or shared, needs no accessibility service and no permission, and returns nothing to the app it was started from (the selected text
 * is not changed). Can be switched off in the settings (the component is disabled then; the setting itself is [Settings.selectMenuOn]).
 */
class SelectTextActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        AppTheme.apply(this)
        setTheme(AppTheme.plainTheme(this))
        super.onCreate(savedInstanceState)
        Services.appContext = applicationContext
        val settings = Settings(this)
        val text = textOf(intent)
        setContent { SentenceAddScreen(settings, text, onBack = { finish() }) }
        Engine.ensure(this, null)
    }

    override fun onStart() {
        super.onStart()
        YomeruneService.setWordListOpen(true) // one of our screens is on screen: keep the overlay windows away
    }

    override fun onStop() {
        super.onStop()
        YomeruneService.setWordListOpen(false)
    }

    companion object {
        /** The text that came with the intent: the selection (PROCESS_TEXT) or the shared text (SEND). */
        @JvmStatic
        fun textOf(i: Intent): String =
            (i.getCharSequenceExtra(Intent.EXTRA_PROCESS_TEXT) ?: i.getCharSequenceExtra(Intent.EXTRA_TEXT))?.toString().orEmpty()

        private fun component(c: Context) = ComponentName(c, SelectTextActivity::class.java)

        /** Whether the menus list this app now (the component is not disabled). */
        @JvmStatic
        fun isListed(c: Context): Boolean = c.packageManager.getComponentEnabledSetting(component(c)) != PackageManager.COMPONENT_ENABLED_STATE_DISABLED

        /** Lists the app in the menus or not. */
        @JvmStatic
        fun setListed(c: Context, on: Boolean) {
            c.packageManager.setComponentEnabledSetting(
                component(c), if (on) PackageManager.COMPONENT_ENABLED_STATE_ENABLED else PackageManager.COMPONENT_ENABLED_STATE_DISABLED, PackageManager.DONT_KILL_APP
            )
        }

        /** Makes the component follow the setting (at the start of the app: an update or a restore may have left it otherwise). */
        @JvmStatic
        fun sync(c: Context, on: Boolean) {
            try {
                if (isListed(c) != on) setListed(c, on)
            } catch (e: RuntimeException) {
                // the menu entry stays as it was; the setting still answers to the user
            }
        }
    }
}
