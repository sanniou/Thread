package ai.saniou.thread.v2.thread

import ai.saniou.coreui.v2.patterns.ThreadPopoverEntryV2
import ai.saniou.coreui.v2.patterns.ThreadPopoverMenu
import ai.saniou.coreui.v2.primitives.ThreadBadgeDot
import ai.saniou.coreui.v2.primitives.ThreadBadgeTone
import ai.saniou.coreui.v2.primitives.ThreadButton
import ai.saniou.coreui.v2.primitives.ThreadButtonSize
import ai.saniou.coreui.v2.primitives.ThreadButtonVariant
import ai.saniou.coreui.v2.primitives.ThreadIconButton
import ai.saniou.coreui.v2.primitives.ThreadIconButtonSizeV2
import ai.saniou.coreui.v2.theme.ThreadThemeV2
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.People
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/**
 * The channel breadcrumb's test handle; present only when a real channel route is wired.
 */
internal const val THREAD_HEADER_CHANNEL_TAG = "thread-header-channel"

/**
 * Reading header, filter bar, title block and the stream footer.
 *
 * These pieces never own loading state: the header survives every window/error transition, and
 * the footer only decides whether another window can be requested.
 */
@Composable
internal fun ThreadReadingHeaderV2(
    state: ThreadStateV2,
    onEvent: (ThreadEventV2) -> Unit,
    onBack: (() -> Unit)?,
    onOpenParticipants: (() -> Unit)?,
    /**
     * Opens the source's channel page for [ThreadHeaderV2.channelId].
     *
     * The host owns the route grammar, so a page without a channel route keeps the plain-text
     * breadcrumb: no control is drawn for a page that would send the reader nowhere.
     */
    onOpenChannel: ((String) -> Unit)? = null,
    /**
     * Opens the AI summary sheet. Null when the page has no reading port; the entry is also
     * gated on the dialect, so a source without a summary connector never advertises it.
     */
    onOpenSummary: (() -> Unit)? = null,
) {
    val colors = ThreadThemeV2.colors
    val spacing = ThreadThemeV2.spacing
    val typography = ThreadThemeV2.typography
    val header = state.header
    var menuOpen by remember { mutableStateOf(false) }

    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = ThreadThemeV2.window.panes.headerHeight)
                .padding(horizontal = spacing.s5),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.s2),
        ) {
            if (onBack != null) {
                ThreadIconButton(
                    contentDescription = "返回",
                    onClick = onBack,
                    size = ThreadIconButtonSizeV2.Compact,
                ) { Text("‹", style = typography.sectionTitle, color = colors.ink) }
            }
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.s2),
            ) {
                if (header != null) {
                    ThreadBadgeDot(tone = ThreadBadgeTone.Source, source = header.accent)
                    Text(
                        text = header.sourceName,
                        style = typography.meta,
                        color = colors.inkSecondary,
                        maxLines = 1,
                    )
                    if (header.channelName.isNotBlank()) {
                        Text("›", style = typography.meta, color = colors.inkMuted)
                        val channelId = header.channelId
                        val openChannel = onOpenChannel
                        if (openChannel != null && channelId.isNotBlank()) {
                            ThreadButton(
                                onClick = { openChannel(channelId) },
                                text = header.channelName,
                                variant = ThreadButtonVariant.Quiet,
                                size = ThreadButtonSize.Compact,
                                contentDescription = "打开 ${header.channelName} 板块",
                                modifier = Modifier.testTag(THREAD_HEADER_CHANNEL_TAG),
                            )
                        } else {
                            Text(
                                text = header.channelName,
                                style = typography.meta,
                                color = colors.inkSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    Text("›", style = typography.meta, color = colors.inkMuted)
                    Text(
                        text = header.title,
                        style = typography.label,
                        color = colors.ink,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            // The bookmark always targets the OP, which a floor window may not have re-delivered.
            val op = state.posts.firstOrNull { it.kind == PostKindV2.Original }
            if (op != null) {
                ThreadIconButton(
                    contentDescription = if (op.saved) "取消收藏" else "收藏",
                    onClick = { onEvent(ThreadEventV2.ToggleSaved(op.id)) },
                    selected = op.saved,
                    size = ThreadIconButtonSizeV2.Compact,
                ) { Text(if (op.saved) "★" else "☆", style = typography.sectionTitle) }
            }
            if (onOpenParticipants != null) {
                ThreadIconButton(
                    contentDescription = "会话参与者",
                    onClick = onOpenParticipants,
                    size = ThreadIconButtonSizeV2.Compact,
                    modifier = Modifier.testTag("pm-participants-button"),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.People,
                        contentDescription = null,
                        tint = colors.inkSecondary,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
            ThreadIconButton(
                contentDescription = "分享",
                onClick = { onEvent(ThreadEventV2.ShareThread) },
                size = ThreadIconButtonSizeV2.Compact,
            ) { Text("⤴", style = typography.sectionTitle) }
            ThreadIconButton(
                contentDescription = "刷新",
                onClick = { onEvent(ThreadEventV2.Refresh) },
                loading = state.loadingPage == ThreadPageLoadV2.Refresh,
                size = ThreadIconButtonSizeV2.Compact,
            ) { Text("↻", style = typography.sectionTitle) }
            ThreadPopoverMenu(
                expanded = menuOpen,
                onDismissRequest = { menuOpen = false },
                items = buildList {
                    if (state.firstUnreadPostId != null) {
                        add(
                            ThreadPopoverEntryV2.Item(
                                label = "跳到首条未读",
                                onClick = { onEvent(ThreadEventV2.JumpToFirstUnread) },
                                shortcut = "Shift+L",
                            ),
                        )
                    }
                    if (state.dialect.supportsJump) {
                        add(
                            ThreadPopoverEntryV2.Item(
                                label = "跳转楼层",
                                onClick = { onEvent(ThreadEventV2.OpenJumpDialog) },
                                // Both chords are bound in ThreadPageV2.threadShortcutsV2.
                                shortcut = "G / ⇧3",
                            ),
                        )
                    }
                    // 在浏览器打开: only a link the source actually delivered. `O` is the
                    // chord; the entry and the chord share the same blank-link gate.
                    val topicLink = state.header?.link?.takeIf { it.isNotBlank() }
                    if (topicLink != null) {
                        add(
                            ThreadPopoverEntryV2.Item(
                                label = "在浏览器打开",
                                onClick = { onEvent(OpenExternalUrl(topicLink)) },
                                shortcut = "O",
                            ),
                        )
                    }
                    // AI 摘要: advertised only where the source ships the summary connector
                    // (`capabilities.supportsTopicSummary`). A port that still fails shows the
                    // failure inside the sheet — it never pretends a summary exists.
                    val openSummary = onOpenSummary
                    if (state.dialect.supportsTopicSummary && openSummary != null) {
                        add(
                            ThreadPopoverEntryV2.Item(
                                label = "AI 摘要",
                                onClick = openSummary,
                                shortcut = "Ctrl+L",
                            ),
                        )
                    }
                    // `discourse-assign`: only a reader the server allows sees an entry, and
                    // the one shown matches the topic's current state.
                    val assignment = state.header?.assignment
                    if (assignment != null && assignment.canAssign) {
                        add(
                            ThreadPopoverEntryV2.Item(
                                label = if (assignment.isAssigned) "取消指派" else "认领此话题",
                                onClick = {
                                    if (assignment.isAssigned) {
                                        onEvent(ThreadEventV2.ReleaseTopic)
                                    } else {
                                        onEvent(ThreadEventV2.ClaimTopic)
                                    }
                                },
                            ),
                        )
                    }
                    if (state.dialect.showsNestedReplies) {
                        add(
                            ThreadPopoverEntryV2.Item(
                                label = if (state.nestedVisible) "隐藏楼中楼" else "显示楼中楼",
                                onClick = { onEvent(ThreadEventV2.ToggleNestedVisible) },
                            ),
                        )
                    }
                    // 关注级别 / 标记未读 只在来源真的接了 `TopicTrackingConnector` 时出现：
                    // Tieba/NMB 没有服务端订阅级别，摆一个改不动的入口比不摆更糟。
                    if (state.dialect.supportsTracking) {
                        add(
                            ThreadPopoverEntryV2.Item(
                                label = "关注级别：${state.header?.watchLevel?.label ?: "常规"}",
                                onClick = { onEvent(ThreadEventV2.OpenWatchSheet) },
                            ),
                        )
                        add(
                            ThreadPopoverEntryV2.Item(
                                label = "标记为未读",
                                onClick = { onEvent(ThreadEventV2.MarkTopicUnread) },
                            ),
                        )
                    }
                    add(ThreadPopoverEntryV2.Divider)
                    add(
                        ThreadPopoverEntryV2.Item(
                            label = if (state.sourceMode) "退出源码模式" else "源码模式",
                            onClick = { onEvent(ThreadEventV2.ToggleSourceMode) },
                        ),
                    )
                },
                anchor = {
                    ThreadIconButton(
                        contentDescription = "更多操作",
                        onClick = { menuOpen = true },
                        size = ThreadIconButtonSizeV2.Compact,
                    ) { Text("⋯", style = typography.sectionTitle) }
                },
            )
        }
        if (state.dialect.supportsTopicSearch) {
            ThreadTopicSearchHeaderV2(state = state, onEvent = onEvent)
        }
    }
}
