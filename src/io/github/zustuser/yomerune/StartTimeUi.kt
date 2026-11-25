package io.github.zustuser.yomerune

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDecay
import androidx.compose.animation.core.exponentialDecay
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import kotlinx.coroutines.Job
import androidx.compose.runtime.withFrameNanos
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.Easing
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.calculateTargetValue
import androidx.compose.animation.splineBasedDecay
import kotlinx.coroutines.delay
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

private val ROW = 52.dp
private const val COAST = 2.5f

private fun pad2(n: Int): String = if (n < 10) "0$n" else n.toString()

/** The start time as text: "오전 4시 30분" (12 hours), "자정", or "16:30" (24 hours). */
fun startTimeText(h: Int, m: Int, ampm: Boolean): String = when {
    !ampm -> pad2(h) + ":" + pad2(m)
    h == 0 && m == 0 -> "자정"
    else -> (if (h < 12) "오전 " else "오후 ") + (if (h % 12 == 0) 12 else h % 12) + "시" + (if (m > 0) " ${m}분" else "")
}

/** Fades the top and bottom rows away, so that only the middle of a wheel is sharp (like the Samsung clock). */
private fun Modifier.fadeEdges(): Modifier = graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawWithContent {
    drawContent()
    drawRect(
        Brush.verticalGradient(
            0f to Color.Transparent, 0.18f to Color.Black.copy(alpha = 0.5f), 0.36f to Color.Black,
            0.64f to Color.Black, 0.82f to Color.Black.copy(alpha = 0.5f), 1f to Color.Transparent
        ),
        blendMode = BlendMode.DstIn
    )
}

/**
 * Moves [scroll] to [target] in [ms] milliseconds along [easing], frame by frame with its own arithmetic (what the prototype does with
 * requestAnimationFrame). Unlike animateTo it does not depend on the animation scale of the system: on a phone where the developer option
 * "animator duration scale" is 0 (or "remove animations" is on) every Compose animation jumps to its end at once, and a wheel built on animateTo
 * would not coast at all.
 */
internal suspend fun glideTo(scroll: Animatable<Float, AnimationVector1D>, target: Float, ms: Int, easing: Easing) {
    val from = scroll.value
    val t0 = withFrameNanos { it }
    while (true) {
        val now = withFrameNanos { it }
        val u = ((now - t0) / 1_000_000f / ms).coerceIn(0f, 1f)
        scroll.snapTo(from + (target - from) * easing.transform(u))
        if (u >= 1f) return
    }
}

/**
 * One wheel of three rows with [n] values that turns round: the rows follow the finger, a flick goes on and slows down, and it settles on a row.
 * With [fromTyped] a tap on the middle number types it ([fromTyped] brings the typed number to a row); without it (AM/PM) a tap on any row
 * turns the wheel to the next one. The wheel keeps its own position: nothing is copied back from [value] after the start, because the
 * settings are saved and redrawn while it still turns (a copy of an older value would stop the turn).
 */
@Composable
private fun TimeWheel(
    n: Int, value: Int, show: (Int) -> String, onValue: (Int) -> Unit,
    width: Dp = 92.dp, big: TextUnit = 40.sp, small: TextUnit = 34.sp, fromTyped: ((Int) -> Int)? = null, cyclic: Boolean = true, tag: String = ""
) {
    val scope = rememberCoroutineScope()
    val rowPx = with(LocalDensity.current) { ROW.toPx() }
    val scroll = remember { Animatable(value.toFloat()) }
    val latest by rememberUpdatedState(onValue)
    var reported by remember { mutableIntStateOf(value) }
    var editing by remember { mutableStateOf(false) }
    val focusManager = LocalFocusManager.current

    fun rowOf(x: Float) = if (cyclic) Math.floorMod(x.roundToInt(), n) else x.roundToInt().coerceIn(0, n - 1)

    // After a drag: the speed of the finger carries the wheel on (the way a list flings) and it ends on a row, slowing down all the way. The end
    // row is worked out first and the wheel is animated to it, so there is always a movement to see, also after a slow drag.
    val density = LocalDensity.current
    val decay = remember(density) { splineBasedDecay<Float>(density) }
    val glide = remember { arrayOfNulls<Job>(1) }
    fun stopGlide() {
        glide[0]?.cancel()
        glide[0] = null
    }
    fun glide(target: Float, ms: Int) {
        stopGlide()
        glide[0] = scope.launch { glideTo(scroll, target, ms, LinearOutSlowInEasing) }
    }
    fun settle(velocityPx: Float) { // positive: the value goes up (the finger flicked upwards)
        if (!cyclic) {
            // AM/PM: two rows only, it settles on the nearer one (a flick goes to the next)
            val rows = velocityPx / rowPx
            val step = if (rows > 3f) 1 else if (rows < -3f) -1 else 0
            glide((scroll.value.roundToInt() + step).coerceIn(0, n - 1).toFloat(), 200)
            return
        }
        // a wheel row is small (52 dp), so the coast is made longer than the one of a list: a flick has to be able to cross a good part of 60 minutes
        val end = (scroll.value + (decay.calculateTargetValue(0f, velocityPx) * COAST / rowPx)).roundToInt().toFloat()
        val rows = abs(end - scroll.value)
        glide(end, (300 + 110 * rows).toInt().coerceAtMost(2400))
    }

    // every row the wheel passes is a new value
    LaunchedEffect(Unit) {
        snapshotFlow { rowOf(scroll.value) }.collect {
            if (it != reported) {
                reported = it
                latest(it)
            }
        }
    }

    val base = scroll.value.roundToInt()
    val frac = scroll.value - base
    Box(
        Modifier.width(width).height(ROW * 3).testTag(tag).fadeEdges()
            .pointerInput(editing) {
                if (editing) return@pointerInput // typing a number: a finger on the field must not turn the wheel
                val tracker = VelocityTracker()
                detectVerticalDragGestures(
                    onDragStart = {
                        tracker.resetTracking()
                        stopGlide() // a touch stops the coast
                    },
                    onDragEnd = {
                        settle(-tracker.calculateVelocity().y)
                    },
                    onDragCancel = { settle(0f) },
                    onVerticalDrag = { change, amount ->
                        tracker.addPosition(change.uptimeMillis, change.position)
                        change.consume()
                        val next = scroll.value - amount / rowPx
                        scope.launch { scroll.snapTo(if (cyclic) next else next.coerceIn(0f, (n - 1).toFloat())) } // AM/PM does not turn round
                    }
                )
            }
            .pointerInput(Unit) {
                detectTapGestures(
                    onPress = {
                        if (!editing) stopGlide() // a finger on a turning wheel stops it at once, like on a list
                        if (tryAwaitRelease() && !editing && fromTyped != null) settle(0f) // let go without dragging: on to the nearest row
                    }
                ) { p ->
                    if (editing) {
                        focusManager.clearFocus() // a tap on the wheel ends the typing (the number is kept)
                        return@detectTapGestures
                    }
                    if (fromTyped == null) glide(if (rowOf(scroll.value) == 0) 1f else 0f, 200)   // a tap on any row turns AM/PM to the other one
                    else if (abs(p.y - size.height / 2f) < rowPx / 2f) editing = true
                }
            },
        contentAlignment = Alignment.Center
    ) {
        Column(
            Modifier.wrapContentHeight(unbounded = true).offset { IntOffset(0, (-frac * rowPx).roundToInt()) },
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            for (d in -2..2) {
                Box(Modifier.height(ROW), contentAlignment = Alignment.Center) {
                    if (d == 0 && editing && fromTyped != null) {
                        WheelEditor(show(rowOf(scroll.value)), big) { typed ->
                            editing = false
                            if (typed != null) {
                                val row = fromTyped(typed)
                                glide(scroll.value.roundToInt() + (Math.floorMod(row - rowOf(scroll.value) + n / 2, n) - n / 2).toFloat(), 260)
                            }
                        }
                    } else {
                        Text(
                            if (cyclic || base + d in 0 until n) show(Math.floorMod(base + d, n)) else "",
                            fontSize = if (d == 0) big else small,
                            fontWeight = if (d == 0) FontWeight.Medium else FontWeight.Light,
                            color = if (d == 0) Ui.ink else Ui.muted
                        )
                    }
                }
            }
        }
    }
}

/** The number in the middle row, typed: Done or leaving the field keeps it, an empty field changes nothing. */
@Composable
private fun WheelEditor(initial: String, size: TextUnit, done: (Int?) -> Unit) {
    var tf by remember { mutableStateOf(TextFieldValue(initial, TextRange(0, initial.length))) }
    val focus = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    var gotFocus by remember { mutableStateOf(false) }
    var finished by remember { mutableStateOf(false) }
    fun finish() {
        if (finished) return
        finished = true
        focusManager.clearFocus()
        done(tf.text.filter { it.isDigit() }.take(3).toIntOrNull())
    }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    BasicTextField(
        tf, { tf = it.copy(text = it.text.filter { c -> c.isDigit() }.take(2)) },
        // the first "no focus" report comes before the field has got the focus: only leaving it afterwards ends the typing
        Modifier.width(84.dp).focusRequester(focus).onFocusChanged { if (it.isFocused) gotFocus = true else if (gotFocus) finish() },
        textStyle = androidx.compose.ui.text.TextStyle(color = Ui.ink, fontSize = size, fontWeight = FontWeight.Medium, textAlign = TextAlign.Center),
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { finish() }),
        cursorBrush = Brush.verticalGradient(listOf(Ui.accent, Ui.accent))
    )
}

/**
 * The row "하루 시작 시각" of the 단어장 settings (prototype v50): the start time as a chip - a tap opens the wheels (hour, minute and, with
 * AM/PM on, a column before them) - and the AM/PM switch under it.
 */
@Composable
fun StartTimeRow(o: DeckOptions, studyDay: String, onChange: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    // the wheels and the chip work on their own copy; the settings are written once the wheels have been still for a moment. Writing at every row
    // saved the preferences and redrew the whole settings page for each row the wheel passed, so the wheel stuttered and lost its momentum.
    var h by remember { mutableIntStateOf(o.dayStart) }
    var m by remember { mutableIntStateOf(o.dayStartMin) }
    var ampm by remember { mutableStateOf(o.ampm) }
    val latestO by rememberUpdatedState(o)
    val latestChange by rememberUpdatedState(onChange)
    val scope = rememberCoroutineScope()
    var pending by remember { mutableStateOf(false) }
    val stamp = remember { intArrayOf(0) }
    fun flush() {
        if (!pending) return
        pending = false
        latestO.dayStart = h
        latestO.dayStartMin = m
        latestO.ampm = ampm
        latestChange()
    }
    fun later() {
        pending = true
        val mine = ++stamp[0]
        scope.launch {
            delay(350)
            if (stamp[0] == mine) flush()
        }
    }
    DisposableEffect(Unit) { onDispose { flush() } } // leaving the page does not lose the last change

    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                TText("하루 시작 시각", 16f)
                TText("이 시각 전에는 전날로 셉니다", 12.5f, Ui.muted, modifier = Modifier.padding(top = 2.dp), lineHeight = 17f)
                TText(studyDay, 12.5f, Ui.muted, lineHeight = 17f)
            }
            Spacer(Modifier.width(12.dp))
            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(
                    Modifier.testTag("time-chip").clip(RoundedCornerShape(18.dp)).background(if (open) Ui.tint else Ui.seg).clickable { open = !open }.padding(horizontal = 16.dp, vertical = 8.dp)
                ) {
                    TText(startTimeText(h, m, ampm), 16f, if (open) Ui.accent else Ui.ink, bold = true)
                }
                Row(Modifier.clickable { ampm = !ampm; later() }, verticalAlignment = Alignment.CenterVertically) {
                    TText("AM/PM", 13f, Ui.muted)
                    Spacer(Modifier.width(8.dp))
                    TickBox(ampm)
                }
            }
        }
        if (open) {
            Box(Modifier.fillMaxWidth().padding(vertical = 4.dp), contentAlignment = Alignment.Center) {
                Box(Modifier.fillMaxWidth(0.92f).widthIn(max = 320.dp).height(ROW).clip(RoundedCornerShape(26.dp)).background(Ui.seg))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (ampm) {
                        // AM/PM is a wheel of two rows too: drag it, or tap either row to turn it
                        key("ampm") {
                            TimeWheel(2, if (h >= 12) 1 else 0, { if (it == 1) "PM" else "AM" }, { v -> h = h % 12 + 12 * v; later() }, width = 64.dp, big = 24.sp, small = 20.sp, cyclic = false, tag = "wheel-ampm")
                        }
                    }
                    key(ampm) {
                        if (ampm) {
                            TimeWheel(12, h % 12, { pad2(if (it == 0) 12 else it) }, { v -> h = (if (h >= 12) 12 else 0) + v; later() }, fromTyped = { it.coerceIn(1, 12) % 12 }, tag = "wheel-h")
                        } else {
                            TimeWheel(24, h, { pad2(it) }, { v -> h = v; later() }, fromTyped = { it.coerceIn(0, 23) }, tag = "wheel-h")
                        }
                    }
                    Text(":", fontSize = 34.sp, fontWeight = FontWeight.Light, color = Ui.muted, modifier = Modifier.width(14.dp), textAlign = TextAlign.Center)
                    TimeWheel(60, m, { pad2(it) }, { v -> m = v; later() }, fromTyped = { it.coerceIn(0, 59) }, tag = "wheel-m")
                }
            }
            Box(Modifier.fillMaxWidth().padding(bottom = 10.dp), contentAlignment = Alignment.Center) { Chip("완료", selected = true) { open = false; flush() } }
        }
    }
}
