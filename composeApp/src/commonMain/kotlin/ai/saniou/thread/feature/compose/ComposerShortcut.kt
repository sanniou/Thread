package ai.saniou.thread.feature.compose

import androidx.compose.ui.input.key.Key

/**
 * One composer chord: the tool it aliases, plus the heading level for `Ctrl/Cmd+Alt+1..4`.
 *
 * A value type instead of an enum so the level rides along without inventing a second
 * "heading" tool — the registry stays the only tool list.
 */
internal data class ComposerShortcut(
    val tool: ComposerTool,
    val headingLevel: Int? = null,
)

/**
 * Ctrl/⌘ shortcuts the Markdown toolbar honours (CFluxDo's editor shortcuts).
 *
 * Every chord is an alias onto [ComposerTool] — the same registry the rail and the palette
 * read — never a private formatting path:
 * - `Ctrl/Cmd+B/I/E/K/Q`, `Shift+X/D`: the historical rich-text chords;
 * - `Ctrl/Cmd+Shift+7/8/9`: 无序列表 / 有序列表 / 引用 (`CFluxDo`'s list/quote chords);
 * - `Ctrl/Cmd+Alt+1..4`: 标题 1–4, carried as [ComposerShortcut.headingLevel].
 */
internal fun composerShortcut(
    key: Key,
    command: Boolean,
    shift: Boolean,
    alt: Boolean = false,
): ComposerShortcut? {
    if (!command) return null
    if (alt) {
        return when (key) {
            Key.One -> ComposerShortcut(ComposerTool.Heading, headingLevel = 1)
            Key.Two -> ComposerShortcut(ComposerTool.Heading, headingLevel = 2)
            Key.Three -> ComposerShortcut(ComposerTool.Heading, headingLevel = 3)
            Key.Four -> ComposerShortcut(ComposerTool.Heading, headingLevel = 4)
            else -> null
        }
    }
    if (shift) {
        return when (key) {
            Key.X -> ComposerShortcut(ComposerTool.Strike)
            Key.D -> ComposerShortcut(ComposerTool.Details)
            Key.Seven -> ComposerShortcut(ComposerTool.BulletList)
            Key.Eight -> ComposerShortcut(ComposerTool.OrderedList)
            Key.Nine -> ComposerShortcut(ComposerTool.Quote)
            else -> null
        }
    }
    return when (key) {
        Key.B -> ComposerShortcut(ComposerTool.Bold)
        Key.I -> ComposerShortcut(ComposerTool.Italic)
        Key.E -> ComposerShortcut(ComposerTool.InlineCode)
        Key.K -> ComposerShortcut(ComposerTool.Link)
        Key.Q -> ComposerShortcut(ComposerTool.Quote)
        else -> null
    }
}
