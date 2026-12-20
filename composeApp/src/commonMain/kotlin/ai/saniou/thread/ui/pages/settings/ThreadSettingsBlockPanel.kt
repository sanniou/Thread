package ai.saniou.thread.ui.pages.settings

import ai.saniou.coreui.design.primitives.ThreadButton
import ai.saniou.coreui.design.primitives.ThreadButtonSize
import ai.saniou.coreui.design.primitives.ThreadButtonVariant
import ai.saniou.coreui.design.primitives.ThreadChip
import ai.saniou.coreui.design.primitives.ThreadChipVariant
import ai.saniou.coreui.design.primitives.ThreadField
import ai.saniou.coreui.design.primitives.ThreadHairline
import ai.saniou.coreui.design.primitives.ThreadRow
import ai.saniou.coreui.design.tokens.ThreadTheme
import ai.saniou.thread.domain.model.block.BlockHideMode
import ai.saniou.thread.domain.model.block.ContentBlockScopeKind
import ai.saniou.thread.feature.settings.BlockRuleFormat
import ai.saniou.thread.feature.settings.SettingsBlock
import ai.saniou.thread.feature.settings.SettingsBlockEvent
import ai.saniou.thread.feature.settings.SettingsBlockReducer
import ai.saniou.thread.feature.settings.SettingsEvent
import ai.saniou.thread.feature.settings.SettingsFeedback
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag

const val SETTINGS_BLOCK_SECTION_TAG: String = "settings-block"
const val SETTINGS_BLOCK_KEYWORD_FIELD_TAG: String = "settings-block-keyword"
const val SETTINGS_BLOCK_USER_FIELD_TAG: String = "settings-block-user"
const val SETTINGS_BLOCK_ADD_KEYWORD_TAG: String = "settings-block-add-keyword"
const val SETTINGS_BLOCK_ADD_USER_TAG: String = "settings-block-add-user"
const val SETTINGS_BLOCK_HIDE_MODE_TAG: String = "settings-block-hide-mode"

/**
 * 屏蔽规则: one list, one add form, one hide-mode row.
 *
 * The filter that applies these rules is single, so the management surface is too.
 * Scope ids are typed by the reader because the settings page does not own a board
 * catalog; inventing a dropdown would offer boards that may not exist.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SettingsBlockPanel(
    block: SettingsBlock,
    enabled: Boolean,
    onEvent: (SettingsEvent) -> Unit,
    modifier: Modifier = Modifier,
) {
    val active = enabled && !block.writing
    Column(modifier = modifier.fillMaxWidth().testTag(SETTINGS_BLOCK_SECTION_TAG)) {
        PanelTitle("屏蔽规则", "屏蔽的作者、关键词与楼层在阅读、信息流、搜索和通知里统一生效")

        when {
            block.loadError != null -> SettingsNote("屏蔽规则读取失败：${block.loadError}", error = true)
            !block.loaded -> SettingsNote("正在读取屏蔽规则…")
            block.rules.isEmpty() -> SettingsNote(
                "还没有屏蔽规则。添加后，帖内楼层、楼中楼、信息流、搜索结果与通知都会按规则隐藏。",
            )
        }

        block.rules.forEachIndexed { index, rule ->
            if (index > 0) ThreadHairline()
            ThreadRow(
                title = rule.title,
                meta = "${rule.meta} · ${rule.scopeLabel}",
                leading = {
                    ThreadChip(
                        label = if (rule.isUserRule) "用户" else "关键词",
                        variant = ThreadChipVariant.Tag,
                    )
                },
                trailing = {
                    ThreadButton(
                        text = "删除",
                        onClick = { onEvent(SettingsBlockEvent.RemoveRule(rule.id)) },
                        variant = ThreadButtonVariant.Ghost,
                        size = ThreadButtonSize.Small,
                        enabled = active,
                        modifier = Modifier.testTag("settings-block-remove-${rule.id}"),
                    )
                },
            )
        }

        ThreadHairline()
        BlockScopePicker(block = block, enabled = active, onEvent = onEvent)

        ThreadHairline()
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = ThreadTheme.spacing.s8),
            verticalArrangement = Arrangement.spacedBy(ThreadTheme.spacing.s8),
        ) {
            ThreadField(
                value = block.keywordDraft,
                onValueChange = { onEvent(SettingsBlockEvent.KeywordDraftChanged(it)) },
                placeholder = "关键词，多个用空格或逗号分隔（需全部出现）",
                enabled = active,
                modifier = Modifier.testTag(SETTINGS_BLOCK_KEYWORD_FIELD_TAG),
                fieldContentDescription = "屏蔽关键词",
                onSearch = { onEvent(SettingsBlockEvent.AddKeyword) },
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
            ) {
                ThreadButton(
                    text = "添加关键词",
                    onClick = { onEvent(SettingsBlockEvent.AddKeyword) },
                    variant = ThreadButtonVariant.Secondary,
                    size = ThreadButtonSize.Small,
                    enabled = active && block.canAddKeyword,
                    modifier = Modifier.testTag(SETTINGS_BLOCK_ADD_KEYWORD_TAG),
                )
            }
        }

        ThreadHairline()
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = ThreadTheme.spacing.s8),
            verticalArrangement = Arrangement.spacedBy(ThreadTheme.spacing.s8),
        ) {
            ThreadField(
                value = block.userDraft,
                onValueChange = { onEvent(SettingsBlockEvent.UserDraftChanged(it)) },
                placeholder = "用户名（或用户 ID）",
                enabled = active,
                modifier = Modifier.testTag(SETTINGS_BLOCK_USER_FIELD_TAG),
                onSearch = { onEvent(SettingsBlockEvent.AddUser) },
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
            ) {
                ThreadButton(
                    text = "屏蔽用户",
                    onClick = { onEvent(SettingsBlockEvent.AddUser) },
                    variant = ThreadButtonVariant.Secondary,
                    size = ThreadButtonSize.Small,
                    enabled = active && block.canAddUser,
                    modifier = Modifier.testTag(SETTINGS_BLOCK_ADD_USER_TAG),
                )
            }
        }

        ThreadHairline()
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = ThreadTheme.spacing.s8),
            verticalArrangement = Arrangement.spacedBy(ThreadTheme.spacing.s8),
        ) {
            SettingsLabel("被屏蔽的行怎么显示")
            FlowRow(
                modifier = Modifier.fillMaxWidth().testTag(SETTINGS_BLOCK_HIDE_MODE_TAG),
                horizontalArrangement = Arrangement.spacedBy(ThreadTheme.spacing.s8),
                verticalArrangement = Arrangement.spacedBy(ThreadTheme.spacing.s4),
            ) {
                SettingsBlockReducer.hideModes.forEach { mode ->
                    ThreadChip(
                        label = BlockRuleFormat.hideModeLabel(mode),
                        selected = block.hideMode == mode,
                        enabled = active,
                        onClick = { onEvent(SettingsBlockEvent.HideModeSelected(mode)) },
                    )
                }
            }
            SettingsNote(
                when (block.hideMode) {
                    BlockHideMode.TIP -> "被屏蔽的楼层保留位置，显示「已屏蔽」提示条，可按行显示或一键显示。"
                    BlockHideMode.HIDDEN -> "被屏蔽的行不占位置，只在上方统计里说明隐藏了多少条。"
                },
            )
        }

        block.feedback?.let { feedback ->
            SettingsInlineBanner(
                message = when (feedback) {
                    is SettingsFeedback.Failed -> feedback.message
                    SettingsFeedback.Saved -> "屏蔽规则已保存"
                    SettingsFeedback.Reset -> "屏蔽规则已恢复默认"
                },
                isError = feedback.isError,
                onDismiss = { onEvent(SettingsBlockEvent.DismissBlockFeedback) },
                modifier = Modifier.testTag("settings-block-feedback"),
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BlockScopePicker(
    block: SettingsBlock,
    enabled: Boolean,
    onEvent: (SettingsEvent) -> Unit,
) {
    val draft = block.scopeDraft
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = ThreadTheme.spacing.s8),
        verticalArrangement = Arrangement.spacedBy(ThreadTheme.spacing.s8),
    ) {
        SettingsLabel("新规则的作用范围")
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(ThreadTheme.spacing.s8),
            verticalArrangement = Arrangement.spacedBy(ThreadTheme.spacing.s4),
        ) {
            SettingsBlockReducer.scopeKinds.forEach { kind ->
                ThreadChip(
                    label = SettingsBlockReducer.scopeKindLabel(kind),
                    selected = draft.kind == kind,
                    enabled = enabled,
                    onClick = { onEvent(SettingsBlockEvent.ScopeKindChanged(kind)) },
                )
            }
        }
        if (draft.kind != ContentBlockScopeKind.GLOBAL) {
            ThreadField(
                value = draft.sourceId,
                onValueChange = { onEvent(SettingsBlockEvent.ScopeSourceChanged(it)) },
                placeholder = "来源 ID（例如 discourse）",
                enabled = enabled,
            )
        }
        if (draft.kind == ContentBlockScopeKind.CHANNEL ||
            draft.kind == ContentBlockScopeKind.TOPIC
        ) {
            ThreadField(
                value = draft.targetId,
                onValueChange = { onEvent(SettingsBlockEvent.ScopeTargetChanged(it)) },
                placeholder = if (draft.kind == ContentBlockScopeKind.CHANNEL) "版块 ID" else "主题 ID",
                enabled = enabled,
            )
        }
        SettingsNote("留空表示全部来源；只填来源表示该来源全局生效。")
    }
}
