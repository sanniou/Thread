package ai.saniou.thread.feature.settings

import androidx.compose.runtime.Immutable

/**
 * Settings -> 关于 -> 实验性: hidden switches behind seven taps on the version row.
 *
 * The audit rule for this row is that a tap counter is only honest when it unlocks
 * at least one flag that really changes something. Both flags below are consumed by
 * the Settings page itself ([SettingsPage]):
 *
 * - [forceSplitIndex] keeps the index pane beside the detail pane below the 720dp
 *   breakpoint, so a narrow window can still jump between sections without the back
 *   row;
 * - [verboseFeedback] appends the confirmed revision to the save banner.
 *
 * The unlock and both flags persist as raw Boolean rows so a restart keeps them.
 */
@Immutable
data class SettingsExperimentalPreferences(
    val unlocked: Boolean = false,
    val forceSplitIndex: Boolean = false,
    val verboseFeedback: Boolean = false,
) {
    companion object {
        const val UNLOCKED_KEY: String = "settings_experimental_unlocked_v1"
        const val FORCE_SPLIT_KEY: String = "settings_experimental_force_split_v1"
        const val VERBOSE_FEEDBACK_KEY: String = "settings_experimental_verbose_feedback_v1"
    }
}

/** Page slice: tap progress, unlocked flags and the save/rollback state. */
@Immutable
data class SettingsExperimental(
    val tapCount: Int = 0,
    val unlocked: Boolean = false,
    val forceSplitIndex: Boolean = false,
    val verboseFeedback: Boolean = false,
    val loaded: Boolean = false,
    val saving: Boolean = false,
    val error: String? = null,
    val revision: Long = 0L,
    val lastSaved: SettingsExperimentalPreferences = SettingsExperimentalPreferences(),
) {
    /** A control is inert until the stored row has been read. */
    val controlsEnabled: Boolean get() = loaded && unlocked && !saving

    val preferences: SettingsExperimentalPreferences
        get() = SettingsExperimentalPreferences(
            unlocked = unlocked,
            forceSplitIndex = forceSplitIndex,
            verboseFeedback = verboseFeedback,
        )

    /** Taps left before the section appears; 0 once unlocked. */
    val tapsRemaining: Int
        get() = if (unlocked) 0 else (SettingsExperimentalReducer.REQUIRED_TAPS - tapCount).coerceAtLeast(0)
}

sealed interface SettingsExperimentalEvent {
    data class Loaded(val preferences: SettingsExperimentalPreferences) : SettingsExperimentalEvent
    data class LoadFailed(val message: String) : SettingsExperimentalEvent
    data object VersionTapped : SettingsExperimentalEvent
    data class ForceSplitChanged(val value: Boolean) : SettingsExperimentalEvent
    data class VerboseFeedbackChanged(val value: Boolean) : SettingsExperimentalEvent
    data class SaveSucceeded(
        val revision: Long,
        val preferences: SettingsExperimentalPreferences,
    ) : SettingsExperimentalEvent
    data class SaveFailed(val revision: Long, val message: String?) : SettingsExperimentalEvent
}

/** One write the store has to persist, tagged with the revision it belongs to. */
@Immutable
data class SettingsExperimentalSave(
    val preferences: SettingsExperimentalPreferences,
    val revision: Long,
)

@Immutable
data class SettingsExperimentalReduction(
    val state: SettingsExperimental,
    val save: SettingsExperimentalSave? = null,
)

/**
 * Pure reducer. Tap progress is page state; unlocking and both flags are persisted
 * writes. Toggles are ignored while locked, so a stray dispatch cannot flip a flag
 * the reader has not seen.
 */
object SettingsExperimentalReducer {
    const val REQUIRED_TAPS: Int = 7

    fun reduce(
        state: SettingsExperimental,
        event: SettingsExperimentalEvent,
    ): SettingsExperimentalReduction = when (event) {
        is SettingsExperimentalEvent.Loaded -> state.copy(
            unlocked = event.preferences.unlocked,
            forceSplitIndex = event.preferences.forceSplitIndex,
            verboseFeedback = event.preferences.verboseFeedback,
            lastSaved = event.preferences,
            loaded = true,
            error = null,
        ).reduced()

        is SettingsExperimentalEvent.LoadFailed -> state.copy(
            loaded = true,
            error = event.message,
        ).reduced()

        SettingsExperimentalEvent.VersionTapped -> onVersionTapped(state)
        is SettingsExperimentalEvent.ForceSplitChanged ->
            onToggled(state, state.preferences.copy(forceSplitIndex = event.value), state.unlocked)

        is SettingsExperimentalEvent.VerboseFeedbackChanged ->
            onToggled(state, state.preferences.copy(verboseFeedback = event.value), state.unlocked)

        is SettingsExperimentalEvent.SaveSucceeded -> state.copy(
            lastSaved = event.preferences,
            saving = if (event.revision == state.revision) false else state.saving,
            error = if (event.revision == state.revision) null else state.error,
        ).reduced()

        is SettingsExperimentalEvent.SaveFailed -> {
            if (event.revision != state.revision) {
                state.reduced()
            } else {
                val saved = state.lastSaved
                state.copy(
                    unlocked = saved.unlocked,
                    forceSplitIndex = saved.forceSplitIndex,
                    verboseFeedback = saved.verboseFeedback,
                    saving = false,
                    error = event.message ?: "实验性设置未保存",
                ).reduced()
            }
        }
    }

    private fun onVersionTapped(state: SettingsExperimental): SettingsExperimentalReduction {
        if (state.unlocked) return state.reduced()
        val next = state.tapCount + 1
        if (next < REQUIRED_TAPS) return state.copy(tapCount = next).reduced()
        return save(state.copy(tapCount = 0, unlocked = true), SettingsExperimentalPreferences(
            unlocked = true,
            forceSplitIndex = state.forceSplitIndex,
            verboseFeedback = state.verboseFeedback,
        ))
    }

    private fun onToggled(
        state: SettingsExperimental,
        preferences: SettingsExperimentalPreferences,
        unlocked: Boolean,
    ): SettingsExperimentalReduction {
        if (!unlocked || preferences == state.preferences) return state.reduced()
        return save(state, preferences)
    }

    private fun save(
        state: SettingsExperimental,
        preferences: SettingsExperimentalPreferences,
    ): SettingsExperimentalReduction {
        val revision = state.revision + 1
        return SettingsExperimentalReduction(
            state = state.copy(
                unlocked = preferences.unlocked,
                forceSplitIndex = preferences.forceSplitIndex,
                verboseFeedback = preferences.verboseFeedback,
                saving = true,
                revision = revision,
                error = null,
            ),
            save = SettingsExperimentalSave(preferences, revision),
        )
    }

    private fun SettingsExperimental.reduced(): SettingsExperimentalReduction =
        SettingsExperimentalReduction(this)
}
