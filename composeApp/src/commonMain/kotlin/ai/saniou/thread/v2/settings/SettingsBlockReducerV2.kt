package ai.saniou.thread.v2.settings

import ai.saniou.thread.domain.model.block.BlockHideMode
import ai.saniou.thread.domain.model.block.ContentBlock
import ai.saniou.thread.domain.model.block.ContentBlockScopeKind

/**
 * Pure reducer for the 屏蔽规则 slice.
 *
 * It owns no I/O: an add/remove/toggle becomes an effect the store executes, and the store feeds
 * the repository's own answer back through [SettingsBlockEventV2.BlockWriteSucceeded]. That is
 * why a failed write can restore the previous list exactly instead of leaving an optimistic row
 * that never existed on disk.
 */
object SettingsBlockReducerV2 {

    fun reduce(state: SettingsStateV2, event: SettingsBlockEventV2): SettingsReductionV2 =
        when (event) {
            SettingsBlockEventV2.BlocksRequested -> state.copy(
                block = state.block.copy(loading = true, loadError = null),
            ).reduction(SettingsEffectV2.LoadBlocks)

            is SettingsBlockEventV2.BlocksLoaded -> state.copy(
                block = state.block.copy(
                    rules = event.rules.map(BlockRuleFormatV2::row),
                    hideMode = event.hideMode,
                    loaded = true,
                    loading = false,
                    loadError = null,
                ),
            ).reduction()

            is SettingsBlockEventV2.BlocksLoadFailed -> state.copy(
                block = state.block.copy(
                    loading = false,
                    loadError = event.message,
                ),
            ).reduction()

            is SettingsBlockEventV2.KeywordDraftChanged -> state.copy(
                block = state.block.copy(keywordDraft = event.value),
            ).reduction()

            is SettingsBlockEventV2.UserDraftChanged -> state.copy(
                block = state.block.copy(userDraft = event.value),
            ).reduction()

            is SettingsBlockEventV2.ScopeKindChanged -> state.copy(
                block = state.block.copy(
                    scopeDraft = state.block.scopeDraft.copy(kind = event.kind),
                ),
            ).reduction()

            is SettingsBlockEventV2.ScopeSourceChanged -> state.copy(
                block = state.block.copy(
                    scopeDraft = state.block.scopeDraft.copy(sourceId = event.value),
                ),
            ).reduction()

            is SettingsBlockEventV2.ScopeTargetChanged -> state.copy(
                block = state.block.copy(
                    scopeDraft = state.block.scopeDraft.copy(targetId = event.value),
                ),
            ).reduction()

            SettingsBlockEventV2.AddKeyword -> addKeyword(state)
            SettingsBlockEventV2.AddUser -> addUser(state)

            is SettingsBlockEventV2.RemoveRule -> state.copy(
                block = state.block.copy(writing = true, feedback = null),
            ).reduction(SettingsEffectV2.BlockWrite(SettingsBlockEffectV2.RemoveRule(event.id)))

            is SettingsBlockEventV2.HideModeSelected ->
                if (event.mode == state.block.hideMode) {
                    state.reduction()
                } else {
                    state.copy(block = state.block.copy(writing = true, feedback = null))
                        .reduction(
                            SettingsEffectV2.BlockWrite(SettingsBlockEffectV2.SaveHideMode(event.mode)),
                        )
                }

            is SettingsBlockEventV2.BlockWriteSucceeded -> state.copy(
                block = state.block.copy(
                    rules = event.rules.map(BlockRuleFormatV2::row),
                    hideMode = event.hideMode,
                    loaded = true,
                    writing = false,
                    keywordDraft = "",
                    userDraft = "",
                    feedback = SettingsFeedbackV2.Saved,
                ),
            ).reduction()

            is SettingsBlockEventV2.BlockWriteFailed -> state.copy(
                block = state.block.copy(
                    writing = false,
                    feedback = SettingsFeedbackV2.Failed(event.message ?: "屏蔽规则写入失败"),
                ),
            ).reduction()

            SettingsBlockEventV2.DismissBlockFeedback -> state.copy(
                block = state.block.copy(feedback = null),
            ).reduction()
        }

    private fun addKeyword(state: SettingsStateV2): SettingsReductionV2 {
        val draft = state.block
        if (!draft.canAddKeyword) return state.reduction()
        val scope = BlockRuleFormatV2.scopeOf(draft.scopeDraft)
            ?: return state.copy(
                block = draft.copy(feedback = SettingsFeedbackV2.Failed("请填写来源与版块/主题")),
            ).reduction()
        val keywords = draft.keywordDraft.split(',', '，', ' ', '\n')
            .map { it.trim() }
            .filter { it.isNotEmpty() }
        if (keywords.isEmpty()) {
            return state.copy(
                block = draft.copy(feedback = SettingsFeedbackV2.Failed("关键词不能为空")),
            ).reduction()
        }
        return state.copy(block = draft.copy(writing = true, feedback = null))
            .reduction(SettingsEffectV2.BlockWrite(SettingsBlockEffectV2.AddKeyword(keywords, scope)))
    }

    private fun addUser(state: SettingsStateV2): SettingsReductionV2 {
        val draft = state.block
        if (!draft.canAddUser) return state.reduction()
        val scope = BlockRuleFormatV2.scopeOf(draft.scopeDraft)
            ?: return state.copy(
                block = draft.copy(feedback = SettingsFeedbackV2.Failed("请填写来源与版块/主题")),
            ).reduction()
        val name = draft.userDraft.trim()
        if (name.isEmpty()) {
            return state.copy(
                block = draft.copy(feedback = SettingsFeedbackV2.Failed("用户不能为空")),
            ).reduction()
        }
        return state.copy(block = draft.copy(writing = true, feedback = null))
            .reduction(
                SettingsEffectV2.BlockWrite(
                    SettingsBlockEffectV2.AddUser(userName = name, scope = scope),
                ),
            )
    }

    /** The scope picker only offers the kinds a rule can really express. */
    val scopeKinds: List<ContentBlockScopeKind> = ContentBlockScopeKind.entries

    /** Human label of a scope kind, used by the picker chips. */
    fun scopeKindLabel(kind: ContentBlockScopeKind): String = when (kind) {
        ContentBlockScopeKind.GLOBAL -> "全部"
        ContentBlockScopeKind.SOURCE -> "按来源"
        ContentBlockScopeKind.CHANNEL -> "按版块"
        ContentBlockScopeKind.TOPIC -> "按主题"
    }

    /** Mode list for the hide-mode row, in a stable order. */
    val hideModes: List<BlockHideMode> = listOf(BlockHideMode.TIP, BlockHideMode.HIDDEN)
}

/** Effects the Settings store executes for this slice. */
sealed interface SettingsBlockEffectV2 {
    data class AddKeyword(
        val keywords: List<String>,
        val scope: ai.saniou.thread.domain.model.block.ContentBlockScope,
    ) : SettingsBlockEffectV2

    data class AddUser(
        val userName: String,
        val scope: ai.saniou.thread.domain.model.block.ContentBlockScope,
    ) : SettingsBlockEffectV2

    data class RemoveRule(val id: Long) : SettingsBlockEffectV2

    data class SaveHideMode(val mode: BlockHideMode) : SettingsBlockEffectV2
}

/** Convenience for the store: the rules as the reducer expects them. */
internal fun List<ContentBlock>.toBlockRows(): List<BlockRuleRowV2> = map(BlockRuleFormatV2::row)
