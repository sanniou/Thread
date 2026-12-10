package ai.saniou.thread.feature.settings

import ai.saniou.thread.domain.model.block.BlockHideMode
import ai.saniou.thread.domain.model.block.ContentBlock
import ai.saniou.thread.domain.model.block.ContentBlockPreferences
import ai.saniou.thread.domain.model.block.ContentBlockScopeKind
import ai.saniou.thread.domain.model.block.ContentBlockType
import androidx.compose.runtime.Immutable

/** One rule as the settings list prints it. */
@Immutable
data class BlockRuleRow(
    val id: Long,
    val title: String,
    val meta: String,
    val scopeLabel: String,
    val isUserRule: Boolean,
)

/**
 * 屏蔽规则 slice: the rule list, the draft of a new rule and the hide mode.
 *
 * This is the one place rules are created and removed; the reader's 屏蔽作者 menu item and this
 * list write through the same repository, so the two never disagree. [rules] is the persisted
 * truth as last read — an empty list means "no rules", not "not loaded yet", which is why
 * [loaded] exists beside it.
 */
@Immutable
data class SettingsBlock(
    val rules: List<BlockRuleRow> = emptyList(),
    val loaded: Boolean = false,
    val loading: Boolean = false,
    val loadError: String? = null,
    val hideMode: BlockHideMode = BlockHideMode.TIP,
    val keywordDraft: String = "",
    val userDraft: String = "",
    /** Scope the next added rule gets; [ContentBlockScopeKind.GLOBAL] by default. */
    val scopeDraft: BlockScopeDraft = BlockScopeDraft(),
    val writing: Boolean = false,
    val feedback: SettingsFeedback? = null,
) {
    val canAddKeyword: Boolean
        get() = !writing && keywordDraft.trim().isNotEmpty()

    val canAddUser: Boolean
        get() = !writing && userDraft.trim().isNotEmpty()
}

/**
 * The scope picker's raw text.
 *
 * A rule can be narrowed to one source (and one board/thread inside it) only when the reader
 * typed the ids themselves: the settings page does not know the catalog of every board, and
 * inventing one would be a fabricated choice. Blank source id means global.
 */
@Immutable
data class BlockScopeDraft(
    val kind: ContentBlockScopeKind = ContentBlockScopeKind.GLOBAL,
    val sourceId: String = "",
    val targetId: String = "",
)

sealed interface SettingsBlockEvent : SettingsEvent {
    data object BlocksRequested : SettingsBlockEvent

    data class BlocksLoaded(
        val rules: List<ContentBlock>,
        val hideMode: BlockHideMode,
    ) : SettingsBlockEvent

    data class BlocksLoadFailed(val message: String) : SettingsBlockEvent

    data class KeywordDraftChanged(val value: String) : SettingsBlockEvent
    data class UserDraftChanged(val value: String) : SettingsBlockEvent

    data class ScopeKindChanged(val kind: ContentBlockScopeKind) : SettingsBlockEvent
    data class ScopeSourceChanged(val value: String) : SettingsBlockEvent
    data class ScopeTargetChanged(val value: String) : SettingsBlockEvent

    data object AddKeyword : SettingsBlockEvent
    data object AddUser : SettingsBlockEvent

    data class RemoveRule(val id: Long) : SettingsBlockEvent

    data class HideModeSelected(val mode: BlockHideMode) : SettingsBlockEvent

    /** The write finished; [rules]/[hideMode] are the values the store read back. */
    data class BlockWriteSucceeded(
        val rules: List<ContentBlock>,
        val hideMode: BlockHideMode,
    ) : SettingsBlockEvent

    data class BlockWriteFailed(val message: String?) : SettingsBlockEvent

    data object DismissBlockFeedback : SettingsBlockEvent
}

/** Presentation mapping kept in one place so the reducer and the row agree. */
internal object BlockRuleFormat {

    fun row(rule: ContentBlock): BlockRuleRow {
        val title = when (rule.type) {
            ContentBlockType.KEYWORD -> rule.keywords.joinToString(" ")
            ContentBlockType.USER -> rule.userName ?: rule.userId.orEmpty()
            ContentBlockType.POST -> rule.scope.targetId.orEmpty()
        }
        val meta = when (rule.type) {
            ContentBlockType.KEYWORD -> "关键词：正文需同时包含全部关键词"
            ContentBlockType.USER -> rule.userId
                ?.takeIf { it.isNotBlank() }
                ?.let { "用户 ID：$it" }
                ?: "按用户名匹配"
            ContentBlockType.POST -> "按楼层 ID 隐藏这一楼"
        }
        return BlockRuleRow(
            id = rule.id,
            title = title.ifBlank { "（空规则）" },
            meta = meta,
            scopeLabel = scopeLabel(rule),
            isUserRule = rule.type == ContentBlockType.USER,
        )
    }

    fun scopeLabel(rule: ContentBlock): String = when (rule.scope.kind) {
        ContentBlockScopeKind.GLOBAL -> "全部来源"
        ContentBlockScopeKind.SOURCE -> "仅 ${rule.scope.sourceId}"
        ContentBlockScopeKind.CHANNEL -> "${rule.scope.sourceId} · 版块 ${rule.scope.targetId}"
        ContentBlockScopeKind.TOPIC -> "${rule.scope.sourceId} · 主题 ${rule.scope.targetId}"
        ContentBlockScopeKind.POST -> "${rule.scope.sourceId} · 楼层 ${rule.scope.targetId}"
    }

    /** The scope a draft describes, or `null` when the draft is not usable yet. */
    fun scopeOf(draft: BlockScopeDraft): ai.saniou.thread.domain.model.block.ContentBlockScope? {
        val source = draft.sourceId.trim()
        val target = draft.targetId.trim()
        return when (draft.kind) {
            ContentBlockScopeKind.GLOBAL -> ai.saniou.thread.domain.model.block.ContentBlockScope.Global
            ContentBlockScopeKind.SOURCE ->
                source.takeIf { it.isNotEmpty() }
                    ?.let(ai.saniou.thread.domain.model.block.ContentBlockScope::source)
            ContentBlockScopeKind.CHANNEL ->
                if (source.isNotEmpty() && target.isNotEmpty()) {
                    ai.saniou.thread.domain.model.block.ContentBlockScope.channel(source, target)
                } else {
                    null
                }
            ContentBlockScopeKind.TOPIC ->
                if (source.isNotEmpty() && target.isNotEmpty()) {
                    ai.saniou.thread.domain.model.block.ContentBlockScope.topic(source, target)
                } else {
                    null
                }
            ContentBlockScopeKind.POST ->
                if (source.isNotEmpty() && target.isNotEmpty()) {
                    ai.saniou.thread.domain.model.block.ContentBlockScope.post(source, target)
                } else {
                    null
                }
        }
    }

    fun hideModeLabel(mode: BlockHideMode): String = when (mode) {
        BlockHideMode.TIP -> "显示「已屏蔽」提示条"
        BlockHideMode.HIDDEN -> "完全隐藏被屏蔽的行"
    }
}

/** Persisted default when nothing was ever saved. */
internal val DefaultBlockPreferences: ContentBlockPreferences = ContentBlockPreferences.Default
