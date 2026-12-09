package ai.saniou.thread.feature.settings

import ai.saniou.coreui.components.primitives.ThreadButton
import ai.saniou.coreui.components.primitives.ThreadButtonSize
import ai.saniou.coreui.components.primitives.ThreadButtonVariant
import ai.saniou.coreui.components.primitives.ThreadChip
import ai.saniou.coreui.components.primitives.ThreadChipRow
import ai.saniou.coreui.components.primitives.ThreadDivider
import ai.saniou.coreui.components.primitives.ThreadDividerInset
import ai.saniou.coreui.components.primitives.ThreadTag
import ai.saniou.coreui.components.primitives.ThreadTextField
import ai.saniou.coreui.components.theme.ThreadTheme
import ai.saniou.thread.domain.model.block.BlockHideMode
import ai.saniou.thread.domain.model.block.ContentBlockScopeKind
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

const val SETTINGS_BLOCK_SECTION_TAG: String = "settings-block"
const val SETTINGS_BLOCK_KEYWORD_FIELD_TAG: String = "settings-block-keyword"
const val SETTINGS_BLOCK_USER_FIELD_TAG: String = "settings-block-user"
const val SETTINGS_BLOCK_ADD_KEYWORD_TAG: String = "settings-block-add-keyword"
const val SETTINGS_BLOCK_ADD_USER_TAG: String = "settings-block-add-user"
const val SETTINGS_BLOCK_HIDE_MODE_TAG: String = "settings-block-hide-mode"

/**
 * Settings -> 屏蔽规则.
 *
 * One list, one add form, one hide-mode row. Every rule kind and every scope is managed here
 * because the filter that applies them is also single: the reader's 屏蔽作者 menu item and this
 * page write the same store, so a rule can be inspected and removed in exactly one place.
 *
 * The scope fields are free text on purpose. The settings page does not own a board/topic
 * catalog, and a dropdown of invented boards would be a fabricated choice; blank means global,
 * and a rule that names a source/board only fires there (see `ContentBlockMatcher`).
 */
@Composable
internal fun SettingsBlockSection(
    block: SettingsBlock,
    enabled: Boolean,
    onEvent: (SettingsEvent) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val spacing = ThreadTheme.spacing
    val active = enabled && !block.writing
    Column(modifier = modifier.fillMaxWidth().testTag(SETTINGS_BLOCK_SECTION_TAG)) {
        when {
            block.loadError != null -> BlockNote(
                "屏蔽规则读取失败：${block.loadError}",
                error = true,
            )

            !block.loaded -> BlockNote("正在读取屏蔽规则…")
            block.rules.isEmpty() -> BlockNote("还没有屏蔽规则。添加后，帖内楼层、楼中楼、信息流、搜索结果与通知都会按规则隐藏。")
            else -> Unit
        }

        block.rules.forEachIndexed { index, rule ->
            if (index > 0) ThreadDivider(inset = ThreadDividerInset.Start16)
            BlockRuleRowItem(
                rule = rule,
                enabled = active,
                onRemove = { onEvent(SettingsBlockEvent.RemoveRule(rule.id)) },
            )
        }

        ThreadDivider(inset = ThreadDividerInset.Start16)
        BlockScopePicker(block = block, enabled = active, onEvent = onEvent)

        ThreadDivider(inset = ThreadDividerInset.Start16)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = spacing.s5, vertical = spacing.s4),
            verticalArrangement = Arrangement.spacedBy(spacing.s2),
        ) {
            ThreadTextField(
                value = block.keywordDraft,
                onValueChange = { onEvent(SettingsBlockEvent.KeywordDraftChanged(it)) },
                placeholder = "关键词，多个用空格或逗号分隔（需全部出现）",
                singleLine = true,
                enabled = active,
                modifier = Modifier.fillMaxWidth(),
                fieldModifier = Modifier.testTag(SETTINGS_BLOCK_KEYWORD_FIELD_TAG),
            )
            Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
                ThreadButton(
                    onClick = { onEvent(SettingsBlockEvent.AddKeyword) },
                    text = "添加关键词",
                    variant = ThreadButtonVariant.Secondary,
                    size = ThreadButtonSize.Compact,
                    enabled = active && block.canAddKeyword,
                    modifier = Modifier.testTag(SETTINGS_BLOCK_ADD_KEYWORD_TAG),
                )
            }
        }

        ThreadDivider(inset = ThreadDividerInset.Start16)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = spacing.s5, vertical = spacing.s4),
            verticalArrangement = Arrangement.spacedBy(spacing.s2),
        ) {
            ThreadTextField(
                value = block.userDraft,
                onValueChange = { onEvent(SettingsBlockEvent.UserDraftChanged(it)) },
                placeholder = "用户名（或用户 ID）",
                singleLine = true,
                enabled = active,
                modifier = Modifier.fillMaxWidth(),
                fieldModifier = Modifier.testTag(SETTINGS_BLOCK_USER_FIELD_TAG),
            )
            Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
                ThreadButton(
                    onClick = { onEvent(SettingsBlockEvent.AddUser) },
                    text = "屏蔽用户",
                    variant = ThreadButtonVariant.Secondary,
                    size = ThreadButtonSize.Compact,
                    enabled = active && block.canAddUser,
                    modifier = Modifier.testTag(SETTINGS_BLOCK_ADD_USER_TAG),
                )
            }
        }

        ThreadDivider(inset = ThreadDividerInset.Start16)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = spacing.s5, vertical = spacing.s4),
            verticalArrangement = Arrangement.spacedBy(spacing.s3),
        ) {
            Text(
                text = "被屏蔽的行怎么显示",
                style = typography.uiBody,
                color = colors.ink,
            )
            ThreadChipRow(modifier = Modifier.fillMaxWidth().testTag(SETTINGS_BLOCK_HIDE_MODE_TAG)) {
                SettingsBlockReducer.hideModes.forEach { mode ->
                    ThreadChip(
                        label = BlockRuleFormat.hideModeLabel(mode),
                        onClick = { onEvent(SettingsBlockEvent.HideModeSelected(mode)) },
                        selected = block.hideMode == mode,
                        enabled = active,
                    )
                }
            }
            Text(
                text = when (block.hideMode) {
                    BlockHideMode.TIP -> "被屏蔽的楼层保留位置，显示「已屏蔽」提示条，可按行显示或一键显示。"
                    BlockHideMode.HIDDEN -> "被屏蔽的行不占位置，只在上方统计里说明隐藏了多少条。"
                },
                style = typography.meta,
                color = colors.inkMuted,
            )
        }

        block.feedback?.let { feedback ->
            BlockNote(
                text = when (feedback) {
                    is SettingsFeedback.Failed -> feedback.message
                    SettingsFeedback.Saved -> "屏蔽规则已保存"
                    SettingsFeedback.Reset -> "屏蔽规则已恢复默认"
                },
                error = feedback.isError,
            )
        }
    }
}

@Composable
private fun BlockRuleRowItem(
    rule: BlockRuleRow,
    enabled: Boolean,
    onRemove: () -> Unit,
) {
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val spacing = ThreadTheme.spacing
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .padding(start = spacing.s5, end = spacing.s2, top = spacing.s3, bottom = spacing.s3),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.s3),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.s2),
            ) {
                ThreadTag(text = if (rule.isUserRule) "用户" else "关键词")
                Text(
                    text = rule.title,
                    style = typography.uiBody,
                    color = colors.ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text(
                text = "${rule.meta} · ${rule.scopeLabel}",
                style = typography.micro,
                color = colors.inkMuted,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        ThreadButton(
            onClick = onRemove,
            text = "删除",
            variant = ThreadButtonVariant.Quiet,
            size = ThreadButtonSize.Compact,
            enabled = enabled,
            contentDescription = "删除屏蔽规则 ${rule.title}",
            modifier = Modifier.testTag("settings-block-remove-${rule.id}"),
        )
    }
}

@Composable
private fun BlockScopePicker(
    block: SettingsBlock,
    enabled: Boolean,
    onEvent: (SettingsEvent) -> Unit,
) {
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val spacing = ThreadTheme.spacing
    val draft = block.scopeDraft
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = spacing.s5, vertical = spacing.s4),
        verticalArrangement = Arrangement.spacedBy(spacing.s2),
    ) {
        Text(text = "新规则的作用范围", style = typography.uiBody, color = colors.ink)
        ThreadChipRow(modifier = Modifier.fillMaxWidth()) {
            SettingsBlockReducer.scopeKinds.forEach { kind ->
                ThreadChip(
                    label = SettingsBlockReducer.scopeKindLabel(kind),
                    onClick = { onEvent(SettingsBlockEvent.ScopeKindChanged(kind)) },
                    selected = draft.kind == kind,
                    enabled = enabled,
                )
            }
        }
        if (draft.kind != ContentBlockScopeKind.GLOBAL) {
            ThreadTextField(
                value = draft.sourceId,
                onValueChange = { onEvent(SettingsBlockEvent.ScopeSourceChanged(it)) },
                placeholder = "来源 ID（例如 discourse）",
                singleLine = true,
                enabled = enabled,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        if (draft.kind == ContentBlockScopeKind.CHANNEL || draft.kind == ContentBlockScopeKind.TOPIC) {
            ThreadTextField(
                value = draft.targetId,
                onValueChange = { onEvent(SettingsBlockEvent.ScopeTargetChanged(it)) },
                placeholder = if (draft.kind == ContentBlockScopeKind.CHANNEL) {
                    "版块 ID"
                } else {
                    "主题 ID"
                },
                singleLine = true,
                enabled = enabled,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        Text(
            text = "留空表示全部来源；只填来源表示该来源全局生效。",
            style = typography.micro,
            color = colors.inkMuted,
        )
    }
}

@Composable
private fun BlockNote(text: String, error: Boolean = false) {
    Text(
        text = text,
        style = ThreadTheme.typography.meta,
        color = if (error) ThreadTheme.colors.danger else ThreadTheme.colors.inkMuted,
        modifier = Modifier.padding(
            horizontal = ThreadTheme.spacing.s5,
            vertical = ThreadTheme.spacing.s4,
        ),
    )
}
