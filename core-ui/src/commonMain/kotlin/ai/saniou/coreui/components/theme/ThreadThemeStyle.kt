package ai.saniou.coreui.components.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.font.FontFamily
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * The two appearance choices the token set allows without a new palette:
 * an accent hue and a text family.
 *
 * Desktop has no wallpaper to seed Material You from, so the honest equivalent of
 * `settings.dynamicColor` is a fixed accent *hue* picker: the color roles that are
 * defined as "the accent" ([ThreadColors.accent], hover/pressed/soft/selection/
 * focus/unread) move together while every surface, line and status token keeps its
 * contrast contract. Each choice carries one authored seed per polarity (light seeds
 * are dark enough to read on Paper, dark seeds light enough on Graphite/Amoled); the
 * remaining states are derived in [ThreadColors.withAccent].
 */
enum class ThreadAccent(val lightSeed: Color, val darkSeed: Color) {
    Default(Color(0xFF2359DF), Color(0xFF8FAEFF)),
    Teal(Color(0xFF0F766E), Color(0xFF5EEAD4)),
    Green(Color(0xFF196F45), Color(0xFF5BD39A)),
    Amber(Color(0xFF8F5B00), Color(0xFFE9B44C)),
    Rose(Color(0xFFBE2F27), Color(0xFFFF8A80)),
    Violet(Color(0xFF6344CE), Color(0xFFB6A2FF)),
}

/**
 * Text family for every type role except `code`/`numeric` (always tabular mono).
 *
 * [System] is the untouched default stack, so a host that never installs a choice
 * renders exactly like the first launch. [Custom] carries no family itself: the host
 * loads the persisted file through `CustomFontPort` and installs it on
 * [ThreadThemeStyle.customFontFamily]. When that load fails the style keeps [System],
 * so a missing font degrades to the default stack instead of an unreadable one.
 */
enum class ThreadFontFamily { System, Serif, Mono, Custom }

/** One immutable host-installed style override; [Default] paints the stock tokens. */
@Immutable
data class ThreadThemeStyle(
    val accent: ThreadAccent = ThreadAccent.Default,
    val fontFamily: ThreadFontFamily = ThreadFontFamily.System,
    /** The loaded imported face; only non-null while [fontFamily] is [ThreadFontFamily.Custom]. */
    val customFontFamily: FontFamily? = null,
) {
    val isDefault: Boolean
        get() = accent == ThreadAccent.Default &&
            fontFamily == ThreadFontFamily.System &&
            customFontFamily == null

    companion object {
        val Default: ThreadThemeStyle = ThreadThemeStyle()
    }
}

/**
 * Process-wide style channel read by [ThreadTheme].
 *
 * The persisted choice lives in `AppearancePreferences` (domain). The host that owns
 * that repository installs the decoded style here once per emission, and the theme
 * collects this flow, so a change repaints every themed surface even when the
 * composition root does not recompose. Previews and tests that never install a
 * style get [ThreadThemeStyle.Default]; [reset] restores that state.
 */
object ThreadThemeStyleStore {
    private val mutable = MutableStateFlow(ThreadThemeStyle.Default)

    val state: StateFlow<ThreadThemeStyle> = mutable.asStateFlow()

    fun install(style: ThreadThemeStyle) {
        mutable.value = style
    }

    fun reset() = install(ThreadThemeStyle.Default)
}

/**
 * Re-derives the accent family from [accent] while keeping every other token.
 *
 * Hover/pressed step toward the polarity's ink extreme, soft/selection mix the seed
 * into the surface, and `onAccentSoft` moves toward the ink color, so text on the
 * soft container keeps its direction. [ThreadAccent.Default] returns the palette
 * unchanged, which keeps the authored contrast values byte-identical.
 */
fun ThreadColors.withAccent(accent: ThreadAccent): ThreadColors {
    if (accent == ThreadAccent.Default) return this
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
 * [ThreadFontFamily.System] returns `this` untouched (identical tokens). `code`
 * stays monospace unless the whole UI is explicitly mono.
 */
fun ThreadTypography.withFontFamily(family: ThreadFontFamily): ThreadTypography {
    if (family == ThreadFontFamily.System) return this
    val next = when (family) {
        ThreadFontFamily.Serif -> FontFamily.Serif
        ThreadFontFamily.Mono -> FontFamily.Monospace
        // The custom face travels on the style itself; without one the stock stack is
        // the only honest rendering.
        ThreadFontFamily.Custom -> return this
        ThreadFontFamily.System -> return this
    }
    return withFontFamilyOverride(next, monoCode = family == ThreadFontFamily.Mono)
}

/** Re-faces every role with an already-loaded [family] (custom font, bundled face). */
fun ThreadTypography.withFontFamilyOverride(
    family: FontFamily,
    monoCode: Boolean = false,
): ThreadTypography {
    fun androidx.compose.ui.text.TextStyle.reface() = copy(fontFamily = family)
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
        code = if (monoCode) code.reface() else code,
        numeric = numeric.reface(),
    )
}
