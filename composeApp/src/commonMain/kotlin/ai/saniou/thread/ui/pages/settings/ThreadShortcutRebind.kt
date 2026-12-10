package ai.saniou.thread.ui.pages.settings

import ai.saniou.thread.feature.shell.WorkbenchShortcutChord
import ai.saniou.thread.feature.shell.WorkbenchShortcutEntry
import ai.saniou.thread.feature.shell.WorkbenchShortcutId
import ai.saniou.thread.feature.shell.WorkbenchShortcuts

/**
 * What one capture attempt did. The panel renders the outcome; nothing is persisted unless
 * the outcome is [Accepted], so a rejected chord can never be silently swallowed.
 */
internal sealed interface ShortcutRebind {
    /** The new map to persist. */
    data class Accepted(val overrides: Map<String, String>) : ShortcutRebind

    /** [owner] already holds this chord; the binding is refused, not overwritten. */
    data class Conflict(val owner: WorkbenchShortcutEntry) : ShortcutRebind

    /** The captured spec is not a chord this build can encode (unknown key name). */
    data object Unsupported : ShortcutRebind
}

/**
 * Applies a captured chord spec to [overrides] for one action.
 *
 * Conflict detection is delegated to [WorkbenchShortcuts.conflict], which compares against
 * the *effective* table (defaults plus overrides), so rebinding onto a default chord of a
 * different action is refused exactly like rebinding onto another override.
 */
internal fun applyShortcutRebind(
    overrides: Map<String, String>,
    actionId: WorkbenchShortcutId,
    slot: Int?,
    spec: String,
): ShortcutRebind {
    val chord: WorkbenchShortcutChord = WorkbenchShortcuts.decodeChord(spec)
        ?: return ShortcutRebind.Unsupported
    val owner = WorkbenchShortcuts.conflict(overrides, actionId, slot, chord)
    if (owner != null) return ShortcutRebind.Conflict(owner)
    return ShortcutRebind.Accepted(overrides + (WorkbenchShortcuts.overrideKey(actionId, slot) to spec))
}

/** Drops one row's override; the action falls back to its default chord. */
internal fun clearShortcutOverride(
    overrides: Map<String, String>,
    actionId: WorkbenchShortcutId,
    slot: Int? = null,
): Map<String, String> = overrides - WorkbenchShortcuts.overrideKey(actionId, slot)

/** The chords shown for [actionId] with [overrides] applied, in the action's own order. */
internal fun effectiveChords(
    overrides: Map<String, String>,
    actionId: WorkbenchShortcutId,
): List<WorkbenchShortcutChord> =
    WorkbenchShortcuts.effectiveEntries(overrides).firstOrNull { it.id == actionId }?.chords.orEmpty()

/**
 * One chord as separate keycaps, in press order: `⌘` then `K`, never the joined `⌘K`.
 *
 * The board draws each key in its own cap, and a joined label would read as one key. The
 * modifier names come from the same platform label the matcher prints, so the panel and the
 * chord that really fires cannot disagree.
 */
internal fun chordKeycaps(chord: WorkbenchShortcutChord): List<String> = buildList {
    if (chord.primaryModifier) add(ai.saniou.coreui.components.platform.threadPrimaryModifierLabel())
    if (chord.alt) add("Alt")
    if (chord.shift) add("⇧")
    add(WorkbenchShortcuts.keyLabel(chord.key))
}

/** True when this row no longer uses its default chord, i.e. 重置 has something to undo. */
internal fun isRebound(overrides: Map<String, String>, actionId: WorkbenchShortcutId): Boolean =
    overrides.containsKey(WorkbenchShortcuts.overrideKey(actionId, null)) ||
        overrides.keys.any { it.startsWith("${actionId.stableId}#") }
