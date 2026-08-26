package com.kabi.pillpal.meditick.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.DocumentScanner
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kabi.pillpal.meditick.R
import com.kabi.pillpal.meditick.ui.theme.DS
import androidx.compose.ui.res.stringResource
import kotlin.math.floor

//
// Instant Scan v2 — the shared "this is the AI thing" vocabulary: a slowly
// rotating aurora border, the NEW pill, the AI-filled tag, and the entry card
// that appears on Today, in Add New and in step 1 of the add flow. Keeping it
// in one place is what stops the three entry points from drifting apart.
//

// MARK: - Aurora border

/** Samples a cyclic colour ramp; `colors.last()` must equal `colors.first()`. */
private fun cyclicColor(colors: List<Color>, t: Float): Color {
    val segments = colors.size - 1
    val x = (t - floor(t)) * segments
    val index = x.toInt().coerceIn(0, segments - 1)
    return lerp(colors[index], colors[index + 1], x - index)
}

/**
 * A sweep gradient rotated by `phase` turns. Compose's sweep gradient has a
 * fixed start angle, so the rotation is baked into resampled colour stops
 * instead — rotating the draw call itself would rotate the rounded rect too.
 */
private fun rotatingSweep(colors: List<Color>, phase: Float, center: Offset): Brush {
    val steps = 24
    val stops = Array(steps + 1) { step ->
        val t = step / steps.toFloat()
        t to cyclicColor(colors, t - phase)
    }
    return Brush.sweepGradient(*stops, center = center)
}

/**
 * The slowly turning ring that marks an AI surface. Retuned to the redesign's
 * three hues — a rainbow ramp would be the only saturated thing on the screen.
 */
fun Modifier.auroraBorder(radius: Dp, width: Dp = 1.5.dp, durationMillis: Int = 3600): Modifier = composed {
    val c = DS.colors
    val colors = listOf(c.mint, c.cyan, c.amber, c.mint)
    val still = reduceMotion()
    val transition = rememberInfiniteTransition(label = "aurora")
    val animated by transition.animateFloat(
        0f, 1f, infiniteRepeatable(tween(durationMillis, easing = LinearEasing)), label = "auroraPhase",
    )
    // Ambient motion: nothing the user did starts it, so it is the first thing
    // to go when they have asked for animations off.
    val phase = if (still) 0f else animated
    drawWithContent {
        drawContent()
        val stroke = width.toPx()
        val corner = (radius.toPx() - stroke / 2f).coerceAtLeast(0f)
        drawRoundRect(
            brush = rotatingSweep(colors, phase, center),
            topLeft = Offset(stroke / 2f, stroke / 2f),
            size = Size(size.width - stroke, size.height - stroke),
            cornerRadius = CornerRadius(corner, corner),
            style = Stroke(stroke),
        )
    }
}

// MARK: - Badges

/** The "NEW" pill that rides beside the Instant Scan title. */
@Composable
fun NewBadge(modifier: Modifier = Modifier) {
    val c = DS.colors
    Text(
        stringResource(R.string.scan_badge_new).uppercase(),
        color = c.mint2, style = DS.type.kickerSmall,
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(c.mint.copy(alpha = .10f))
            .border(1.dp, c.mint.copy(alpha = .26f), RoundedCornerShape(50))
            .padding(horizontal = 9.dp, vertical = 3.dp),
    )
}

/** "AI FILLED" / "AI" — the tag that floats over a field the scan populated. */
@Composable
fun AIFilledBadge(text: String, modifier: Modifier = Modifier) {
    val c = DS.colors
    Row(
        modifier
            .clip(RoundedCornerShape(50))
            .background(c.mint)
            .padding(horizontal = 9.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Icon(Icons.Default.AutoAwesome, null, tint = c.onMint, modifier = Modifier.size(9.dp))
        Text(text.uppercase(), color = c.onMint, style = DS.type.kickerSmall)
    }
}

/** The "SCANNED" chip on a medication Instant Scan created. */
@Composable
fun ScannedBadge(modifier: Modifier = Modifier) {
    val c = DS.colors
    Row(
        modifier
            .clip(RoundedCornerShape(50))
            .background(c.mint.copy(alpha = .10f))
            .border(1.dp, c.mint.copy(alpha = .26f), RoundedCornerShape(50))
            .padding(horizontal = 11.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Icon(Icons.Default.AutoAwesome, null, tint = c.mint, modifier = Modifier.size(9.dp))
        Text(stringResource(R.string.scan_badge_scanned).uppercase(), color = c.mint2, style = DS.type.kickerSmall)
    }
}

// MARK: - Scanner tile

/**
 * The scan-frame tile: the same washed rounded square every other category
 * uses, with a light beam travelling down it so the AI surface has one thing
 * that breathes.
 */
@Composable
fun ScanIconTile(size: Dp = 44.dp, radius: Dp = 16.dp) {
    val c = DS.colors
    val still = reduceMotion()
    val transition = rememberInfiniteTransition(label = "scanTile")
    val animated by transition.animateFloat(
        0f, 1f, infiniteRepeatable(tween(2400), RepeatMode.Reverse), label = "beam",
    )
    val beam = if (still) 0.5f else animated
    val shape = RoundedCornerShape(radius)
    Box(
        Modifier.size(size).clip(shape).background(c.mint.copy(alpha = .10f))
            .border(1.dp, c.mint.copy(alpha = .20f), shape),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier.fillMaxWidth(0.9f).height(size * 0.28f)
                .offset(y = (size - size * 0.28f) * (beam - 0.5f))
                .background(
                    Brush.verticalGradient(
                        listOf(Color.Transparent, c.mint.copy(alpha = .18f), Color.Transparent),
                    ),
                ),
        )
        Icon(Icons.Default.DocumentScanner, null, tint = c.mint, modifier = Modifier.size(size * 0.45f))
    }
}

// MARK: - Entry card

/**
 * The Instant Scan entry row. Used verbatim on Today, in the Add New sheet and
 * in step 1 of the add flow so the feature always looks like the same door.
 * A slow highlight sweeps across it — the only ambient motion on Today, which
 * is what draws the eye to the newest feature without a badge shouting.
 */
@Composable
fun InstantScanCard(
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier,
    radius: Dp = 28.dp,
    borderWidth: Dp = 1.dp,
    onClick: () -> Unit,
) {
    val c = DS.colors
    val interaction = remember { MutableInteractionSource() }
    val haptics = rememberHaptics()
    val shape = RoundedCornerShape(radius)
    val still = reduceMotion()
    val transition = rememberInfiniteTransition(label = "scanCard")
    val animatedSweep by transition.animateFloat(
        -0.6f, 1.6f, infiniteRepeatable(tween(3600, easing = DS.motion.gentle)), label = "sweep",
    )
    // Parked off-card when animations are off, so the highlight never shows.
    val sweep = if (still) -1f else animatedSweep
    Box(
        modifier.fillMaxWidth().pressScale(interaction, 0.977f)
            .clip(shape).background(c.washGreen)
            .border(borderWidth, c.mint.copy(alpha = .26f), shape)
            .clickable(interaction, androidx.compose.material3.ripple()) { haptics.tap(); onClick() },
    ) {
        Box(
            Modifier.matchParentSize().drawWithContent {
                drawContent()
                val bandWidth = size.width * .42f
                drawRect(
                    brush = Brush.horizontalGradient(
                        listOf(Color.Transparent, c.mint.copy(alpha = .07f), Color.Transparent),
                        startX = sweep * size.width, endX = sweep * size.width + bandWidth,
                    ),
                )
            },
        )
        Row(
            Modifier.padding(19.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            ScanIconTile()
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(title, color = c.ink, style = DS.type.rowTitle)
                    NewBadge()
                }
                Text(subtitle, color = c.ink2, style = DS.type.captionSmall)
            }
            Chevron()
        }
    }
}

// MARK: - Toast

/** A one-line confirmation over the dock — the twin of iOS `ToastCenter`. */
object ToastCenter {
    var message by mutableStateOf<String?>(null)
        private set

    private var token = 0

    fun say(text: String) {
        message = text
        token += 1
    }

    /** Cleared by [ToastHost] once the message has had its time on screen. */
    fun clear() {
        message = null
    }

    val revision: Int get() = token
}

@Composable
fun ToastHost(modifier: Modifier = Modifier) {
    val c = DS.colors
    val message = ToastCenter.message
    LaunchedEffect(ToastCenter.revision) {
        if (message != null) {
            kotlinx.coroutines.delay(2600)
            ToastCenter.clear()
        }
    }
    Box(modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
        AnimatedVisibility(
            visible = message != null,
            enter = fadeIn(tween(DS.motion.NORMAL)) +
                androidx.compose.animation.slideInVertically(tween(DS.motion.NORMAL, easing = DS.motion.standard)) { it / 3 } +
                scaleIn(tween(DS.motion.NORMAL, easing = DS.motion.standard), initialScale = 0.96f),
            exit = fadeOut(tween(180)) + scaleOut(tween(180), targetScale = 0.97f),
        ) {
            Row(
                Modifier.padding(bottom = 104.dp).navigationBarsPadding()
                    .clip(RoundedCornerShape(50)).background(c.toastBg)
                    .padding(horizontal = 18.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(9.dp),
            ) {
                // A plain accent dot, not an icon — the toast is a confirmation,
                // and a sparkle here would read as "AI did something".
                Box(
                    Modifier.size(7.dp)
                        .clip(androidx.compose.foundation.shape.CircleShape)
                        .background(c.mint),
                )
                Text(
                    message.orEmpty(), color = c.toastInk, style = DS.type.bodySmall,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}
