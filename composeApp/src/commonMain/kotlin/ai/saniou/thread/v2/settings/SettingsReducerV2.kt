package ai.saniou.thread.v2.settings

import ai.saniou.coreui.v2.theme.ThreadDensityV2
import ai.saniou.thread.domain.model.settings.AppearancePreferences
import ai.saniou.thread.v2.shell.WorkbenchDestination
import ai.saniou.thread.v2.shell.WorkbenchShortcutIdV2
import ai.saniou.thread.v2.shell.WorkbenchShortcutsV2

/**
 * Pure Settings reducer.
 *
 * Every editable control follows the same pattern: apply the new value
 * optimistically, bump [SettingsStateV2.revision] and emit a save effect. A
 * success records the confirmed snapshot; the matching failure restores
 * [SettingsStateV2.lastSaved] and surfaces an inline error. Results for older
 * revisions are ignored, so out-of-order completions cannot overwrite newer edits.
 */
object SettingsReducerV2 {

    fun reduce(state: SettingsStateV2, event: SettingsEventV2): SettingsReductionV2 =
        when (event) {
            is SettingsEventV2.PreferencesLoaded -> onPreferencesLoaded(state, event)
            is SettingsEventV2.PreferencesFailed -> onPreferencesFailed(state, event)

            // The network slice owns its own revision/rollback logic; see
            // SettingsNetworkReducerV2. Grouped so this `when` stays exhaustive.
            SettingsEventV2.NetworkRequested,
            is SettingsEventV2.NetworkLoaded, is SettingsEventV2.NetworkLoadFailed,
            is SettingsEventV2.DohProviderSelected, is SettingsEventV2.DohCustomUrlChanged,
            SettingsEventV2.DohCustomUrlCommitted,
            is SettingsEventV2.ImageCdnToggled, is SettingsEventV2.ImageCdnBaseChanged,
            SettingsEventV2.ImageCdnBaseCommitted,
            is SettingsEventV2.ProxyTypeSelected, is SettingsEventV2.ProxyHostChanged,
            is SettingsEventV2.ProxyPortChanged, is SettingsEventV2.ProxyUsernameChanged,
            is SettingsEventV2.ProxyPasswordChanged, SettingsEventV2.ProxyCommitted,
            SettingsEventV2.ProxyTestRequested, is SettingsEventV2.ProxyTestSucceeded,
            is SettingsEventV2.ProxyTestFailed,
            is SettingsEventV2.ConnectTimeoutSelected, is SettingsEventV2.RequestTimeoutSelected,
            is SettingsEventV2.SourceTimeoutSelected,
            is SettingsEventV2.RateConcurrencySelected, is SettingsEventV2.RateWindowSelected,
            is SettingsEventV2.EngineHealthChanged,
            SettingsEventV2.TestDohRequested, is SettingsEventV2.TestDohSucceeded,
            is SettingsEventV2.TestDohFailed,
            is SettingsEventV2.NetworkSaveSucceeded, is SettingsEventV2.NetworkSaveFailed,
            SettingsEventV2.DismissNetworkFeedback -> SettingsNetworkReducerV2.reduce(state, event)
            // 图片来源 (CDN) and 网络诊断 are sealed sub-families with their own reducers.
            is CdnEventV2 -> SettingsNetworkCdnReducerV2.reduce(state, event)
            is DiagnosticsEventV2 -> SettingsNetworkDiagnosticsReducerV2.reduce(state, event)
            // 边缘排序 + VPN 隧道保护: two persisted switches plus their diagnostics.
            is EdgeEventV2 -> SettingsNetworkEdgeReducerV2.reduce(state, event)
            // Backup/storage/block/hub are sealed sub-families with their own reducers.
            is SettingsBackupEventV2 -> SettingsBackupReducerV2.reduce(state, event)
            is SettingsStorageEventV2 -> SettingsStorageReducerV2.reduce(state, event)
            is SettingsBlockEventV2 -> SettingsBlockReducerV2.reduce(state, event)
            is SettingsHubEventV2 -> SettingsHubReducerV2.reduce(state, event)
            is ConsentEventV2 -> SettingsConsentReducerV2.reduce(state, event)
            is SettingsEventV2.ThemeSelected -> save(
                state,
                SettingsAppearanceMapperV2.withTheme(state.preferences, event.theme),
                event.theme,
            )

            is SettingsEventV2.DensitySelected -> save(
                state,
                SettingsAppearanceMapperV2.withDensity(state.preferences, event.density),
                state.themeSelection,
            )

            is SettingsEventV2.MotionSelected -> save(
                state,
                SettingsAppearanceMapperV2.withReducedMotion(state.preferences, event.reducedMotion),
                state.themeSelection,
            )

            is SettingsEventV2.FontScaleStep -> save(
                state,
                SettingsAppearanceMapperV2.withFontScale(
                    state.preferences,
                    SettingsAppearanceMapperV2.fontScalePercent(state.preferences.fontScale) +
                        stepDelta(event.direction) *
                        SettingsAppearanceMapperV2.FONT_SCALE_STEP_PERCENT,
                ),
                state.themeSelection,
            )

            is SettingsEventV2.ReaderWidthStep -> save(
                state,
                SettingsAppearanceMapperV2.withReaderWidth(
                    state.preferences,
                    SettingsAppearanceMapperV2.stepReaderWidthDp(
                        state.preferences.readerWidthDp,
                        event.direction,
                    ),
                ),
                state.themeSelection,
            )

            is SettingsEventV2.ReaderLineHeightStep -> save(
                state,
                SettingsAppearanceMapperV2.withReaderLineHeight(
                    state.preferences,
                    SettingsAppearanceMapperV2.stepReaderLineHeight(
                        state.preferences.readerLineHeight,
                        event.direction,
                    ),
                ),
                state.themeSelection,
            )

            is SettingsEventV2.FontFamilySelected -> save(
                state,
                SettingsAppearanceMapperV2.withFontFamily(state.preferences, event.fontFamily),
                state.themeSelection,
            )

            is SettingsEventV2.AccentSelected -> save(
                state,
                SettingsAppearanceMapperV2.withAccent(state.preferences, event.accent),
                state.themeSelection,
            )

            is SettingsEventV2.NavLayoutSelected -> save(
                state,
                SettingsAppearanceMapperV2.withNavLayout(state.preferences, event.layout),
                state.themeSelection,
            )

            is SettingsEventV2.NavOrderMoved -> onNavOrderMoved(state, event)

            is SettingsEventV2.ShowImagesChanged -> save(
                state,
                SettingsAppearanceMapperV2.withShowImages(state.preferences, event.show),
                state.themeSelection,
            )

            is SettingsEventV2.ShowVideoChanged -> save(
                state,
                SettingsAppearanceMapperV2.withShowVideo(state.preferences, event.show),
                state.themeSelection,
            )

            is SettingsEventV2.LinkPreviewsChanged -> save(
                state,
                SettingsAppearanceMapperV2.withLinkPreviews(state.preferences, event.show),
                state.themeSelection,
            )

            is SettingsEventV2.EmojiSizeSelected -> save(
                state,
                SettingsAppearanceMapperV2.withEmojiSize(state.preferences, event.size),
                state.themeSelection,
            )

            is SettingsEventV2.PanguSpacingChanged -> save(
                state,
                SettingsAppearanceMapperV2.withPanguSpacing(state.preferences, event.enabled),
                state.themeSelection,
            )

            is SettingsEventV2.NestedTreeDefaultChanged -> save(
                state,
                SettingsAppearanceMapperV2.withNestedTreeDefaultExpanded(
                    state.preferences,
                    event.expanded,
                ),
                state.themeSelection,
            )

            is SettingsEventV2.NestedTreeAutoLoadChanged -> save(
                state,
                SettingsAppearanceMapperV2.withNestedTreeAutoLoad(state.preferences, event.enabled),
                state.themeSelection,
            )

            is SettingsEventV2.ShortcutRebindRequested -> onShortcutRebind(state, event)

            is SettingsEventV2.ShortcutResetRequested -> onShortcutReset(state, event)

            is SettingsEventV2.WindowOpacityStep -> save(
                state,
                SettingsAppearanceMapperV2.withWindowOpacityPercent(
                    state.preferences,
                    SettingsAppearanceMapperV2.stepWindowOpacityPercent(
                        state.preferences.windowOpacityPercent,
                        event.direction,
                    ),
                ),
                state.themeSelection,
            )

            SettingsEventV2.SourcesRequested -> onSourcesRequested(state)
            is SettingsEventV2.SourcesLoaded -> state.copy(
                sources = event.sources.distinctBy { it.id },
                sourcesLoaded = true,
                sourcesLoading = false,
                sourceError = null,
            ).reduction()

            is SettingsEventV2.SourcesFailed -> state.copy(
                sourcesLoaded = true,
                sourcesLoading = false,
                sourceError = event.message,
            ).reduction()

            SettingsEventV2.RequestReset -> state.copy(showResetConfirm = true).reduction()
            SettingsEventV2.CancelReset -> state.copy(showResetConfirm = false).reduction()
            SettingsEventV2.ConfirmReset -> onConfirmReset(state)

            is SettingsEventV2.SaveSucceeded -> onSaveSucceeded(
                state = state,
                revision = event.revision,
                saved = event.saved,
                feedback = SettingsFeedbackV2.Saved,
            )

            is SettingsEventV2.SaveFailed -> onSaveFailed(state, event.revision, event.message)
            is SettingsEventV2.ResetSucceeded -> onSaveSucceeded(
                state = state,
                revision = event.revision,
                saved = event.saved,
                feedback = SettingsFeedbackV2.Reset,
            )

            is SettingsEventV2.ResetFailed -> onResetFailed(state, event.revision, event.message)
            SettingsEventV2.DismissFeedback -> state.copy(feedback = null).reduction()

            is SettingsEventV2.NetworkResetApplied -> state.copy(
                network = state.network.copy(
                    settings = event.settings,
                    lastSaved = event.settings,
                    saving = false,
                    feedback = null,
                ),
            ).reduction()

            is SettingsEventV2.CopyTextRequested -> state.reduction(
                SettingsEffectV2.CopyText(event.text),
            )

            is SettingsEventV2.ExternalOpenFailed -> state.copy(
                feedback = SettingsFeedbackV2.Failed(
                    event.message?.let { "无法打开链接：$it" } ?: "无法打开链接",
                ),
            ).reduction()
        }

    private fun onPreferencesLoaded(
        state: SettingsStateV2,
        event: SettingsEventV2.PreferencesLoaded,
    ): SettingsReductionV2 {
        // While a save is in flight the repository may still echo the previous
        // value. Keep the optimistic state; the save result resolves it.
        if (state.saving) return state.copy(loaded = true).reduction()

        val theme = SettingsAppearanceMapperV2.themeChoice(event.preferences.themeMode)
        val snapshot = SettingsSnapshotV2(event.preferences, theme)
        return state.copy(
            preferences = event.preferences,
            themeSelection = theme,
            lastSaved = snapshot,
            loaded = true,
        ).reduction()
    }

    private fun onPreferencesFailed(
        state: SettingsStateV2,
        event: SettingsEventV2.PreferencesFailed,
    ): SettingsReductionV2 = state.copy(
        feedback = SettingsFeedbackV2.Failed(event.message),
    ).reduction()

    private fun save(
        state: SettingsStateV2,
        preferences: AppearancePreferences,
        themeSelection: ThemeChoiceV2,
    ): SettingsReductionV2 {
        if (preferences == state.preferences && themeSelection == state.themeSelection) {
            return state.reduction()
        }
        val sanitized = SettingsAppearanceMapperV2.sanitize(preferences)
        val revision = state.revision + 1
        val next = state.copy(
            preferences = sanitized,
            themeSelection = themeSelection,
            revision = revision,
            saving = true,
            feedback = null,
        )
        return SettingsReductionV2(
            next,
            listOf(SettingsEffectV2.Save(sanitized, themeSelection, revision)),
        )
    }

    /**
     * One row up/down in 导航顺序. The current effective order is the starting point,
     * so the first move on an empty preference writes all five ids and later moves
     * operate on what the reader sees.
     */
    private fun onNavOrderMoved(
        state: SettingsStateV2,
        event: SettingsEventV2.NavOrderMoved,
    ): SettingsReductionV2 {
        val order = WorkbenchDestination.orderedPrimary(state.preferences.navOrder).map { it.id }
        val index = order.indexOf(event.destinationId)
        if (index < 0 || event.direction == 0) return state.reduction()
        val target = (index + if (event.direction > 0) 1 else -1).coerceIn(0, order.lastIndex)
        if (target == index) return state.reduction()
        val moved = order.toMutableList().apply { add(target, removeAt(index)) }
        return save(
            state,
            SettingsAppearanceMapperV2.withNavOrder(state.preferences, moved),
            state.themeSelection,
        )
    }

    /**
     * 快捷键 rebinding with conflict detection: two actions may not own one chord.
     * A rejected candidate leaves the preference untouched and explains which action
     * already owns the chord; it never saves a duplicate that the matcher would then
     * resolve by table order.
     */
    private fun onShortcutRebind(
        state: SettingsStateV2,
        event: SettingsEventV2.ShortcutRebindRequested,
    ): SettingsReductionV2 {
        val id = WorkbenchShortcutIdV2.entries.firstOrNull { it.stableId == event.actionId }
            ?: return state.reduction()
        val chord = WorkbenchShortcutsV2.decodeChordV2(event.chordSpec)
            ?: return state.copy(
                feedback = SettingsFeedbackV2.Failed("无法识别这个按键"),
            ).reduction()
        val conflict = WorkbenchShortcutsV2.conflict(
            overrides = state.preferences.shortcutOverrides,
            actionId = id,
            slot = event.slot,
            candidate = chord,
        )
        if (conflict != null) {
            return state.copy(
                feedback = SettingsFeedbackV2.Failed(
                    "${chord.label} 已被「${conflict.action}」使用",
                ),
            ).reduction()
        }
        val key = WorkbenchShortcutsV2.overrideKeyV2(id, event.slot)
        return save(
            state,
            SettingsAppearanceMapperV2.withShortcutOverride(
                state.preferences,
                key,
                event.chordSpec,
            ),
            state.themeSelection,
        )
    }

    private fun onShortcutReset(
        state: SettingsStateV2,
        event: SettingsEventV2.ShortcutResetRequested,
    ): SettingsReductionV2 {
        val next = SettingsAppearanceMapperV2.withoutShortcutOverrides(
            state.preferences,
            event.actionId,
            event.slot,
        )
        if (next.shortcutOverrides == state.preferences.shortcutOverrides) {
            return state.reduction()
        }
        return save(state, next, state.themeSelection)
    }

    private fun onSourcesRequested(state: SettingsStateV2): SettingsReductionV2 {
        if (state.sourcesLoaded || state.sourcesLoading) return state.reduction()
        return state.copy(sourcesLoading = true).reduction(SettingsEffectV2.LoadSources)
    }

    private fun onConfirmReset(state: SettingsStateV2): SettingsReductionV2 {
        val defaults = AppearancePreferences()
        val theme = SettingsAppearanceMapperV2.themeChoice(defaults.themeMode)
        val revision = state.revision + 1
        val next = state.copy(
            preferences = defaults,
            themeSelection = theme,
            revision = revision,
            saving = true,
            showResetConfirm = false,
            feedback = null,
        )
        return SettingsReductionV2(
            next,
            listOf(SettingsEffectV2.Reset(defaults, theme, revision)),
        )
    }

    private fun onSaveSucceeded(
        state: SettingsStateV2,
        revision: Long,
        saved: SettingsSnapshotV2,
        feedback: SettingsFeedbackV2,
    ): SettingsReductionV2 {
        val latest = revision == state.revision
        val next = state.copy(
            // Even a stale success persisted something; remember it as the new
            // rollback floor. Only the latest one lands the banner.
            lastSaved = saved,
            saving = if (latest) false else state.saving,
            feedback = if (latest) feedback else state.feedback,
        )
        return next.reduction()
    }

    private fun onSaveFailed(
        state: SettingsStateV2,
        revision: Long,
        message: String?,
    ): SettingsReductionV2 {
        if (revision != state.revision) return state.reduction()
        return rollback(
            state,
            message ?: "设置未保存，已恢复上一次的值",
        )
    }

    private fun onResetFailed(
        state: SettingsStateV2,
        revision: Long,
        message: String?,
    ): SettingsReductionV2 {
        if (revision != state.revision) return state.reduction()
        return rollback(
            state,
            message ?: "恢复默认失败，已保留当前设置",
        )
    }

    private fun rollback(state: SettingsStateV2, message: String): SettingsReductionV2 {
        val saved = state.lastSaved
        return state.copy(
            preferences = saved.preferences,
            themeSelection = saved.themeSelection,
            saving = false,
            feedback = SettingsFeedbackV2.Failed(message),
        ).reduction()
    }

    private fun stepDelta(direction: Int): Int = when {
        direction > 0 -> 1
        direction < 0 -> -1
        else -> 0
    }
}

internal fun SettingsStateV2.reduction(
    vararg effects: SettingsEffectV2,
): SettingsReductionV2 = SettingsReductionV2(this, effects.toList())
