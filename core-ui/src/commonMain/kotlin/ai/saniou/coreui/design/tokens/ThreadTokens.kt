package ai.saniou.coreui.design.tokens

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
 * The token set. Every value here is executable: a component that needs a
 * colour, a type step, a gap, a radius or a duration reads it from this package and
 * never invents a literal (contract §1, §3, §5, §6).
 *
 * The token file is also the only place in `thread` allowed to write `Color(0x…)`.
 */

/** The four themes of contract §6. Two light, two dark; only neutrals differ. */
enum class ThreadThemeMode(val isDark: Boolean) {
    Paper(isDark = false),
    Graphite(isDark = true),
    Aurora(isDark = true),
    Solaris(isDark = false),
    ;

    /** The seed that carries the theme's identity when the caller has no preference. */
    val defaultAccent: ThreadAccent
        get() = when (this) {
            Paper, Graphite -> ThreadAccent.Indigo
            Aurora -> ThreadAccent.Teal
            Solaris -> ThreadAccent.Amber
        }
}

/** The six accent seeds every theme must provide (contract §6: 4 × 6 = 24). */
enum class ThreadAccent { Indigo, Teal, Green, Amber, Rose, Violet }

/** The four surface levels of contract §6; hierarchy is never expressed by shadow. */
enum class ThreadSurfaceLevel { Base, Raised, Sunken }

/**
 * One of the 24 theme × seed schemes.
 *
 * Contrast contract, asserted by `ThreadTokenParityTest` for every scheme:
 * - [accent] on [surface] ≥ 4.5:1
 * - [onAccent] on [accent] ≥ 4.5:1
 * - [onAccentSoft] on [accentSoft] ≥ 4.5:1
 * - [unread] on [surface] ≥ 4.5:1
 * - [ink] on [selection] ≥ 4.5:1
 * - [focusRing] on [surface] ≥ 3.0:1
 */
@Immutable
data class ThreadColorScheme(
    val mode: ThreadThemeMode,
    val seed: ThreadAccent,
    val isDark: Boolean,

    /**
     * Backdrop the window floats on (board sample §6). Never a content fill: panes,
     * lists and cards sit on [surface]/[surfaceRaised], so darkening the canvas cannot
     * turn a screen flat.
     */
    val canvas: Color,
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

    /**
     * Media-viewer chrome: the dark translucent pills that sit on top of a photo.
     *
     * Kept as tokens rather than page-local `Color(0x…)` literals: the viewer is painted
     * over arbitrary artwork, so its chrome must not follow the surface ladder, but it
     * still belongs to one authored palette shared by every theme.
     */
    val overlay: Color,
    val overlayStrong: Color,
    val onOverlay: Color,
) {
    fun surface(level: ThreadSurfaceLevel): Color = when (level) {
        ThreadSurfaceLevel.Base -> surface
        ThreadSurfaceLevel.Raised -> surfaceRaised
        ThreadSurfaceLevel.Sunken -> surfaceSunken
    }

    companion object {
        /** All 24 schemes, in theme-then-seed order; the kitchen sink and parity test use it. */
        val all: List<ThreadColorScheme>
            get() = ThreadThemeMode.entries.flatMap { mode ->
                ThreadAccent.entries.map { seed -> buildThreadScheme(mode, seed) }
            }

        fun of(mode: ThreadThemeMode, seed: ThreadAccent): ThreadColorScheme =
            buildThreadScheme(mode, seed)
    }
}

/**
 * Neutral half of a theme. Stored as ARGB longs so the four rows below stay one
 * line each; [buildThreadScheme] turns them into colours exactly once per scheme.
 */
private class ThreadNeutrals(
    val isDark: Boolean,
    canvas: Long,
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
    val canvas = Color(canvas)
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

private val ThreadPaperNeutrals = ThreadNeutrals(
    isDark = false,
    // Board sampling (docs/design/thread-3.0-board-reference.md §6): cool lavender canvas,
    // near-white window, #E8EBFE accent plate. Canvas is the m30296–m30298 desktop sample
    // #E8E8FB; the accent was darkened from the board's #2563EB by 4 % so links keep
    // 4.5:1 on that canvas (4.87:1) as well as on white (5.64:1).
    canvas = 0xFFE8E8FB,
    surface = 0xFFFCF9FD, surfaceRaised = 0xFFFFFFFF, surfaceSunken = 0xFFF1EDF8,
    hairline = 0xFFE3DEF0, ink = 0xFF1F222B, inkSecondary = 0xFF4E5566,
    inkMuted = 0xFF5B6070, inkDisabled = 0xFF9AA0AE, scrim = 0x7A1F222B,
    skeletonBase = 0xFFEDE9F4, skeletonSheen = 0xFFF6F3FA, shadow = 0x1F2A2140,
)

// Dark neutrals are blue-slate, never near-black neutral: the board's dark window body is
// #202534 with a #282F43 rail and a #222736 card. Graphite keeps that slate cast (hue ≈ 225),
// Aurora leans ~11° toward cyan so its teal accent still reads as the theme's identity. Text
// colours were re-derived against the lighter surfaces; `ThreadTokenParityTest` gates the
// ratios (measured: Graphite ink 13.5:1, inkSecondary 9.4:1, inkMuted 6.8:1; Aurora 14.2 / 9.9 / 7.3).
private val ThreadGraphiteNeutrals = ThreadNeutrals(
    isDark = true,
    // Board: the dark window body is #202534 and the rail behind it #1F2434, so the
    // backdrop is authored between them instead of reusing the near-black hover step.
    canvas = 0xFF1A1F2B,
    surface = 0xFF202534, surfaceRaised = 0xFF282F43, surfaceSunken = 0xFF171B26,
    hairline = 0xFF363E56, ink = 0xFFEEF1F8, inkSecondary = 0xFFC3CBDB,
    inkMuted = 0xFFA3AEC4, inkDisabled = 0xFF6C7690, scrim = 0xA60A0E18,
    skeletonBase = 0xFF262D3E, skeletonSheen = 0xFF313A50, shadow = 0x66000000,
)

private val ThreadAuroraNeutrals = ThreadNeutrals(
    isDark = true,
    canvas = 0xFF121A28,
    surface = 0xFF17212E, surfaceRaised = 0xFF1F2B3B, surfaceSunken = 0xFF101826,
    hairline = 0xFF303E51, ink = 0xFFE9F1F9, inkSecondary = 0xFFBECCDA,
    inkMuted = 0xFF9FB0C2, inkDisabled = 0xFF65778B, scrim = 0xA6040A0F,
    skeletonBase = 0xFF1E2937, skeletonSheen = 0xFF283545, shadow = 0x66000000,
)

private val ThreadSolarisNeutrals = ThreadNeutrals(
    isDark = false,
    canvas = 0xFFEDE3D4,
    surface = 0xFFFDF8EF, surfaceRaised = 0xFFFFFFFB, surfaceSunken = 0xFFF3EADA,
    hairline = 0xFFE6D9C2, ink = 0xFF241C10, inkSecondary = 0xFF4E422F,
    inkMuted = 0xFF6B5C46, inkDisabled = 0xFFA99B83, scrim = 0x7A241C10,
    skeletonBase = 0xFFF0E4D0, skeletonSheen = 0xFFF9F1E3, shadow = 0x1F3A2A12,
)

private fun neutralsFor(mode: ThreadThemeMode): ThreadNeutrals = when (mode) {
    ThreadThemeMode.Paper -> ThreadPaperNeutrals
    ThreadThemeMode.Graphite -> ThreadGraphiteNeutrals
    ThreadThemeMode.Aurora -> ThreadAuroraNeutrals
    ThreadThemeMode.Solaris -> ThreadSolarisNeutrals
}

/**
 * Six authored accent seeds per theme, ordered by [ThreadAccent].
 *
 * Light seeds are dark enough for white labels and 4.5:1 on their paper surface;
 * dark seeds are light enough for the near-black label. Soft/selection/focus
 * variants are derived in [buildThreadScheme], never authored twice.
 */
private val ThreadAccentColors: Map<ThreadThemeMode, List<Long>> = mapOf(
    ThreadThemeMode.Paper to listOf(
        0xFF2359DF, 0xFF0F766E, 0xFF15803D, 0xFFB45309, 0xFFBE123C, 0xFF6D28D9,
    ),
    ThreadThemeMode.Graphite to listOf(
        0xFF8FAEFF, 0xFF5EEAD4, 0xFF86EFAC, 0xFFFCD34D, 0xFFFDA4AF, 0xFFC4B5FD,
    ),
    ThreadThemeMode.Aurora to listOf(
        0xFFA5C0FF, 0xFF7DF3E1, 0xFFA7F3C0, 0xFFFDE68A, 0xFFFECDD3, 0xFFD8CCFF,
    ),
    ThreadThemeMode.Solaris to listOf(
        0xFF2C4FA8, 0xFF0F5F55, 0xFF3F6212, 0xFF8A4B00, 0xFFA61B32, 0xFF5B21B6,
    ),
)

/**
 * Board-sampled accent plate ("selected nav pill / 投票卡" wash) for the identity seed.
 *
 * The five alternative seeds keep the derived 12 %/20 % mix: the board only ever paints
 * the theme's own accent, so authoring a plate for an unmeasured seed would be a guess.
 */
private val ThreadIdentityAccentSoft: Map<ThreadThemeMode, Long> = mapOf(
    ThreadThemeMode.Paper to 0xFFE8EBFE,
)

private fun accentOf(mode: ThreadThemeMode, seed: ThreadAccent): Color {
    val row = requireNotNull(ThreadAccentColors[mode]) { "No accent row for $mode" }
    return Color(row[seed.ordinal])
}

private fun buildThreadScheme(
    mode: ThreadThemeMode,
    seed: ThreadAccent,
): ThreadColorScheme {
    val n = neutralsFor(mode)
    val accent = accentOf(mode, seed)
    val onAccent = if (n.isDark) Color(0xFF0B1020) else Color(0xFFFFFFFF)
    val rose = accentOf(mode, ThreadAccent.Rose)
    val green = accentOf(mode, ThreadAccent.Green)
    val amber = accentOf(mode, ThreadAccent.Amber)
    // Semantic softs (danger/success/warning) keep the 12 % wash; the accent plate is the one
    // that must read as "tinted" on a dark panel. At 12 % over #202534 a poll card is invisible,
    // so dark themes carry 20 % accent (and 26 % for a focused/selected plate), while light
    // themes keep the authored 12 % / 18 % so Paper and Solaris are byte-identical. 20 % is the
    // ceiling for the accent plate: a Filter chip prints `accent` on `accentSoft`, and Graphite
    // Indigo is the tightest pair at 4.70:1 (≥4.5) — a 22 % mix drops that to 4.50:1.
    val accentSoftMix = if (n.isDark) 0.80f else 0.88f
    val selectionMix = if (n.isDark) 0.74f else 0.82f
    val soft = { base: Color -> lerp(base, n.surface, 0.88f) }
    val boardSoft = ThreadIdentityAccentSoft[mode]
        ?.takeIf { seed == mode.defaultAccent }
        ?.let(::Color)
    return ThreadColorScheme(
        mode = mode,
        seed = seed,
        isDark = n.isDark,
        canvas = n.canvas,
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
        accentSoft = boardSoft ?: lerp(accent, n.surface, accentSoftMix),
        onAccentSoft = lerp(accent, n.ink, 0.25f),
        danger = rose,
        dangerSoft = soft(rose),
        success = green,
        successSoft = soft(green),
        warning = amber,
        warningSoft = soft(amber),
        focusRing = if (n.isDark) lerp(accent, Color.White, 0.12f) else lerp(accent, n.ink, 0.08f),
        selection = lerp(accent, n.surface, selectionMix),
        unread = accent,
        scrim = n.scrim,
        skeletonBase = n.skeletonBase,
        skeletonSheen = n.skeletonSheen,
        shadow = n.shadow,
        overlay = Color(0xCC3A4566),
        overlayStrong = Color(0xE6324165),
        onOverlay = Color(0xFFFFFFFF),
    )
}

/**
 * The three window traffic-light colours of the brand row.
 *
 * These are the platform window-control hues the board draws, not content colours, so they
 * live in the token file with the other authored values instead of the shell component.
 */
object ThreadWindowTraffic {
    val close: Color = Color(0xFFFF5F57)
    val minimize: Color = Color(0xFFFEBC2E)
    val maximize: Color = Color(0xFF28C840)
}

/**
 * The seven type steps of contract §2. CJK line-height rule: body/bodyStrong/meta
 * keep ≥1.5× their size (22/14 and 18/12); display/title/heading keep the authored
 * 1.29–1.5× rhythm. Numerals that update live should go through [tabular].
 */
@Immutable
data class ThreadTypography(
    val display: TextStyle = threadTypeStep(30, 38, FontWeight.Bold),
    val title: TextStyle = threadTypeStep(22, 30, FontWeight.SemiBold),
    val heading: TextStyle = threadTypeStep(16, 24, FontWeight.SemiBold),
    val body: TextStyle = threadTypeStep(15, 26, FontWeight.Normal),
    val bodyStrong: TextStyle = threadTypeStep(15, 24, FontWeight.SemiBold),
    val meta: TextStyle = threadTypeStep(12, 18, FontWeight.Normal),
    val label: TextStyle = threadTypeStep(11, 16, FontWeight.Medium),

    /**
     * Board list title: 15 / 22 semibold.
     *
     * Distinct from [bodyStrong] because the board sets list rows a touch tighter than
     * running prose while keeping the same optical weight; folding them together lost the
     * density the board has.
     */
    val listTitle: TextStyle = threadTypeStep(15, 22, FontWeight.SemiBold),

    /** Rail caption: 10 / 14 medium, the label under a 22dp glyph. */
    val railLabel: TextStyle = threadTypeStep(10, 14, FontWeight.Medium),
) {
    /** Tabular figures so counters do not jitter (contract §2). */
    fun tabular(style: TextStyle): TextStyle = style.copy(fontFeatureSettings = "tnum")

    companion object {
        val Default: ThreadTypography = ThreadTypography()
    }

    /** Re-applies the family to every step; used when the bundled face is installed. */
    fun withFontFamily(family: androidx.compose.ui.text.font.FontFamily): ThreadTypography =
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

    /**
     * Applies the persisted type scale (Settings ▸ 字体大小) to every step.
     *
     * Size and line height are multiplied by the same factor, so each step keeps its
     * authored leading ratio (body stays 26/15, meta 18/12). The scale is clamped to
     * [MIN_THREAD_FONT_SCALE]..[MAX_THREAD_FONT_SCALE] so a hand-edited preferences
     * file cannot render unreadable text. 1f returns `this` unchanged, which keeps the
     * default token instance stable for every preview and test that never scales.
     *
     * [tabular] only sets the `tnum` feature flag on an already-scaled step, so numeral
     * helpers inherit the scale instead of being scaled a second time.
     */
    fun scaled(fontScale: Float): ThreadTypography {
        val scale = threadFontScale(fontScale)
        if (scale == 1f) return this
        return copy(
            display = display.scaledBy(scale),
            title = title.scaledBy(scale),
            heading = heading.scaledBy(scale),
            body = body.scaledBy(scale),
            bodyStrong = bodyStrong.scaledBy(scale),
            meta = meta.scaledBy(scale),
            label = label.scaledBy(scale),
            listTitle = listTitle.scaledBy(scale),
            railLabel = railLabel.scaledBy(scale),
        )
    }
}

/**
 * Multiplies one step's size and line height by [scale], keeping the authored leading
 * ratio intact. A step whose metrics are not in sp (e.g. an em-based override) is left
 * untouched rather than being mixed into px unexpectedly.
 */
private fun TextStyle.scaledBy(scale: Float): TextStyle {
    val size = fontSize
    if (!size.isSp) return this
    val leading = lineHeight
    return copy(
        fontSize = size * scale,
        lineHeight = if (leading.isSp) leading * scale else leading,
    )
}

/**
 * Clamps the persisted type scale to the range the Settings stepper writes (85–130 %).
 * Out-of-range values are clamped instead of rejected: the reading surface must stay
 * legible even when the preferences file was edited by hand.
 */
fun threadFontScale(fontScale: Float): Float =
    if (fontScale.isNaN()) 1f else fontScale.coerceIn(MIN_THREAD_FONT_SCALE, MAX_THREAD_FONT_SCALE)

const val MIN_THREAD_FONT_SCALE: Float = 0.85f
const val MAX_THREAD_FONT_SCALE: Float = 1.30f

private fun threadTypeStep(size: Int, lineHeight: Int, weight: FontWeight): TextStyle = TextStyle(
    fontFamily = FontFamily.SansSerif,
    fontSize = size.sp,
    lineHeight = lineHeight.sp,
    fontWeight = weight,
    letterSpacing = 0.sp,
)

/** 4dp baseline scale from contract §1; no component may use an off-scale gap. */
@Immutable
data class ThreadSpacing(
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
        val Default: ThreadSpacing = ThreadSpacing()
    }
}

/** Radius ladder 6 / 10 / 12 / 14 / 999; at most three radii per screen (contract §3). */
@Immutable
data class ThreadRadius(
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
data class ThreadMotion(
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
        val Default: ThreadMotion = ThreadMotion()
        val Reduced: ThreadMotion = ThreadMotion(reducedMotion = true)
    }
}

/**
 * Row breathing: compact 52dp (single line) / comfortable 64dp (two lines) /
 * spacious 76dp (the same 4dp-scale step the settings 宽松 row asks for).
 */
enum class ThreadDensity(
    val rowHeight: Dp,
    val rowPaddingHorizontal: Dp = 16.dp,
    val rowIconGap: Dp = 12.dp,
) {
    Comfortable(rowHeight = 64.dp),
    Compact(rowHeight = 52.dp),
    Spacious(rowHeight = 76.dp, rowPaddingHorizontal = 20.dp, rowIconGap = 16.dp),
}

val LocalThreadColors = staticCompositionLocalOf {
    ThreadColorScheme.of(ThreadThemeMode.Paper, ThreadAccent.Indigo)
}
val LocalThreadTypography = staticCompositionLocalOf { ThreadTypography.Default }
val LocalThreadSpacing = staticCompositionLocalOf { ThreadSpacing.Default }
val LocalThreadRadius = staticCompositionLocalOf { ThreadRadius() }
val LocalThreadMotion = staticCompositionLocalOf { ThreadMotion.Default }
val LocalThreadDensity = staticCompositionLocalOf { ThreadDensity.Comfortable }

/**
 * Effective type scale installed by [ThreadTheme]; 1f outside a theme.
 *
 * The shell can provide the persisted preference **above** `ThreadTheme`; the theme reads
 * it as its default, clamps it, and re-provides the effective value so descendants and
 * [ThreadTheme.fontScale] always see the number that actually paints.
 */
val LocalThreadFontScale = staticCompositionLocalOf { 1f }

/**
 * Persisted 「显示帖子图片」; true keeps the authored rendering.
 *
 * The reader's `PostImages` block consumes this local (one guard line), so the setting
 * lives above the pages instead of being copied into every page signature.
 */
val LocalThreadShowPostImages = staticCompositionLocalOf { true }

/**
 * Installs the token set once. Window geometry stays a shell concern, so a thread page
 * renders identically in the kitchen sink, a screenshot test and the product shell.
 * Typography scaling, however, belongs here: [fontScale] is the single persisted type
 * scale, applied to every type step through [ThreadTypography.scaled].
 *
 * @param fontScale persisted type scale (Settings ▸ 字体大小). Clamped to
 *   [MIN_THREAD_FONT_SCALE]..[MAX_THREAD_FONT_SCALE] and applied through
 *   [ThreadTypography.scaled]. Defaults to the scale already installed by a parent shell
 *   (1f when there is none), so previews and tests keep the authored type step.
 * @param density row ladder; defaults to the density a parent shell installed, which lets
 *   a shell supply the persisted 界面密度 once instead of every page forwarding it.
 */
@Composable
fun ThreadTheme(
    mode: ThreadThemeMode = ThreadThemeMode.Paper,
    accent: ThreadAccent = mode.defaultAccent,
    density: ThreadDensity = LocalThreadDensity.current,
    reducedMotion: Boolean = false,
    fontScale: Float = LocalThreadFontScale.current,
    /** A user-imported face; null keeps the bundled/system stack. */
    fontFamily: FontFamily? = null,
    typography: ThreadTypography = threadTypography(),
    content: @Composable () -> Unit,
) {
    val effectiveFontScale = threadFontScale(fontScale)
    val effectiveTypography = fontFamily?.let(typography::withFontFamily) ?: typography
    CompositionLocalProvider(
        LocalThreadColors provides ThreadColorScheme.of(mode, accent),
        LocalThreadTypography provides effectiveTypography.scaled(effectiveFontScale),
        LocalThreadSpacing provides ThreadSpacing.Default,
        LocalThreadRadius provides ThreadRadius(),
        LocalThreadMotion provides if (reducedMotion) ThreadMotion.Reduced else ThreadMotion.Default,
        LocalThreadDensity provides density,
        LocalThreadFontScale provides effectiveFontScale,
        content = content,
    )
}

/** `ThreadTheme.colors.ink` style accessor, mirroring the component theme ergonomics. */
object ThreadTheme {
    val colors: ThreadColorScheme
        @Composable @ReadOnlyComposable get() = LocalThreadColors.current

    val typography: ThreadTypography
        @Composable @ReadOnlyComposable get() = LocalThreadTypography.current

    val spacing: ThreadSpacing
        @Composable @ReadOnlyComposable get() = LocalThreadSpacing.current

    val radius: ThreadRadius
        @Composable @ReadOnlyComposable get() = LocalThreadRadius.current

    val motion: ThreadMotion
        @Composable @ReadOnlyComposable get() = LocalThreadMotion.current

    val density: ThreadDensity
        @Composable @ReadOnlyComposable get() = LocalThreadDensity.current

    /** The clamped type scale currently applied to [typography]. */
    val fontScale: Float
        @Composable @ReadOnlyComposable get() = LocalThreadFontScale.current

    /** Whether post images are rendered by the reader. */
    val showPostImages: Boolean
        @Composable @ReadOnlyComposable get() = LocalThreadShowPostImages.current
}
