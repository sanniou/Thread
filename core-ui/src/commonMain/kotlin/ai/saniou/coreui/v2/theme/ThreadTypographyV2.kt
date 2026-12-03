package ai.saniou.coreui.v2.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp

/**
 * Font stacks declared once (spec §2.6). Compose resolves generic families per
 * platform; the named stacks are documentation for the desktop/web shell that
 * can register real fonts later.
 *
 * - UI: `Inter, "SF Pro Text", -apple-system, "Segoe UI", "Noto Sans SC",
 *   "PingFang SC", "Source Han Sans SC", "Microsoft YaHei", system-ui, sans-serif`
 * - UI Read: same as UI with `"palt" 1` for CJK punctuation compression.
 * - Serif Read: `"Source Serif 4", "Noto Serif SC", "Songti SC", Georgia, serif`
 * - Mono: `"JetBrains Mono", ui-monospace, SFMono-Regular, Menlo, Consolas, monospace`
 */
object ThreadFontStacksV2 {
    val ui: FontFamily = FontFamily.SansSerif
    val uiRead: FontFamily = FontFamily.SansSerif
    val serifRead: FontFamily = FontFamily.Serif
    val mono: FontFamily = FontFamily.Monospace

    const val UI_NAMES: String =
        "Inter, \"SF Pro Text\", -apple-system, \"Segoe UI\", \"Noto Sans SC\", " +
            "\"PingFang SC\", \"Source Han Sans SC\", \"Microsoft YaHei\", system-ui, sans-serif"
    const val SERIF_NAMES: String =
        "\"Source Serif 4\", \"Noto Serif SC\", \"Songti SC\", Georgia, serif"
    const val MONO_NAMES: String =
        "\"JetBrains Mono\", ui-monospace, SFMono-Regular, Menlo, Consolas, monospace"
}

/**
 * The 12 type roles from spec §2.6 / §5.1.
 *
 * No role carries positive letter-spacing on CJK body text; only [microCaps] is
 * intended for Latin small-caps badges and adds 0.04em. Numerals that update
 * live use [numeric] (tabular figures) to prevent jitter.
 */
@Immutable
data class ThreadTypographyV2(
    val pageTitle: TextStyle,
    val sectionTitle: TextStyle,
    val threadTitle: TextStyle,
    val rowTitle: TextStyle,
    val postBody: TextStyle,
    val articleBody: TextStyle,
    val uiBody: TextStyle,
    val label: TextStyle,
    val meta: TextStyle,
    val micro: TextStyle,
    val code: TextStyle,
    val numeric: TextStyle,
) {
    /** Latin-only badge style: same size as [micro] with 0.04em tracking. */
    fun microCaps(): TextStyle = micro.copy(letterSpacing = 0.04.em)

    companion object {
        val Default: ThreadTypographyV2 = ThreadTypographyV2(
            pageTitle = TextStyle(
                fontFamily = ThreadFontStacksV2.ui,
                fontSize = 26.sp,
                lineHeight = 32.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 0.sp,
            ),
            sectionTitle = TextStyle(
                fontFamily = ThreadFontStacksV2.ui,
                fontSize = 20.sp,
                lineHeight = 28.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 0.sp,
            ),
            threadTitle = TextStyle(
                fontFamily = ThreadFontStacksV2.ui,
                fontSize = 24.sp,
                lineHeight = 32.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 0.sp,
            ),
            rowTitle = TextStyle(
                fontFamily = ThreadFontStacksV2.ui,
                fontSize = 15.sp,
                lineHeight = 22.sp,
                fontWeight = FontWeight(550),
                letterSpacing = 0.sp,
            ),
            postBody = TextStyle(
                fontFamily = ThreadFontStacksV2.uiRead,
                fontSize = 15.sp,
                lineHeight = 24.sp,
                fontWeight = FontWeight.Normal,
                letterSpacing = 0.sp,
                fontFeatureSettings = "\"palt\" 1",
            ),
            articleBody = TextStyle(
                fontFamily = ThreadFontStacksV2.serifRead,
                fontSize = 17.sp,
                lineHeight = 28.sp,
                fontWeight = FontWeight.Normal,
                letterSpacing = 0.sp,
            ),
            uiBody = TextStyle(
                fontFamily = ThreadFontStacksV2.ui,
                fontSize = 14.sp,
                lineHeight = 20.sp,
                fontWeight = FontWeight.Normal,
                letterSpacing = 0.sp,
            ),
            label = TextStyle(
                fontFamily = ThreadFontStacksV2.ui,
                fontSize = 13.sp,
                lineHeight = 18.sp,
                fontWeight = FontWeight.Medium,
                letterSpacing = 0.sp,
            ),
            meta = TextStyle(
                fontFamily = ThreadFontStacksV2.ui,
                fontSize = 12.5.sp,
                lineHeight = 16.sp,
                fontWeight = FontWeight.Normal,
                letterSpacing = 0.sp,
            ),
            micro = TextStyle(
                fontFamily = ThreadFontStacksV2.ui,
                fontSize = 11.sp,
                lineHeight = 14.sp,
                fontWeight = FontWeight.Medium,
                letterSpacing = 0.sp,
            ),
            code = TextStyle(
                fontFamily = ThreadFontStacksV2.mono,
                fontSize = 13.sp,
                lineHeight = 20.sp,
                fontWeight = FontWeight.Normal,
                letterSpacing = 0.sp,
            ),
            numeric = TextStyle(
                fontFamily = ThreadFontStacksV2.ui,
                fontSize = 13.sp,
                lineHeight = 18.sp,
                fontWeight = FontWeight.Medium,
                letterSpacing = 0.sp,
                fontFeatureSettings = "tnum",
            ),
        )
    }
}

/** Provides the active type scale; installed exactly once by [ThreadThemeV2]. */
val LocalThreadTypographyV2 = staticCompositionLocalOf { ThreadTypographyV2.Default }
