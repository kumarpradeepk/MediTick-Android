@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.kabi.pillpal.meditick.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.kabi.pillpal.meditick.R
import com.kabi.pillpal.meditick.model.*
import com.kabi.pillpal.meditick.ui.theme.DS

// ─────────────────────────── Ground ───────────────────────────

/**
 * The page. Flat, by design — the redesign gets its depth from the long soft
 * shadow under each white card, not from a tinted backdrop. Anything painted
 * behind the cards competes with that and reads as haze.
 */
@Composable
fun ThemedBackground(modifier: Modifier = Modifier) {
    Box(modifier.fillMaxSize().background(DS.colors.bg))
}

@Composable
fun ScreenBackground(content: @Composable BoxScope.() -> Unit) {
    Box(Modifier.fillMaxSize()) { ThemedBackground(); content() }
}

/**
 * The card lift. Transparent in Midnight — the page there is already near
 * black, so a shadow only muddies the edge; the hairline border carries the
 * separation instead.
 */
private fun Modifier.softShadow(shadow: Color, shape: Shape, elevation: Dp = 7.dp): Modifier =
    if (shadow == Color.Transparent) this else shadow(elevation, shape, ambientColor = shadow, spotColor = shadow)

// ─────────────────────────── Cards ───────────────────────────

/**
 * The workhorse container: an opaque surface with a hairline edge and a long
 * soft drop. Despite the name it is no longer translucent — the redesign
 * stacks solid white on near-white, which is what keeps the type crisp.
 */
@Composable
fun GlassCard(
    modifier: Modifier = Modifier, radius: Dp = 28.dp, onClick: (() -> Unit)? = null,
    contentPadding: PaddingValues = PaddingValues(0.dp), content: @Composable ColumnScope.() -> Unit,
) {
    val c = DS.colors
    val shape = RoundedCornerShape(radius)
    val interaction = remember { MutableInteractionSource() }
    val haptics = rememberHaptics()
    val base = modifier
        .then(if (onClick != null) Modifier.pressScale(interaction, 0.977f) else Modifier)
        .softShadow(c.cardShadow, shape)
    if (onClick != null) Surface(
        onClick = { haptics.tap(); onClick() }, interactionSource = interaction,
        modifier = base, shape = shape, color = c.bg3,
        border = BorderStroke(1.dp, c.line),
    ) { Column(Modifier.padding(contentPadding).animateContentSize(), content = content) }
    else Surface(
        modifier = base, shape = shape, color = c.bg3,
        border = BorderStroke(1.dp, c.line),
    ) { Column(Modifier.padding(contentPadding).animateContentSize(), content = content) }
}

/** Grouped rows in one rounded container — the settings/list idiom. */
@Composable
fun SurfaceCard(
    modifier: Modifier = Modifier, radius: Dp = 28.dp,
    content: @Composable ColumnScope.() -> Unit,
) {
    val c = DS.colors
    val shape = RoundedCornerShape(radius)
    Column(
        modifier.softShadow(c.cardShadow, shape, 4.dp)
            .clip(shape).background(c.bg3).border(1.dp, c.line, shape),
        content = content,
    )
}

/** The three card washes. A tint this faint reads as warmth, not as color. */
enum class CardWash { Green, Cyan, Amber }

/**
 * The hero card: a barely-tinted gradient behind the one thing that matters
 * on the screen. Deliberately a touch rounder and more lifted than [GlassCard].
 */
@Composable
fun GradientCard(
    modifier: Modifier = Modifier, radius: Dp = 30.dp, onClick: (() -> Unit)? = null,
    wash: CardWash = CardWash.Green,
    content: @Composable BoxScope.() -> Unit,
) {
    val c = DS.colors
    val shape = RoundedCornerShape(radius)
    val interaction = remember { MutableInteractionSource() }
    val haptics = rememberHaptics()
    val brush = when (wash) {
        CardWash.Green -> c.washGreen
        CardWash.Cyan -> c.washCyan
        CardWash.Amber -> c.washAmber
    }
    val edge = when (wash) {
        CardWash.Green -> c.line
        CardWash.Cyan -> c.cyan.copy(alpha = .22f)
        CardWash.Amber -> c.amber.copy(alpha = .22f)
    }
    Box(
        modifier
            .then(if (onClick != null) Modifier.pressScale(interaction, 0.977f) else Modifier)
            .softShadow(c.cardShadow, shape, 10.dp)
            .clip(shape).background(brush).border(1.dp, edge, shape)
            .then(
                if (onClick != null) Modifier.clickable(interaction, ripple()) { haptics.tap(); onClick() }
                else Modifier,
            ),
        content = content,
    )
}

// ─────────────────────────── Buttons ───────────────────────────

/**
 * Which fill a primary action carries. [Ink] is the screen-level commitment
 * (Save, Subscribe, Use these details); [Accent] is reserved for logging a
 * dose, so the green always means the same thing.
 */
enum class ButtonTone { Ink, Accent }

@Composable
fun PrimaryButton(
    text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true,
    leading: ImageVector? = null, tone: ButtonTone = ButtonTone.Ink,
) {
    val c = DS.colors
    val shape = DS.radius.pill
    val interaction = remember { MutableInteractionSource() }
    val haptics = rememberHaptics()
    val alpha by animateFloatAsState(if (enabled) 1f else .55f, DS.motion.quick(), label = "buttonAlpha")
    val fill = when {
        !enabled -> c.line
        tone == ButtonTone.Accent -> c.mint
        else -> c.ink
    }
    val glowTint = if (tone == ButtonTone.Accent) c.mint else c.ink
    Row(
        modifier.height(54.dp)
            .pressScale(interaction, 0.975f)
            .graphicsLayer { this.alpha = alpha }
            .then(
                if (enabled) Modifier.shadow(12.dp, shape, ambientColor = glowTint.copy(.45f), spotColor = glowTint.copy(.45f))
                else Modifier,
            )
            .clip(shape).background(fill)
            .clickable(interaction, ripple(color = c.inkFg), enabled = enabled) { haptics.tap(); onClick() },
        horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
    ) {
        val content = when {
            !enabled -> c.ink4
            tone == ButtonTone.Accent -> c.onMint
            else -> c.inkFg
        }
        leading?.let { Icon(it, null, Modifier.size(17.dp), tint = content); Spacer(Modifier.width(9.dp)) }
        Text(text, color = content, style = DS.type.rowTitle)
    }
}

/** The compact accent pill that logs a dose — "Take now", "Take all". */
@Composable
fun AccentPillButton(
    text: String, onClick: () -> Unit, modifier: Modifier = Modifier,
    leading: ImageVector? = Icons.Default.Check, tone: ButtonTone = ButtonTone.Accent,
) {
    val c = DS.colors
    val shape = DS.radius.pill
    val interaction = remember { MutableInteractionSource() }
    val haptics = rememberHaptics()
    val fill = if (tone == ButtonTone.Accent) c.mint else c.ink
    val content = if (tone == ButtonTone.Accent) c.onMint else c.inkFg
    Row(
        modifier.pressScale(interaction, 0.94f)
            .shadow(10.dp, shape, ambientColor = fill.copy(.5f), spotColor = fill.copy(.5f))
            .clip(shape).background(fill)
            .clickable(interaction, ripple(color = content)) { haptics.success(); onClick() }
            .padding(horizontal = 17.dp, vertical = 11.dp),
        horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
    ) {
        leading?.let { Icon(it, null, Modifier.size(14.dp), tint = content); Spacer(Modifier.width(7.dp)) }
        Text(text, color = content, style = DS.type.label)
    }
}

// ─────────────────────────── Fields ───────────────────────────

/**
 * A field inside a card: a small uppercase caption over borderless text. The
 * card already draws the edge, so a second outline around the input reads as
 * a box inside a box.
 *
 * Without an outline there is nothing to tell a user where the field ends, so
 * the whole padded block — caption included — hands focus to the input. A bare
 * `BasicTextField` is only as tall as its own line box, which would leave a
 * ~21dp live strip inside a 50dp-looking field. The tap is a raw gesture rather
 * than `clickable` so the field keeps its own text-field semantics instead of
 * being merged into a button.
 */
@Composable
fun MediTickTextField(
    value: String, onValueChange: (String) -> Unit, modifier: Modifier = Modifier,
    placeholder: String? = null, singleLine: Boolean = false, minLines: Int = 1,
    textStyle: androidx.compose.ui.text.TextStyle? = null,
    label: String? = null,
) {
    val c = DS.colors
    val focus = remember { FocusRequester() }
    Column(
        modifier.fillMaxWidth()
            .pointerInput(Unit) { detectTapGestures { focus.requestFocus() } }
            .padding(horizontal = 18.dp, vertical = 14.dp),
    ) {
        label?.let {
            Text(it.uppercase(), style = DS.type.kickerSmall, color = c.ink2)
            Spacer(Modifier.height(6.dp))
        }
        BasicTextFieldWithPlaceholder(
            value, onValueChange, placeholder, singleLine, minLines,
            (textStyle ?: DS.type.title).copy(color = c.ink), focus,
        )
    }
}

@Composable
private fun BasicTextFieldWithPlaceholder(
    value: String, onValueChange: (String) -> Unit, placeholder: String?,
    singleLine: Boolean, minLines: Int, style: androidx.compose.ui.text.TextStyle,
    focus: FocusRequester,
) {
    val c = DS.colors
    Box {
        androidx.compose.foundation.text.BasicTextField(
            value = value, onValueChange = onValueChange,
            modifier = Modifier.fillMaxWidth().focusRequester(focus),
            textStyle = style, singleLine = singleLine, minLines = minLines,
            cursorBrush = androidx.compose.ui.graphics.SolidColor(c.mint),
        )
        if (value.isEmpty() && placeholder != null) {
            Text(placeholder, style = style.copy(color = c.ink4))
        }
    }
}

// ─────────────────────────── Labels & chips ───────────────────────────

/**
 * The uppercase eyebrow that opens every group. It is the redesign's main
 * structural device — the cards carry no titles of their own.
 */
@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier, color: Color = DS.colors.ink2) {
    Text(text.uppercase(), modifier, color = color, style = DS.type.kicker)
}

/**
 * A filter / selection chip. Selected fills with ink and flips the label; unselected
 * is a plain surface with a hairline. The dot is a fixed identity color that
 * only dims when unselected, so the category stays recognisable either way.
 */
@Composable
fun SelectChip(
    text: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier,
    dot: Color? = null,
) {
    val c = DS.colors
    val interaction = remember { MutableInteractionSource() }
    val haptics = rememberHaptics()
    val fill by animateColorAsState(if (selected) c.ink else c.bg3, DS.motion.quick(), label = "chipFill")
    val edge by animateColorAsState(if (selected) c.ink else c.line2, DS.motion.quick(), label = "chipEdge")
    val label by animateColorAsState(if (selected) c.inkFg else c.ink, DS.motion.quick(), label = "chipLabel")
    val dotTint by animateColorAsState(
        if (dot == null) Color.Transparent else if (selected) dot else c.ink4,
        DS.motion.quick(), label = "chipDot",
    )
    Row(
        modifier.pressScale(interaction, 0.94f)
            .clip(DS.radius.pill).background(fill).border(1.dp, edge, DS.radius.pill)
            .clickable(interaction, ripple()) { haptics.tick(); onClick() }
            .padding(horizontal = 15.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (dot != null) {
            Box(Modifier.size(7.dp).clip(CircleShape).background(dotTint))
            Spacer(Modifier.width(7.dp))
        }
        Text(text, color = label, style = DS.type.labelSmall)
    }
}

/**
 * A read-only status pill: hairline ring, dot, muted label.
 *
 * The label is deliberately `ink2` and sentence case rather than the caller's
 * [color] uppercased — the prototype's pills ("Active · tablet",
 * "Course · day 9 of 21") carry the status hue only in the dot and the ring, so
 * a row of them reads as one list rather than a row of shouting badges.
 */
@Composable
fun StatusPill(text: String, color: Color) {
    val c = DS.colors
    Row(
        Modifier.clip(DS.radius.pill).border(1.dp, color.copy(.24f), DS.radius.pill)
            .padding(horizontal = 13.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(6.dp).clip(CircleShape).background(color))
        Spacer(Modifier.width(7.dp))
        Text(text, color = c.ink2, style = DS.type.captionSmall)
    }
}

// ─────────────────────────── Icons ───────────────────────────

/**
 * The rounded-square icon tile that precedes almost every row: a 9%-alpha
 * wash of the tint with an 18% ring. Keeping both derived from one color is
 * what makes a list of mixed categories still look like one list.
 */
@Composable
fun IconTile(icon: ImageVector, tint: Color, size: Dp = 42.dp) {
    val shape = DS.radius.iconTile(size)
    Box(
        Modifier.size(size).clip(shape).background(tint.copy(.09f)).border(1.dp, tint.copy(.18f), shape),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, null, tint = tint, modifier = Modifier.size(size * .46f)) }
}

@Composable
fun MedicationIcon(medication: Medication, size: Dp = 42.dp) {
    val tint = runCatching { Color(PillColor.valueOf(medication.colorName).hex) }.getOrDefault(DS.colors.mint)
    IconTile(formIcon(medication.form), tint, size)
}

/** Floating-dock height, device navigation inset, and a readable final gap. */
@Composable
fun mainDockContentPadding(): Dp =
    96.dp + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

/**
 * Day-part identity. These four tints are load-bearing: the same amber /
 * green / cyan / neutral run appears on the timeline headers, the schedule
 * rows, the meal-times sheet and the pattern chart, so a user learns
 * "evening is cyan" once. The boundaries are not decided here — they come from
 * `DoseEngine.daySlotForHour`, the one cut set shared with the timeline
 * grouping, the pattern buckets and iOS, so a dose cannot land in one day part
 * on a header and another in the chart beneath it.
 */
@Composable
fun slotTint(hour: Int): Color = when (DoseEngine.daySlotForHour(hour)) {
    DoseEngine.SLOT_MORNING -> DS.colors.amber
    DoseEngine.SLOT_MIDDAY -> DS.colors.mint
    DoseEngine.SLOT_EVENING -> DS.colors.cyan
    else -> DS.colors.ink2
}

fun slotIconFor(hour: Int): ImageVector = when (DoseEngine.daySlotForHour(hour)) {
    DoseEngine.SLOT_MORNING -> Icons.Default.WbSunny
    DoseEngine.SLOT_MIDDAY -> Icons.Default.LightMode
    DoseEngine.SLOT_EVENING -> Icons.Default.WbTwilight
    else -> Icons.Default.Bedtime
}

@Composable
fun SlotIcon(time: Long, size: Dp = 34.dp) {
    val hour = TimeOfDay.fromEpoch(time).hour
    IconTile(slotIconFor(hour), slotTint(hour), size)
}

fun formIcon(form: MedicationForm): ImageVector = when (form) {
    MedicationForm.pill, MedicationForm.capsule -> CapsuleMedicationIcon
    MedicationForm.tablet -> Icons.Default.Circle
    MedicationForm.gummy -> Icons.Default.Cookie
    MedicationForm.liquid -> Icons.Default.LocalDrink
    MedicationForm.drops -> Icons.Default.WaterDrop
    MedicationForm.injection -> Icons.Default.Vaccines
    MedicationForm.inhaler, MedicationForm.spray -> Icons.Default.Air
    MedicationForm.cream -> Icons.Default.BackHand
    MedicationForm.patch -> Icons.Default.Healing
    MedicationForm.powder -> Icons.Default.Grain
    MedicationForm.other -> Icons.Default.MedicalServices
}

/** Material's `Medication` glyph is a bottle; this is the actual pill shape. */
private val CapsuleMedicationIcon: ImageVector by lazy {
    ImageVector.Builder(
        name = "CapsuleMedication", defaultWidth = 24.dp, defaultHeight = 24.dp,
        viewportWidth = 24f, viewportHeight = 24f,
    ).apply {
        addPath(
            pathData = PathParser().parsePathString(
                "M7 21C5.33 21 3.92 20.42 2.75 19.25C1.58 18.08 1 16.67 1 15C1 13.6 1.52 12.33 2.55 11.2L11.2 2.55C12.25 1.52 13.52 1 15 1C16.67 1 18.08 1.58 19.25 2.75C20.42 3.92 21 5.33 21 7C21 8.4 20.48 9.67 19.45 10.8L10.8 19.45C9.75 20.48 8.48 21 7 21ZM8.15 11.65L12.35 15.85L18.05 10.15L13.85 5.95L8.15 11.65Z"
            ).toNodes(),
            fill = SolidColor(Color.Black),
        )
    }.build()
}

// ─────────────────────────── Rings ───────────────────────────

/**
 * The adherence ring. One flat accent stroke on a neutral track, round-capped
 * — no gradient and no bloom. The number in the middle is the loud element;
 * a glowing ring around it fights for the same attention.
 */
@Composable
fun ProgressRing(
    progress: Float, modifier: Modifier = Modifier, lineWidth: Dp = 11.dp,
    tint: Color? = null,
    center: @Composable BoxScope.() -> Unit = {},
) {
    val c = DS.colors
    val stroke = tint ?: c.mint
    val animated by animateFloatAsState(progress.coerceIn(0f, 1f), DS.motion.ring(), label = "ringProgress")
    Box(modifier, contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val w = lineWidth.toPx()
            val inset = w / 2
            val arcSize = Size(size.width - w, size.height - w)
            drawArc(c.track, -90f, 360f, false, Offset(inset, inset), arcSize, style = Stroke(w, cap = StrokeCap.Round))
            if (animated > 0f) {
                drawArc(stroke, -90f, 360f * animated, false, Offset(inset, inset), arcSize,
                    style = Stroke(w, cap = StrokeCap.Round))
            }
        }
        center()
    }
}

/**
 * The day-strip cell: the day's taken ratio drawn as a thin arc around the
 * date. Selecting a day fills the disc with ink and redraws the arc in the
 * on-ink tint, so the ring survives the inversion.
 */
@Composable
fun MiniDayRing(
    number: String, progress: Float, tint: Color?, selected: Boolean,
    modifier: Modifier = Modifier, size: Dp = 38.dp,
) {
    val c = DS.colors
    val animated by animateFloatAsState(progress.coerceIn(0f, 1f), DS.motion.slow(), label = "dayRing")
    val fill by animateColorAsState(if (selected) c.ink else Color.Transparent, DS.motion.normal(), label = "dayFill")
    val track by animateColorAsState(if (selected) c.ink else c.line, DS.motion.quick(), label = "dayTrack")
    val arc by animateColorAsState(
        if (selected) c.onInk else (tint ?: c.line), DS.motion.quick(), label = "dayArc",
    )
    val numberTint by animateColorAsState(if (selected) c.inkFg else c.ink2, DS.motion.quick(), label = "dayNum")
    Box(modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val w = 2.2.dp.toPx()
            val inset = w / 2
            val arcSize = Size(this.size.width - w, this.size.height - w)
            drawArc(fill, 0f, 360f, true, Offset(inset, inset), arcSize)
            drawArc(track, -90f, 360f, false, Offset(inset, inset), arcSize, style = Stroke(w, cap = StrokeCap.Round))
            if (tint != null && animated > 0f) {
                drawArc(arc, -90f, 360f * animated, false, Offset(inset, inset), arcSize, style = Stroke(w, cap = StrokeCap.Round))
            }
        }
        Text(number, color = numberTint, style = DS.type.labelSmall)
    }
}

// ─────────────────────────── Controls ───────────────────────────

/**
 * The 46×28 track toggle from the redesign — a knob that slides, not a switch.
 *
 * It only *looks* like a capsule; to the accessibility layer it has to be a
 * switch, or a settings row announces as an unnamed button with no on/off
 * state. [contentDescription] names it, because the row's own label sits in a
 * sibling column the toggle cannot reach.
 */
@Composable
fun MTToggle(
    checked: Boolean, onCheckedChange: (Boolean) -> Unit, modifier: Modifier = Modifier,
    contentDescription: String? = null,
) {
    val c = DS.colors
    val haptics = rememberHaptics()
    val track by animateColorAsState(if (checked) c.mint else c.line2, DS.motion.normal(), label = "toggleTrack")
    val offset by animateDpAsState(if (checked) 18.dp else 0.dp, DS.motion.normal(), label = "toggleKnob")
    val label = contentDescription
    Box(
        modifier.size(46.dp, 28.dp).clip(DS.radius.pill).background(track)
            .toggleable(
                value = checked,
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                role = Role.Switch,
            ) { haptics.tick(); onCheckedChange(it) }
            .then(if (label != null) Modifier.semantics { this.contentDescription = label } else Modifier)
            .padding(3.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        Box(
            Modifier.offset(x = offset).size(22.dp)
                .shadow(2.dp, CircleShape, ambientColor = c.ink.copy(.22f), spotColor = c.ink.copy(.22f))
                .clip(CircleShape).background(c.bg3),
        )
    }
}

/**
 * Minus / value / plus, in a hairline pill.
 *
 * [range] is optional, and when it is given the bounds are policed here rather
 * than at the call site — a call site that clamps with `coerceAtMost` on every
 * tap *rewrites* a stored value that already exceeds the ceiling, which is how
 * a 1090-unit refill became 999 the first time someone reached for "+". The
 * rule instead is no-op-when-already-out-of-bounds: "+" is inert at or above
 * the ceiling and "−" at or below the floor, so an out-of-range value survives
 * a stray tap, while "−" still walks it back a step at a time. Inside the range
 * a step is clamped to the bound, so an end stays reachable from a value that
 * is not congruent to [step]. With no [range] the stepper is unbounded.
 */
@Composable
fun MTStepper(
    value: Double, onValueChange: (Double) -> Unit,
    modifier: Modifier = Modifier, step: Double = 1.0,
    range: ClosedFloatingPointRange<Double>? = null,
    compact: Boolean = false, label: String = prettyNumber(value),
) {
    val c = DS.colors
    val haptics = rememberHaptics()
    val diameter = if (compact) 26.dp else 34.dp
    val floor = range?.start
    val ceiling = range?.endInclusive
    Row(
        modifier.then(if (compact) Modifier.border(1.dp, c.line, DS.radius.pill).padding(5.dp, 5.dp) else Modifier),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(if (compact) 9.dp else 12.dp),
    ) {
        StepperButton(Icons.Default.Remove, diameter, compact, stringResource(R.string.dose_decrease)) {
            if (floor == null || value > floor) {
                haptics.tick()
                onValueChange((value - step).let { if (floor == null) it else it.coerceAtLeast(floor) })
            }
        }
        Text(
            label, color = c.ink, textAlign = TextAlign.Center,
            style = if (compact) DS.type.labelSmall else DS.type.figureSmall,
            modifier = Modifier.widthIn(min = if (compact) 34.dp else 40.dp),
        )
        StepperButton(Icons.Default.Add, diameter, compact, stringResource(R.string.dose_increase)) {
            if (ceiling == null || value < ceiling) {
                haptics.tick()
                onValueChange((value + step).let { if (ceiling == null) it else it.coerceAtMost(ceiling) })
            }
        }
    }
}

@Composable
private fun StepperButton(
    icon: ImageVector, diameter: Dp, compact: Boolean, description: String, onClick: () -> Unit,
) {
    val c = DS.colors
    val interaction = remember { MutableInteractionSource() }
    // The disc is 26dp when compact — half the 48dp minimum target. `requiredSize`
    // lets the touch layer overflow the slot it was measured into, so the finger
    // area grows without the hairline pill drawn around it growing with it. The
    // ripple hangs off the disc rather than the target so it still reads as a
    // circle the size of the button.
    Box(Modifier.size(diameter), contentAlignment = Alignment.Center) {
        Box(
            Modifier.requiredSize(48.dp).clickable(interaction, null) { onClick() },
            contentAlignment = Alignment.Center,
        ) {
            Box(
                Modifier.size(diameter).pressScale(interaction, 0.88f).clip(CircleShape)
                    .background(if (compact) c.divider2 else c.bg3)
                    .then(if (compact) Modifier else Modifier.border(1.dp, c.line3, CircleShape))
                    .indication(interaction, ripple()),
                contentAlignment = Alignment.Center,
            ) { Icon(icon, description, tint = c.ink, modifier = Modifier.size(if (compact) 11.dp else 14.dp)) }
        }
    }
}

// ─────────────────────────── Rows ───────────────────────────

@Composable
fun SettingsRow(
    icon: ImageVector, tint: Color, title: String, subtitle: String? = null,
    onClick: (() -> Unit)? = null, trailing: @Composable (() -> Unit)? = null,
) {
    val c = DS.colors
    Row(
        Modifier.fillMaxWidth().then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = DS.space.rowPaddingH, vertical = DS.space.rowPaddingV),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconTile(icon, tint, 40.dp)
        Spacer(Modifier.width(13.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = DS.type.rowTitleSmall, color = c.ink)
            subtitle?.let {
                Text(it, color = c.ink2, style = DS.type.captionSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
        Spacer(Modifier.width(10.dp))
        trailing?.invoke() ?: if (onClick != null) Chevron() else Unit
    }
}

/** The small trailing chevron. Thin, muted, and never larger than the text. */
@Composable
fun Chevron(tint: Color = DS.colors.ink3, size: Dp = 15.dp) {
    Icon(Icons.Default.ChevronRight, null, tint = tint, modifier = Modifier.size(size))
}

/**
 * The hairline between rows inside a card. Full-bleed and one step lighter
 * than the card's own edge — an inset divider would fight the icon column.
 */
@Composable
fun RowDivider(inset: Dp = 0.dp) {
    HorizontalDivider(Modifier.padding(start = inset), color = DS.colors.divider)
}

// ─────────────────────────── Empty state ───────────────────────────

@Composable
fun FriendlyEmptyState(icon: ImageVector, title: String, message: String, action: String? = null, onAction: (() -> Unit)? = null) {
    val c = DS.colors
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        IconTile(icon, c.mint, 72.dp)
        Spacer(Modifier.height(20.dp))
        Text(title, style = DS.type.displaySmall, color = c.ink, textAlign = TextAlign.Center)
        Spacer(Modifier.height(8.dp))
        Text(message, color = c.ink2, style = DS.type.body, textAlign = TextAlign.Center,
            modifier = Modifier.widthIn(max = 300.dp))
        if (action != null && onAction != null) {
            Spacer(Modifier.height(22.dp))
            PrimaryButton(action, onAction, Modifier.widthIn(max = 280.dp).fillMaxWidth())
        }
    }
}
