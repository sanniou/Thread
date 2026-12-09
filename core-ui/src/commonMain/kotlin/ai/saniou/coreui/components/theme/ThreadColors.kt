package ai.saniou.coreui.components.theme

import ai.saniou.coreui.design.tokens.ThreadAccent as DesignAccent
import ai.saniou.coreui.design.tokens.ThreadColorScheme
import ai.saniou.coreui.design.tokens.ThreadThemeMode as DesignThemeMode
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp

/**
 * Thread palette selector for the component set.
 *
 * [Paper] is the light board palette, [Graphite] the default dark theme and [Amoled]
 * pure black. AMOLED additionally disables shadows and shimmer gradients (see
 * [ThreadColors.shadowsEnabled] / [ThreadColors.shimmerEnabled]).
 */
enum class ThreadThemeMode { Paper, Graphite, Amoled }

/** Source identity used by dots, chips and unread counts. Never used for chrome. */
enum class ThreadSource { Tieba, Nmbxd, Discourse, Feed, Social }

/** One source identity pair: the dot/badge color and its soft container. */
@Immutable
data class ThreadSourceAccent(
    val color: Color,
    val soft: Color,
)

/** The ten source-accent colors (5 sources x accent + soft) required by spec §2.5. */
@Immutable
data class ThreadSourceAccents(
    val tieba: ThreadSourceAccent,
    val nmbxd: ThreadSourceAccent,
    val discourse: ThreadSourceAccent,
    val feed: ThreadSourceAccent,
    val social: ThreadSourceAccent,
) {
    fun accentFor(source: ThreadSource): ThreadSourceAccent = when (source) {
        ThreadSource.Tieba -> tieba
        ThreadSource.Nmbxd -> nmbxd
        ThreadSource.Discourse -> discourse
        ThreadSource.Feed -> feed
        ThreadSource.Social -> social
    }

    val all: List<ThreadSourceAccent>
        get() = listOf(tieba, nmbxd, discourse, feed, social)
}

/**
 * The complete color contract: 34 core roles + 10 source accents (spec §2.1–2.5).
 *
 * Hierarchy is deliberately *not* tonal: [surface] and [canvas] may sit within
 * 1.08–1.16:1. Anything that must be identified as a control uses [controlLine]
 * or [focusRing] at >= 3:1; anything read as content uses [ink]/[inkSecondary]
 * at >= 4.5:1. Decorative separators use [hairline] and may be low contrast.
 *
 * One ladder, two stacks: every role the design board samples ([canvas], [surface],
 * [surfaceSunken], [surfaceRaised], [hairline], [ink]…, [accent], [accentSoft],
 * [selection], [focusRing], [unread], [scrim], [skeletonBase], [shadow]) is a
 * projection of `design.tokens.ThreadColorScheme` through [from]; only the roles the
 * board has no sample for ([lineStrong], [controlLine], the status trio, the source
 * accents) stay authored per mode. `ThreadTokenConvergenceTest` asserts the parity.
 */
@Immutable
data class ThreadColors(
    val mode: ThreadThemeMode,
    // ---- surfaces -----------------------------------------------------------
    val canvas: Color,
    val surface: Color,
    val surfaceSunken: Color,
    val surfaceRaised: Color,
    val surfaceOverlay: Color,
    val readingSurface: Color,
    // ---- lines --------------------------------------------------------------
    val hairline: Color,
    val lineStrong: Color,
    val controlLine: Color,
    // ---- text ---------------------------------------------------------------
    val ink: Color,
    val inkSecondary: Color,
    val inkMuted: Color,
    val inkDisabled: Color,
    // ---- signal -------------------------------------------------------------
    val accent: Color,
    val accentHover: Color,
    val accentPressed: Color,
    val onAccent: Color,
    val accentSoft: Color,
    val onAccentSoft: Color,
    val selection: Color,
    val focusRing: Color,
    // ---- status -------------------------------------------------------------
    val ok: Color,
    val okSoft: Color,
    val warn: Color,
    val warnSoft: Color,
    val danger: Color,
    val dangerSoft: Color,
    val info: Color,
    val infoSoft: Color,
    val unread: Color,
    // ---- chrome -------------------------------------------------------------
    val scrim: Color,
    val skeletonBase: Color,
    val skeletonSheen: Color,
    val shadow: Color,
    // ---- identity -----------------------------------------------------------
    val sourceAccents: ThreadSourceAccents,
) {
    val isDark: Boolean get() = mode != ThreadThemeMode.Paper

    /** AMOLED forbids shadows; overlays use a 1dp [lineStrong] outline instead. */
    val shadowsEnabled: Boolean get() = mode != ThreadThemeMode.Amoled

    /** AMOLED replaces the shimmer gradient with an opacity pulse (banding/burn-in). */
    val shimmerEnabled: Boolean get() = mode != ThreadThemeMode.Amoled

    companion object {
        /** Board palette: projected from the canonical Paper scheme, Indigo seed. */
        val Paper: ThreadColors = from(ThreadColorScheme.of(DesignThemeMode.Paper, DesignAccent.Indigo))

        /** Board dark palette: projected from the canonical Graphite scheme, Indigo seed. */
        val Graphite: ThreadColors =
            from(ThreadColorScheme.of(DesignThemeMode.Graphite, DesignAccent.Indigo))

        /**
         * Pure black canvas; hierarchy comes from hairlines only.
         *
         * The board has no AMOLED frame, so this palette keeps the authored spec values
         * (§2.3): canvas `#000000` and the `#141A2E` accent plate. Statuses, lines and
         * source accents reuse the dark theme.
         */
        val Amoled: ThreadColors = ThreadColors(
            mode = ThreadThemeMode.Amoled,
            canvas = Color(0xFF000000),
            surface = Color(0xFF07080A),
            surfaceSunken = Color(0xFF000000),
            surfaceRaised = Color(0xFF0C0E11),
            surfaceOverlay = Color(0xFF0E1013),
            readingSurface = Color(0xFF050607),
            hairline = Color(0xFF1B1F24),
            lineStrong = Color(0xFF2A3038),
            controlLine = Color(0xFF6E7480),
            ink = Color(0xFFE6E8EB),
            inkSecondary = Color(0xFFADB2BA),
            inkMuted = Color(0xFF889098),
            inkDisabled = Color(0xFF4E545C),
            accent = Color(0xFF9DB0FF),
            accentHover = Color(0xFFB4C2FF),
            accentPressed = Color(0xFFCBD5FF),
            onAccent = Color(0xFF0B1020),
            accentSoft = Color(0xFF141A2E),
            onAccentSoft = Color(0xFFC9D4FF),
            selection = Color(0xFF1E2742),
            focusRing = Color(0xFFB4C2FF),
            ok = Color(0xFF5BD39A),
            okSoft = Color(0xFF12291F),
            warn = Color(0xFFE9B44C),
            warnSoft = Color(0xFF2A2113),
            danger = Color(0xFFFF8A80),
            dangerSoft = Color(0xFF2E1715),
            info = Color(0xFF8AB4F8),
            infoSoft = Color(0xFF131E2E),
            unread = Color(0xFF9DB0FF),
            scrim = Color(0x9E000000),
            skeletonBase = Color(0xFF101418),
            skeletonSheen = Color(0xFF181D23),
            shadow = Color.Transparent,
            sourceAccents = DarkSourceAccents,
        )

        /**
         * Projects the canonical scheme onto the component contract.
         *
         * Roles the board samples are copied through unchanged, so a component hosted by
         * `design.tokens.ThreadTheme` can be handed the same palette the reader paints with
         * ([ThreadComponentsTokens] does exactly that). Hover/pressed are the only derived
         * signal roles: the scheme carries no pressed state.
         */
        fun from(scheme: ThreadColorScheme): ThreadColors {
            val mode = scheme.mode.toComponentsMode()
            val chrome = chromeFor(mode)
            val extreme = if (scheme.isDark) Color.White else Color.Black
            return ThreadColors(
                mode = mode,
                canvas = scheme.canvas,
                surface = scheme.surface,
                surfaceSunken = scheme.surfaceSunken,
                surfaceRaised = scheme.surfaceRaised,
                surfaceOverlay = scheme.surfaceRaised,
                readingSurface = scheme.surface,
                hairline = scheme.hairline,
                lineStrong = chrome.lineStrong,
                controlLine = chrome.controlLine,
                ink = scheme.ink,
                inkSecondary = scheme.inkSecondary,
                inkMuted = scheme.inkMuted,
                inkDisabled = scheme.inkDisabled,
                accent = scheme.accent,
                accentHover = lerp(scheme.accent, extreme, 0.10f),
                accentPressed = lerp(scheme.accent, extreme, 0.20f),
                onAccent = scheme.onAccent,
                accentSoft = scheme.accentSoft,
                onAccentSoft = scheme.onAccentSoft,
                selection = scheme.selection,
                focusRing = scheme.focusRing,
                ok = chrome.ok,
                okSoft = chrome.okSoft,
                warn = chrome.warn,
                warnSoft = chrome.warnSoft,
                danger = chrome.danger,
                dangerSoft = chrome.dangerSoft,
                info = chrome.info,
                infoSoft = chrome.infoSoft,
                unread = scheme.unread,
                scrim = scheme.scrim,
                skeletonBase = scheme.skeletonBase,
                skeletonSheen = scheme.skeletonSheen,
                shadow = scheme.shadow,
                sourceAccents = chrome.sourceAccents,
            )
        }

        fun of(mode: ThreadThemeMode): ThreadColors = when (mode) {
            ThreadThemeMode.Paper -> Paper
            ThreadThemeMode.Graphite -> Graphite
            ThreadThemeMode.Amoled -> Amoled
        }
    }
}

/** The component set only ships three polarities; Aurora/Solaris reuse theirs. */
private fun DesignThemeMode.toComponentsMode(): ThreadThemeMode = when (this) {
    DesignThemeMode.Paper, DesignThemeMode.Solaris -> ThreadThemeMode.Paper
    DesignThemeMode.Graphite, DesignThemeMode.Aurora -> ThreadThemeMode.Graphite
}

/** Roles the boards do not sample; authored once per component mode. */
private class ThreadChrome(
    val lineStrong: Color,
    val controlLine: Color,
    val ok: Color,
    val okSoft: Color,
    val warn: Color,
    val warnSoft: Color,
    val danger: Color,
    val dangerSoft: Color,
    val info: Color,
    val infoSoft: Color,
    val sourceAccents: ThreadSourceAccents,
)

private fun chromeFor(mode: ThreadThemeMode): ThreadChrome = when (mode) {
    ThreadThemeMode.Paper -> PaperChrome
    ThreadThemeMode.Graphite, ThreadThemeMode.Amoled -> GraphiteChrome
}

private val DarkSourceAccents = ThreadSourceAccents(
    tieba = ThreadSourceAccent(Color(0xFF8FA8FF), Color(0xFF171D33)),
    nmbxd = ThreadSourceAccent(Color(0xFFE8967F), Color(0xFF2A1915)),
    discourse = ThreadSourceAccent(Color(0xFF77C7AE), Color(0xFF12231E)),
    feed = ThreadSourceAccent(Color(0xFFDCB264), Color(0xFF261E10)),
    social = ThreadSourceAccent(Color(0xFFB6A2FF), Color(0xFF1D1830)),
)

/**
 * Light chrome. `ok` is the board's success green darkened to 5.1:1 on the `#E8E8FB`
 * canvas (the authored `#1C7A4C` measured 4.41:1 there).
 */
private val PaperChrome = ThreadChrome(
    lineStrong = Color(0xFFDCD6EA),
    controlLine = Color(0xFF6E7286),
    ok = Color(0xFF196F45),
    okSoft = Color(0xFFE2F3EA),
    warn = Color(0xFF8F5B00),
    warnSoft = Color(0xFFF8EEDA),
    danger = Color(0xFFBE2F27),
    dangerSoft = Color(0xFFFBE6E3),
    info = Color(0xFF1B5BB8),
    infoSoft = Color(0xFFE6EEFA),
    sourceAccents = ThreadSourceAccents(
        tieba = ThreadSourceAccent(Color(0xFF2C5AC8), Color(0xFFE7ECFA)),
        nmbxd = ThreadSourceAccent(Color(0xFFA8462F), Color(0xFFF8E8E3)),
        discourse = ThreadSourceAccent(Color(0xFF2A7460), Color(0xFFE3F2EC)),
        feed = ThreadSourceAccent(Color(0xFF8A5F0E), Color(0xFFF7EEDC)),
        social = ThreadSourceAccent(Color(0xFF6344CE), Color(0xFFEDE8FB)),
    ),
)

/** Dark chrome, shared by Graphite and the AMOLED spec rows. */
private val GraphiteChrome = ThreadChrome(
    lineStrong = Color(0xFF333B45),
    controlLine = Color(0xFF7A808A),
    ok = Color(0xFF5BD39A),
    okSoft = Color(0xFF12291F),
    warn = Color(0xFFE9B44C),
    warnSoft = Color(0xFF2A2113),
    danger = Color(0xFFFF8A80),
    dangerSoft = Color(0xFF2E1715),
    info = Color(0xFF8AB4F8),
    infoSoft = Color(0xFF131E2E),
    sourceAccents = DarkSourceAccents,
)

/** Provides the active palette; installed exactly once by [ThreadTheme]. */
val LocalThreadColors = staticCompositionLocalOf { ThreadColors.Paper }
