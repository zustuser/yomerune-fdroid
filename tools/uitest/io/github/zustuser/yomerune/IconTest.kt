package io.github.zustuser.yomerune

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode

/** The app has a launcher icon (white, the letter よ): before it had the system's default one. Google Play wants one. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "ko")
@ConscryptMode(ConscryptMode.Mode.OFF)
class IconTest {
    @Test fun the_application_has_an_icon_and_its_drawables_load() {
        val c = ApplicationProvider.getApplicationContext<Context>()
        assertTrue("the manifest names no icon", c.applicationInfo.icon != 0)
        // (Robolectric returns no drawable for an adaptive icon through the package manager, so the drawables are loaded one by one)
        val fg = c.resources.getIdentifier("ic_launcher_foreground", "drawable", c.packageName)
        val mono = c.resources.getIdentifier("ic_launcher_monochrome", "drawable", c.packageName)
        assertTrue(fg != 0 && mono != 0)
        assertNotNull(c.getDrawable(fg))
        assertNotNull(c.getDrawable(mono))
    }
}
