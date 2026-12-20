package ai.saniou.thread.domain.model.settings

import kotlinx.serialization.Serializable

@Serializable
enum class ThemeMode { SYSTEM, LIGHT, DARK, AMOLED }

@Serializable
enum class InterfaceDensity { COMPACT, COMFORTABLE, SPACIOUS }

@Serializable
enum class MotionMode { SYSTEM, REDUCED }

/**
 * Text family for the v2 token set. `SYSTEM` keeps the stock stacks untouched;
 * `SERIF` / `MONO` re-face every role except code/numeric tabular figures.
 *
 * `CUSTOM` means an imported `.ttf`/`.otf` registered by the platform font port;
 * [AppearancePreferences.customFontPath] is the file it points at. A host without
 * that port maps `CUSTOM` back to the stock stack instead of inventing a face.
 */
@Serializable
enum class InterfaceFont { SYSTEM, SERIF, MONO, CUSTOM }

/** Accent hue for the v2 palette; the desktop stand-in for a dynamic-color seed. */
@Serializable
enum class AccentScheme { INDIGO, TEAL, GREEN, AMBER, ROSE, VIOLET }

/**
 * Navigation chrome the workbench shell paints.
 *
 * `AUTO` is the pre-existing width rule (rail on tablet+, bottom bar on phone).
 * `RAIL` / `BOTTOM_BAR` are explicit overrides; they change where the five
 * destinations live, never the pane count, so a desktop window keeps its three
 * panes even when the reader asks for the phone chrome.
 */
@Serializable
enum class NavigationLayout { AUTO, RAIL, BOTTOM_BAR }

/** Inline emoticon size in rendered post bodies. */
@Serializable
enum class PostEmojiSize { SMALL, NORMAL, LARGE }

/** First state of a nested-tree topic: roots collapsed or expanded when it opens. */
@Serializable
enum class NestedTreeDefault { COLLAPSED, EXPANDED }

/**
 * The reader-facing preference document.
 *
 * The class name and key predate the reading/navigation rows; the row is still the
 * single `appearance_preferences_v1` object so a host that predates these fields
 * decodes it unchanged (all new values have defaults and are omitted when default).
 *
 * [navOrder] stores the stable destination ids (`home`, `channels`, …) chosen by
 * the reader. Empty means the enum's authored order. Unknown ids are dropped and
 * missing ids are appended by the shell, so a renamed destination cannot hide the
 * others. [shortcutOverrides] stores `action#slot -> chord spec`; the shell owns the
 * chord grammar. [windowOpacityPercent] is 100 for an opaque window.
 */
@Serializable
data class AppearancePreferences(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val density: InterfaceDensity = InterfaceDensity.COMFORTABLE,
    val fontScale: Float = 1f,
    val motionMode: MotionMode = MotionMode.SYSTEM,
    val readerLineHeight: Float = 1.65f,
    val readerWidthDp: Int = 760,
    /** Persisted Channels pane widths (list / topics); the reader takes the remainder. */
    val channelListWidthDp: Int = 260,
    val channelTopicWidthDp: Int = 320,
    val fontFamily: InterfaceFont = InterfaceFont.SYSTEM,
    /** Absolute path of the imported font file; null unless [fontFamily] is `CUSTOM`. */
    val customFontPath: String? = null,
    /** Display name of the imported file, shown in Settings instead of the path. */
    val customFontName: String? = null,
    val accent: AccentScheme = AccentScheme.INDIGO,
    val navLayout: NavigationLayout = NavigationLayout.AUTO,
    val navOrder: List<String> = emptyList(),
    val showPostImages: Boolean = true,
    val showPostVideo: Boolean = true,
    val showLinkPreviews: Boolean = true,
    val postEmojiSize: PostEmojiSize = PostEmojiSize.NORMAL,
    /** Insert a space between CJK and Latin/digits when a body is rendered. */
    val panguSpacing: Boolean = false,
    val nestedTreeDefault: NestedTreeDefault = NestedTreeDefault.COLLAPSED,
    /** Fetch a node's first child page as soon as it is expanded. */
    val nestedTreeAutoLoad: Boolean = true,
    val shortcutOverrides: Map<String, String> = emptyMap(),
    val windowOpacityPercent: Int = 100,
    /** Offer a link found on the clipboard; off stops the intake reading it at all. */
    val clipboardIntakeEnabled: Boolean = true,
) {
    init {
        require(fontScale in 0.85f..1.4f)
        require(readerLineHeight in 1.2f..2.2f)
        require(readerWidthDp in 520..1_080)
        require(channelListWidthDp in 200..360)
        require(channelTopicWidthDp in 240..520)
        require(navOrder.size <= 8)
        require(shortcutOverrides.size <= 64)
        require(windowOpacityPercent in 70..100)
    }

    companion object {
        const val SETTINGS_KEY = "appearance_preferences_v1"
    }
}
