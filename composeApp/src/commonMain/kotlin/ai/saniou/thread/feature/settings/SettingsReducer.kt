package ai.saniou.thread.feature.settings

import ai.saniou.coreui.components.theme.ThreadDensity
import ai.saniou.thread.domain.model.settings.AppearancePreferences
import ai.saniou.thread.feature.shell.WorkbenchDestination
import ai.saniou.thread.feature.shell.WorkbenchShortcutId
import ai.saniou.thread.feature.shell.WorkbenchShortcuts

/**
 * Pure Settings reducer.
 *
 * Every editable control follows the same pattern: apply the new value
 * optimistically, bump [SettingsState.revision] and emit a save effect. A
 * success records the confirmed snapshot; the matching failure restores
 * [SettingsState.lastSaved] and surfaces an inline error. Results for older
 * revisions are ignored, so out-of-order completions cannot overwrite newer edits.
 */
object SettingsReducer {

    fun reduce(state: SettingsState, event: SettingsEvent): SettingsReduction =
        when (event) {
            is SettingsEvent.PreferencesLoaded -> onPreferencesLoaded(state, event)
            is SettingsEvent.PreferencesFailed -> onPreferencesFailed(state, event)

            // The network slice owns its own revision/rollback logic; see
            // SettingsNetworkReducer. Grouped so this `when` stays exhaustive.
            SettingsEvent.NetworkRequested,
            is SettingsEvent.NetworkLoaded, is SettingsEvent.NetworkLoadFailed,
            is SettingsEvent.DohProviderSelected, is SettingsEvent.DohCustomUrlChanged,
            SettingsEvent.DohCustomUrlCommitted,
            is SettingsEvent.ImageCdnToggled, is SettingsEvent.ImageCdnBaseChanged,
            SettingsEvent.ImageCdnBaseCommitted,
            is SettingsEvent.ProxyTypeSelected, is SettingsEvent.ProxyHostChanged,
            is SettingsEvent.ProxyPortChanged, is SettingsEvent.ProxyUsernameChanged,
            is SettingsEvent.ProxyPasswordChanged, SettingsEvent.ProxyCommitted,
            SettingsEvent.ProxyTestRequested, is SettingsEvent.ProxyTestSucceeded,
            is SettingsEvent.ProxyTestFailed,
            is SettingsEvent.ConnectTimeoutSelected, is SettingsEvent.RequestTimeoutSelected,
            is SettingsEvent.SourceTimeoutSelected,
            is SettingsEvent.RateConcurrencySelected, is SettingsEvent.RateWindowSelected,
            is SettingsEvent.EngineHealthChanged,
            SettingsEvent.TestDohRequested, is SettingsEvent.TestDohSucceeded,
            is SettingsEvent.TestDohFailed,
            is SettingsEvent.NetworkSaveSucceeded, is SettingsEvent.NetworkSaveFailed,
            SettingsEvent.DismissNetworkFeedback -> SettingsNetworkReducer.reduce(state, event)
            // 图片来源 (CDN) and 网络诊断 are sealed sub-families with their own reducers.
            is CdnEvent -> SettingsNetworkCdnReducer.reduce(state, event)
            is DiagnosticsEvent -> SettingsNetworkDiagnosticsReducer.reduce(state, event)
            // 边缘排序 + VPN 隧道保护: two persisted switches plus their diagnostics.
            is EdgeEvent -> SettingsNetworkEdgeReducer.reduce(state, event)
            // Backup/storage/block/hub are sealed sub-families with their own reducers.
            is SettingsBackupEvent -> SettingsBackupReducer.reduce(state, event)
            is SettingsStorageEvent -> SettingsStorageReducer.reduce(state, event)
            is SettingsBlockEvent -> SettingsBlockReducer.reduce(state, event)
            is SettingsHubEvent -> SettingsHubReducer.reduce(state, event)
            is ConsentEvent -> SettingsConsentReducer.reduce(state, event)
            is SettingsEvent.ThemeSelected -> save(
                state,
                SettingsAppearanceMapper.withTheme(state.preferences, event.theme),
                event.theme,
            )

            is SettingsEvent.DensitySelected -> save(
                state,
                SettingsAppearanceMapper.withDensity(state.preferences, event.density),
                state.themeSelection,
            )

            is SettingsEvent.MotionSelected -> save(
                state,
                SettingsAppearanceMapper.withReducedMotion(state.preferences, event.reducedMotion),
                state.themeSelection,
            )

            is SettingsEvent.FontScaleStep -> save(
                state,
                SettingsAppearanceMapper.withFontScale(
                    state.preferences,
                    SettingsAppearanceMapper.fontScalePercent(state.preferences.fontScale) +
                        stepDelta(event.direction) *
                        SettingsAppearanceMapper.FONT_SCALE_STEP_PERCENT,
                ),
                state.themeSelection,
            )

            is SettingsEvent.ReaderWidthStep -> save(
                state,
                SettingsAppearanceMapper.withReaderWidth(
                    state.preferences,
                    SettingsAppearanceMapper.stepReaderWidthDp(
                        state.preferences.readerWidthDp,
                        event.direction,
                    ),
                ),
                state.themeSelection,
            )

            is SettingsEvent.ReaderLineHeightStep -> save(
                state,
                SettingsAppearanceMapper.withReaderLineHeight(
                    state.preferences,
                    SettingsAppearanceMapper.stepReaderLineHeight(
                        state.preferences.readerLineHeight,
                        event.direction,
                    ),
                ),
                state.themeSelection,
            )

            is SettingsEvent.FontFamilySelected -> save(
                state,
                SettingsAppearanceMapper.withFontFamily(state.preferences, event.fontFamily),
                state.themeSelection,
            )

            is SettingsEvent.AccentSelected -> save(
                state,
                SettingsAppearanceMapper.withAccent(state.preferences, event.accent),
                state.themeSelection,
            )

            is SettingsEvent.NavLayoutSelected -> save(
                state,
                SettingsAppearanceMapper.withNavLayout(state.preferences, event.layout),
                state.themeSelection,
            )

            is SettingsEvent.NavOrderMoved -> onNavOrderMoved(state, event)

            is SettingsEvent.ShowImagesChanged -> save(
                state,
                SettingsAppearanceMapper.withShowImages(state.preferences, event.show),
                state.themeSelection,
            )

            is SettingsEvent.ShowVideoChanged -> save(
                state,
                SettingsAppearanceMapper.withShowVideo(state.preferences, event.show),
                state.themeSelection,
            )

            is SettingsEvent.LinkPreviewsChanged -> save(
                state,
                SettingsAppearanceMapper.withLinkPreviews(state.preferences, event.show),
                state.themeSelection,
            )

            is SettingsEvent.EmojiSizeSelected -> save(
                state,
                SettingsAppearanceMapper.withEmojiSize(state.preferences, event.size),
                state.themeSelection,
            )

            is SettingsEvent.PanguSpacingChanged -> save(
                state,
                SettingsAppearanceMapper.withPanguSpacing(state.preferences, event.enabled),
                state.themeSelection,
            )

            is SettingsEvent.NestedTreeDefaultChanged -> save(
                state,
                SettingsAppearanceMapper.withNestedTreeDefaultExpanded(
                    state.preferences,
                    event.expanded,
                ),
                state.themeSelection,
            )

            is SettingsEvent.NestedTreeAutoLoadChanged -> save(
                state,
                SettingsAppearanceMapper.withNestedTreeAutoLoad(state.preferences, event.enabled),
                state.themeSelection,
            )

            is SettingsEvent.ShortcutRebindRequested -> onShortcutRebind(state, event)

            is SettingsEvent.ShortcutResetRequested -> onShortcutReset(state, event)

            is SettingsEvent.WindowOpacityStep -> save(
                state,
                SettingsAppearanceMapper.withWindowOpacityPercent(
                    state.preferences,
                    SettingsAppearanceMapper.stepWindowOpacityPercent(
                        state.preferences.windowOpacityPercent,
                        event.direction,
                    ),
                ),
                state.themeSelection,
            )

            SettingsEvent.SourcesRequested -> onSourcesRequested(state)
            is SettingsEvent.SourcesLoaded -> state.copy(
                sources = event.sources.distinctBy { it.id },
                sourcesLoaded = true,
                sourcesLoading = false,
                sourceError = null,
            ).reduction()

            is SettingsEvent.SourcesFailed -> state.copy(
                sourcesLoaded = true,
                sourcesLoading = false,
                sourceError = event.message,
            ).reduction()

            SettingsEvent.RequestReset -> state.copy(showResetConfirm = true).reduction()
            SettingsEvent.CancelReset -> state.copy(showResetConfirm = false).reduction()
            SettingsEvent.ConfirmReset -> onConfirmReset(state)

            is SettingsEvent.SaveSucceeded -> onSaveSucceeded(
                state = state,
                revision = event.revision,
                saved = event.saved,
                feedback = SettingsFeedback.Saved,
            )

            is SettingsEvent.SaveFailed -> onSaveFailed(state, event.revision, event.message)
            is SettingsEvent.ResetSucceeded -> onSaveSucceeded(
                state = state,
                revision = event.revision,
                saved = event.saved,
                feedback = SettingsFeedback.Reset,
            )

            is SettingsEvent.ResetFailed -> onResetFailed(state, event.revision, event.message)
            SettingsEvent.DismissFeedback -> state.copy(feedback = null).reduction()

            is SettingsEvent.NetworkResetApplied -> state.copy(
                network = state.network.copy(
                    settings = event.settings,
                    lastSaved = event.settings,
                    saving = false,
                    feedback = null,
                ),
            ).reduction()

            is SettingsEvent.CopyTextRequested -> state.reduction(
                SettingsEffect.CopyText(event.text),
            )

            is SettingsEvent.ExternalOpenFailed -> state.copy(
                feedback = SettingsFeedback.Failed(
                    event.message?.let { "无法打开链接：$it" } ?: "无法打开链接",
                ),
            ).reduction()
        }

    private fun onPreferencesLoaded(
        state: SettingsState,
        event: SettingsEvent.PreferencesLoaded,
    ): SettingsReduction {
        // While a save is in flight the repository may still echo the previous
        // value. Keep the optimistic state; the save result resolves it.
        if (state.saving) return state.copy(loaded = true).reduction()

        val theme = SettingsAppearanceMapper.themeChoice(event.preferences.themeMode)
        val snapshot = SettingsSnapshot(event.preferences, theme)
        return state.copy(
            preferences = event.preferences,
            themeSelection = theme,
            lastSaved = snapshot,
            loaded = true,
        ).reduction()
    }

    private fun onPreferencesFailed(
        state: SettingsState,
        event: SettingsEvent.PreferencesFailed,
    ): SettingsReduction = state.copy(
        feedback = SettingsFeedback.Failed(event.message),
    ).reduction()

    private fun save(
        state: SettingsState,
        preferences: AppearancePreferences,
        themeSelection: ThemeChoice,
    ): SettingsReduction {
        if (preferences == state.preferences && themeSelection == state.themeSelection) {
            return state.reduction()
        }
        val sanitized = SettingsAppearanceMapper.sanitize(preferences)
        val revision = state.revision + 1
        val next = state.copy(
            preferences = sanitized,
            themeSelection = themeSelection,
            revision = revision,
            saving = true,
            feedback = null,
        )
        return SettingsReduction(
            next,
            listOf(SettingsEffect.Save(sanitized, themeSelection, revision)),
        )
    }

    /**
     * One row up/down in 导航顺序. The current effective order is the starting point,
     * so the first move on an empty preference writes all five ids and later moves
     * operate on what the reader sees.
     */
    private fun onNavOrderMoved(
        state: SettingsState,
        event: SettingsEvent.NavOrderMoved,
    ): SettingsReduction {
        val order = WorkbenchDestination.orderedPrimary(state.preferences.navOrder).map { it.id }
        val index = order.indexOf(event.destinationId)
        if (index < 0 || event.direction == 0) return state.reduction()
        val target = (index + if (event.direction > 0) 1 else -1).coerceIn(0, order.lastIndex)
        if (target == index) return state.reduction()
        val moved = order.toMutableList().apply { add(target, removeAt(index)) }
        return save(
            state,
            SettingsAppearanceMapper.withNavOrder(state.preferences, moved),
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
        state: SettingsState,
        event: SettingsEvent.ShortcutRebindRequested,
    ): SettingsReduction {
        val id = WorkbenchShortcutId.entries.firstOrNull { it.stableId == event.actionId }
            ?: return state.reduction()
        val chord = WorkbenchShortcuts.decodeChord(event.chordSpec)
            ?: return state.copy(
                feedback = SettingsFeedback.Failed("无法识别这个按键"),
            ).reduction()
        val conflict = WorkbenchShortcuts.conflict(
            overrides = state.preferences.shortcutOverrides,
            actionId = id,
            slot = event.slot,
            candidate = chord,
        )
        if (conflict != null) {
            return state.copy(
                feedback = SettingsFeedback.Failed(
                    "${chord.label} 已被「${conflict.action}」使用",
                ),
            ).reduction()
        }
        val key = WorkbenchShortcuts.overrideKey(id, event.slot)
        return save(
            state,
            SettingsAppearanceMapper.withShortcutOverride(
                state.preferences,
                key,
                event.chordSpec,
            ),
            state.themeSelection,
        )
    }

    private fun onShortcutReset(
        state: SettingsState,
        event: SettingsEvent.ShortcutResetRequested,
    ): SettingsReduction {
        val next = SettingsAppearanceMapper.withoutShortcutOverrides(
            state.preferences,
            event.actionId,
            event.slot,
        )
        if (next.shortcutOverrides == state.preferences.shortcutOverrides) {
            return state.reduction()
        }
        return save(state, next, state.themeSelection)
    }

    private fun onSourcesRequested(state: SettingsState): SettingsReduction {
        if (state.sourcesLoaded || state.sourcesLoading) return state.reduction()
        return state.copy(sourcesLoading = true).reduction(SettingsEffect.LoadSources)
    }

    private fun onConfirmReset(state: SettingsState): SettingsReduction {
        val defaults = AppearancePreferences()
        val theme = SettingsAppearanceMapper.themeChoice(defaults.themeMode)
        val revision = state.revision + 1
        val next = state.copy(
            preferences = defaults,
            themeSelection = theme,
            revision = revision,
            saving = true,
            showResetConfirm = false,
            feedback = null,
        )
        return SettingsReduction(
            next,
            listOf(SettingsEffect.Reset(defaults, theme, revision)),
        )
    }

    private fun onSaveSucceeded(
        state: SettingsState,
        revision: Long,
        saved: SettingsSnapshot,
        feedback: SettingsFeedback,
    ): SettingsReduction {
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
        state: SettingsState,
        revision: Long,
        message: String?,
    ): SettingsReduction {
        if (revision != state.revision) return state.reduction()
        return rollback(
            state,
            message ?: "设置未保存，已恢复上一次的值",
        )
    }

    private fun onResetFailed(
        state: SettingsState,
        revision: Long,
        message: String?,
    ): SettingsReduction {
        if (revision != state.revision) return state.reduction()
        return rollback(
            state,
            message ?: "恢复默认失败，已保留当前设置",
        )
    }

    private fun rollback(state: SettingsState, message: String): SettingsReduction {
        val saved = state.lastSaved
        return state.copy(
            preferences = saved.preferences,
            themeSelection = saved.themeSelection,
            saving = false,
            feedback = SettingsFeedback.Failed(message),
        ).reduction()
    }

    private fun stepDelta(direction: Int): Int = when {
        direction > 0 -> 1
        direction < 0 -> -1
        else -> 0
    }
}

internal fun SettingsState.reduction(
    vararg effects: SettingsEffect,
): SettingsReduction = SettingsReduction(this, effects.toList())
