package io.github.zustuser.yomerune

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.ui.MotionDurationScale
import kotlinx.coroutines.withContext
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.click
import androidx.compose.ui.test.down
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.moveTo
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.up
import androidx.compose.ui.unit.dp
import android.provider.Settings
import org.junit.Before
import org.robolectric.RuntimeEnvironment
import org.junit.Rule
import org.junit.rules.TestName
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode
import java.io.File

/**
 * The wheels of the start time, played with real touches on the JVM (Robolectric) inside the same surroundings as in the settings: a page that
 * scrolls and that is drawn again, with a new DeckOptions, every time the settings are saved.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "ko-xxhdpi")
@ConscryptMode(ConscryptMode.Mode.OFF)
class StartTimeWheelTest {
    @get:Rule
    val rule = createComposeRule()

    @get:Rule
    val testName = TestName()

    private val out by lazy { File("/root/.claude/jobs/1112e252/tmp/wheel_" + testName.methodName + ".txt") }

    private fun chip(): String = rule.onNodeWithTag("time-chip").fetchSemanticsNode().config.getOrNull(SemanticsProperties.Text)?.joinToString("") { it.text } ?: "?"

    private fun log(s: String) = out.appendText(s + "\n")

    private var savedH = 4
    private var savedM = 0
    private var saves = 0
    private var pageScroll = 0
    private var sc: ScrollState? = null

    @Before
    fun clear() {
        out.writeText("")
    }

    private fun page() {
        rule.setContent {
            var rev by mutableIntStateOf(0)
            val sc = rememberScrollState()
            this@StartTimeWheelTest.sc = sc
            // what DeckSettingsTab does: every save draws the page again with a new DeckOptions read back from the settings
            val o = remember(rev) { DeckOptions().also { it.dayStart = savedH; it.dayStartMin = savedM } }
            pageScroll = sc.value
            Column(Modifier.verticalScroll(sc)) {
                repeat(6) { Text("row $it", Modifier.padding(28.dp)) }
                StartTimeRow(o, "오늘의 학습일") {
                    savedH = o.dayStart
                    savedM = o.dayStartMin
                    saves++
                    rev++
                }
                repeat(6) { Text("row $it", Modifier.padding(28.dp)) }
            }
        }
        rule.onNodeWithTag("time-chip").performScrollTo().performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("wheel-m").performScrollTo()
        rule.waitForIdle()
    }

    private fun trace(name: String, frames: Int, step: Long = 16) {
        val s = ArrayList<String>()
        for (i in 0..frames) {
            s.add(chip().substringAfter(':'))
            rule.mainClock.advanceTimeBy(step)
        }
        log("$name: " + s.joinToString(" "))
    }

    @Test
    fun realisticFlickOnMinute() {
        page()
        log("start chip=" + chip())
        val before = sc!!.value
        rule.mainClock.autoAdvance = false
        // a finger flick: 330 px (about 2 rows) in 120 ms, about 2700 px/s
        rule.onNodeWithTag("wheel-m").performTouchInput {
            down(center)
            for (k in 1..8) moveTo(center.copy(y = center.y - 41f * k), delayMillis = 15)
            up()
        }
        trace("flick, one value per 16 ms", 140)
        rule.mainClock.autoAdvance = true
        rule.waitForIdle()
        log("settled chip=" + chip() + " saves=" + saves + " savedM=" + savedM + " page scroll " + before + " -> " + sc!!.value)
        check(savedM in 6..14) { "a flick of 2700 px/s ended on minute $savedM (a moderate coast: 6 to 14 rows)" }
        check(saves == 1) { "the settings were saved $saves times for one flick (once, after the wheel was still)" }
        check(sc!!.value == before) { "the page scrolled instead of the wheel" }
    }

    /**
     * The phone has the animation scale of the developer options at 0 (or a battery saver that turns animations off): the animations of Compose
     * (animateTo, tween) then jump to their end at once. The wheel must still coast: the prototype does it with its own frame by frame arithmetic.
     */
    @Test
    fun flickWithSystemAnimationsOff() {
        Settings.Global.putFloat(RuntimeEnvironment.getApplication().contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
        page()
        rule.mainClock.autoAdvance = false
        rule.onNodeWithTag("wheel-m").performTouchInput {
            down(center)
            for (k in 1..8) moveTo(center.copy(y = center.y - 41f * k), delayMillis = 15)
            up()
        }
        val seen = LinkedHashSet<String>()
        for (i in 0..140) {
            seen.add(chip().substringAfter(':'))
            rule.mainClock.advanceTimeBy(16)
        }
        log("animations off: values seen over time " + seen.joinToString(" "))
        rule.mainClock.autoAdvance = true
        rule.waitForIdle()
        check(seen.size >= 6) { "with the system animations off the wheel showed only ${seen.size} values on its way (it jumped): " + seen }
        check(savedM in 6..14) { "with the system animations off the flick ended on minute $savedM" }
    }

    private object ZeroScale : MotionDurationScale {
        override val scaleFactor: Float = 0f
    }

    private fun run(zero: Boolean, glide: Boolean): String {
        var v = -1f
        rule.mainClock.autoAdvance = false
        rule.setContent {
            val a = remember { Animatable(0f) }
            LaunchedEffect(Unit) {
                withContext(if (zero) ZeroScale else kotlin.coroutines.EmptyCoroutineContext) {
                    if (glide) glideTo(a, 100f, 1000, LinearOutSlowInEasing) else a.animateTo(100f, tween(1000))
                }
            }
            v = a.value
        }
        rule.mainClock.advanceTimeBy(32)
        val early = v
        rule.mainClock.advanceTimeBy(300)
        return "after 32 ms: $early, after 332 ms: $v"
    }

    /** The system animation scale at 0 (developer option or "remove animations"): animateTo jumps to its end, the wheel's own glide does not. */
    @Test
    fun scaleZeroMakesAnimateToJump() {
        val r = run(zero = true, glide = false)
        log("animateTo, scale 0: $r")
        check(r.endsWith("100.0")) { "expected animateTo to jump with the scale at 0: $r" }
    }

    @Test
    fun glideDoesNotJumpWithScaleZero() {
        val r = run(zero = true, glide = true)
        log("glideTo, scale 0: $r")
        check(!r.endsWith("100.0") && !r.contains("after 32 ms: 100.0")) { "glideTo jumped although it should not depend on the animation scale: $r" }
    }

    @Test
    fun slowDragThenRelease() {
        out.appendText("--- slow drag\n")
        page()
        val before = sc!!.value
        rule.mainClock.autoAdvance = false
        rule.onNodeWithTag("wheel-m").performTouchInput {
            down(center)
            moveTo(center.copy(y = center.y - 60f), delayMillis = 200)
            moveTo(center.copy(y = center.y - 150f), delayMillis = 200)
            up()
        }
        trace("slow drag 150 px then release", 30)
        rule.mainClock.autoAdvance = true
        rule.waitForIdle()
        log("settled chip=" + chip() + " saves=" + saves + " page scroll " + before + " -> " + sc!!.value)
        check(savedM == 1) { "a slow drag of one row ended on minute $savedM" }
        check(sc!!.value == before) { "the page scrolled instead of the wheel" }
    }

    @Test
    fun touchWhileSpinning() {
        page()
        rule.mainClock.autoAdvance = false
        rule.onNodeWithTag("wheel-m").performTouchInput {
            down(center)
            for (k in 1..8) moveTo(center.copy(y = center.y - 41f * k), delayMillis = 15)
            up()
        }
        rule.mainClock.advanceTimeBy(300)
        val moving = chip()
        // a plain touch (no movement) on the turning wheel
        rule.onNodeWithTag("wheel-m").performTouchInput { down(center) }
        rule.mainClock.advanceTimeBy(50)
        val atTouch = chip()
        val s = ArrayList<String>()
        for (i in 0..6) {
            s.add(chip().substringAfter(':'))
            rule.mainClock.advanceTimeBy(100)
        }
        rule.onNodeWithTag("wheel-m").performTouchInput { up() }
        for (i in 0..8) {
            s.add(chip().substringAfter(':'))
            rule.mainClock.advanceTimeBy(100)
        }
        log("spinning at $moving, touched at $atTouch, held then let go: " + s.joinToString(" "))
        check(chip() == atTouch) { "a touch did not stop the spinning wheel: $atTouch -> " + chip() }
    }

    @Test
    fun typeANumber() {
        page()
        log("start " + chip())
        rule.onNodeWithTag("wheel-m").performTouchInput { click(center) }
        rule.waitForIdle()
        val has = rule.onAllNodes(hasSetTextAction()).fetchSemanticsNodes().size
        log("after a tap on the minute: text fields=$has")
        // a finger on the field while typing must not turn the wheel
        rule.mainClock.autoAdvance = false
        rule.onNode(hasSetTextAction()).performTouchInput {
            down(center)
            moveTo(center.copy(y = center.y - 60f), delayMillis = 30)
            moveTo(center.copy(y = center.y - 160f), delayMillis = 30)
            up()
        }
        rule.mainClock.advanceTimeBy(600)
        rule.mainClock.autoAdvance = true
        rule.waitForIdle()
        log("dragged on the field: chip=" + chip() + " (must stay 04:00)")
        check(chip() == "04:00") { "a finger on the typing field turned the wheel: " + chip() }
        rule.onNode(hasSetTextAction()).performTextInput("45")
        rule.onNode(hasSetTextAction()).performImeAction()
        rule.waitForIdle()
        rule.mainClock.advanceTimeBy(1500)
        log("typed 45 + Done: chip=" + chip() + " saves=" + saves + " savedM=" + savedM)
        check(savedM == 45) { "the typed minute was $savedM" }
    }

    @Test
    fun tapToType() {
        page()
        rule.onNodeWithTag("wheel-m").performTouchInput { click(center) }
        rule.waitForIdle()
        log("after a tap on the minute: chip=" + chip())
    }
}
