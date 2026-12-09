package ai.saniou.thread.feature.chat

import ai.saniou.coreui.components.patterns.ThreadListRow
import ai.saniou.coreui.components.patterns.ThreadSectionHeader
import ai.saniou.coreui.components.primitives.ThreadBadge
import ai.saniou.coreui.components.primitives.ThreadBadgeTone
import ai.saniou.coreui.components.primitives.ThreadButton
import ai.saniou.coreui.components.primitives.ThreadButtonSize
import ai.saniou.coreui.components.primitives.ThreadButtonVariant
import ai.saniou.coreui.components.primitives.ThreadEmptyReason
import ai.saniou.coreui.components.primitives.ThreadEmptyState
import ai.saniou.coreui.components.primitives.ThreadErrorState
import ai.saniou.coreui.components.primitives.ThreadIconButton
import ai.saniou.coreui.components.primitives.ThreadIconButtonSize
import ai.saniou.coreui.components.primitives.ThreadSearchField
import ai.saniou.coreui.components.theme.ThreadTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier

/**
 * Server-backed channel browse panel. Rows are `browseChannels` results; joining writes through
 * the connector and an already-joined channel opens the conversation instead of joining twice.
 */
@Composable
internal fun ChatBrowsePanel(
    state: ChatListState,
    onEvent: (ChatListEvent) -> Unit,
) {
    val spacing = ThreadTheme.spacing
    val colors = ThreadTheme.colors
    Column(Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = spacing.s5, vertical = spacing.s2),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.s2),
        ) {
            ThreadSearchField(
                value = state.query,
                onValueChange = { onEvent(ChatListEvent.QueryChanged(it)) },
                modifier = Modifier.weight(1f),
                placeholder = "搜索来源中的公开频道",
                onSearch = { onEvent(ChatListEvent.SearchSubmitted) },
                loading = state.browseLoading,
                clearContentDescription = "清除搜索",
            )
            ThreadIconButton(
                contentDescription = "关闭频道浏览",
                onClick = { onEvent(ChatListEvent.DismissBrowse) },
                size = ThreadIconButtonSize.Compact,
            ) {
                Text("×", style = ThreadTheme.typography.sectionTitle)
            }
        }
        Text(
            text = state.browseError
                ?: "输入关键词后按 Enter 搜索来源服务器；清空后按 Enter 浏览全部公开频道。",
            style = ThreadTheme.typography.micro,
            color = if (state.browseError != null) colors.danger else colors.inkMuted,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = spacing.s5, vertical = spacing.s1),
        )
        Box(Modifier.weight(1f).fillMaxWidth()) {
            when {
                state.browseLoading -> ChatSkeletonList()
                state.browseError != null -> ThreadErrorState(
                    title = "浏览频道失败",
                    message = state.browseError,
                    onRetry = { onEvent(ChatListEvent.SearchSubmitted) },
                    modifier = Modifier.align(Alignment.TopCenter),
                )

                state.browseResults.isEmpty() -> ThreadEmptyState(
                    reason = ThreadEmptyReason.NoContent,
                    title = "没有可加入的频道",
                    body = "来源没有返回公开频道；换个关键词再试。",
                )

                else -> LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = spacing.s5),
                ) {
                    item(key = "chat-browse-header") {
                        ThreadSectionHeader(
                            title = "公开频道",
                            count = state.browseResults.size.toString(),
                        )
                    }
                    items(state.browseResults, key = { "browse-${it.id}" }) { channel ->
                        val joined = channel.id in state.loadedChannelIds
                        val joining = channel.id in state.joiningIds
                        ThreadListRow(
                            title = channel.title,
                            meta = channel.metaLabel.ifBlank { "公开频道" },
                            onClick = {
                                if (joined) {
                                    onEvent(ChatListEvent.OpenChannel(channel.id))
                                } else if (!joining) {
                                    onEvent(ChatListEvent.JoinChannel(channel.id))
                                }
                            },
                            avatarName = channel.title,
                            badges = {
                                if (channel.muted) {
                                    ThreadBadge(text = "已静音", tone = ThreadBadgeTone.Neutral)
                                }
                            },
                            trailing = {
                                if (joined) {
                                    ThreadBadge(text = "已加入", tone = ThreadBadgeTone.Ok)
                                } else {
                                    ThreadButton(
                                        onClick = {
                                            onEvent(ChatListEvent.JoinChannel(channel.id))
                                        },
                                        text = if (joining) "加入中" else "加入",
                                        variant = ThreadButtonVariant.Secondary,
                                        size = ThreadButtonSize.Compact,
                                        loading = joining,
                                    )
                                }
                            },
                        )
                    }
                }
            }
        }
    }
}
