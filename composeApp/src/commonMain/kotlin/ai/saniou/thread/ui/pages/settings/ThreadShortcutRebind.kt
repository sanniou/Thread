package ai.saniou.thread.ui.pages.settings

import ai.saniou.thread.domain.repository.AppearanceRepository
import ai.saniou.thread.feature.shell.WorkbenchShortcutChord
import ai.saniou.thread.feature.shell.WorkbenchShortcutEntry
import ai.saniou.thread.feature.shell.WorkbenchShortcutId
import ai.saniou.thread.feature.shell.WorkbenchShortcuts
import kotlinx.coroutines.flow.first

/**
 * What one capture attempt did. The panel renders the outcome; nothing is persisted unless
 * the outcome is [Accepted], so a rejected chord can never be silently swallowed.
 */
internal sealed interface ShortcutRebind {
    /** The new map to persist. */
    data class Accepted(val overrides: Map<String, String>) : ShortcutRebind

    /**
     * [owner] already holds this chord; the binding is refused, not overwritten.
     * [ownerSlot] is the destination slot that holds it, so the notice can name the row
     * the reader can actually see instead of the whole action.
     */
    data class Conflict(
        val owner: WorkbenchShortcutEntry,
        val ownerSlot: Int? = null,
    ) : ShortcutRebind

    /** The captured spec is not a chord this build can encode (unknown key name). */
    data object Unsupported : ShortcutRebind
}

/**
 * Applies a captured chord spec to [overrides] for one action.
 *
 * Conflict detection is delegated to [WorkbenchShortcuts.conflict], which compares against
 * the *effective* table (defaults plus overrides), so rebinding onto a default chord of a
 * different action is refused exactly like rebinding onto another override. A destination
 * row passes its own [slot], so ⌘1–⌘5 keep their five separate bindings and a conflict with
 * a sibling slot is reported as that slot.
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
    if (owner != null) {
        // A destination row may itself hold the candidate in the slot being rebound; the
        // sibling that really owns it is the first *other* slot with the same chord.
        val encoded = chord.encode()
        val ownerSlot = owner.chords.withIndex().firstOrNull { (index, existing) ->
            existing.encode() == encoded &&
                !(owner.id == actionId && index == slot)
        }?.index?.takeIf { owner.id == WorkbenchShortcutId.Destination }
        return ShortcutRebind.Conflict(owner, ownerSlot)
    }
    return ShortcutRebind.Accepted(overrides + (WorkbenchShortcuts.overrideKey(actionId, slot) to spec))
}

/**
 * Re-reads the repository, applies the rebind to the *latest* map and saves only if it is
 * accepted.
 *
 * The settings panel renders a `collectAsState` snapshot; two captures can complete before
 * that snapshot recomposes. Reading here means the second write starts from the first
 * write's map instead of the stale snapshot, so both bindings survive.
 */
internal suspend fun rebindShortcutAndSave(
    repository: AppearanceRepository,
    actionId: WorkbenchShortcutId,
    slot: Int?,
    spec: String,
): ShortcutRebind {
    val latest = repository.observe().first()
    return when (val result = applyShortcutRebind(latest.shortcutOverrides, actionId, slot, spec)) {
        is ShortcutRebind.Accepted -> {
            repository.save(latest.copy(shortcutOverrides = result.overrides))
            result
        }

        else -> result
    }
}

/** Re-reads the repository and drops one row's override from the latest map. */
internal suspend fun resetShortcutAndSave(
    repository: AppearanceRepository,
    actionId: WorkbenchShortcutId,
    slot: Int?,
): Map<String, String> {
    val latest = repository.observe().first()
    val next = clearShortcutOverride(latest.shortcutOverrides, actionId, slot)
    repository.save(latest.copy(shortcutOverrides = next))
    return next
}

/** Drops one row's override; the action falls back to its default chord. */
internal fun clearShortcutOverride(
    overrides: Map<String, String>,
    actionId: WorkbenchShortcutId,
    slot: Int? = null,
): Map<String, String> = overrides - WorkbenchShortcuts.overrideKey(actionId, slot)

/**
 * The chords shown for one table row with [overrides] applied.
 *
 * A destination row names one [slot]; every other action has no slot and shows the whole
 * action. Slot-aware lookup is what keeps ⌘3's row printing ⌘3 after ⌘1 was rebound.
 */
internal fun effectiveChords(
    overrides: Map<String, String>,
    actionId: WorkbenchShortcutId,
    slot: Int? = null,
): List<WorkbenchShortcutChord> {
    val entry = WorkbenchShortcuts.effectiveEntries(overrides).firstOrNull { it.id == actionId }
        ?: return emptyList()
    if (slot == null) return entry.chords
    return listOfNotNull(entry.chords.getOrNull(slot))
}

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
internal fun isRebound(
    overrides: Map<String, String>,
    actionId: WorkbenchShortcutId,
    slot: Int? = null,
): Boolean {
    if (slot != null) {
        return overrides.containsKey(WorkbenchShortcuts.overrideKey(actionId, slot))
    }
    return overrides.containsKey(WorkbenchShortcuts.overrideKey(actionId, null)) ||
        overrides.keys.any { it.startsWith("${actionId.stableId}#") }
}
