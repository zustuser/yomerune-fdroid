package io.github.zustuser.yomerune

import android.content.Context
import android.os.Build

/**
 * Android's Advanced Protection mode (Android 16 and later) blocks the accessibility services of apps that are not accessibility tools. The state
 * is read through reflection: the class is not in the SDK this app is compiled with, and the call needs the permission QUERY_ADVANCED_PROTECTION_MODE
 * (declared in the manifest); anything that goes wrong counts as "off". Not tried on a device (docs/PLAY_UI_PROTOTYPE.md).
 */
object AdvancedProtection {
    @JvmStatic
    fun isOn(c: Context): Boolean {
        if (Build.VERSION.SDK_INT < 36) return false
        return try {
            val m = c.getSystemService("advanced_protection") ?: return false
            (m.javaClass.getMethod("isAdvancedProtectionEnabled").invoke(m) as? Boolean) ?: false
        } catch (t: Throwable) {
            false
        }
    }
}
