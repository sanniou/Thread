package ai.saniou.thread.v2.channels

import ai.saniou.coreui.v2.patterns.ThreadSectionHeader
import ai.saniou.coreui.v2.patterns.ThreadSheetScaffold
import ai.saniou.coreui.v2.primitives.ThreadAvatar
import ai.saniou.coreui.v2.primitives.ThreadAvatarSizeV2
import ai.saniou.coreui.v2.primitives.ThreadButton
import ai.saniou.coreui.v2.primitives.ThreadButtonSize
import ai.saniou.coreui.v2.primitives.ThreadButtonVariant
import ai.saniou.coreui.v2.primitives.ThreadEmptyReasonV2
import ai.saniou.coreui.v2.primitives.ThreadEmptyState
import ai.saniou.coreui.v2.primitives.ThreadErrorState
import ai.saniou.coreui.v2.primitives.ThreadSpinner
import ai.saniou.coreui.v2.theme.ThreadSourceV2
import ai.saniou.coreui.v2.theme.ThreadThemeV2
import ai.saniou.thread.domain.model.forum.ForumRuleDetail
import ai.saniou.thread.domain.source.ChannelRoster
import ai.saniou.thread.domain.source.ChannelRosterMember
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

internal const val CHANNEL_RULES_SHEET_TAG = "v2-channel-rules-sheet"
internal const val CHANNEL_ROSTER_SHEET_TAG = "v2-channel-roster-sheet"

/**
 * 版规 sheet. Renders only the connector's payload: the title/preface and every rule block the
 * server sent, selectable. No chapter numbering or rule count is invented.
 */
@Composable
internal fun ChannelRulesSheetV2(
    state: ChannelStateV2,
    onEvent: (ChannelEventV2) -> Unit,
) {
    val sheet = state.forums.rules ?: return
    val channel = state.channel(sheet.channelId)
    val spacing = ThreadThemeV2.spacing

    ThreadSheetScaffold(
        title = "吧规",
        subtitle = channel?.title,
        onDismiss = { onEvent(ChannelForumEventV2.CloseRules) },
        dismissContentDescription = "关闭吧规",
        modifier = Modifier.testTag(CHANNEL_RULES_SHEET_TAG),
        actions = {
            ThreadButton(
                onClick = { onEvent(ChannelForumEventV2.RetryRules) },
                text = "刷新",
                variant = ThreadButtonVariant.Quiet,
                size = ThreadButtonSize.Compact,
                loading = sheet.phase == ChannelSheetPhaseV2.Loading,
                enabled = sheet.phase != ChannelSheetPhaseV2.Loading,
            )
            ThreadButton(
                onClick = { onEvent(ChannelForumEventV2.CloseRules) },
                text = "关闭",
                variant = ThreadButtonVariant.Quiet,
                size = ThreadButtonSize.Compact,
            )
        },
    ) {
        when (sheet.phase) {
            ChannelSheetPhaseV2.Loading -> LoadingRow("正在读取吧规…")
            ChannelSheetPhaseV2.Error -> ThreadErrorState(
                title = "读取吧规失败",
                message = sheet.error,
                onRetry = { onEvent(ChannelForumEventV2.RetryRules) },
                modifier = Modifier.fillMaxWidth(),
            )
            ChannelSheetPhaseV2.Idle, ChannelSheetPhaseV2.Ready -> {
                val detail = sheet.detail
                if (detail == null) {
                    ThreadEmptyState(
                        reason = ThreadEmptyReasonV2.NoContent,
                        title = "暂无吧规",
                        body = "该板块没有公开的吧规内容。",
                        modifier = Modifier.fillMaxWidth(),
                    )
                } else {
                    RulesBodyV2(detail = detail)
                    Spacer(Modifier.height(spacing.s4))
                }
            }
        }
    }
}

@Composable
private fun RulesBodyV2(detail: ForumRuleDetail) {
    val colors = ThreadThemeV2.colors
    val spacing = ThreadThemeV2.spacing
    val typography = ThreadThemeV2.typography

    SelectionContainer {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(spacing.s4),
        ) {
            Text(
                text = detail.title,
                style = typography.sectionTitle,
                color = colors.ink,
            )
            if (detail.preface.isNotBlank()) {
                Text(
                    text = detail.preface,
                    style = typography.uiBody,
                    color = colors.inkSecondary,
                )
            }
            if (detail.publishTime.isNotBlank()) {
                Text(
                    text = "发布于 ${detail.publishTime}",
                    style = typography.micro,
                    color = colors.inkMuted,
                )
            }
            detail.rules.forEachIndexed { index, rule ->
                Column(verticalArrangement = Arrangement.spacedBy(spacing.s2)) {
                    Text(
                        text = "${index + 1}. ${rule.title}",
                        style = typography.label,
                        color = colors.ink,
                    )
                    if (rule.content.isNotBlank()) {
                        Text(
                            text = rule.content,
                            style = typography.uiBody,
                            color = colors.inkSecondary,
                        )
                    }
                }
            }
            if (detail.rules.isEmpty()) {
                Text(
                    text = "该吧规只有前言。",
                    style = typography.meta,
                    color = colors.inkMuted,
                )
            }
        }
    }
}

/**
 * 吧务 roster sheet. Roles are the server's own role names (吧主 / 小吧主 / …); every row is a
 * member the endpoint returned, with the level it reported.
 */
@Composable
internal fun ChannelRosterSheetV2(
    state: ChannelStateV2,
    onEvent: (ChannelEventV2) -> Unit,
) {
    val sheet = state.forums.roster ?: return
    val channel = state.channel(sheet.channelId)
    val accent = state.selectedSource?.accent

    ThreadSheetScaffold(
        title = "吧务名单",
        subtitle = channel?.title,
        onDismiss = { onEvent(ChannelForumEventV2.CloseRoster) },
        dismissContentDescription = "关闭吧务名单",
        modifier = Modifier.testTag(CHANNEL_ROSTER_SHEET_TAG),
        actions = {
            ThreadButton(
                onClick = { onEvent(ChannelForumEventV2.RetryRoster) },
                text = "刷新",
                variant = ThreadButtonVariant.Quiet,
                size = ThreadButtonSize.Compact,
                loading = sheet.phase == ChannelSheetPhaseV2.Loading,
                enabled = sheet.phase != ChannelSheetPhaseV2.Loading,
            )
            ThreadButton(
                onClick = { onEvent(ChannelForumEventV2.CloseRoster) },
                text = "关闭",
                variant = ThreadButtonVariant.Quiet,
                size = ThreadButtonSize.Compact,
            )
        },
    ) {
        when (sheet.phase) {
            ChannelSheetPhaseV2.Loading -> LoadingRow("正在读取吧务名单…")
            ChannelSheetPhaseV2.Error -> ThreadErrorState(
                title = "读取吧务名单失败",
                message = sheet.error,
                onRetry = { onEvent(ChannelForumEventV2.RetryRoster) },
                modifier = Modifier.fillMaxWidth(),
            )
            ChannelSheetPhaseV2.Idle, ChannelSheetPhaseV2.Ready -> {
                val roster = sheet.roster
                if (roster == null || roster.members.isEmpty()) {
                    ThreadEmptyState(
                        reason = ThreadEmptyReasonV2.NoContent,
                        title = "暂无吧务",
                        body = "该板块没有公开的吧务名单。",
                        modifier = Modifier.fillMaxWidth(),
                    )
                } else {
                    RosterBodyV2(roster = roster, accent = accent)
                }
            }
        }
    }
}

@Composable
private fun RosterBodyV2(roster: ChannelRoster, accent: ThreadSourceV2?) {
    val spacing = ThreadThemeV2.spacing
    roster.members.groupBy { it.roleName }.forEach { (role, members) ->
        ThreadSectionHeader(
            title = role,
            count = "${members.size} 人",
        )
        members.forEach { member ->
            RosterRowV2(member = member, accent = accent)
        }
    }
    Spacer(Modifier.height(spacing.s3))
}

/** Display-only roster row: the payload has no per-member route on this source. */
@Composable
private fun RosterRowV2(
    member: ChannelRosterMember,
    accent: ThreadSourceV2?,
) {
    val colors = ThreadThemeV2.colors
    val spacing = ThreadThemeV2.spacing
    val typography = ThreadThemeV2.typography
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .padding(horizontal = spacing.s5),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.s3),
    ) {
        ThreadAvatar(name = member.name, size = ThreadAvatarSizeV2.Md, source = accent)
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = member.name,
                style = typography.uiBody,
                color = colors.ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            val detail = listOfNotNull(
                member.levelName,
                member.level?.let { "等级 $it" },
            ).joinToString(" · ")
            if (detail.isNotBlank()) {
                Text(
                    text = detail,
                    style = typography.micro,
                    color = colors.inkMuted,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun LoadingRow(text: String) {
    val spacing = ThreadThemeV2.spacing
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = spacing.s6),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        ThreadSpinner(size = 18.dp)
        Spacer(Modifier.width(spacing.s3))
        Text(
            text = text,
            style = ThreadThemeV2.typography.meta,
            color = ThreadThemeV2.colors.inkMuted,
        )
    }
}
