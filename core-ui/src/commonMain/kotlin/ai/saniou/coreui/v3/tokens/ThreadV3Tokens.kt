package ai.saniou.coreui.v3.tokens

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.TweenSpec
import androidx.compose.animation.core.tween
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Thread 3.0 token set. Every value here is executable: a component that needs a
 * colour, a type step, a gap, a radius or a duration reads it from this package and
 * never invents a literal (contract §1, §3, §5, §6).
 *
 * The token file is also the only place in `v3` allowed to write `Color(0x…)`.
 */

/** The four themes of contract §6. Two light, two dark; only neutrals differ. */
enum class ThreadV3ThemeMode(val isDark: Boolean) {
    Paper(isDark = false),
    Graphite(isDark = true),
    Aurora(isDark = true),
    Solaris(isDark = false),
    ;

    /** The seed that carries the theme's identity when the caller has no preference. */
    val defaultAccent: ThreadV3AccentSeed
        get() = when (this) {
            Paper, Graphite -> ThreadV3AccentSeed.Indigo
            Aurora -> ThreadV3AccentSeed.Teal
            Solaris -> ThreadV3AccentSeed.Amber
        }
}

/** The six accent seeds every theme must provide (contract §6: 4 × 6 = 24). */
enum class ThreadV3AccentSeed { Indigo, Teal, Green, Amber, Rose, Violet }

/** The four surface levels of contract §6; hierarchy is never expressed by shadow. */
enum class ThreadV3SurfaceLevel { Base, Raised, Sunken }

/**
 * One of the 24 theme × seed schemes.
 *
 * Contrast contract, asserted by `V3TokenParityTest` for every scheme:
 * - [accent] on [surface] ≥ 4.5:1
 * - [onAccent] on [accent] ≥ 4.5:1
 * - [onAccentSoft] on [accentSoft] ≥ 4.5:1
 * - [unread] on [surface] ≥ 4.5:1
 * - [ink] on [selection] ≥ 4.5:1
 * - [focusRing] on [surface] ≥ 3.0:1
 */
@Immutable
data class ThreadV3ColorScheme(
    val mode: ThreadV3ThemeMode,
    val seed: ThreadV3AccentSeed,
    val isDark: Boolean,
    val surface: Color,
    val surfaceRaised: Color,
    val surfaceSunken: Color,
    val hairline: Color,
    val ink: Color,
    val inkSecondary: Color,
    val inkMuted: Color,
    val inkDisabled: Color,
    val accent: Color,
    val onAccent: Color,
    val accentSoft: Color,
    val onAccentSoft: Color,
    val danger: Color,
    val dangerSoft: Color,
    val success: Color,
    val successSoft: Color,
    val warning: Color,
    val warningSoft: Color,
    val focusRing: Color,
    val selection: Color,
    val unread: Color,
    val scrim: Color,
    val skeletonBase: Color,
    val skeletonSheen: Color,
    val shadow: Color,
) {
    fun surface(level: ThreadV3SurfaceLevel): Color = when (level) {
        ThreadV3SurfaceLevel.Base -> surface
        ThreadV3SurfaceLevel.Raised -> surfaceRaised
        ThreadV3SurfaceLevel.Sunken -> surfaceSunken
    }

    companion object {
        /** All 24 schemes, in theme-then-seed order; the kitchen sink and parity test use it. */
        val all: List<ThreadV3ColorScheme>
            get() = ThreadV3ThemeMode.entries.flatMap { mode ->
                ThreadV3AccentSeed.entries.map { seed -> buildV3Scheme(mode, seed) }
            }

        fun of(mode: ThreadV3ThemeMode, seed: ThreadV3AccentSeed): ThreadV3ColorScheme =
            buildV3Scheme(mode, seed)
    }
}

/**
 * Neutral half of a theme. Stored as ARGB longs so the four rows below stay one
 * line each; [buildV3Scheme] turns them into colours exactly once per scheme.
 */
private class V3Neutrals(
    val isDark: Boolean,
    surface: Long,
    surfaceRaised: Long,
    surfaceSunken: Long,
    hairline: Long,
    ink: Long,
    inkSecondary: Long,
    inkMuted: Long,
    inkDisabled: Long,
    scrim: Long,
    skeletonBase: Long,
    skeletonSheen: Long,
    shadow: Long,
) {
    val surface = Color(surface)
    val surfaceRaised = Color(surfaceRaised)
    val surfaceSunken = Color(surfaceSunken)
    val hairline = Color(hairline)
    val ink = Color(ink)
    val inkSecondary = Color(inkSecondary)
    val inkMuted = Color(inkMuted)
    val inkDisabled = Color(inkDisabled)
    val scrim = Color(scrim)
    val skeletonBase = Color(skeletonBase)
    val skeletonSheen = Color(skeletonSheen)
    val shadow = Color(shadow)
}

private val V3PaperNeutrals = V3Neutrals(
    isDark = false,
    // Board sampling (docs/design/thread-3.0-board-reference.md §6): cool lavender canvas,
    // near-white window, #E8EBFE selection. Accent sits at #2563EB so 4.5:1 holds on white.
    surface = 0xFFFCF9FD, surfaceRaised = 0xFFFFFFFF, surfaceSunken = 0xFFF1EDF8,
    hairline = 0xFFE3DEF0, ink = 0xFF1F222B, inkSecondary = 0xFF4E5566,
    inkMuted = 0xFF5B6070, inkDisabled = 0xFF9AA0AE, scrim = 0x7A1F222B,
    skeletonBase = 0xFFEDE9F4, skeletonSheen = 0xFFF6F3FA, shadow = 0x1F2A2140,
)

private val V3GraphiteNeutrals = V3Neutrals(
    isDark = true,
    surface = 0xFF0F131A, surfaceRaised = 0xFF161B24, surfaceSunken = 0xFF090C11,
    hairline = 0xFF242B36, ink = 0xFFEDF1F7, inkSecondary = 0xFFB6BFCE,
    inkMuted = 0xFF98A2B3, inkDisabled = 0xFF616B7A, scrim = 0xA6050810,
    skeletonBase = 0xFF181E28, skeletonSheen = 0xFF212836, shadow = 0x66000000,
)

private val V3AuroraNeutrals = V3Neutrals(
    isDark = true,
    surface = 0xFF0B1119, surfaceRaised = 0xFF121A24, surfaceSunken = 0xFF060A0F,
    hairline = 0xFF1E2A38, ink = 0xFFE8F1F8, inkSecondary = 0xFFB4C6D6,
    inkMuted = 0xFF93A6B8, inkDisabled = 0xFF5A6E80, scrim = 0xA6040A0F,
    skeletonBase = 0xFF121B25, skeletonSheen = 0xFF1B2634, shadow = 0x66000000,
)

private val V3SolarisNeutrals = V3Neutrals(
    isDark = false,
    surface = 0xFFFDF8EF, surfaceRaised = 0xFFFFFFFB, surfaceSunken = 0xFFF3EADA,
    hairline = 0xFFE6D9C2, ink = 0xFF241C10, inkSecondary = 0xFF4E422F,
    inkMuted = 0xFF6B5C46, inkDisabled = 0xFFA99B83, scrim = 0x7A241C10,
    skeletonBase = 0xFFF0E4D0, skeletonSheen = 0xFFF9F1E3, shadow = 0x1F3A2A12,
)

private fun neutralsFor(mode: ThreadV3ThemeMode): V3Neutrals = when (mode) {
    ThreadV3ThemeMode.Paper -> V3PaperNeutrals
    ThreadV3ThemeMode.Graphite -> V3GraphiteNeutrals
    ThreadV3ThemeMode.Aurora -> V3AuroraNeutrals
    ThreadV3ThemeMode.Solaris -> V3SolarisNeutrals
}

/**
 * Six authored accent seeds per theme, ordered by [ThreadV3AccentSeed].
 *
 * Light seeds are dark enough for white labels and 4.5:1 on their paper surface;
 * dark seeds are light enough for the near-black label. Soft/selection/focus
 * variants are derived in [buildV3Scheme], never authored twice.
 */
private val V3AccentColors: Map<ThreadV3ThemeMode, List<Long>> = mapOf(
    ThreadV3ThemeMode.Paper to listOf(
        0xFF2563EB, 0xFF0F766E, 0xFF15803D, 0xFFB45309, 0xFFBE123C, 0xFF6D28D9,
    ),
    ThreadV3ThemeMode.Graphite to listOf(
        0xFF8FAEFF, 0xFF5EEAD4, 0xFF86EFAC, 0xFFFCD34D, 0xFFFDA4AF, 0xFFC4B5FD,
    ),
    ThreadV3ThemeMode.Aurora to listOf(
        0xFFA5C0FF, 0xFF7DF3E1, 0xFFA7F3C0, 0xFFFDE68A, 0xFFFECDD3, 0xFFD8CCFF,
    ),
    ThreadV3ThemeMode.Solaris to listOf(
        0xFF2C4FA8, 0xFF0F5F55, 0xFF3F6212, 0xFF8A4B00, 0xFFA61B32, 0xFF5B21B6,
    ),
)

private fun accentOf(mode: ThreadV3ThemeMode, seed: ThreadV3AccentSeed): Color {
    val row = requireNotNull(V3AccentColors[mode]) { "No accent row for $mode" }
    return Color(row[seed.ordinal])
}

private fun buildV3Scheme(
    mode: ThreadV3ThemeMode,
    seed: ThreadV3AccentSeed,
): ThreadV3ColorScheme {
    val n = neutralsFor(mode)
    val accent = accentOf(mode, seed)
    val onAccent = if (n.isDark) Color(0xFF0B1020) else Color(0xFFFFFFFF)
    val rose = accentOf(mode, ThreadV3AccentSeed.Rose)
    val green = accentOf(mode, ThreadV3AccentSeed.Green)
    val amber = accentOf(mode, ThreadV3AccentSeed.Amber)
    val soft = { base: Color -> lerp(base, n.surface, 0.88f) }
    return ThreadV3ColorScheme(
        mode = mode,
        seed = seed,
        isDark = n.isDark,
        surface = n.surface,
        surfaceRaised = n.surfaceRaised,
        surfaceSunken = n.surfaceSunken,
        hairline = n.hairline,
        ink = n.ink,
        inkSecondary = n.inkSecondary,
        inkMuted = n.inkMuted,
        inkDisabled = n.inkDisabled,
        accent = accent,
        onAccent = onAccent,
        accentSoft = soft(accent),
        onAccentSoft = lerp(accent, n.ink, 0.25f),
        danger = rose,
        dangerSoft = soft(rose),
        success = green,
        successSoft = soft(green),
        warning = amber,
        warningSoft = soft(amber),
        focusRing = if (n.isDark) lerp(accent, Color.White, 0.12f) else lerp(accent, n.ink, 0.08f),
        selection = lerp(accent, n.surface, 0.82f),
        unread = accent,
        scrim = n.scrim,
        skeletonBase = n.skeletonBase,
        skeletonSheen = n.skeletonSheen,
        shadow = n.shadow,
    )
}

/**
 * The seven type steps of contract §2. CJK line-height rule: body/bodyStrong/meta
 * keep ≥1.5× their size (22/14 and 18/12); display/title/heading keep the authored
 * 1.29–1.5× rhythm. Numerals that update live should go through [tabular].
 */
@Immutable
data class ThreadV3Typography(
    val display: TextStyle = v3TypeStep(30, 38, FontWeight.Bold),
    val title: TextStyle = v3TypeStep(22, 30, FontWeight.SemiBold),
    val heading: TextStyle = v3TypeStep(16, 24, FontWeight.SemiBold),
    val body: TextStyle = v3TypeStep(15, 26, FontWeight.Normal),
    val bodyStrong: TextStyle = v3TypeStep(15, 24, FontWeight.SemiBold),
    val meta: TextStyle = v3TypeStep(12, 18, FontWeight.Normal),
    val label: TextStyle = v3TypeStep(11, 16, FontWeight.Medium),

    /**
     * Board list title: 15 / 22 semibold.
     *
     * Distinct from [bodyStrong] because the board sets list rows a touch tighter than
     * running prose while keeping the same optical weight; folding them together lost the
     * density the board has.
     */
    val listTitle: TextStyle = v3TypeStep(15, 22, FontWeight.SemiBold),

    /** Rail caption: 10 / 14 medium, the label under a 22dp glyph. */
    val railLabel: TextStyle = v3TypeStep(10, 14, FontWeight.Medium),
) {
    /** Tabular figures so counters do not jitter (contract §2). */
    fun tabular(style: TextStyle): TextStyle = style.copy(fontFeatureSettings = "tnum")

    companion object {
        val Default: ThreadV3Typography = ThreadV3Typography()
    }

    /** Re-applies the family to every step; used when the bundled face is installed. */
    fun withFontFamily(family: androidx.compose.ui.text.font.FontFamily): ThreadV3Typography =
        copy(
            display = display.copy(fontFamily = family),
            title = title.copy(fontFamily = family),
            heading = heading.copy(fontFamily = family),
            body = body.copy(fontFamily = family),
            bodyStrong = bodyStrong.copy(fontFamily = family),
            meta = meta.copy(fontFamily = family),
            label = label.copy(fontFamily = family),
            listTitle = listTitle.copy(fontFamily = family),
            railLabel = railLabel.copy(fontFamily = family),
        )
}

private fun v3TypeStep(size: Int, lineHeight: Int, weight: FontWeight): TextStyle = TextStyle(
    fontFamily = FontFamily.SansSerif,
    fontSize = size.sp,
    lineHeight = lineHeight.sp,
    fontWeight = weight,
    letterSpacing = 0.sp,
)

/** 4dp baseline scale from contract §1; no component may use an off-scale gap. */
@Immutable
data class ThreadV3Spacing(
    val s2: Dp = 2.dp,
    val s4: Dp = 4.dp,
    val s6: Dp = 6.dp,
    val s8: Dp = 8.dp,
    val s12: Dp = 12.dp,
    val s16: Dp = 16.dp,
    val s20: Dp = 20.dp,
    val s24: Dp = 24.dp,
    val s32: Dp = 32.dp,
    val s40: Dp = 40.dp,
    val s48: Dp = 48.dp,
) {
    val scale: List<Dp> get() = listOf(s2, s4, s6, s8, s12, s16, s20, s24, s32, s40, s48)
    val pageGutterWide: Dp get() = s24
    val pageGutterNarrow: Dp get() = s16
    val sectionGap: Dp get() = s32
    val rowGap: Dp get() = s12
    val controlGap: Dp get() = s8
    val iconTextGap: Dp get() = s12

    companion object {
        val Default: ThreadV3Spacing = ThreadV3Spacing()
    }
}

/** Radius ladder 6 / 10 / 12 / 14 / 999; at most three radii per screen (contract §3). */
@Immutable
data class ThreadV3Radius(
    val sm: Dp = 6.dp,
    val md: Dp = 10.dp,

    /** In-pane panel and rail selection plate (board: 12dp). */
    val panel: Dp = 12.dp,
    val lg: Dp = 14.dp,
    val full: Dp = 999.dp,
) {
    val smShape: Shape get() = RoundedCornerShape(sm)
    val mdShape: Shape get() = RoundedCornerShape(md)
    val panelShape: Shape get() = RoundedCornerShape(panel)
    val lgShape: Shape get() = RoundedCornerShape(lg)
    val fullShape: Shape get() = CircleShape

    val scale: List<Dp> get() = listOf(sm, md, panel, lg, full)

    /** A 2dp focus ring expands outward by 2dp, so its radius follows (contract §3). */
    fun focusRadius(base: Dp): Dp = base + 2.dp
}

/**
 * Motion table of contract §5 plus the reduced-motion contract.
 *
 * Under [reducedMotion] every [durationMs] is zero (no displacement), [fadeMs] is
 * capped at [feedbackMs] (80ms) for opacity-only changes, and [tweenSpec] goes
 * linear. Skeleton shimmer is the only loop and callers must gate it on
 * [shimmerEnabled].
 */
@Immutable
data class ThreadV3Motion(
    val reducedMotion: Boolean = false,
    val feedbackMs: Int = 80,
    val quickMs: Int = 120,
    val standardMs: Int = 180,
    val sheetMs: Int = 240,
    val slowMs: Int = 320,
    val toastDwellMs: Int = 2400,
    val easeOut: Easing = CubicBezierEasing(0f, 0f, 0.58f, 1f),
    val easeOutCubic: Easing = CubicBezierEasing(0.33f, 1f, 0.68f, 1f),
    val easeInOutCubic: Easing = CubicBezierEasing(0.65f, 0f, 0.35f, 1f),
    val easeInCubic: Easing = CubicBezierEasing(0.32f, 0f, 0.67f, 0f),
) {
    fun durationMs(preferredMs: Int): Int = if (reducedMotion) 0 else preferredMs

    fun fadeMs(preferredMs: Int = feedbackMs): Int =
        if (reducedMotion) minOf(preferredMs, feedbackMs) else preferredMs

    val shimmerEnabled: Boolean get() = !reducedMotion

    fun <T> tweenSpec(preferredMs: Int, easing: Easing = easeOut): TweenSpec<T> = tween(
        durationMillis = durationMs(preferredMs),
        easing = if (reducedMotion) LinearEasing else easing,
    )

    companion object {
        val Default: ThreadV3Motion = ThreadV3Motion()
        val Reduced: ThreadV3Motion = ThreadV3Motion(reducedMotion = true)
    }
}

/** Row breathing: comfortable 64dp (two lines) / compact 52dp (single line). */
enum class ThreadV3Density(
    val rowHeight: Dp,
    val rowPaddingHorizontal: Dp = 16.dp,
    val rowIconGap: Dp = 12.dp,
) {
    Comfortable(rowHeight = 64.dp),
    Compact(rowHeight = 52.dp),
}

val LocalThreadV3Colors = staticCompositionLocalOf {
    ThreadV3ColorScheme.of(ThreadV3ThemeMode.Paper, ThreadV3AccentSeed.Indigo)
}
val LocalThreadV3Typography = staticCompositionLocalOf { ThreadV3Typography.Default }
val LocalThreadV3Spacing = staticCompositionLocalOf { ThreadV3Spacing.Default }
val LocalThreadV3Radius = staticCompositionLocalOf { ThreadV3Radius() }
val LocalThreadV3Motion = staticCompositionLocalOf { ThreadV3Motion.Default }
val LocalThreadV3Density = staticCompositionLocalOf { ThreadV3Density.Comfortable }

/**
 * Installs the token set once. The theme owns no window geometry and no typography
 * scaling: those are shell/page concerns, so a v3 page renders identically in the
 * kitchen sink, a screenshot test and the product shell.
 */
@Composable
fun ThreadV3Theme(
    mode: ThreadV3ThemeMode = ThreadV3ThemeMode.Paper,
    accent: ThreadV3AccentSeed = mode.defaultAccent,
    density: ThreadV3Density = ThreadV3Density.Comfortable,
    reducedMotion: Boolean = false,
    typography: ThreadV3Typography = threadV3Typography(),
    content: @Composable () -> Unit,
) {
    CompositionLocalProvider(
        LocalThreadV3Colors provides ThreadV3ColorScheme.of(mode, accent),
        LocalThreadV3Typography provides typography,
        LocalThreadV3Spacing provides ThreadV3Spacing.Default,
        LocalThreadV3Radius provides ThreadV3Radius(),
        LocalThreadV3Motion provides if (reducedMotion) ThreadV3Motion.Reduced else ThreadV3Motion.Default,
        LocalThreadV3Density provides density,
        content = content,
    )
}

/** `ThreadV3Theme.colors.ink` style accessor, mirroring the v2 theme ergonomics. */
object ThreadV3Theme {
    val colors: ThreadV3ColorScheme
        @Composable @ReadOnlyComposable get() = LocalThreadV3Colors.current

    val typography: ThreadV3Typography
        @Composable @ReadOnlyComposable get() = LocalThreadV3Typography.current

    val spacing: ThreadV3Spacing
        @Composable @ReadOnlyComposable get() = LocalThreadV3Spacing.current

    val radius: ThreadV3Radius
        @Composable @ReadOnlyComposable get() = LocalThreadV3Radius.current

    val motion: ThreadV3Motion
        @Composable @ReadOnlyComposable get() = LocalThreadV3Motion.current

    val density: ThreadV3Density
        @Composable @ReadOnlyComposable get() = LocalThreadV3Density.current
}
