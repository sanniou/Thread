package ai.saniou.coreui.v2.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/**
 * Thread 2.0 palette selector.
 *
 * [Paper] is the warm-paper light theme, [Graphite] the default dark theme and
 * [Amoled] pure black. AMOLED additionally disables shadows and shimmer
 * gradients (see [ThreadColorsV2.shadowsEnabled] / [ThreadColorsV2.shimmerEnabled]).
 */
enum class ThreadThemeModeV2 { Paper, Graphite, Amoled }

/** Source identity used by dots, chips and unread counts. Never used for chrome. */
enum class ThreadSourceV2 { Tieba, Nmbxd, Discourse, Feed, Social }

/** One source identity pair: the dot/badge color and its soft container. */
@Immutable
data class ThreadSourceAccentV2(
    val color: Color,
    val soft: Color,
)

/** The ten source-accent colors (5 sources x accent + soft) required by spec §2.5. */
@Immutable
data class ThreadSourceAccentsV2(
    val tieba: ThreadSourceAccentV2,
    val nmbxd: ThreadSourceAccentV2,
    val discourse: ThreadSourceAccentV2,
    val feed: ThreadSourceAccentV2,
    val social: ThreadSourceAccentV2,
) {
    fun accentFor(source: ThreadSourceV2): ThreadSourceAccentV2 = when (source) {
        ThreadSourceV2.Tieba -> tieba
        ThreadSourceV2.Nmbxd -> nmbxd
        ThreadSourceV2.Discourse -> discourse
        ThreadSourceV2.Feed -> feed
        ThreadSourceV2.Social -> social
    }

    val all: List<ThreadSourceAccentV2>
        get() = listOf(tieba, nmbxd, discourse, feed, social)
}

/**
 * The complete v2 color contract: 34 core roles + 10 source accents (spec §2.1–2.5).
 *
 * Hierarchy is deliberately *not* tonal: [surface] and [canvas] may sit within
 * 1.08–1.13:1. Anything that must be identified as a control uses [controlLine]
 * or [focusRing] at >= 3:1; anything read as content uses [ink]/[inkSecondary]
 * at >= 4.5:1. Decorative separators use [hairline] and may be low contrast.
 *
 * Only one palette is active at a time. Components must read colors through
 * [ThreadThemeV2.colors] and never construct their own.
 */
@Immutable
data class ThreadColorsV2(
    val mode: ThreadThemeModeV2,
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
    val sourceAccents: ThreadSourceAccentsV2,
) {
    val isDark: Boolean get() = mode != ThreadThemeModeV2.Paper

    /** AMOLED forbids shadows; overlays use a 1dp [lineStrong] outline instead. */
    val shadowsEnabled: Boolean get() = mode != ThreadThemeModeV2.Amoled

    /** AMOLED replaces the shimmer gradient with an opacity pulse (banding/burn-in). */
    val shimmerEnabled: Boolean get() = mode != ThreadThemeModeV2.Amoled

    companion object {
        val Paper: ThreadColorsV2 = ThreadColorsV2(
            mode = ThreadThemeModeV2.Paper,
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
            sourceAccents = ThreadSourceAccentsV2(
                tieba = ThreadSourceAccentV2(Color(0xFF2C5AC8), Color(0xFFE7ECFA)),
                nmbxd = ThreadSourceAccentV2(Color(0xFFA8462F), Color(0xFFF8E8E3)),
                discourse = ThreadSourceAccentV2(Color(0xFF2A7460), Color(0xFFE3F2EC)),
                feed = ThreadSourceAccentV2(Color(0xFF8A5F0E), Color(0xFFF7EEDC)),
                social = ThreadSourceAccentV2(Color(0xFF6344CE), Color(0xFFEDE8FB)),
            ),
        )

        val Graphite: ThreadColorsV2 = ThreadColorsV2(
            mode = ThreadThemeModeV2.Graphite,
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
            sourceAccents = ThreadSourceAccentsV2(
                tieba = ThreadSourceAccentV2(Color(0xFF8FA8FF), Color(0xFF171D33)),
                nmbxd = ThreadSourceAccentV2(Color(0xFFE8967F), Color(0xFF2A1915)),
                discourse = ThreadSourceAccentV2(Color(0xFF77C7AE), Color(0xFF12231E)),
                feed = ThreadSourceAccentV2(Color(0xFFDCB264), Color(0xFF261E10)),
                social = ThreadSourceAccentV2(Color(0xFFB6A2FF), Color(0xFF1D1830)),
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
        val Amoled: ThreadColorsV2 = ThreadColorsV2(
            mode = ThreadThemeModeV2.Amoled,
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

        fun of(mode: ThreadThemeModeV2): ThreadColorsV2 = when (mode) {
            ThreadThemeModeV2.Paper -> Paper
            ThreadThemeModeV2.Graphite -> Graphite
            ThreadThemeModeV2.Amoled -> Amoled
        }
    }
}

/** Provides the active v2 palette; installed exactly once by [ThreadThemeV2]. */
val LocalThreadColorsV2 = staticCompositionLocalOf { ThreadColorsV2.Paper }
