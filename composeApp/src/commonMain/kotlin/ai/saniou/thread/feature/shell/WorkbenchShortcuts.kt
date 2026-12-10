package ai.saniou.thread.feature.shell

import ai.saniou.coreui.components.platform.threadPrimaryModifierLabel
import androidx.compose.runtime.Immutable
import androidx.compose.ui.input.key.Key

/**
 * The shell's global shortcut registry — the one place a binding is declared.
 *
 * [WorkbenchShell.handleWorkbenchKey] resolves a key event through
 * [WorkbenchShortcuts.resolve] and then performs the action, so a chord that is
 * not in this table is not handled, and a chord that is listed here is. The
 * Settings -> 关于 shortcut sheet renders [WorkbenchShortcuts.entries] verbatim:
 * it cannot advertise a binding the shell does not register.
 *
 * Scope is `Global` only: the feed's multi-select keys, the composer's
 * `⌘/Ctrl+Enter` and the inbox/sheet Esc handlers belong to their pages and are
 * deliberately not listed here (they only work while that page has focus).
 */
@Immutable
data class WorkbenchShortcutChord(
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
            append(WorkbenchShortcuts.keyLabel(key))
        }

    /**
     * Stable persistence form: `none+K`, `pm+One`, `alt+Slash`, `pm+shift+Backslash`.
     * The key is a name from [WorkbenchShortcuts.supportedKeys], never a raw
     * platform key code, so a backup restored on another OS still maps to the same
     * physical key. `shiftAgnostic` is a matching detail, not a user choice, and is
     * not encoded.
     */
    fun encode(): String = WorkbenchShortcuts.encode(this)
}

/** Grouping used by the help sheet; the registry is the only place it is declared. */
enum class WorkbenchShortcutCategory(val label: String) {
    Navigation("导航"),
    Overlay("浮层与搜索"),
    Chrome("界面框架"),
}

/** One advertised action: a stable id, its group, the chords that trigger it, and its wording. */
@Immutable
data class WorkbenchShortcutEntry(
    val id: WorkbenchShortcutId,
    val category: WorkbenchShortcutCategory,
    val action: String,
    val chords: List<WorkbenchShortcutChord>,
) {
    /** Every chord of this entry, joined for the help sheet's key column. */
    val keysLabel: String
        get() = chords.joinToString(" / ") { it.label }
}

enum class WorkbenchShortcutId(val stableId: String) {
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
    NewTopic("new-topic"),
    QuickPanel("quick-panel"),
    PaneFocus("pane-focus"),
    NewWindow("new-window"),
}

/** A resolved chord: which action, and for [WorkbenchShortcutId.Destination] which slot. */
@Immutable
data class WorkbenchShortcutMatch(
    val id: WorkbenchShortcutId,
    /** `0..4` for `primaryDestinations[ordinal]`; `null` for every other action. */
    val destinationOrdinal: Int? = null,
)

/**
 * The catalogue plus the matcher the shell uses. Order is the reading order of the
 * help sheet: navigation, overlays, then chrome toggles.
 */
object WorkbenchShortcuts {

    val entries: List<WorkbenchShortcutEntry> = listOf(
        WorkbenchShortcutEntry(
            id = WorkbenchShortcutId.Destination,
            category = WorkbenchShortcutCategory.Navigation,
            action = "切换目的地（按当前导航顺序）",
            chords = listOf(
                WorkbenchShortcutChord(Key.One, primaryModifier = true),
                WorkbenchShortcutChord(Key.Two, primaryModifier = true),
                WorkbenchShortcutChord(Key.Three, primaryModifier = true),
                WorkbenchShortcutChord(Key.Four, primaryModifier = true),
                WorkbenchShortcutChord(Key.Five, primaryModifier = true),
            ),
        ),
        WorkbenchShortcutEntry(
            id = WorkbenchShortcutId.ListOnly,
            category = WorkbenchShortcutCategory.Navigation,
            action = "仅显示列表（收起阅读窗格）",
            chords = listOf(WorkbenchShortcutChord(Key.One, alt = true)),
        ),
        WorkbenchShortcutEntry(
            id = WorkbenchShortcutId.ReadingPane,
            category = WorkbenchShortcutCategory.Navigation,
            action = "显示列表与阅读窗格",
            chords = listOf(WorkbenchShortcutChord(Key.Two, alt = true)),
        ),
        WorkbenchShortcutEntry(
            id = WorkbenchShortcutId.PaneFocus,
            category = WorkbenchShortcutCategory.Navigation,
            action = "切换窗格焦点（列表 / 阅读）",
            // Exact, like `/`: a backtick in a text field is a character, and the
            // shell stands down for an unmodified chord while a field has focus.
            chords = listOf(WorkbenchShortcutChord(Key.Grave)),
        ),
        WorkbenchShortcutEntry(
            id = WorkbenchShortcutId.NewTopic,
            category = WorkbenchShortcutCategory.Navigation,
            action = "发帖",
            chords = listOf(WorkbenchShortcutChord(Key.N, primaryModifier = true)),
        ),
        WorkbenchShortcutEntry(
            id = WorkbenchShortcutId.QuickPanel,
            category = WorkbenchShortcutCategory.Overlay,
            action = "通知快捷面板",
            chords = listOf(
                WorkbenchShortcutChord(Key.N, primaryModifier = true, shift = true),
            ),
        ),
        WorkbenchShortcutEntry(
            id = WorkbenchShortcutId.Palette,
            category = WorkbenchShortcutCategory.Overlay,
            action = "命令面板",
            chords = listOf(WorkbenchShortcutChord(Key.K, primaryModifier = true)),
        ),
        WorkbenchShortcutEntry(
            id = WorkbenchShortcutId.Search,
            category = WorkbenchShortcutCategory.Overlay,
            action = "搜索当前范围",
            // Exact: `⇧/` is the help chord below, so `/` must not stay shift-agnostic.
            chords = listOf(WorkbenchShortcutChord(Key.Slash)),
        ),
        WorkbenchShortcutEntry(
            id = WorkbenchShortcutId.Help,
            category = WorkbenchShortcutCategory.Overlay,
            action = "快捷键参考（?）",
            chords = listOf(WorkbenchShortcutChord(Key.Slash, shift = true)),
        ),
        WorkbenchShortcutEntry(
            id = WorkbenchShortcutId.Settings,
            category = WorkbenchShortcutCategory.Navigation,
            action = "设置",
            chords = listOf(WorkbenchShortcutChord(Key.Comma, primaryModifier = true)),
        ),
        WorkbenchShortcutEntry(
            id = WorkbenchShortcutId.NewWindow,
            category = WorkbenchShortcutCategory.Chrome,
            action = "新建窗口",
            // The desktop tab equivalent: the product window is one workspace, so ⌘T opens a
            // second one instead of inventing an in-window tab strip the shell never had.
            // A host without a window port (phone targets, previews) leaves it unhandled.
            chords = listOf(WorkbenchShortcutChord(Key.T, primaryModifier = true)),
        ),
        WorkbenchShortcutEntry(
            id = WorkbenchShortcutId.Back,
            category = WorkbenchShortcutCategory.Navigation,
            action = "返回上一级",
            chords = listOf(
                WorkbenchShortcutChord(Key.Escape, shiftAgnostic = true),
                // The browser/Android hardware back key is registered too.
                WorkbenchShortcutChord(Key.Back, shiftAgnostic = true),
            ),
        ),
        WorkbenchShortcutEntry(
            id = WorkbenchShortcutId.Refresh,
            category = WorkbenchShortcutCategory.Chrome,
            action = "刷新当前界面",
            chords = listOf(
                WorkbenchShortcutChord(Key.F5, shiftAgnostic = true),
                WorkbenchShortcutChord(Key.R, primaryModifier = true),
            ),
        ),
        WorkbenchShortcutEntry(
            id = WorkbenchShortcutId.ToggleRail,
            category = WorkbenchShortcutCategory.Chrome,
            action = "展开 / 收起导航栏",
            chords = listOf(WorkbenchShortcutChord(Key.Backslash, primaryModifier = true)),
        ),
        WorkbenchShortcutEntry(
            id = WorkbenchShortcutId.ToggleSourceColumn,
            category = WorkbenchShortcutCategory.Chrome,
            action = "显示 / 隐藏来源栏",
            chords = listOf(
                WorkbenchShortcutChord(Key.Backslash, primaryModifier = true, shift = true),
            ),
        ),
    )

    /**
     * The exact matcher [ai.saniou.thread.feature.shell.WorkbenchShell] dispatches on.
     *
     * `command` is the shell's own `isCtrlPressed || isMetaPressed`, so the table and
     * the handler agree on macOS and elsewhere. A shift-modified chord only matches
     * when shift is held, and the unshifted [`ToggleRail`] and [`Search`] chords
     * deliberately do not match while shift is down: `⌘⇧\` is the source column and
     * `⇧/` is the help sheet.
     *
     * [overrides] is the persisted `action#slot -> chord` map from
     * [ai.saniou.thread.domain.model.settings.AppearancePreferences]. It is consulted
     * here, in the one matcher, so a rebound chord is handled by the shell and the
     * help sheet shows the same binding.
     */
    fun resolve(
        key: Key,
        command: Boolean,
        shift: Boolean,
        alt: Boolean = false,
        overrides: Map<String, String> = emptyMap(),
    ): WorkbenchShortcutMatch? {
        val effective = effectiveEntries(overrides)
        // Exact chords first, so `⌘⇧\` resolves to the source column and not to the
        // shift-agnostic rail chord, and `⇧/` (?) resolves to Help instead of `/`.
        // Only then do the Shift-agnostic ones apply.
        exactMatch(effective, key, command, shift, alt)?.let { return it }
        return shiftAgnosticMatch(effective, key)
    }

    /**
     * The entries with the reader's overrides applied.
     *
     * A whole-action override (`home`, `palette`, …) replaces every chord of that
     * action; a slot override (`destination#0`) replaces one destination slot so the
     * other four stay reachable. An unparseable override is ignored -- a corrupted
     * preference must fall back to the default chord, not disable the action.
     */
    fun effectiveEntries(
        overrides: Map<String, String> = emptyMap(),
    ): List<WorkbenchShortcutEntry> {
        if (overrides.isEmpty()) return entries
        return entries.map { entry ->
            val whole = overrides[entry.id.stableId]?.let(::decodeChord)
            when {
                whole != null -> entry.copy(chords = listOf(whole))
                entry.id == WorkbenchShortcutId.Destination -> entry.copy(
                    chords = entry.chords.mapIndexed { index, chord ->
                        overrides["${entry.id.stableId}#$index"]?.let(::decodeChord) ?: chord
                    },
                )
                else -> entry
            }
        }
    }

    /**
     * The entry that already owns [candidate], or null when the binding is free.
     *
     * [actionId] and [slot] name the row being rebound, so the action's own current
     * chord does not count as a conflict with itself (its other slots still do).
     * Rebinding to a chord used by another action is rejected, never saved twice.
     */
    fun conflict(
        overrides: Map<String, String>,
        actionId: WorkbenchShortcutId,
        slot: Int?,
        candidate: WorkbenchShortcutChord,
    ): WorkbenchShortcutEntry? {
        val key = overrideKey(actionId, slot)
        val effective = effectiveEntries(overrides + (key to candidate.encode()))
        return effective.firstOrNull { entry ->
            entry.chords.withIndex().any { (index, chord) ->
                val ownRow = entry.id == actionId && (slot == null || index == slot)
                !ownRow && sameChord(chord, candidate)
            }
        }
    }

    /** Storage key for one rebind row: a slot for Destination, otherwise the action. */
    fun overrideKey(actionId: WorkbenchShortcutId, slot: Int?): String =
        if (actionId == WorkbenchShortcutId.Destination && slot != null) {
            "${actionId.stableId}#$slot"
        } else {
            actionId.stableId
        }

    fun encode(chord: WorkbenchShortcutChord): String {
        val name = keyName(chord.key) ?: return ""
        val modifiers = buildList {
            if (chord.primaryModifier) add("pm")
            if (chord.alt) add("alt")
            if (chord.shift) add("shift")
        }
        val prefix = modifiers.ifEmpty { listOf("none") }.joinToString("+")
        return "$prefix+$name"
    }

    fun decodeChord(spec: String): WorkbenchShortcutChord? {
        val prefix = spec.substringBeforeLast('+', missingDelimiterValue = "")
        val name = spec.substringAfterLast('+', missingDelimiterValue = "")
        if (prefix.isEmpty() || name.isEmpty()) return null
        val key = keyByName[name] ?: return null
        val mods = prefix.split('+').toSet()
        if (mods.any { it !in setOf("none", "pm", "alt", "shift") }) return null
        return WorkbenchShortcutChord(
            key = key,
            primaryModifier = "pm" in mods,
            shift = "shift" in mods,
            alt = "alt" in mods,
        )
    }

    /** Keys the capture sheet accepts and [encode] can persist by name. */
    val supportedKeys: List<Key> = keyNames.map { it.first }

    private fun exactMatch(
        entries: List<WorkbenchShortcutEntry>,
        key: Key,
        command: Boolean,
        shift: Boolean,
        alt: Boolean,
    ): WorkbenchShortcutMatch? =
        findMatch(entries) { chord, _ ->
            chord.key == key &&
                chord.primaryModifier == command &&
                chord.shift == shift &&
                chord.alt == alt
        }

    private fun shiftAgnosticMatch(
        entries: List<WorkbenchShortcutEntry>,
        key: Key,
    ): WorkbenchShortcutMatch? =
        findMatch(entries) { chord, _ ->
            // These chords have always fired regardless of any modifier (Esc, F5 and the
            // hardware Back key). Only Shift changed meaning for `\` and `/`.
            chord.shiftAgnostic && chord.key == key
        }

    private fun findMatch(
        entries: List<WorkbenchShortcutEntry>,
        predicate: (chord: WorkbenchShortcutChord, index: Int) -> Boolean,
    ): WorkbenchShortcutMatch? {
        entries.forEach { entry ->
            entry.chords.forEachIndexed { index, chord ->
                if (predicate(chord, index)) {
                    return WorkbenchShortcutMatch(
                        id = entry.id,
                        destinationOrdinal = if (entry.id == WorkbenchShortcutId.Destination) {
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

    private fun sameChord(a: WorkbenchShortcutChord, b: WorkbenchShortcutChord): Boolean =
        a.key == b.key &&
            a.primaryModifier == b.primaryModifier &&
            a.alt == b.alt &&
            a.shift == b.shift

    /** Human label for one key, matching [chord][WorkbenchShortcutChord]. */
    fun keyLabel(key: Key): String = when (key) {
        Key.Back -> "返回键"
        else -> keyName(key) ?: key.toString().substringAfterLast('.')
    }

    private val keyByName: Map<String, Key> = keyNames.associate { (key, name) -> name to key }

    private fun keyName(key: Key): String? = keyNames.firstOrNull { it.first == key }?.second
}

/**
 * The persistable key vocabulary. Names, not platform key codes: the same spec
 * resolves to the same physical key on macOS, Windows and Linux.
 */
private val keyNames: List<Pair<Key, String>> = buildList {
    add(Key.Zero to "0")
    add(Key.One to "1")
    add(Key.Two to "2")
    add(Key.Three to "3")
    add(Key.Four to "4")
    add(Key.Five to "5")
    add(Key.Six to "6")
    add(Key.Seven to "7")
    add(Key.Eight to "8")
    add(Key.Nine to "9")
    listOf(
        Key.A to "A", Key.B to "B", Key.C to "C", Key.D to "D", Key.E to "E",
        Key.F to "F", Key.G to "G", Key.H to "H", Key.I to "I", Key.J to "J",
        Key.K to "K", Key.L to "L", Key.M to "M", Key.N to "N", Key.O to "O",
        Key.P to "P", Key.Q to "Q", Key.R to "R", Key.S to "S", Key.T to "T",
        Key.U to "U", Key.V to "V", Key.W to "W", Key.X to "X", Key.Y to "Y",
        Key.Z to "Z",
    ).forEach { add(it) }
    listOf(
        Key.Comma to ",", Key.Period to ".", Key.Slash to "/", Key.Backslash to "\\",
        Key.Minus to "-", Key.Equals to "=", Key.LeftBracket to "[",
        Key.RightBracket to "]", Key.Semicolon to ";", Key.Apostrophe to "'",
        Key.Grave to "`", Key.Spacebar to "Space", Key.Tab to "Tab",
        Key.Escape to "Esc", Key.Delete to "Del", Key.Backspace to "Backspace",
        Key.MoveHome to "Home", Key.MoveEnd to "End",
        Key.PageUp to "PageUp", Key.PageDown to "PageDown",
        Key.DirectionUp to "Up", Key.DirectionDown to "Down",
        Key.DirectionLeft to "Left", Key.DirectionRight to "Right",
        // The hardware/media back key is a default chord; it stays decodable even
        // though the capture sheet will rarely see it on desktop.
        Key.Back to "Back",
    ).forEach { add(it) }
    listOf(
        Key.F1 to "F1", Key.F2 to "F2", Key.F3 to "F3", Key.F4 to "F4",
        Key.F5 to "F5", Key.F6 to "F6", Key.F7 to "F7", Key.F8 to "F8",
        Key.F9 to "F9", Key.F10 to "F10", Key.F11 to "F11", Key.F12 to "F12",
    ).forEach { add(it) }
}
