package io.github.zustuser.yomerune

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.NonSkippableComposable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * The parts of the app screens in Compose (docs/PLAN.md 4.14, the look of prototype Version 25): a large title, a segmented control, grouped
 * lists with rounded groups and inset separators, rows of at least 52 dp, check boxes, a stepper, segmented choices, action rows, section
 * headers and footers. Every text goes through [Tr], so it is translated. The colours are read from [AppTheme] (set by AppTheme.apply
 * before the screen is built, so a theme change recreates the screen).
 */
object Ui {
    val bg get() = Color(AppTheme.BG)
    val card get() = Color(AppTheme.CARD)
    val ink get() = Color(AppTheme.INK)
    val muted get() = Color(AppTheme.MUTED)
    val line get() = Color(AppTheme.LINE)
    val accent get() = Color(AppTheme.ACCENT)
    val onAccent get() = Color(AppTheme.ON_ACCENT)
    val danger get() = Color(AppTheme.DANGER)
    val warn get() = Color(AppTheme.WARN)
    val soft get() = Color(AppTheme.SOFT)
    val tint get() = Color(AppTheme.TINT)
    val seg get() = Color(AppTheme.SEG)
    val segOn get() = Color(AppTheme.SEG_ON)
}

/** A text in the chosen language (the code writes Korean; [Tr] translates it). */
@Composable
fun TText(
    s: String,
    size: Float = 16f,
    color: Color = Ui.ink,
    bold: Boolean = false,
    modifier: Modifier = Modifier,
    align: TextAlign? = null,
    maxLines: Int = Int.MAX_VALUE,
    lineHeight: Float = 0f
) {
    Text(
        Tr.t(s), modifier, color = color, fontSize = size.sp, fontWeight = if (bold) FontWeight.Bold else null, textAlign = align,
        maxLines = maxLines, overflow = TextOverflow.Ellipsis, lineHeight = if (lineHeight > 0f) lineHeight.sp else androidx.compose.ui.unit.TextUnit.Unspecified
    )
}

@Composable
fun LargeTitle(s: String) = TText(s, 26f, bold = true, modifier = Modifier.padding(start = 4.dp, top = 8.dp, end = 4.dp, bottom = 12.dp))

/** The small grey title above a group. */
@Composable
fun Header(s: String) = TText(s, 12.5f, Ui.muted, modifier = Modifier.padding(start = 16.dp, top = 22.dp, end = 16.dp, bottom = 7.dp))

/** The explanation under a group. */
@Composable
fun Footer(s: String) = TText(s, 12.5f, Ui.muted, modifier = Modifier.padding(start = 16.dp, top = 7.dp, end = 16.dp), lineHeight = 17f)

/** The rows of a [Group], collected by [GroupScope.row]. */
class GroupScope {
    val rows = ArrayList<@Composable () -> Unit>()

    fun row(content: @Composable () -> Unit) {
        rows.add(content)
    }
}

/**
 * A rounded group of rows with an inset separator between two rows.
 *
 * Never skipped: the rows are made by [build], a plain lambda that reads the settings (`CheckRow(..., settings.xOn())`). With strong skipping (the default of
 * the Kotlin 2.0.20+ compiler) a lambda that captures the same objects is the same lambda, so a skippable Group was not drawn again after a tap and its rows kept
 * the old value: the box did not change and the next tap sent the old value again (the switches of the settings worked once and then stood still).
 */
@Composable
@NonSkippableComposable
fun Group(build: GroupScope.() -> Unit) {
    val scope = GroupScope().apply(build)
    Column(Modifier.fillMaxWidth().padding(bottom = 4.dp).clip(RoundedCornerShape(12.dp)).background(Ui.card)) {
        scope.rows.forEachIndexed { i, r ->
            if (i > 0) Box(Modifier.padding(start = 16.dp).fillMaxWidth().height(0.5.dp).background(Ui.line))
            r()
        }
    }
}

/** A row: the title (and a hint under it) on the left, a view on the right, at least 52 dp high. */
@Composable
fun RowItem(title: String, hint: String? = null, onClick: (() -> Unit)? = null, trailing: (@Composable () -> Unit)? = null) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 52.dp).then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            TText(title, 16f)
            if (!hint.isNullOrEmpty()) TText(hint, 12.5f, Ui.muted, modifier = Modifier.padding(top = 2.dp), lineHeight = 17f)
        }
        if (trailing != null) {
            Spacer(Modifier.width(12.dp))
            trailing()
        }
    }
}

/** The square check mark of a check box row: an outline when off, the accent colour with a tick when on. */
@Composable
fun TickBox(on: Boolean, size: Dp = 24.dp) {
    val shape = RoundedCornerShape(6.dp)
    Box(
        Modifier.size(size).clip(shape).background(if (on) Ui.accent else Color.Transparent).border(2.dp, if (on) Ui.accent else Ui.muted, shape),
        contentAlignment = Alignment.Center
    ) {
        if (on) Text("✓", color = Ui.onAccent, fontSize = 15.sp, fontWeight = FontWeight.Bold)
    }
}

/** A row with a check box on the right; a tap anywhere on the row toggles it. */
@Composable
fun CheckRow(title: String, hint: String? = null, checked: Boolean, onChange: (Boolean) -> Unit) =
    RowItem(title, hint, onClick = { onChange(!checked) }) { TickBox(checked) }

/** A row that opens a page: the current value and an arrow on the right. */
@Composable
fun LinkRow(title: String, hint: String? = null, value: String = "", onClick: () -> Unit) =
    RowItem(title, hint, onClick = onClick) { TText(if (value.isEmpty()) "›" else "$value ›", 15f, Ui.muted) }

/** A tap row of one line, centred, in the accent colour (or red for something that deletes or resets). */
@Composable
fun ActionRow(label: String, destructive: Boolean = false, onClick: () -> Unit) {
    Box(Modifier.fillMaxWidth().heightIn(min = 52.dp).clickable(onClick = onClick).padding(16.dp, 12.dp), contentAlignment = Alignment.Center) {
        TText(label, 16f, if (destructive) Ui.danger else Ui.accent, align = TextAlign.Center)
    }
}

/** A row with a number the user sets: the title and hint on the left, a [NumberStepper] on the right. */
@Composable
fun StepRow(title: String, hint: String?, value: Int, range: IntArray, zeroLabel: String? = null, onChange: (Int) -> Unit) =
    RowItem(title, hint) { NumberStepper(value, range, zeroLabel, onChange) }

/**
 * The one way to set a number (prototype v43, look C): [−] number [+] without boxes, only the signs and a line under the number. - and +
 * go to the next multiple of the step ([DeckOptions.stepped]); a tap on the number selects it and lets a number be typed (the keyboard's
 * Done or leaving the field keeps it, a number outside `range` is brought into it, anything that is not a number is given up). With a
 * `zeroLabel` the value 0 is shown as that word (제한 없음) instead of the digit. `range` is {min, max, step}.
 */
@Composable
fun NumberStepper(value: Int, range: IntArray, zeroLabel: String? = null, onChange: (Int) -> Unit) {
    val focusManager = LocalFocusManager.current
    var focused by remember { mutableStateOf(false) }
    val shown = if (value == 0 && zeroLabel != null) Tr.t(zeroLabel) else value.toString()
    var tf by remember(value) { mutableStateOf(TextFieldValue(shown)) }
    fun commit() {
        val n = tf.text.filter { it.isDigit() }.take(6).toIntOrNull()
        val c = if (n == null) value else DeckOptions.clamped(n, range)
        if (c != value) onChange(c) else tf = TextFieldValue(shown)
    }
    val word = value == 0 && zeroLabel != null && !focused
    val lineColor = if (focused) Ui.accent else Ui.line
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        StepSign("−", value > range[0]) {
            focusManager.clearFocus()
            onChange(DeckOptions.stepped(value, -1, range))
        }
        Box(
            Modifier.size(56.dp, 36.dp).drawBehind {
                val h = (if (focused) 2.dp else 1.5.dp).toPx()
                drawRect(lineColor, Offset(0f, size.height - h), Size(size.width, h))
            },
            contentAlignment = Alignment.Center
        ) {
            BasicTextField(
                value = tf,
                onValueChange = { n -> tf = if (n.text == tf.text) n else n.copy(text = n.text.filter { it.isDigit() }.take(6)) },
                modifier = Modifier.fillMaxWidth().onFocusChanged { s ->
                    if (s.isFocused && !focused) tf = tf.copy(selection = TextRange(0, tf.text.length))
                    if (!s.isFocused && focused) commit()
                    focused = s.isFocused
                },
                singleLine = true,
                textStyle = TextStyle(
                    color = if (word) Ui.muted else Ui.ink, fontSize = if (word) 12.sp else 16.sp,
                    fontWeight = if (word) FontWeight.Normal else FontWeight.Bold, textAlign = TextAlign.Center
                ),
                cursorBrush = SolidColor(Ui.accent),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { focusManager.clearFocus() })
            )
        }
        StepSign("+", value < range[1]) {
            focusManager.clearFocus()
            onChange(DeckOptions.stepped(value, 1, range))
        }
    }
}

@Composable
private fun StepSign(label: String, enabled: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.size(32.dp, 36.dp).alpha(if (enabled) 1f else 0.4f).then(if (enabled) Modifier.clickable(onClick = onClick) else Modifier),
        contentAlignment = Alignment.Center
    ) { Text(label, color = Ui.accent, fontSize = 24.sp, fontWeight = FontWeight.Light) }
}

/** A segmented control: a grey track with the selected segment lifted. */
@Composable
fun Segmented(labels: List<String>, selected: Int, modifier: Modifier = Modifier, onPick: (Int) -> Unit) {
    Row(modifier.fillMaxWidth().height(IntrinsicSize.Min).clip(RoundedCornerShape(9.dp)).background(Ui.seg).padding(2.dp)) {
        labels.forEachIndexed { i, l ->
            val on = i == selected
            Box(
                Modifier.weight(1f).fillMaxHeight().heightIn(min = 34.dp).clip(RoundedCornerShape(7.dp)).background(if (on) Ui.segOn else Color.Transparent)
                    .clickable { onPick(i) }.padding(horizontal = 4.dp, vertical = 6.dp),
                contentAlignment = Alignment.Center
            ) { TText(l, 14f, bold = on, align = TextAlign.Center, maxLines = 2) } // two lines: a longer translation wraps instead of ending in …
        }
    }
}

/** The tabs of a settings page. */
@Composable
fun SettingsTabs(names: List<String>, selected: Int, onPick: (Int) -> Unit) =
    Segmented(names, selected, Modifier.padding(bottom = 10.dp), onPick)

/** A row with a title, a hint and a segmented choice under them. */
@Composable
fun ChoiceRow(title: String, hint: String? = null, labels: List<String>, selected: Int, onPick: (Int) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(16.dp, 12.dp)) {
        TText(title, 16f)
        if (!hint.isNullOrEmpty()) TText(hint, 12.5f, Ui.muted, modifier = Modifier.padding(top = 2.dp), lineHeight = 17f)
        Segmented(labels, selected, Modifier.padding(top = 10.dp), onPick)
    }
}

/**
 * The bar of a page: a back chevron on the left, the title in the middle, an optional view on the right.
 *
 * The back button is a drawn chevron (a text glyph came out of whichever font the phone fell back to), its tap area is 56 x 48 dp (the whole left
 * end of the bar, at least 48 dp as Android asks) and it is excluded from the system back gesture: at the left edge of the screen the gesture
 * navigation of Android (and the predictive back of targetSdk 36) takes a touch that starts there before the button sees it.
 */
@Composable
fun AppBar(title: String, onBack: (() -> Unit)?, trailing: (@Composable () -> Unit)? = null) {
    Row(Modifier.fillMaxWidth().background(Ui.bg).padding(start = 0.dp, top = 4.dp, end = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        if (onBack != null) BackButton(onBack) else Spacer(Modifier.size(width = 56.dp, height = 48.dp))
        Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { TText(title, 17f, bold = true) }
        Box(Modifier.size(width = 56.dp, height = 48.dp), contentAlignment = Alignment.Center) { trailing?.invoke() }
    }
}

/** The back chevron of the bars: a 56 x 48 dp tap area with a drawn "‹", labelled for TalkBack, kept out of the system back gesture. */
@Composable
fun BackButton(onClick: () -> Unit) {
    val label = Tr.t("뒤로")
    val color = Ui.accent
    Box(
        Modifier.size(width = 56.dp, height = 48.dp).systemGestureExclusion()
            .semantics { contentDescription = label; role = Role.Button }
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Canvas(Modifier.size(width = 12.dp, height = 22.dp)) {
            val w = 2.6.dp.toPx()
            val p = Path().apply {
                moveTo(size.width - w / 2, w / 2)
                lineTo(w / 2, size.height / 2)
                lineTo(size.width - w / 2, size.height - w / 2)
            }
            drawPath(p, color, style = Stroke(width = w, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }
}

/** A button of the bar's right end (the gear): the tap area is the whole 48 dp, not just the glyph. */
@Composable
fun BarIconButton(label: String, onClick: () -> Unit, content: @Composable () -> Unit) {
    Box(
        Modifier.size(48.dp).semantics { contentDescription = label; role = Role.Button }.clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) { content() }
}

/** A small rounded pill button. */
@Composable
fun Chip(label: String, selected: Boolean = false, danger: Boolean = false, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(17.dp)
    Box(
        modifier.heightIn(min = 34.dp).clip(shape).background(if (selected) Ui.tint else Ui.card)
            .border(BorderStroke(1.dp, if (selected) Ui.accent else Ui.line), shape).clickable(onClick = onClick).padding(horizontal = 13.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center
    ) { TText(label, 13.5f, if (danger) Ui.danger else if (selected) Ui.accent else Ui.ink, bold = selected) }
}

/** A rounded white card for the sub pages; the content brings its own spacing. */
@Composable
fun CardBox(content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth().padding(bottom = 10.dp).clip(RoundedCornerShape(12.dp)).background(Ui.card).padding(16.dp, 8.dp), content = content)
}

/** One bullet point: a dot and a short text (the notice, the dictionary rules, the credits). */
@Composable
fun BulletLine(text: String, size: Float = 13.5f) {
    Row(Modifier.fillMaxWidth().padding(bottom = 6.dp)) {
        TText("•", size, Ui.muted, modifier = Modifier.width(14.dp))
        TText(text, size, modifier = Modifier.weight(1f), lineHeight = 20f)
    }
}

/** A card of short bullet points. */
@Composable
fun BulletList(items: List<String>) {
    CardBox { Column(Modifier.padding(vertical = 4.dp)) { for (s in items) BulletLine(s) } }
}

/** A radio row (a dot and a label), used by the language and bracket pages. */
@Composable
fun RadioRow(label: String, selected: Boolean, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier.size(20.dp).clip(CircleShape).background(if (selected) Ui.accent else Color.Transparent).border(2.dp, if (selected) Ui.accent else Ui.line, CircleShape)
        )
        Spacer(Modifier.width(12.dp))
        TText(label, 15f, bold = selected)
    }
}

/** A labelled row of round colour swatches (the current one ringed) plus a button for a #RRGGBB value. */
@Composable
fun ColorRow(
    label: String, hint: String, colors: IntArray, names: List<String>, current: Int, withNone: Boolean = false, noneSelected: Boolean = false,
    onNone: () -> Unit = {}, onCustom: () -> Unit, onPick: (Int) -> Unit
) {
    Column(Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 4.dp)) {
        TText(label, 13.5f, bold = true)
        if (hint.isNotEmpty()) TText(hint, 11.5f, Ui.muted)
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(top = 8.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            if (withNone) {
                Swatch(Color(0xFFF1F3F5), noneSelected, true) { onNone() }
            }
            for (i in colors.indices) {
                val sel = !noneSelected && (current and 0xFFFFFF) == (colors[i] and 0xFFFFFF)
                Swatch(Color(colors[i]), sel, false) { onPick(colors[i]) }
            }
            Chip("직접 입력", onClick = onCustom)
        }
    }
}

@Composable
private fun Swatch(color: Color, selected: Boolean, none: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.padding(end = 8.dp).size(34.dp).clip(CircleShape).background(color).border(if (selected) 3.dp else 1.dp, if (selected) Ui.accent else Ui.line, CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) { if (none) Text("∅", color = Ui.muted) }
}

/** A labelled slider in steps of 5 percent. */
@Composable
fun PercentRow(label: String, hint: String = "", min: Int, max: Int, value: Int, onValue: (Int) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                TText(label, 13.5f, bold = true)
                if (hint.isNotEmpty()) TText(hint, 11.5f, Ui.muted)
            }
            Text("$value%", color = Ui.muted, fontSize = 13.sp)
        }
        Slider(
            value = value.toFloat(), onValueChange = { onValue(min + Math.round((it - min) / 5f) * 5) }, valueRange = min.toFloat()..max.toFloat(),
            steps = (max - min) / 5 - 1, colors = SliderDefaults.colors(thumbColor = Ui.accent, activeTrackColor = Ui.accent, inactiveTrackColor = Ui.seg)
        )
    }
}

/** The ⚙ of a page bar. */
@Composable
fun GearButton(size: Float = 20f, onClick: () -> Unit) = BarIconButton(Tr.t("설정"), onClick) { Text("⚙", fontSize = size.sp, color = Ui.ink) }
