package ai.saniou.thread.feature.settings

import ai.saniou.thread.domain.model.block.BlockHideMode
import ai.saniou.thread.domain.model.block.ContentBlock
import ai.saniou.thread.domain.model.block.ContentBlockScopeKind

/**
 * Pure reducer for the 屏蔽规则 slice.
 *
 * It owns no I/O: an add/remove/toggle becomes an effect the store executes, and the store feeds
 * the repository's own answer back through [SettingsBlockEvent.BlockWriteSucceeded]. That is
 * why a failed write can restore the previous list exactly instead of leaving an optimistic row
 * that never existed on disk.
 */
object SettingsBlockReducer {

    fun reduce(state: SettingsState, event: SettingsBlockEvent): SettingsReduction =
        when (event) {
            SettingsBlockEvent.BlocksRequested -> state.copy(
                block = state.block.copy(loading = true, loadError = null),
            ).reduction(SettingsEffect.LoadBlocks)

            is SettingsBlockEvent.BlocksLoaded -> state.copy(
                block = state.block.copy(
                    rules = event.rules.map(BlockRuleFormat::row),
                    hideMode = event.hideMode,
                    loaded = true,
                    loading = false,
                    loadError = null,
                ),
            ).reduction()

            is SettingsBlockEvent.BlocksLoadFailed -> state.copy(
                block = state.block.copy(
                    loading = false,
                    loadError = event.message,
                ),
            ).reduction()

            is SettingsBlockEvent.KeywordDraftChanged -> state.copy(
                block = state.block.copy(keywordDraft = event.value),
            ).reduction()

            is SettingsBlockEvent.UserDraftChanged -> state.copy(
                block = state.block.copy(userDraft = event.value),
            ).reduction()

            is SettingsBlockEvent.ScopeKindChanged -> state.copy(
                block = state.block.copy(
                    scopeDraft = state.block.scopeDraft.copy(kind = event.kind),
                ),
            ).reduction()

            is SettingsBlockEvent.ScopeSourceChanged -> state.copy(
                block = state.block.copy(
                    scopeDraft = state.block.scopeDraft.copy(sourceId = event.value),
                ),
            ).reduction()

            is SettingsBlockEvent.ScopeTargetChanged -> state.copy(
                block = state.block.copy(
                    scopeDraft = state.block.scopeDraft.copy(targetId = event.value),
                ),
            ).reduction()

            SettingsBlockEvent.AddKeyword -> addKeyword(state)
            SettingsBlockEvent.AddUser -> addUser(state)

            is SettingsBlockEvent.RemoveRule -> state.copy(
                block = state.block.copy(writing = true, feedback = null),
            ).reduction(SettingsEffect.BlockWrite(SettingsBlockEffect.RemoveRule(event.id)))

            is SettingsBlockEvent.HideModeSelected ->
                if (event.mode == state.block.hideMode) {
                    state.reduction()
                } else {
                    state.copy(block = state.block.copy(writing = true, feedback = null))
                        .reduction(
                            SettingsEffect.BlockWrite(SettingsBlockEffect.SaveHideMode(event.mode)),
                        )
                }

            is SettingsBlockEvent.BlockWriteSucceeded -> state.copy(
                block = state.block.copy(
                    rules = event.rules.map(BlockRuleFormat::row),
                    hideMode = event.hideMode,
                    loaded = true,
                    writing = false,
                    keywordDraft = "",
                    userDraft = "",
                    feedback = SettingsFeedback.Saved,
                ),
            ).reduction()

            is SettingsBlockEvent.BlockWriteFailed -> state.copy(
                block = state.block.copy(
                    writing = false,
                    feedback = SettingsFeedback.Failed(event.message ?: "屏蔽规则写入失败"),
                ),
            ).reduction()

            SettingsBlockEvent.DismissBlockFeedback -> state.copy(
                block = state.block.copy(feedback = null),
            ).reduction()
        }

    private fun addKeyword(state: SettingsState): SettingsReduction {
        val draft = state.block
        if (!draft.canAddKeyword) return state.reduction()
        val scope = BlockRuleFormat.scopeOf(draft.scopeDraft)
            ?: return state.copy(
                block = draft.copy(feedback = SettingsFeedback.Failed("请填写来源与版块/主题")),
            ).reduction()
        val keywords = draft.keywordDraft.split(',', '，', ' ', '\n')
            .map { it.trim() }
            .filter { it.isNotEmpty() }
        if (keywords.isEmpty()) {
            return state.copy(
                block = draft.copy(feedback = SettingsFeedback.Failed("关键词不能为空")),
            ).reduction()
        }
        return state.copy(block = draft.copy(writing = true, feedback = null))
            .reduction(SettingsEffect.BlockWrite(SettingsBlockEffect.AddKeyword(keywords, scope)))
    }

    private fun addUser(state: SettingsState): SettingsReduction {
        val draft = state.block
        if (!draft.canAddUser) return state.reduction()
        val scope = BlockRuleFormat.scopeOf(draft.scopeDraft)
            ?: return state.copy(
                block = draft.copy(feedback = SettingsFeedback.Failed("请填写来源与版块/主题")),
            ).reduction()
        val name = draft.userDraft.trim()
        if (name.isEmpty()) {
            return state.copy(
                block = draft.copy(feedback = SettingsFeedback.Failed("用户不能为空")),
            ).reduction()
        }
        return state.copy(block = draft.copy(writing = true, feedback = null))
            .reduction(
                SettingsEffect.BlockWrite(
                    SettingsBlockEffect.AddUser(userName = name, scope = scope),
                ),
            )
    }

    /** The scope picker only offers the kinds a rule can really express; 按楼层 is created from the reader. */
    val scopeKinds: List<ContentBlockScopeKind> =
        ContentBlockScopeKind.entries.filter { it != ContentBlockScopeKind.POST }

    /** Human label of a scope kind, used by the picker chips. */
    fun scopeKindLabel(kind: ContentBlockScopeKind): String = when (kind) {
        ContentBlockScopeKind.GLOBAL -> "全部"
        ContentBlockScopeKind.SOURCE -> "按来源"
        ContentBlockScopeKind.CHANNEL -> "按版块"
        ContentBlockScopeKind.TOPIC -> "按主题"
        ContentBlockScopeKind.POST -> "按楼层"
    }

    /** Mode list for the hide-mode row, in a stable order. */
    val hideModes: List<BlockHideMode> = listOf(BlockHideMode.TIP, BlockHideMode.HIDDEN)
}

/** Effects the Settings store executes for this slice. */
sealed interface SettingsBlockEffect {
    data class AddKeyword(
        val keywords: List<String>,
        val scope: ai.saniou.thread.domain.model.block.ContentBlockScope,
    ) : SettingsBlockEffect

    data class AddUser(
        val userName: String,
        val scope: ai.saniou.thread.domain.model.block.ContentBlockScope,
    ) : SettingsBlockEffect

    data class RemoveRule(val id: Long) : SettingsBlockEffect

    data class SaveHideMode(val mode: BlockHideMode) : SettingsBlockEffect
}

/** Convenience for the store: the rules as the reducer expects them. */
internal fun List<ContentBlock>.toBlockRows(): List<BlockRuleRow> = map(BlockRuleFormat::row)
