package com.kabi.pillpal.meditick.ui.theme

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.kabi.pillpal.meditick.R
import com.kabi.pillpal.meditick.data.AccentId
import com.kabi.pillpal.meditick.data.AppearanceMode
import com.kabi.pillpal.meditick.data.SettingsStore

@Immutable
data class MediTickColors(
    // Surfaces. `bg` is the page ground, `bg3` the card/sheet fill, `bg2`/`surface3`
    // the two hairline-lighter fills used for pressed rows and nested panels.
    val bg: Color, val bg2: Color, val bg3: Color, val surface3: Color,
    // Legacy translucent fills, now aliases of the neutral wash scale.
    val glass: Color, val glass2: Color, val glass3: Color,
    val neutralWash: Color, val neutralRing: Color, val chipInactive: Color,
    // Hairlines, weakest to strongest. `divider` is for rows inside a card,
    // `line` for the card's own edge.
    val divider: Color, val divider2: Color,
    val line: Color, val line2: Color, val line3: Color,
    val track: Color, val track2: Color,
    // Text, darkest to lightest.
    val ink: Color, val ink2: Color, val ink3: Color, val ink4: Color,
    // Foreground on an ink-filled surface (the black pill buttons and dock lozenge).
    val inkFg: Color, val inkFg2: Color, val inkFg3: Color,
    val onInk: Color, val onInkWash: Color, val onInkLine: Color,
    // Accent family. `mint` is the accent fill, `mint2` its readable text tint.
    val mint: Color, val mint2: Color,
    val cyan: Color, val cyanText: Color,
    val amber: Color, val amberText: Color,
    val violet: Color, val coral: Color,
    val gradStart: Color, val gradEnd: Color, val onMint: Color, val glow: Color,
    // Chrome.
    val dockBg: Color, val ringTrack: Color, val cardShadow: Color, val scrim: Color,
    val toastBg: Color, val toastInk: Color,
    // Card washes — a barely-there tint that lifts a card off the page.
    val washGreenStart: Color, val washGreenEnd: Color,
    val washCyanStart: Color, val washCyanEnd: Color,
    val washAmberStart: Color, val washAmberEnd: Color,
    val isDark: Boolean,
) {
    val gradient get() = Brush.linearGradient(listOf(gradStart, gradEnd))
    val verticalGradient get() = Brush.verticalGradient(listOf(gradStart, gradEnd))

    /** The soft green card wash behind hero cards. */
    val washGreen get() = Brush.verticalGradient(listOf(washGreenStart, washGreenEnd))
    val washCyan get() = Brush.verticalGradient(listOf(washCyanStart, washCyanEnd))
    val washAmber get() = Brush.verticalGradient(listOf(washAmberStart, washAmberEnd))

    /** Translucent tint of an accent, for icon tiles and chip fills. */
    fun wash(tint: Color) = tint.copy(alpha = .09f)
    fun ring(tint: Color) = tint.copy(alpha = .18f)
}

private data class AccentTones(
    val accent: Long, val accentText: Long, val cyan: Long, val g1: Long, val g2: Long,
    val onAccent: Long, val glow: Long,
)

private val LocalColors = staticCompositionLocalOf { palette(AccentId.AURORA, false) }

object DS {
    val colors: MediTickColors @Composable get() = LocalColors.current
    val type = MediTickType
    val space = MediTickSpace
    val radius = MediTickRadius
    val motion = MediTickMotion
}

// ─────────────────────────── Outfit ───────────────────────────
// The redesign is built on Outfit's geometric, low-contrast forms. Its light
// weights (200/300) carry the display type, so all six statics are bundled —
// substituting a system face loses the whole character of the screens.
private val Outfit = FontFamily(
    Font(R.font.outfit_extralight, FontWeight.ExtraLight),
    Font(R.font.outfit_light, FontWeight.Light),
    Font(R.font.outfit_regular, FontWeight.Normal),
    Font(R.font.outfit_medium, FontWeight.Medium),
    Font(R.font.outfit_semibold, FontWeight.SemiBold),
    Font(R.font.outfit_bold, FontWeight.Bold),
)

/**
 * Named type styles. Display sizes ride on ExtraLight/Light with tight negative
 * tracking; everything structural sits at Medium. The one style that is not a
 * size but a treatment is [kicker] — the uppercase, wide-tracked section label
 * that separates every group of content in the redesign.
 */
object MediTickType {
    private val trim = LineHeightStyle(
        alignment = LineHeightStyle.Alignment.Center,
        trim = LineHeightStyle.Trim.None,
    )

    private fun style(
        size: Int, lineHeight: Int, weight: FontWeight, tracking: Float,
    ) = TextStyle(
        fontFamily = Outfit, fontWeight = weight,
        fontSize = size.sp, lineHeight = lineHeight.sp,
        letterSpacing = tracking.em, lineHeightStyle = trim,
    )

    /** The one-per-screen number: 56/200. */
    val hero = style(56, 52, FontWeight.ExtraLight, -.045f)
    /** Secondary big number — inventory counts, ring centres. */
    val figure = style(40, 42, FontWeight.ExtraLight, -.045f)
    /** Ring centre percentage. */
    val figureSmall = style(32, 34, FontWeight.Light, -.04f)
    /** Screen titles and the two-tone greeting. */
    val display = style(31, 36, FontWeight.Light, -.028f)
    val displaySmall = style(26, 29, FontWeight.Light, -.03f)
    /** Sheet titles. */
    val sheetTitle = style(21, 26, FontWeight.Normal, -.025f)
    /** Card headline. */
    val title = style(17, 21, FontWeight.Medium, -.02f)
    /** Primary list-row label. */
    val rowTitle = style(15, 19, FontWeight.Medium, -.015f)
    val rowTitleSmall = style(14, 18, FontWeight.Medium, -.015f)
    /** Body copy inside cards. */
    val body = style(14, 20, FontWeight.Normal, -.005f)
    val bodySmall = style(13, 18, FontWeight.Normal, -.005f)
    /** Supporting line under a row label. */
    val caption = style(12, 16, FontWeight.Normal, 0f)
    val captionSmall = style(11, 15, FontWeight.Normal, 0f)
    /** Button and chip labels. */
    val label = style(13, 16, FontWeight.Medium, -.01f)
    val labelSmall = style(12, 15, FontWeight.Medium, -.005f)
    /** Uppercase section eyebrow — the redesign's structural signature. */
    val kicker = style(11, 14, FontWeight.SemiBold, .15f)
    val kickerSmall = style(10, 13, FontWeight.SemiBold, .12f)
    /** Dock labels. */
    val tab = style(10, 12, FontWeight.Medium, .015f)
}

/** Layout rhythm. The 22dp gutter and 26dp section break define every screen. */
object MediTickSpace {
    val gutter = 22.dp
    /** Top inset below the status bar on every screen. */
    val screenTop = 20.dp
    /** Bottom inset that clears the floating dock. */
    val dockClearance = 108.dp
    /** Gap above a new section's kicker. */
    val section = 26.dp
    /** Gap between a kicker and the content it labels. */
    val kicker = 10.dp
    /** Gap between sibling cards. */
    val card = 11.dp
    val row = 8.dp
    val tight = 6.dp
    val cardPadding = 20.dp
    val rowPaddingH = 17.dp
    val rowPaddingV = 14.dp
}

/** Corner radii. Everything is generously round; nothing is square. */
object MediTickRadius {
    val hero = RoundedCornerShape(30.dp)
    val card = RoundedCornerShape(28.dp)
    val tile = RoundedCornerShape(26.dp)
    val nested = RoundedCornerShape(24.dp)
    val small = RoundedCornerShape(22.dp)
    val field = RoundedCornerShape(18.dp)
    val dayCell = RoundedCornerShape(14.dp)
    /** A chart column: rounder at the head than at the base, so bars read as grown. */
    val bar = RoundedCornerShape(topStart = 10.dp, topEnd = 10.dp, bottomStart = 6.dp, bottomEnd = 6.dp)
    val pill = RoundedCornerShape(999.dp)
    val sheet = RoundedCornerShape(topStart = 34.dp, topEnd = 34.dp)
    val dock = RoundedCornerShape(30.dp)
    val fab = RoundedCornerShape(21.dp)

    /** Icon tiles are square with a radius proportional to their size. */
    fun iconTile(size: androidx.compose.ui.unit.Dp) = RoundedCornerShape(size * .36f)
}

/**
 * Motion. [standard] is the redesign's single signature curve — a fast,
 * almost-linear start that decelerates to a long tail. [overshoot] is used only
 * where something should feel sprung: the dock lozenge and the FAB.
 */
object MediTickMotion {
    val standard: Easing = CubicBezierEasing(.32f, .72f, 0f, 1f)
    val overshoot: Easing = CubicBezierEasing(.34f, 1.28f, .44f, 1f)
    val gentle: Easing = CubicBezierEasing(.45f, 0f, .55f, 1f)

    const val QUICK = 200
    const val PRESS = 340
    const val NORMAL = 440
    const val SLOW = 580
    const val RING = 1050
    /** Half-cycle of the ambient breath — the only motion that repeats on its own. */
    const val BREATHE = 1900

    fun <T> quick() = tween<T>(QUICK, easing = standard)
    fun <T> normal() = tween<T>(NORMAL, easing = standard)
    fun <T> slow() = tween<T>(SLOW, easing = standard)
    fun <T> sprung() = tween<T>(SLOW, easing = overshoot)
    fun <T> ring() = tween<T>(RING, easing = standard)

    /** Press feedback — the scale dip under a finger. */
    val press = spring<Float>(dampingRatio = .62f, stiffness = Spring.StiffnessMediumLow)
    /** Entrance stagger step, in ms per item. */
    const val STAGGER = 55
}

@Composable
fun MediTickTheme(settings: SettingsStore, content: @Composable () -> Unit) {
    val dark = when (settings.appearance) {
        AppearanceMode.SYSTEM -> isSystemInDarkTheme()
        AppearanceMode.LIGHT -> false
        AppearanceMode.DARK -> true
    }
    val colors = palette(settings.accent, dark)
    val scheme = if (dark) darkColorScheme(
        primary = colors.mint, onPrimary = colors.onMint, secondary = colors.cyan,
        background = colors.bg, surface = colors.bg3, onSurface = colors.ink,
        surfaceVariant = colors.bg2, onSurfaceVariant = colors.ink2,
        outline = colors.line2, outlineVariant = colors.line,
        error = colors.coral, scrim = colors.scrim,
    ) else lightColorScheme(
        primary = colors.mint, onPrimary = colors.onMint, secondary = colors.cyan,
        background = colors.bg, surface = colors.bg3, onSurface = colors.ink,
        surfaceVariant = colors.bg2, onSurfaceVariant = colors.ink2,
        outline = colors.line2, outlineVariant = colors.line,
        error = colors.coral, scrim = colors.scrim,
    )
    androidx.compose.runtime.CompositionLocalProvider(LocalColors provides colors) {
        MaterialTheme(
            colorScheme = scheme,
            typography = androidx.compose.material3.Typography(
                displayLarge = MediTickType.figure,
                displayMedium = MediTickType.figureSmall,
                headlineLarge = MediTickType.display,
                headlineMedium = MediTickType.displaySmall,
                headlineSmall = MediTickType.sheetTitle,
                titleLarge = MediTickType.title,
                titleMedium = MediTickType.rowTitle,
                titleSmall = MediTickType.rowTitleSmall,
                bodyLarge = MediTickType.body,
                bodyMedium = MediTickType.bodySmall,
                bodySmall = MediTickType.caption,
                labelLarge = MediTickType.label,
                labelMedium = MediTickType.labelSmall,
                labelSmall = MediTickType.kicker,
            ),
            content = content,
        )
    }
}

private fun palette(accent: AccentId, dark: Boolean): MediTickColors {
    // Accent, accent-text, companion cyan, wash gradient endpoints, on-accent, glow.
    // The accent hue itself is identical in both modes — only its *text* tint
    // flips, because #0BC567 on white needs darkening to stay readable while on
    // near-black it needs lifting.
    //
    // No accent may take the hue of a fixed semantic token. `cyan` (#00AEB9) is
    // evening and `amber` (#FF7700) is morning and "attention"; an accent set to
    // either collapses day-part identity — with Ember at #FF7700 the morning
    // tile, the "taken" dot, the status pill and Take Now were all one orange.
    // Ocean therefore sits a clear step blue-ward of cyan, and Ember a deep
    // red-orange short of amber while staying off `coral` (#FF4438, "missed").
    val tones = when (accent) {
        AccentId.AURORA -> if (dark) AccentTones(0xFF0BC567, 0xFF3BDE86, 0xFF00AEB9, 0xFF16181A, 0xFF12211B, 0xFF0B0B0C, 0xFF0BC567)
            else AccentTones(0xFF0BC567, 0xFF07813F, 0xFF00AEB9, 0xFFFFFFFF, 0xFFF4FBF7, 0xFFFFFFFF, 0xFF0BC567)
        AccentId.OCEAN -> if (dark) AccentTones(0xFF2F80ED, 0xFF6EA8F7, 0xFF0BC567, 0xFF141417, 0xFF101724, 0xFF0B0B0C, 0xFF2F80ED)
            else AccentTones(0xFF2F80ED, 0xFF0F55B8, 0xFF0BC567, 0xFFFFFFFF, 0xFFF4F7FE, 0xFFFFFFFF, 0xFF2F80ED)
        AccentId.ORCHID -> if (dark) AccentTones(0xFF7C5CFF, 0xFFA894FF, 0xFF00AEB9, 0xFF151419, 0xFF191727, 0xFFF3F3F5, 0xFF7C5CFF)
            else AccentTones(0xFF6B45F5, 0xFF4A2BC4, 0xFF00AEB9, 0xFFFFFFFF, 0xFFF7F5FE, 0xFFFFFFFF, 0xFF6B45F5)
        AccentId.EMBER -> if (dark) AccentTones(0xFFE24310, 0xFFFF8A66, 0xFF00AEB9, 0xFF1A1412, 0xFF201410, 0xFF0B0B0C, 0xFFE24310)
            else AccentTones(0xFFE24310, 0xFFA32B0E, 0xFF00AEB9, 0xFFFFFCFA, 0xFFFFF3EE, 0xFFFFFFFF, 0xFFE24310)
    }
    fun c(value: Long) = Color(value)
    val white = Color.White
    val black = Color(0xFF0B0B0C)

    val neutralWash = if (dark) white.copy(alpha = .055f) else black.copy(alpha = .05f)
    val neutralRing = if (dark) white.copy(alpha = .11f) else black.copy(alpha = .10f)
    val track2 = if (dark) white.copy(alpha = .09f) else black.copy(alpha = .07f)

    return MediTickColors(
        bg = c(if (dark) 0xFF08080A else 0xFFEFEFF2),
        bg2 = c(if (dark) 0xFF1A1A1E else 0xFFFAFAFB),
        bg3 = c(if (dark) 0xFF141417 else 0xFFFFFFFF),
        surface3 = c(if (dark) 0xFF17171B else 0xFFFCFCFD),

        glass = neutralWash, glass2 = track2,
        glass3 = c(if (dark) 0xFF1E1E23 else 0xFFF2F2F5),
        neutralWash = neutralWash, neutralRing = neutralRing,
        chipInactive = c(if (dark) 0xFF1E1E23 else 0xFFF2F2F5),

        divider = c(if (dark) 0xFF1F1F24 else 0xFFF3F3F7),
        divider2 = c(if (dark) 0xFF1C1C21 else 0xFFF5F5F8),
        line = c(if (dark) 0xFF24242A else 0xFFEDEDF2),
        line2 = c(if (dark) 0xFF2E2E35 else 0xFFE4E4EA),
        line3 = c(if (dark) 0xFF2A2A31 else 0xFFE6E6EC),
        track = c(if (dark) 0xFF26262D else 0xFFEEEEF3),
        track2 = track2,

        ink = c(if (dark) 0xFFF3F3F5 else 0xFF0B0B0C),
        ink2 = c(if (dark) 0xFF9CA0AB else 0xFF6B6F79),
        ink3 = c(if (dark) 0xFF7C808D else 0xFF83879A),
        ink4 = c(if (dark) 0xFF63666F else 0xFF9BA0AE),

        inkFg = if (dark) black else white,
        inkFg2 = if (dark) black.copy(alpha = .62f) else white.copy(alpha = .60f),
        inkFg3 = if (dark) black.copy(alpha = .45f) else white.copy(alpha = .42f),
        onInk = if (dark) black.copy(alpha = .85f) else white.copy(alpha = .90f),
        onInkWash = if (dark) black.copy(alpha = .07f) else white.copy(alpha = .10f),
        onInkLine = if (dark) black.copy(alpha = .12f) else white.copy(alpha = .14f),

        mint = c(tones.accent), mint2 = c(tones.accentText),
        cyan = c(0xFF00AEB9), cyanText = c(if (dark) 0xFF35CBD6 else 0xFF05707A),
        amber = c(0xFFFF7700), amberText = c(if (dark) 0xFFFFA24D else 0xFF9E4A00),
        violet = c(if (dark) 0xFFA894FF else 0xFF6B45F5),
        coral = c(if (dark) 0xFFFF5F55 else 0xFFFF4438),

        gradStart = c(tones.g1), gradEnd = c(tones.g2),
        onMint = c(tones.onAccent), glow = c(tones.glow),

        // Opaque, unlike the web prototype's .82 over a backdrop blur.
        // Compose has no backdrop filter, so any transparency here shows the
        // list scrolling underneath as sharp text rather than a wash — worse
        // than no translucency at all.
        dockBg = c(if (dark) 0xFF141417 else 0xFFFFFFFF),
        ringTrack = c(if (dark) 0xFF26262D else 0xFFEEEEF3),
        // Invisible in Midnight — the page there is already near-black, so a
        // shadow only muddies the card edge. In Daylight it is the long, soft
        // drop that separates a white card from the near-white page.
        cardShadow = if (dark) Color.Transparent else black.copy(alpha = .14f),
        scrim = if (dark) Color.Black.copy(alpha = .58f) else black.copy(alpha = .32f),
        toastBg = if (dark) c(0xFFF0F0F3).copy(alpha = .96f) else black.copy(alpha = .94f),
        toastInk = if (dark) black else white,

        washGreenStart = c(if (dark) 0xFF16181A else 0xFFFFFFFF),
        washGreenEnd = c(if (dark) 0xFF12211B else 0xFFF4FBF7),
        washCyanStart = c(if (dark) 0xFF141417 else 0xFFFFFFFF),
        washCyanEnd = c(if (dark) 0xFF101E21 else 0xFFF4FBFC),
        washAmberStart = c(if (dark) 0xFF1A1613 else 0xFFFFFCF8),
        washAmberEnd = c(if (dark) 0xFF1E1711 else 0xFFFFF8F0),
        isDark = dark,
    )
}
