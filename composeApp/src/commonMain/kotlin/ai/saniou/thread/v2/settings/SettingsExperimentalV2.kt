package ai.saniou.thread.v2.settings

import androidx.compose.runtime.Immutable

/**
 * Settings -> 关于 -> 实验性: hidden switches behind seven taps on the version row.
 *
 * The audit rule for this row is that a tap counter is only honest when it unlocks
 * at least one flag that really changes something. Both flags below are consumed by
 * the Settings page itself ([SettingsPageV2]):
 *
 * - [forceSplitIndex] keeps the index pane beside the detail pane below the 720dp
 *   breakpoint, so a narrow window can still jump between sections without the back
 *   row;
 * - [verboseFeedback] appends the confirmed revision to the save banner.
 *
 * The unlock and both flags persist as raw Boolean rows so a restart keeps them.
 */
@Immutable
data class SettingsExperimentalPreferencesV2(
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
data class SettingsExperimentalV2(
    val tapCount: Int = 0,
    val unlocked: Boolean = false,
    val forceSplitIndex: Boolean = false,
    val verboseFeedback: Boolean = false,
    val loaded: Boolean = false,
    val saving: Boolean = false,
    val error: String? = null,
    val revision: Long = 0L,
    val lastSaved: SettingsExperimentalPreferencesV2 = SettingsExperimentalPreferencesV2(),
) {
    /** A control is inert until the stored row has been read. */
    val controlsEnabled: Boolean get() = loaded && unlocked && !saving

    val preferences: SettingsExperimentalPreferencesV2
        get() = SettingsExperimentalPreferencesV2(
            unlocked = unlocked,
            forceSplitIndex = forceSplitIndex,
            verboseFeedback = verboseFeedback,
        )

    /** Taps left before the section appears; 0 once unlocked. */
    val tapsRemaining: Int
        get() = if (unlocked) 0 else (SettingsExperimentalReducerV2.REQUIRED_TAPS - tapCount).coerceAtLeast(0)
}

sealed interface SettingsExperimentalEventV2 {
    data class Loaded(val preferences: SettingsExperimentalPreferencesV2) : SettingsExperimentalEventV2
    data class LoadFailed(val message: String) : SettingsExperimentalEventV2
    data object VersionTapped : SettingsExperimentalEventV2
    data class ForceSplitChanged(val value: Boolean) : SettingsExperimentalEventV2
    data class VerboseFeedbackChanged(val value: Boolean) : SettingsExperimentalEventV2
    data class SaveSucceeded(
        val revision: Long,
        val preferences: SettingsExperimentalPreferencesV2,
    ) : SettingsExperimentalEventV2
    data class SaveFailed(val revision: Long, val message: String?) : SettingsExperimentalEventV2
}

/** One write the store has to persist, tagged with the revision it belongs to. */
@Immutable
data class SettingsExperimentalSaveV2(
    val preferences: SettingsExperimentalPreferencesV2,
    val revision: Long,
)

@Immutable
data class SettingsExperimentalReductionV2(
    val state: SettingsExperimentalV2,
    val save: SettingsExperimentalSaveV2? = null,
)

/**
 * Pure reducer. Tap progress is page state; unlocking and both flags are persisted
 * writes. Toggles are ignored while locked, so a stray dispatch cannot flip a flag
 * the reader has not seen.
 */
object SettingsExperimentalReducerV2 {
    const val REQUIRED_TAPS: Int = 7

    fun reduce(
        state: SettingsExperimentalV2,
        event: SettingsExperimentalEventV2,
    ): SettingsExperimentalReductionV2 = when (event) {
        is SettingsExperimentalEventV2.Loaded -> state.copy(
            unlocked = event.preferences.unlocked,
            forceSplitIndex = event.preferences.forceSplitIndex,
            verboseFeedback = event.preferences.verboseFeedback,
            lastSaved = event.preferences,
            loaded = true,
            error = null,
        ).reduced()

        is SettingsExperimentalEventV2.LoadFailed -> state.copy(
            loaded = true,
            error = event.message,
        ).reduced()

        SettingsExperimentalEventV2.VersionTapped -> onVersionTapped(state)
        is SettingsExperimentalEventV2.ForceSplitChanged ->
            onToggled(state, state.preferences.copy(forceSplitIndex = event.value), state.unlocked)

        is SettingsExperimentalEventV2.VerboseFeedbackChanged ->
            onToggled(state, state.preferences.copy(verboseFeedback = event.value), state.unlocked)

        is SettingsExperimentalEventV2.SaveSucceeded -> state.copy(
            lastSaved = event.preferences,
            saving = if (event.revision == state.revision) false else state.saving,
            error = if (event.revision == state.revision) null else state.error,
        ).reduced()

        is SettingsExperimentalEventV2.SaveFailed -> {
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

    private fun onVersionTapped(state: SettingsExperimentalV2): SettingsExperimentalReductionV2 {
        if (state.unlocked) return state.reduced()
        val next = state.tapCount + 1
        if (next < REQUIRED_TAPS) return state.copy(tapCount = next).reduced()
        return save(state.copy(tapCount = 0, unlocked = true), SettingsExperimentalPreferencesV2(
            unlocked = true,
            forceSplitIndex = state.forceSplitIndex,
            verboseFeedback = state.verboseFeedback,
        ))
    }

    private fun onToggled(
        state: SettingsExperimentalV2,
        preferences: SettingsExperimentalPreferencesV2,
        unlocked: Boolean,
    ): SettingsExperimentalReductionV2 {
        if (!unlocked || preferences == state.preferences) return state.reduced()
        return save(state, preferences)
    }

    private fun save(
        state: SettingsExperimentalV2,
        preferences: SettingsExperimentalPreferencesV2,
    ): SettingsExperimentalReductionV2 {
        val revision = state.revision + 1
        return SettingsExperimentalReductionV2(
            state = state.copy(
                unlocked = preferences.unlocked,
                forceSplitIndex = preferences.forceSplitIndex,
                verboseFeedback = preferences.verboseFeedback,
                saving = true,
                revision = revision,
                error = null,
            ),
            save = SettingsExperimentalSaveV2(preferences, revision),
        )
    }

    private fun SettingsExperimentalV2.reduced(): SettingsExperimentalReductionV2 =
        SettingsExperimentalReductionV2(this)
}
