package ai.saniou.coreui.v2.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.font.FontFamily
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * The two appearance choices the v2 token set allows without a new palette:
 * an accent hue and a text family.
 *
 * Desktop has no wallpaper to seed Material You from, so the honest equivalent of
 * `settings.dynamicColor` is a fixed accent *hue* picker: the color roles that are
 * defined as "the accent" ([ThreadColorsV2.accent], hover/pressed/soft/selection/
 * focus/unread) move together while every surface, line and status token keeps its
 * contrast contract. Each choice carries one authored seed per polarity (light seeds
 * are dark enough to read on Paper, dark seeds light enough on Graphite/Amoled); the
 * remaining states are derived in [ThreadColorsV2.withAccent].
 */
enum class ThreadAccentV2(val lightSeed: Color, val darkSeed: Color) {
    Default(Color(0xFF2B4ED8), Color(0xFF93A7FF)),
    Teal(Color(0xFF0F766E), Color(0xFF5EEAD4)),
    Green(Color(0xFF1C7A4C), Color(0xFF5BD39A)),
    Amber(Color(0xFF8F5B00), Color(0xFFE9B44C)),
    Rose(Color(0xFFBE2F27), Color(0xFFFF8A80)),
    Violet(Color(0xFF6344CE), Color(0xFFB6A2FF)),
}

/**
 * Text family for every type role except `code`/`numeric` (always tabular mono).
 *
 * [System] is the untouched default stack, so a host that never installs a choice
 * renders exactly like the first launch. Generic Compose families are used because
 * a bundled font asset is not part of the v2 token set; a user-picked font file
 * needs an `expect/actual` loader and is not offered.
 */
enum class ThreadFontFamilyV2 { System, Serif, Mono }

/** One immutable host-installed style override; [Default] paints the stock tokens. */
@Immutable
data class ThreadThemeStyleV2(
    val accent: ThreadAccentV2 = ThreadAccentV2.Default,
    val fontFamily: ThreadFontFamilyV2 = ThreadFontFamilyV2.System,
) {
    val isDefault: Boolean
        get() = accent == ThreadAccentV2.Default && fontFamily == ThreadFontFamilyV2.System

    companion object {
        val Default: ThreadThemeStyleV2 = ThreadThemeStyleV2()
    }
}

/**
 * Process-wide style channel read by [ThreadThemeV2].
 *
 * The persisted choice lives in `AppearancePreferences` (domain). The host that owns
 * that repository installs the decoded style here once per emission, and the theme
 * collects this flow, so a change repaints every themed surface even when the
 * composition root does not recompose. Previews and tests that never install a
 * style get [ThreadThemeStyleV2.Default]; [reset] restores that state.
 */
object ThreadThemeStyleStoreV2 {
    private val mutable = MutableStateFlow(ThreadThemeStyleV2.Default)

    val state: StateFlow<ThreadThemeStyleV2> = mutable.asStateFlow()

    fun install(style: ThreadThemeStyleV2) {
        mutable.value = style
    }

    fun reset() = install(ThreadThemeStyleV2.Default)
}

/**
 * Re-derives the accent family from [accent] while keeping every other token.
 *
 * Hover/pressed step toward the polarity's ink extreme, soft/selection mix the seed
 * into the surface, and `onAccentSoft` moves toward the ink color, so text on the
 * soft container keeps its direction. [ThreadAccentV2.Default] returns the palette
 * unchanged, which keeps the authored contrast values byte-identical.
 */
fun ThreadColorsV2.withAccent(accent: ThreadAccentV2): ThreadColorsV2 {
    if (accent == ThreadAccentV2.Default) return this
    val seed = if (isDark) accent.darkSeed else accent.lightSeed
    val extreme = if (isDark) Color.White else Color.Black
    val surfaceUnder = if (isDark) canvas else surface
    return copy(
        accent = seed,
        accentHover = lerp(seed, extreme, 0.10f),
        accentPressed = lerp(seed, extreme, 0.20f),
        onAccent = if (isDark) Color(0xFF0B1020) else Color.White,
        accentSoft = lerp(seed, surfaceUnder, 0.86f),
        onAccentSoft = lerp(seed, ink, 0.35f),
        selection = lerp(seed, surfaceUnder, 0.80f),
        focusRing = if (isDark) lerp(seed, Color.White, 0.10f) else seed,
        unread = seed,
    )
}

/**
 * Re-faces every type role with [family].
 *
 * [ThreadFontFamilyV2.System] returns `this` untouched (identical tokens). `code`
 * stays monospace unless the whole UI is explicitly mono.
 */
fun ThreadTypographyV2.withFontFamily(family: ThreadFontFamilyV2): ThreadTypographyV2 {
    if (family == ThreadFontFamilyV2.System) return this
    val next = when (family) {
        ThreadFontFamilyV2.Serif -> FontFamily.Serif
        ThreadFontFamilyV2.Mono -> FontFamily.Monospace
        ThreadFontFamilyV2.System -> return this
    }
    fun androidx.compose.ui.text.TextStyle.reface() = copy(fontFamily = next)
    return copy(
        pageTitle = pageTitle.reface(),
        sectionTitle = sectionTitle.reface(),
        threadTitle = threadTitle.reface(),
        rowTitle = rowTitle.reface(),
        postBody = postBody.reface(),
        articleBody = articleBody.reface(),
        uiBody = uiBody.reface(),
        label = label.reface(),
        meta = meta.reface(),
        micro = micro.reface(),
        // `code` and `numeric` keep their monospace/tabular face unless the reader
        // explicitly asked for an all-mono interface.
        code = if (family == ThreadFontFamilyV2.Mono) code.reface() else code,
        numeric = numeric.reface(),
    )
}
