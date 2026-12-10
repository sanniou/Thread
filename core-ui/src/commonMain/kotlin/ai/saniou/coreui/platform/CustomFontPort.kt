package ai.saniou.coreui.platform

import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.text.font.FontFamily

/** One imported font file the platform accepted. */
data class CustomFontChoice(
    /** Absolute path the preference document persists. */
    val path: String,
    /** File name without directories; the UI shows this, not the path. */
    val displayName: String,
)

/**
 * Platform boundary for a user-imported `.ttf`/`.otf`.
 *
 * The common theme cannot touch the filesystem; a desktop host implements this so
 * `Font(file)` can be registered. Implementations must **validate before accepting**:
 * [pick] returns a failure (not a path) when the file is missing, unreadable or not a
 * font Compose can rasterize, and [resolve] returns `null` for a stored path that no
 * longer loads. A remembered path that cannot load falls back to the stock stack in
 * [ai.saniou.coreui.components.theme.ThreadThemeStyle], never to a blank or broken face.
 */
interface CustomFontPort {
    /** `false` hides the import/reset actions entirely. */
    fun isSupported(): Boolean

    /** Opens a real file picker; null means the user cancelled. */
    suspend fun pick(): Result<CustomFontChoice?>

    /** Registers [path] again (startup, theme reinstall); null when it cannot be loaded. */
    fun resolve(path: String): FontFamily?
}

/**
 * The platform font port, or null on targets that cannot register a local file.
 *
 * Reading it in the settings panel keeps the import action honest: no port means no
 * button rather than a dialog that could never load a face.
 */
val LocalCustomFontPort = staticCompositionLocalOf<CustomFontPort?> { null }
