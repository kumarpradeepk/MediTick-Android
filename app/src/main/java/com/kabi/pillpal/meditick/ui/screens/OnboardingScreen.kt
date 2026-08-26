package com.kabi.pillpal.meditick.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.*
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import com.kabi.pillpal.meditick.R
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.kabi.pillpal.meditick.ui.components.*
import com.kabi.pillpal.meditick.ui.theme.DS
import kotlinx.coroutines.delay
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun OnboardingScreen(onFinished: () -> Unit) {
    var page by remember { mutableIntStateOf(0) }
    ScreenBackground {
        AnimatedContent(
            page,
            transitionSpec = {
                (slideInHorizontally(spring(dampingRatio = 0.9f, stiffness = 380f)) { it / 4 } + fadeIn(tween(220))) togetherWith
                    fadeOut(tween(160))
            },
            label = "onboarding",
        ) { value ->
            if (value == 0) SplashStep { page = 1 } else PurposeStep(onFinished)
        }
    }
}

@Composable
private fun SplashStep(next: () -> Unit) {
    val c = DS.colors
    Column(
        Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()
            .padding(horizontal = DS.space.gutter)
            .screenIn(),
    ) {
        // A fixed-ratio layout clips on short screens or large font scale;
        // this scrolls instead, staying centred when everything fits.
        BoxWithConstraints(Modifier.fillMaxWidth().weight(1f)) {
            val viewportHeight = maxHeight
            Column(
                Modifier.fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .heightIn(min = viewportHeight)
                    .padding(vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
            ) {
                Box(Modifier.fillMaxWidth().appearFluidly(0), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        CapsuleTickMark()
                        Spacer(Modifier.height(19.dp))
                        // A hairline pill rather than a filled chip: a block of amber
                        // directly under the mark would out-shout it.
                        Row(
                            Modifier.clip(DS.radius.pill).border(1.dp, c.amber.copy(alpha = .28f), DS.radius.pill)
                                .padding(horizontal = 14.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(7.dp),
                        ) {
                            Box(Modifier.size(6.dp).clip(CircleShape).background(c.amber))
                            Text(stringResource(R.string.onboarding_badge).trim(), color = c.amberText, style = DS.type.kickerSmall)
                        }
                    }
                }
                TwoToneDisplay(stringResource(R.string.onboarding_headline), Modifier.appearFluidly(1))
                Text(
                    stringResource(R.string.onboarding_subhead), color = c.ink2, style = DS.type.body,
                    modifier = Modifier.widthIn(max = 330.dp).appearFluidly(2),
                )
                SurfaceCard(Modifier.fillMaxWidth().appearFluidly(3)) {
                    FeatureRow(Icons.Default.AutoAwesome, c.mint, stringResource(R.string.onboarding_feature_sentence))
                    RowDivider()
                    FeatureRow(Icons.Default.NotificationsActive, c.cyan, stringResource(R.string.onboarding_feature_meals))
                    RowDivider()
                    FeatureRow(Icons.Default.Lock, c.amber, stringResource(R.string.onboarding_feature_private))
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        PrimaryButton(
            stringResource(R.string.action_get_started), next,
            Modifier.fillMaxWidth().appearFluidly(4), leading = Icons.Default.ArrowForward,
        )
        Spacer(Modifier.height(16.dp))
    }
}

/**
 * The signature display line: the first clause lands in `ink`, whatever follows
 * the line break trails off in `ink3`. Strings without a break stay one tone.
 */
@Composable
private fun TwoToneDisplay(text: String, modifier: Modifier = Modifier) {
    val c = DS.colors
    val split = text.indexOf('\n')
    Text(
        buildAnnotatedString {
            if (split < 0) {
                withStyle(SpanStyle(color = c.ink)) { append(text) }
            } else {
                withStyle(SpanStyle(color = c.ink)) { append(text.substring(0, split)) }
                append("\n")
                withStyle(SpanStyle(color = c.ink3)) { append(text.substring(split + 1)) }
            }
        },
        style = DS.type.display, modifier = modifier,
    )
}

@Composable
private fun FeatureRow(icon: ImageVector, tint: Color, text: String) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = DS.space.rowPaddingH, vertical = DS.space.rowPaddingV),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconTile(icon, tint, 38.dp)
        Spacer(Modifier.width(13.dp))
        Text(text, color = DS.colors.ink, style = DS.type.rowTitleSmall)
    }
}

/**
 * The app icon, alive on the very first screen — a 1:1 port of the iOS
 * `AnimatedAppMark`: a clean vector dial with exactly two capsule pill
 * hands, one fixed at 10 o'clock and one that ticks once a second with a
 * springy overshoot, a breathing glow, a light sweep every few seconds,
 * and the "Tick" in the wordmark vibrating in sync with each tick.
 */
@Composable
private fun CapsuleTickMark() {
    val c = DS.colors
    val haptics = rememberHaptics()
    val density = LocalDensity.current

    val size = 108.dp
    val handLength = size * 0.32f
    val handWidth = size * 0.095f
    val staticHandLength = size * 0.24f
    val staticHandWidth = size * 0.105f
    // 10 o'clock — matches the short left arm of the app's own checkmark.
    val staticHandAngle = -60f

    var appeared by remember { mutableStateOf(false) }
    var tickCount by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) {
        appeared = true
        // The clock: advance the second hand — and the "Tick" vibrate —
        // once a second for as long as this screen is on screen.
        while (true) {
            delay(1000)
            tickCount += 1
            haptics.tick()
        }
    }

    // Entrance: scale up from 0.6 with a soft spring, like the iOS mark.
    val entrance by animateFloatAsState(if (appeared) 1f else 0f, spring(dampingRatio = 0.68f, stiffness = 80f), label = "entrance")

    val transition = rememberInfiniteTransition(label = "mark")
    // Breathing: glow swells and brightens on a slow 3.2s cycle.
    val breathe by transition.animateFloat(0f, 1f, infiniteRepeatable(tween(3200, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "breathe")
    // Light sweep across the tile every 2.6s.
    val shimmerPhase by transition.animateFloat(
        -1f, 1.4f,
        infiniteRepeatable(tween(2600, easing = LinearEasing), RepeatMode.Restart, StartOffset(900)),
        label = "shimmer",
    )

    // The second hand lands with an overshoot (iOS interpolatingSpring
    // stiffness 260 / damping 14 ≈ damping ratio 0.43).
    val handAngle by animateFloatAsState(tickCount * 6f, spring(dampingRatio = 0.43f, stiffness = 260f), label = "hand")
    // Drives the "Tick" shake; settles back to center each full unit.
    val shake by animateFloatAsState(tickCount.toFloat(), tween(320, easing = FastOutSlowInEasing), label = "shake")

    // The tile carries the accent itself, not the card wash the gradient token
    // now holds — a near-white dial would leave the hands nothing to sit on.
    val dial = Brush.linearGradient(listOf(c.mint, c.cyan))
    val tileShape = DS.radius.iconTile(size)
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(size * 1.4f), contentAlignment = Alignment.Center) {
            // Breathing glow bloom behind the tile.
            Canvas(
                Modifier.size(size * 2.05f).graphicsLayer {
                    val s = .92f + .16f * breathe
                    scaleX = s; scaleY = s
                    alpha = (.55f + .35f * breathe) * entrance
                },
            ) {
                drawCircle(Brush.radialGradient(listOf(c.glow.copy(.4f), Color.Transparent)))
            }

            // Tile + dial + shimmer, breathing gently and springing in.
            Box(
                Modifier.size(size).graphicsLayer {
                    val s = (1f + .03f * breathe) * (0.6f + 0.4f * entrance)
                    scaleX = s; scaleY = s
                    alpha = entrance
                },
            ) {
                Canvas(Modifier.size(size).clip(tileShape)) {
                    val s = this.size.width
                    val center = Offset(s / 2, s / 2)
                    drawRoundRect(dial, cornerRadius = CornerRadius(s * .34f))
                    // Tick ring — majors brighter, exactly the iOS spacing.
                    repeat(12) { index ->
                        val angle = Math.toRadians(index * 30.0 - 90.0)
                        val major = index % 3 == 0
                        val half = (if (major) 9f else 6f) / 2f * density.density
                        val r = s * .4f
                        val dir = Offset(cos(angle).toFloat(), sin(angle).toFloat())
                        drawLine(
                            c.onMint.copy(if (major) .55f else .22f),
                            center + dir * (r - half), center + dir * (r + half),
                            strokeWidth = (if (major) 3.4f else 2.2f) * density.density, cap = StrokeCap.Round,
                        )
                    }
                    // Faint inner circle.
                    drawCircle(c.onMint.copy(.18f), radius = s * .4f, center = center, style = Stroke(1f * density.density))
                    // Light sweep: a tilted soft bar gliding across.
                    rotate(24f, center) {
                        val x = center.x + shimmerPhase * s * 1.6f
                        drawRect(
                            Brush.horizontalGradient(
                                listOf(Color.Transparent, c.onMint.copy(.55f), Color.Transparent),
                                startX = x - s * .25f, endX = x + s * .25f,
                            ),
                            topLeft = Offset(x - s * .25f, -s * .4f),
                            size = androidx.compose.ui.geometry.Size(s * .5f, s * 1.8f),
                        )
                    }
                }
            }

            // Static short hand, fixed at 10 o'clock.
            Box(Modifier.size(size).graphicsLayer { rotationZ = staticHandAngle; alpha = entrance }, contentAlignment = Alignment.Center) {
                DetailedPillHand(staticHandWidth, staticHandLength, .34f, Modifier.offset(y = -staticHandLength / 2))
            }
            // The ticking second hand.
            Box(Modifier.size(size).graphicsLayer { rotationZ = handAngle; alpha = entrance }, contentAlignment = Alignment.Center) {
                DetailedPillHand(handWidth, handLength, .18f, Modifier.offset(y = -handLength / 2))
            }
            // Center cap.
            Box(
                Modifier.size(handWidth * 1.3f).graphicsLayer { alpha = entrance }
                    .shadow(2.dp, CircleShape, ambientColor = c.scrim, spotColor = c.scrim)
                    .clip(CircleShape).background(c.onMint)
                    .border(1.5.dp, c.mint, CircleShape),
            )
        }
        Spacer(Modifier.height(12.dp))
        Row {
            Text("Medi", color = c.ink, style = DS.type.sheetTitle)
            Text(
                "Tick", color = c.mint2, style = DS.type.sheetTitle,
                modifier = Modifier.graphicsLayer {
                    // Quick horizontal vibrate, in sync with each tick.
                    translationX = 3.dp.toPx() * sin(shake * Math.PI.toFloat() * 3f)
                },
            )
        }
    }
}

/**
 * Capsule detailing shared by both hands, matching the iOS `detailedPill`: a
 * body that fades from the on-accent tone into [tintAmount] of the accent, a
 * shaded underside, a center seam like a real capsule's join, and a gloss
 * highlight — so they read as pills, not flat bars. Every tone is derived from
 * the accent pair, so the hands stay legible on the dial in either theme.
 */
@Composable
private fun DetailedPillHand(width: Dp, length: Dp, tintAmount: Float, modifier: Modifier = Modifier) {
    val c = DS.colors
    val shape = DS.radius.pill
    Box(
        modifier.size(width = width, height = length)
            .shadow(2.dp, shape, ambientColor = c.scrim, spotColor = c.scrim)
            .clip(shape)
            .background(Brush.verticalGradient(listOf(c.onMint, lerp(c.onMint, c.mint, tintAmount))))
            .border(0.75.dp, c.mint.copy(alpha = .26f), shape),
    ) {
        // Shaded underside for roundness.
        Box(Modifier.matchParentSize().background(Brush.verticalGradient(0.5f to Color.Transparent, 1f to c.mint.copy(alpha = .22f))))
        // Center seam.
        Box(Modifier.align(Alignment.Center).size(width = width, height = 1.3.dp).background(c.mint.copy(alpha = .34f)))
        // Gloss highlight, top-left.
        Box(
            Modifier.align(Alignment.TopCenter)
                .offset(x = -width * .15f, y = length * .1f)
                .size(width = width * .4f, height = length * .4f)
                .clip(shape).background(c.onMint.copy(alpha = .7f)),
        )
    }
}

@Composable
private fun PurposeStep(finish: () -> Unit) {
    val c = DS.colors
    val purposes = listOf(
        Triple(Icons.Default.NotificationsActive, R.string.onboarding_purpose_doses, R.string.onboarding_purpose_doses_sub),
        Triple(Icons.Default.Restaurant, R.string.onboarding_purpose_meals, R.string.onboarding_purpose_meals_sub),
        Triple(Icons.Default.LocalFireDepartment, R.string.onboarding_purpose_streak, R.string.onboarding_purpose_streak_sub),
        Triple(Icons.Default.Inventory2, R.string.onboarding_purpose_refills, R.string.onboarding_purpose_refills_sub),
    )
    // The four purposes carry the app's four meanings, in the same order they
    // appear on every other screen.
    val tints = listOf(c.mint, c.cyan, c.amber, c.ink2)
    var selected by remember { mutableStateOf(setOf(0)) }
    Column(
        Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()
            .padding(horizontal = DS.space.gutter, vertical = 28.dp)
            .screenIn(),
    ) {
        Spacer(Modifier.height(22.dp))
        SectionLabel(stringResource(R.string.onboarding_setup_label), Modifier.appearFluidly(0))
        Spacer(Modifier.height(9.dp))
        TwoToneDisplay(
            stringResource(R.string.onboarding_question) + "\n" + stringResource(R.string.onboarding_choose_all),
            Modifier.appearFluidly(1),
        )
        Spacer(Modifier.height(24.dp))
        SurfaceCard(Modifier.fillMaxWidth().appearFluidly(2)) {
            purposes.forEachIndexed { index, value ->
                if (index > 0) RowDivider()
                PurposeRow(
                    value.first, tints[index], stringResource(value.second), stringResource(value.third),
                    index in selected,
                ) { selected = if (index in selected) selected - index else selected + index }
            }
        }
        Spacer(Modifier.weight(1f))
        Text(
            stringResource(R.string.onboarding_no_signup), color = c.ink3, style = DS.type.captionSmall,
            textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(bottom = 14.dp),
        )
        PrimaryButton(stringResource(R.string.onboarding_build_routine), finish, Modifier.fillMaxWidth(), leading = Icons.Default.Check)
    }
}

/** A multi-select row: the disc fills with the accent when the row is on. */
@Composable
private fun PurposeRow(
    icon: ImageVector, tint: Color, title: String, subtitle: String, selected: Boolean, onToggle: () -> Unit,
) {
    val c = DS.colors
    val haptics = rememberHaptics()
    val fill by animateColorAsState(if (selected) c.bg2 else c.bg3, DS.motion.quick(), label = "purposeFill")
    val disc by animateColorAsState(if (selected) c.mint else Color.Transparent, DS.motion.quick(), label = "purposeDisc")
    val ring by animateColorAsState(if (selected) c.mint else c.line2, DS.motion.quick(), label = "purposeRing")
    Row(
        Modifier.fillMaxWidth().background(fill).clickable { haptics.tick(); onToggle() }
            .padding(horizontal = DS.space.rowPaddingH, vertical = DS.space.rowPaddingV),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconTile(icon, if (selected) tint else c.ink3, 40.dp)
        Spacer(Modifier.width(13.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, color = c.ink, style = DS.type.rowTitleSmall)
            Text(subtitle, color = c.ink2, style = DS.type.captionSmall)
        }
        Spacer(Modifier.width(10.dp))
        Box(
            Modifier.size(22.dp).clip(CircleShape).background(disc).border(1.5.dp, ring, CircleShape),
            contentAlignment = Alignment.Center,
        ) { if (selected) Icon(Icons.Default.Check, null, tint = c.onMint, modifier = Modifier.size(13.dp)) }
    }
}
