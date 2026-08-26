@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.kabi.pillpal.meditick.ui.components

import android.os.Build
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.HelpOutline
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kabi.pillpal.meditick.data.SettingsStore
import com.kabi.pillpal.meditick.ui.theme.DS
import kotlin.math.cos
import kotlin.math.sin

// MARK: - Haptics
//
// The iOS build plays a haptic on every meaningful touch (Haptics.swift);
// this is the Android twin, routed through the view so it follows the
// system "touch feedback" setting, and gated on the in-app haptics toggle.

class Haptics internal constructor(private val view: View, private val enabled: () -> Boolean) {
    private fun play(constant: Int) { if (enabled()) view.performHapticFeedback(constant) }

    /** Light tap for ordinary presses. */
    fun tap() = play(HapticFeedbackConstants.KEYBOARD_TAP)

    /** Crisp tick for selections, chips and the onboarding clock. */
    fun tick() = play(HapticFeedbackConstants.CLOCK_TICK)

    /** Firm confirmation for saves and dose check-offs. */
    fun success() = play(
        if (Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.CONFIRM
        else HapticFeedbackConstants.CONTEXT_CLICK,
    )

    fun warning() = play(
        if (Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.REJECT
        else HapticFeedbackConstants.LONG_PRESS,
    )
}

@Composable
fun rememberHaptics(): Haptics {
    val view = LocalView.current
    val settings = SettingsStore.get(LocalContext.current)
    return remember(view) { Haptics(view) { settings.hapticsEnabled } }
}

// MARK: - Reduce motion

/**
 * True when the user has turned animations off system-wide (Settings →
 * Accessibility → Remove animations, which zeroes the animator duration
 * scale). The twin of iOS's `accessibilityReduceMotion`.
 *
 * Gate *ambient* motion on this — anything that loops on its own with no
 * touch behind it: the NOW pulse, the Instant Scan sweep, the breathing
 * streak halo. Transitions that answer a touch stay, because Compose already
 * collapses their duration to zero when the scale is off, and removing them
 * outright would leave the user without feedback.
 */
@Composable
fun reduceMotion(): Boolean {
    val context = LocalContext.current
    return remember(context) {
        android.provider.Settings.Global.getFloat(
            context.contentResolver,
            android.provider.Settings.Global.ANIMATOR_DURATION_SCALE,
            1f,
        ) == 0f
    }
}

// MARK: - Press feedback

/** The spring every press animation shares — quick with a soft overshoot. */
val PressSpring = spring<Float>(dampingRatio = 0.55f, stiffness = 900f)

/**
 * Press depth. The redesign presses cards shallowly (they are large, so a big
 * dip reads as a glitch) and controls deeply.
 */
const val PRESS_CARD = 0.977f
const val PRESS_CONTROL = 0.94f
const val PRESS_ICON = 0.9f

/**
 * Scale-on-press, matching the iOS `BouncyPressStyle`. The interaction
 * source must be the same one handed to the clickable/Surface so the press
 * state is observed, not duplicated.
 */
fun Modifier.pressScale(
    interaction: MutableInteractionSource,
    pressedScale: Float = 0.965f,
): Modifier = composed {
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) pressedScale else 1f, PressSpring, label = "pressScale")
    graphicsLayer { scaleX = scale; scaleY = scale }
}

/**
 * How long after a screen mounts its entrance animation stays armed. Covers
 * the longest stagger (7 × 55ms) plus one full 580ms run, with a little slack.
 */
private const val ENTRANCE_WINDOW_MS = 1200L

private val LocalEntranceStart = compositionLocalOf { 0L }

/**
 * Opens an entrance window for everything composed inside it. Wrap a screen —
 * or a sheet's content, which gets its own window — so [appearFluidly] can
 * tell "the screen is assembling" from "the user scrolled here".
 */
@Composable
fun ScreenEntrance(content: @Composable () -> Unit) {
    val start = remember { android.os.SystemClock.uptimeMillis() }
    androidx.compose.runtime.CompositionLocalProvider(LocalEntranceStart provides start, content = content)
}

/**
 * One-shot entry: fade in while drifting up, staggered by [index]. Applied
 * to top-of-screen blocks so screens assemble instead of popping in. The
 * stagger is capped — past about the seventh row the delay is longer than a
 * user waits before scrolling, and late rows would animate in under the thumb.
 *
 * Lazy lists dispose and rebuild a row every time it leaves and re-enters the
 * viewport, so a row that animated unconditionally would fade in again on
 * every scroll back up and make the list look like it was reloading. Inside a
 * [ScreenEntrance] the animation only runs while the screen is still
 * assembling; anything composed later renders at rest.
 */
fun Modifier.appearFluidly(index: Int = 0): Modifier = composed {
    val start = LocalEntranceStart.current
    val animate = remember {
        start == 0L || android.os.SystemClock.uptimeMillis() - start < ENTRANCE_WINDOW_MS
    }
    if (!animate) return@composed Modifier

    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { shown = true }
    val progress by animateFloatAsState(
        if (shown) 1f else 0f,
        tween(
            durationMillis = DS.motion.SLOW,
            delayMillis = 60 + DS.motion.STAGGER * index.coerceAtMost(7),
            easing = DS.motion.standard,
        ),
        label = "appear",
    )
    graphicsLayer {
        alpha = progress
        translationY = (1f - progress) * 18.dp.toPx()
    }
}

/** Screen-level entry: the whole page settles up and in, once, on mount. */
fun Modifier.screenIn(): Modifier = composed {
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { shown = true }
    val progress by animateFloatAsState(
        if (shown) 1f else 0f,
        tween(durationMillis = 440, easing = DS.motion.standard),
        label = "screenIn",
    )
    graphicsLayer {
        alpha = progress
        translationY = (1f - progress) * 14.dp.toPx()
        val s = 0.985f + 0.015f * progress
        scaleX = s; scaleY = s
    }
}

// MARK: - Buttons

/**
 * The circular utility button flanking every header: a plain surface disc
 * with a hairline edge. Round, not rounded-square — the rounded-square tile
 * is reserved for category icons, so the two never get confused.
 */
@Composable
fun RoundIconButton(
    icon: ImageVector,
    contentDescription: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tint: Color = DS.colors.ink,
    size: Dp = 44.dp,
) {
    val c = DS.colors
    val interaction = remember { MutableInteractionSource() }
    val haptics = rememberHaptics()
    val shape = androidx.compose.foundation.shape.CircleShape
    Box(
        modifier.size(size).pressScale(interaction, PRESS_ICON)
            .clip(shape).background(c.bg3).border(1.dp, c.line3, shape)
            .clickable(interaction, ripple()) { haptics.tap(); onClick() },
        contentAlignment = Alignment.Center,
    ) { Icon(icon, contentDescription, tint = tint, modifier = Modifier.size(size * .43f)) }
}

/** Secondary full-width action: a hairline capsule on the plain surface. */
@Composable
fun GhostButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    leading: ImageVector? = null,
    tint: Color = DS.colors.ink,
    borderTint: Color = DS.colors.line3,
    fillTint: Color = DS.colors.bg3,
) {
    val interaction = remember { MutableInteractionSource() }
    val haptics = rememberHaptics()
    val shape = DS.radius.pill
    Row(
        modifier.height(50.dp).pressScale(interaction, PRESS_CARD)
            .clip(shape).background(fillTint).border(1.dp, borderTint, shape)
            .clickable(interaction, ripple()) { haptics.tap(); onClick() },
        horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
    ) {
        leading?.let { Icon(it, null, tint = tint, modifier = Modifier.size(16.dp)); Spacer(Modifier.width(8.dp)) }
        Text(text, color = tint, style = DS.type.rowTitleSmall)
    }
}

/** Destructive full-width action (the iOS `DangerButtonStyle`). */
@Composable
fun DangerButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, leading: ImageVector? = null) {
    val coral = DS.colors.coral
    GhostButton(
        text, onClick, modifier, leading,
        tint = coral, borderTint = coral.copy(.26f), fillTint = coral.copy(.08f),
    )
}

// MARK: - Celebration

private class ConfettiPiece(index: Int) {
    // Deterministic layout, identical to the iOS ConfettiBurst.
    val xFraction = (6 + (index * 37) % 89) / 100f
    val delay = ((index * 13) % 10) / 20f          // 0…0.45s stagger
    val rotation = ((index * 47) % 360).toFloat()
    val colorIndex = index % 5
}

/**
 * Party-popper confetti falling from the top of the screen — a 1:1 port of
 * the iOS `ConfettiBurst` on the medication-saved screen: 18 pieces drop
 * from above the screen to below it over 1.5s, tumbling two full turns.
 */
@Composable
fun ConfettiBurst(modifier: Modifier = Modifier) {
    val c = DS.colors
    val pieces = remember { List(18, ::ConfettiPiece) }
    // One master clock; each piece reads its own delayed window from it.
    val clock = remember { Animatable(0f) }
    val total = 1.5f + 0.45f
    LaunchedEffect(Unit) { clock.animateTo(1f, tween((total * 1000).toInt(), easing = LinearEasing)) }
    val colors = listOf(c.gradStart, c.gradEnd, c.violet, c.amber, c.coral)
    androidx.compose.foundation.Canvas(modifier.fillMaxSize()) {
        val elapsed = clock.value * total
        val w = 8.dp.toPx(); val h = 14.dp.toPx()
        pieces.forEach { piece ->
            val t = ((elapsed - piece.delay) / 1.5f).coerceIn(0f, 1f)
            if (t >= 1f) return@forEach
            val eased = t * t // easeIn, like the iOS fall
            val x = size.width * piece.xFraction
            val y = -30.dp.toPx() + eased * (size.height + 70.dp.toPx())
            rotate(degrees = piece.rotation + 720f * eased, pivot = Offset(x, y)) {
                drawRoundRect(
                    color = colors[piece.colorIndex].copy(alpha = 1f - 0.3f * eased),
                    topLeft = Offset(x - w / 2, y - h / 2),
                    size = androidx.compose.ui.geometry.Size(w, h),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(3.dp.toPx()),
                )
            }
        }
    }
}

// MARK: - Top bars

/**
 * The shared modal/detail top bar: round glass buttons flanking a centered
 * two-line title, mirroring the iOS form and detail headers.
 */
@Composable
fun ScreenTopBar(
    title: String,
    subtitle: String? = null,
    leadingIcon: ImageVector? = null,
    leadingDescription: String? = null,
    onLeading: (() -> Unit)? = null,
    trailingIcon: ImageVector? = null,
    trailingDescription: String? = null,
    onTrailing: (() -> Unit)? = null,
    trailingTint: Color = DS.colors.ink,
    modifier: Modifier = Modifier,
) {
    val c = DS.colors
    Row(
        modifier.height(64.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (leadingIcon != null && onLeading != null) RoundIconButton(leadingIcon, leadingDescription, onLeading)
        else Spacer(Modifier.width(44.dp))
        androidx.compose.foundation.layout.Column(
            Modifier.weight(1f),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            // The redesign titles a modal with the same uppercase eyebrow it
            // uses for sections, not a heavier bar title.
            Text(
                title.uppercase(), color = c.ink2, style = DS.type.kicker,
                maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
            )
            subtitle?.let { Text(it, color = c.ink3, style = DS.type.captionSmall, maxLines = 1) }
        }
        if (trailingIcon != null && onTrailing != null) RoundIconButton(trailingIcon, trailingDescription, onTrailing, tint = trailingTint)
        else Spacer(Modifier.width(44.dp))
    }
}

/** Consistent bottom-sheet drag handle in the theme's hairline color. */
@Composable
fun SheetDragHandle() {
    Box(Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 6.dp), contentAlignment = Alignment.Center) {
        Box(
            Modifier.size(38.dp, 4.dp)
                .clip(RoundedCornerShape(999.dp))
                .background(DS.colors.line2),
        )
    }
}

// MARK: - The sheet family
//
// Every conversation the app starts lives in a bottom sheet — Material
// dialogs read as a different, older app against the glass design. These
// three cover the shapes the app needs: free-form, confirm, and inform.

/** The app's standard sheet: rounded top, themed handle, padded column. */
@Composable
fun AppSheet(
    onDismiss: () -> Unit,
    title: String? = null,
    content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit,
) {
    androidx.compose.material3.ModalBottomSheet(
        onDismissRequest = onDismiss, containerColor = DS.colors.bg3,
        // Open fully expanded — never the half state the user must pull up.
        sheetState = androidx.compose.material3.rememberModalBottomSheetState(skipPartiallyExpanded = true),
        shape = DS.radius.sheet, dragHandle = { SheetDragHandle() },
        scrimColor = DS.colors.scrim,
    ) {
        // A sheet opens long after its screen did, so it needs its own
        // entrance window or its rows would arrive already at rest.
        ScreenEntrance {
            androidx.compose.foundation.layout.Column(
                Modifier.fillMaxWidth()
                    .padding(horizontal = 22.dp)
                    .padding(bottom = 30.dp),
            ) {
                title?.let {
                    Text(it, color = DS.colors.ink, style = DS.type.sheetTitle, modifier = Modifier.appearFluidly(0))
                    Spacer(Modifier.height(15.dp))
                }
                content()
            }
        }
    }
}

/**
 * A decision: icon, question, consequence, then the action — destructive
 * actions get the coral treatment, everything else the brand gradient.
 */
@Composable
fun ConfirmSheet(
    title: String,
    body: String,
    confirmText: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    destructive: Boolean = false,
    icon: ImageVector? = null,
    cancelText: String? = null,
) {
    val c = DS.colors
    AppSheet(onDismiss) {
        androidx.compose.foundation.layout.Column(
            Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            IconTile(
                icon ?: if (destructive) androidx.compose.material.icons.Icons.Default.DeleteOutline
                else androidx.compose.material.icons.Icons.Default.HelpOutline,
                if (destructive) c.coral else c.mint, 56.dp,
            )
            Spacer(Modifier.height(14.dp))
            Text(
                title, color = c.ink, style = DS.type.displaySmall,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                modifier = Modifier.appearFluidly(1),
            )
            Spacer(Modifier.height(8.dp))
            Text(
                body, color = c.ink2, style = DS.type.body,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                modifier = Modifier.appearFluidly(2),
            )
            Spacer(Modifier.height(22.dp))
            if (destructive) DangerButton(confirmText, onConfirm, Modifier.fillMaxWidth().appearFluidly(3))
            else PrimaryButton(confirmText, onConfirm, Modifier.fillMaxWidth().appearFluidly(3))
            cancelText?.let {
                Spacer(Modifier.height(10.dp))
                GhostButton(it, onDismiss, Modifier.fillMaxWidth().appearFluidly(4))
            }
        }
    }
}

/** A message with one acknowledging action. */
@Composable
fun InfoSheet(
    title: String,
    body: String,
    doneText: String,
    onDismiss: () -> Unit,
    icon: ImageVector? = null,
    tint: Color = DS.colors.mint,
) {
    AppSheet(onDismiss) {
        androidx.compose.foundation.layout.Column(
            Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            icon?.let { IconTile(it, tint, 56.dp); Spacer(Modifier.height(14.dp)) }
            Text(
                title, color = DS.colors.ink, style = DS.type.displaySmall,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                modifier = Modifier.appearFluidly(1),
            )
            Spacer(Modifier.height(8.dp))
            Text(
                body, color = DS.colors.ink2, style = DS.type.body,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                modifier = Modifier.appearFluidly(2),
            )
            Spacer(Modifier.height(22.dp))
            PrimaryButton(doneText, onDismiss, Modifier.fillMaxWidth().appearFluidly(3))
        }
    }
}
