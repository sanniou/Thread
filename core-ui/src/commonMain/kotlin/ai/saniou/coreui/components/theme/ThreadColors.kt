package ai.saniou.coreui.components.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/**
 * Thread 2.0 palette selector.
 *
 * [Paper] is the warm-paper light theme, [Graphite] the default dark theme and
 * [Amoled] pure black. AMOLED additionally disables shadows and shimmer
 * gradients (see [ThreadColors.shadowsEnabled] / [ThreadColors.shimmerEnabled]).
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
 * 1.08–1.13:1. Anything that must be identified as a control uses [controlLine]
 * or [focusRing] at >= 3:1; anything read as content uses [ink]/[inkSecondary]
 * at >= 4.5:1. Decorative separators use [hairline] and may be low contrast.
 *
 * Only one palette is active at a time. Components must read colors through
 * [ThreadTheme.colors] and never construct their own.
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
        val Paper: ThreadColors = ThreadColors(
            mode = ThreadThemeMode.Paper,
            canvas = Color(0xFFF2F2ED),
            surface = Color(0xFFFFFFFF),
            surfaceSunken = Color(0xFFE9E9E2),
            surfaceRaised = Color(0xFFFFFFFF),
            surfaceOverlay = Color(0xFFFFFFFF),
            readingSurface = Color(0xFFFDFDFA),
            hairline = Color(0xFFE1E1D9),
            lineStrong = Color(0xFFCFCFC5),
            controlLine = Color(0xFF7C7F87),
            ink = Color(0xFF17181B),
            inkSecondary = Color(0xFF45474D),
            inkMuted = Color(0xFF686B72),
            inkDisabled = Color(0xFFA2A5AB),
            accent = Color(0xFF2B4ED8),
            accentHover = Color(0xFF2342BC),
            accentPressed = Color(0xFF1C369B),
            onAccent = Color(0xFFFFFFFF),
            accentSoft = Color(0xFFE8ECFB),
            onAccentSoft = Color(0xFF1B2B6B),
            selection = Color(0xFFD8E0FA),
            focusRing = Color(0xFF2B4ED8),
            ok = Color(0xFF1C7A4C),
            okSoft = Color(0xFFE2F3EA),
            warn = Color(0xFF8F5B00),
            warnSoft = Color(0xFFF8EEDA),
            danger = Color(0xFFBE2F27),
            dangerSoft = Color(0xFFFBE6E3),
            info = Color(0xFF1B5BB8),
            infoSoft = Color(0xFFE6EEFA),
            unread = Color(0xFF2B4ED8),
            scrim = Color(0x6B141412),
            skeletonBase = Color(0xFFE7E7DF),
            skeletonSheen = Color(0xFFF4F4EE),
            shadow = Color(0x1A181814),
            sourceAccents = ThreadSourceAccents(
                tieba = ThreadSourceAccent(Color(0xFF2C5AC8), Color(0xFFE7ECFA)),
                nmbxd = ThreadSourceAccent(Color(0xFFA8462F), Color(0xFFF8E8E3)),
                discourse = ThreadSourceAccent(Color(0xFF2A7460), Color(0xFFE3F2EC)),
                feed = ThreadSourceAccent(Color(0xFF8A5F0E), Color(0xFFF7EEDC)),
                social = ThreadSourceAccent(Color(0xFF6344CE), Color(0xFFEDE8FB)),
            ),
        )

        val Graphite: ThreadColors = ThreadColors(
            mode = ThreadThemeMode.Graphite,
            canvas = Color(0xFF0D0F12),
            surface = Color(0xFF15181D),
            surfaceSunken = Color(0xFF0A0C0F),
            surfaceRaised = Color(0xFF1B1F25),
            surfaceOverlay = Color(0xFF1B1F25),
            readingSurface = Color(0xFF12161B),
            hairline = Color(0xFF242A31),
            lineStrong = Color(0xFF333B45),
            controlLine = Color(0xFF7A808A),
            ink = Color(0xFFE8EAED),
            inkSecondary = Color(0xFFB3B8C0),
            inkMuted = Color(0xFF8B9099),
            inkDisabled = Color(0xFF5C626B),
            accent = Color(0xFF93A7FF),
            accentHover = Color(0xFFAEBDFF),
            accentPressed = Color(0xFFC6D1FF),
            onAccent = Color(0xFF0B1020),
            accentSoft = Color(0xFF1B2340),
            onAccentSoft = Color(0xFFC9D4FF),
            selection = Color(0xFF2A3556),
            focusRing = Color(0xFFAEBDFF),
            ok = Color(0xFF5BD39A),
            okSoft = Color(0xFF12291F),
            warn = Color(0xFFE9B44C),
            warnSoft = Color(0xFF2A2113),
            danger = Color(0xFFFF8A80),
            dangerSoft = Color(0xFF2E1715),
            info = Color(0xFF8AB4F8),
            infoSoft = Color(0xFF131E2E),
            unread = Color(0xFF93A7FF),
            scrim = Color(0x9E000000),
            skeletonBase = Color(0xFF1D222A),
            skeletonSheen = Color(0xFF262D37),
            shadow = Color(0x8C000000),
            sourceAccents = ThreadSourceAccents(
                tieba = ThreadSourceAccent(Color(0xFF8FA8FF), Color(0xFF171D33)),
                nmbxd = ThreadSourceAccent(Color(0xFFE8967F), Color(0xFF2A1915)),
                discourse = ThreadSourceAccent(Color(0xFF77C7AE), Color(0xFF12231E)),
                feed = ThreadSourceAccent(Color(0xFFDCB264), Color(0xFF261E10)),
                social = ThreadSourceAccent(Color(0xFFB6A2FF), Color(0xFF1D1830)),
            ),
        )

        /**
         * Pure black canvas; hierarchy comes from hairlines only.
         *
         * Spec gap: §2.3 lists only canvas/surface/lines/ink/accent/soft and says
         * statuses equal Dark. Hover/pressed/focus/selection/unread and onAccent
         * are derived from the Dark palette (same hue family) so every state
         * contract still has a token. Source accents reuse Dark values.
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
            sourceAccents = Graphite.sourceAccents,
        )

        fun of(mode: ThreadThemeMode): ThreadColors = when (mode) {
            ThreadThemeMode.Paper -> Paper
            ThreadThemeMode.Graphite -> Graphite
            ThreadThemeMode.Amoled -> Amoled
        }
    }
}

/** Provides the active palette; installed exactly once by [ThreadTheme]. */
val LocalThreadColors = staticCompositionLocalOf { ThreadColors.Paper }
