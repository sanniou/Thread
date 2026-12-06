package ai.saniou.thread.v2.shell

import ai.saniou.coreui.v2.platform.threadPrimaryModifierLabel
import androidx.compose.runtime.Immutable
import androidx.compose.ui.input.key.Key

/**
 * The shell's global shortcut registry — the one place a binding is declared.
 *
 * [WorkbenchShell.handleWorkbenchKey] resolves a key event through
 * [WorkbenchShortcutsV2.resolve] and then performs the action, so a chord that is
 * not in this table is not handled, and a chord that is listed here is. The
 * Settings -> 关于 shortcut sheet renders [WorkbenchShortcutsV2.entries] verbatim:
 * it cannot advertise a binding the shell does not register.
 *
 * Scope is `Global` only: the feed's multi-select keys, the composer's
 * `⌘/Ctrl+Enter` and the inbox/sheet Esc handlers belong to their pages and are
 * deliberately not listed here (they only work while that page has focus).
 */
@Immutable
data class WorkbenchShortcutChordV2(
    val key: Key,
    /** The platform primary modifier: `⌘` on macOS, `Ctrl` elsewhere. */
    val primaryModifier: Boolean = false,
    val shift: Boolean = false,
    /** `Alt` on every platform; used by the pane-switch chords. */
    val alt: Boolean = false,
    /**
     * True for chords the shell has always matched regardless of Shift (Esc, F5,
     * the hardware Back key). The unshifted ToggleRail chord is *not*
     * shift-agnostic, otherwise it would swallow `⌘⇧\` (ToggleSourceColumn).
     * `/` is exact too: `⇧/` is the help chord.
     */
    val shiftAgnostic: Boolean = false,
) {
    /** Display label built from the same modifier the shell matches on. */
    val label: String
        get() = buildString {
            if (primaryModifier) append(threadPrimaryModifierLabel())
            if (alt) append("Alt+")
            if (shift) append('⇧')
            append(WorkbenchShortcutsV2.keyLabel(key))
        }
}

/** Grouping used by the help sheet; the registry is the only place it is declared. */
enum class WorkbenchShortcutCategoryV2(val label: String) {
    Navigation("导航"),
    Overlay("浮层与搜索"),
    Chrome("界面框架"),
}

/** One advertised action: a stable id, its group, the chords that trigger it, and its wording. */
@Immutable
data class WorkbenchShortcutEntryV2(
    val id: WorkbenchShortcutIdV2,
    val category: WorkbenchShortcutCategoryV2,
    val action: String,
    val chords: List<WorkbenchShortcutChordV2>,
) {
    /** Every chord of this entry, joined for the help sheet's key column. */
    val keysLabel: String
        get() = chords.joinToString(" / ") { it.label }
}

enum class WorkbenchShortcutIdV2(val stableId: String) {
    Palette("palette"),
    Search("search"),
    Settings("settings"),
    Back("back"),
    Refresh("refresh"),
    ToggleRail("rail"),
    ToggleSourceColumn("source-column"),
    Destination("destination"),
    ListOnly("list-only"),
    ReadingPane("reading-pane"),
    Help("help"),
}

/** A resolved chord: which action, and for [WorkbenchShortcutIdV2.Destination] which slot. */
@Immutable
data class WorkbenchShortcutMatchV2(
    val id: WorkbenchShortcutIdV2,
    /** `0..4` for `primaryDestinations[ordinal]`; `null` for every other action. */
    val destinationOrdinal: Int? = null,
)

/**
 * The catalogue plus the matcher the shell uses. Order is the reading order of the
 * help sheet: navigation, overlays, then chrome toggles.
 */
object WorkbenchShortcutsV2 {

    val entries: List<WorkbenchShortcutEntryV2> = listOf(
        WorkbenchShortcutEntryV2(
            id = WorkbenchShortcutIdV2.Destination,
            category = WorkbenchShortcutCategoryV2.Navigation,
            action = "切换目的地（工作台 / 板块 / 动态 / 资料库 / 收件箱）",
            chords = listOf(
                WorkbenchShortcutChordV2(Key.One, primaryModifier = true),
                WorkbenchShortcutChordV2(Key.Two, primaryModifier = true),
                WorkbenchShortcutChordV2(Key.Three, primaryModifier = true),
                WorkbenchShortcutChordV2(Key.Four, primaryModifier = true),
                WorkbenchShortcutChordV2(Key.Five, primaryModifier = true),
            ),
        ),
        WorkbenchShortcutEntryV2(
            id = WorkbenchShortcutIdV2.ListOnly,
            category = WorkbenchShortcutCategoryV2.Navigation,
            action = "仅显示列表（收起阅读窗格）",
            chords = listOf(WorkbenchShortcutChordV2(Key.One, alt = true)),
        ),
        WorkbenchShortcutEntryV2(
            id = WorkbenchShortcutIdV2.ReadingPane,
            category = WorkbenchShortcutCategoryV2.Navigation,
            action = "显示列表与阅读窗格",
            chords = listOf(WorkbenchShortcutChordV2(Key.Two, alt = true)),
        ),
        WorkbenchShortcutEntryV2(
            id = WorkbenchShortcutIdV2.Palette,
            category = WorkbenchShortcutCategoryV2.Overlay,
            action = "命令面板",
            chords = listOf(WorkbenchShortcutChordV2(Key.K, primaryModifier = true)),
        ),
        WorkbenchShortcutEntryV2(
            id = WorkbenchShortcutIdV2.Search,
            category = WorkbenchShortcutCategoryV2.Overlay,
            action = "搜索当前范围",
            // Exact: `⇧/` is the help chord below, so `/` must not stay shift-agnostic.
            chords = listOf(WorkbenchShortcutChordV2(Key.Slash)),
        ),
        WorkbenchShortcutEntryV2(
            id = WorkbenchShortcutIdV2.Help,
            category = WorkbenchShortcutCategoryV2.Overlay,
            action = "快捷键参考（?）",
            chords = listOf(WorkbenchShortcutChordV2(Key.Slash, shift = true)),
        ),
        WorkbenchShortcutEntryV2(
            id = WorkbenchShortcutIdV2.Settings,
            category = WorkbenchShortcutCategoryV2.Navigation,
            action = "设置",
            chords = listOf(WorkbenchShortcutChordV2(Key.Comma, primaryModifier = true)),
        ),
        WorkbenchShortcutEntryV2(
            id = WorkbenchShortcutIdV2.Back,
            category = WorkbenchShortcutCategoryV2.Navigation,
            action = "返回上一级",
            chords = listOf(
                WorkbenchShortcutChordV2(Key.Escape, shiftAgnostic = true),
                // The browser/Android hardware back key is registered too.
                WorkbenchShortcutChordV2(Key.Back, shiftAgnostic = true),
            ),
        ),
        WorkbenchShortcutEntryV2(
            id = WorkbenchShortcutIdV2.Refresh,
            category = WorkbenchShortcutCategoryV2.Chrome,
            action = "刷新当前界面",
            chords = listOf(
                WorkbenchShortcutChordV2(Key.F5, shiftAgnostic = true),
                WorkbenchShortcutChordV2(Key.R, primaryModifier = true),
            ),
        ),
        WorkbenchShortcutEntryV2(
            id = WorkbenchShortcutIdV2.ToggleRail,
            category = WorkbenchShortcutCategoryV2.Chrome,
            action = "展开 / 收起导航栏",
            chords = listOf(WorkbenchShortcutChordV2(Key.Backslash, primaryModifier = true)),
        ),
        WorkbenchShortcutEntryV2(
            id = WorkbenchShortcutIdV2.ToggleSourceColumn,
            category = WorkbenchShortcutCategoryV2.Chrome,
            action = "显示 / 隐藏来源栏",
            chords = listOf(
                WorkbenchShortcutChordV2(Key.Backslash, primaryModifier = true, shift = true),
            ),
        ),
    )

    /**
     * The exact matcher [ai.saniou.thread.v2.shell.WorkbenchShell] dispatches on.
     *
     * `command` is the shell's own `isCtrlPressed || isMetaPressed`, so the table and
     * the handler agree on macOS and elsewhere. A shift-modified chord only matches
     * when shift is held, and the unshifted [`ToggleRail`] and [`Search`] chords
     * deliberately do not match while shift is down: `⌘⇧\` is the source column and
     * `⇧/` is the help sheet.
     */
    fun resolve(
        key: Key,
        command: Boolean,
        shift: Boolean,
        alt: Boolean = false,
    ): WorkbenchShortcutMatchV2? {
        // Exact chords first, so `⌘⇧\` resolves to the source column and not to the
        // shift-agnostic rail chord, and `⇧/` (?) resolves to Help instead of `/`.
        // Only then do the Shift-agnostic ones apply.
        exactMatch(key, command, shift, alt)?.let { return it }
        return shiftAgnosticMatch(key)
    }

    private fun exactMatch(
        key: Key,
        command: Boolean,
        shift: Boolean,
        alt: Boolean,
    ): WorkbenchShortcutMatchV2? =
        findMatch { chord, _ ->
            chord.key == key &&
                chord.primaryModifier == command &&
                chord.shift == shift &&
                chord.alt == alt
        }

    private fun shiftAgnosticMatch(key: Key): WorkbenchShortcutMatchV2? =
        findMatch { chord, _ ->
            // These chords have always fired regardless of any modifier (Esc, F5 and the
            // hardware Back key). Only Shift changed meaning for `\` and `/`.
            chord.shiftAgnostic && chord.key == key
        }

    private fun findMatch(
        predicate: (chord: WorkbenchShortcutChordV2, index: Int) -> Boolean,
    ): WorkbenchShortcutMatchV2? {
        entries.forEach { entry ->
            entry.chords.forEachIndexed { index, chord ->
                if (predicate(chord, index)) {
                    return WorkbenchShortcutMatchV2(
                        id = entry.id,
                        destinationOrdinal = if (entry.id == WorkbenchShortcutIdV2.Destination) {
                            index
                        } else {
                            null
                        },
                    )
                }
            }
        }
        return null
    }

    /** Human label for one key, matching [chord][WorkbenchShortcutChordV2]. */
    fun keyLabel(key: Key): String = when (key) {
        Key.One -> "1"
        Key.Two -> "2"
        Key.Three -> "3"
        Key.Four -> "4"
        Key.Five -> "5"
        Key.Six -> "6"
        Key.Seven -> "7"
        Key.Eight -> "8"
        Key.Nine -> "9"
        Key.Comma -> ","
        Key.Backslash -> "\\"
        Key.Slash -> "/"
        Key.Escape -> "Esc"
        Key.Back -> "返回键"
        else -> key.toString().substringAfterLast('.')
    }
}
