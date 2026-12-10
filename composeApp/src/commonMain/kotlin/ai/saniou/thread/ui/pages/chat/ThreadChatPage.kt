package ai.saniou.thread.ui.pages.chat

import ai.saniou.coreui.design.primitives.ThreadButton
import ai.saniou.coreui.design.primitives.ThreadButtonSize
import ai.saniou.coreui.design.primitives.ThreadButtonVariant
import ai.saniou.coreui.design.primitives.ThreadEmpty
import ai.saniou.coreui.design.primitives.ThreadIcon
import ai.saniou.coreui.design.primitives.ThreadIconButton
import ai.saniou.coreui.design.primitives.ThreadIconButtonSize
import ai.saniou.coreui.design.primitives.ThreadIconButtonVariant
import ai.saniou.coreui.design.primitives.ThreadIconName
import ai.saniou.coreui.design.primitives.ThreadPaneHeader
import ai.saniou.coreui.design.primitives.ThreadRow
import ai.saniou.coreui.design.primitives.ThreadSurface
import ai.saniou.coreui.design.tokens.ThreadLayout
import ai.saniou.coreui.design.tokens.ThreadSurfaceLevel
import ai.saniou.coreui.design.tokens.ThreadTheme
import ai.saniou.thread.domain.model.chat.ChatChannel
import ai.saniou.thread.domain.model.chat.ChatMessage
import ai.saniou.thread.domain.source.ChatConnector
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlin.time.Clock
import kotlinx.coroutines.launch

/** A chat connector paired with the source id it was registered under. */
class SourceChatConnector(val sourceId: String, val connector: ChatConnector)

class ThreadChatDependencies(val connectors: List<SourceChatConnector>)

private data class ChatChannelRow(val sourceId: String, val channel: ChatChannel)

/**
 * 聊天：已关注的频道 + 消息窗口 + 发送。
 *
 * Only sources that register a [ChatConnector] appear. A connector failure is shown as
 * the source's own message; the page never fabricates a channel list.
 */
@Composable
fun ThreadChatPage(
    dependencies: ThreadChatDependencies,
    modifier: Modifier = Modifier,
    /** ⌘R / F5 from the workspace key handler: reload the channel list. */
    refreshRequest: Int = 0,
) {
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val spacing = ThreadTheme.spacing
    val scope = rememberCoroutineScope()
    var channels by remember { mutableStateOf(emptyList<ChatChannelRow>()) }
    var selected by remember { mutableStateOf<ChatChannelRow?>(null) }
    var messages by remember { mutableStateOf(emptyList<ChatMessage>()) }
    var error by remember { mutableStateOf<String?>(null) }
    var draft by remember { mutableStateOf("") }
    var sending by remember { mutableStateOf(false) }
    var reload by remember { mutableStateOf(0) }

    LaunchedEffect(refreshRequest) {
        if (refreshRequest != 0) reload += 1
    }
    LaunchedEffect(dependencies, reload) {
        val collected = mutableListOf<ChatChannelRow>()
        for (entry in dependencies.connectors) {
            entry.connector.getChannels().onSuccess { list ->
                collected += list.map { ChatChannelRow(entry.sourceId, it) }
            }.onFailure { failure ->
                error = "${entry.sourceId}: ${failure.message ?: "读取聊天频道失败"}"
            }
        }
        channels = collected
    }

    suspend fun open(row: ChatChannelRow) {
        selected = row
        messages = emptyList()
        val entry = dependencies.connectors.first { it.sourceId == row.sourceId }
        entry.connector.getMessages(row.channel.id).onSuccess { page ->
            messages = page.messages
        }.onFailure { failure ->
            error = failure.message ?: "读取消息失败"
        }
    }

    Row(modifier = modifier.fillMaxSize()) {
        Column(
            modifier = Modifier.width(ThreadLayout.channelListWidth).fillMaxHeight(),
        ) {
            // Same pane-header grammar as the other list columns: heading, real subtitle,
            // and a right-side action that re-runs the existing channel read.
            ThreadPaneHeader(
                title = "聊天",
                subtitle = channels.size.takeIf { it > 0 }?.let { "$it 个频道" },
                actions = {
                    ThreadIconButton(
                        contentDescription = "刷新聊天频道",
                        onClick = { reload += 1 },
                        variant = ThreadIconButtonVariant.Plain,
                        size = ThreadIconButtonSize.Small,
                    ) {
                        ThreadIcon(name = ThreadIconName.Refresh)
                    }
                },
            )
            if (channels.isEmpty()) {
                Box(
                    modifier = Modifier.fillMaxWidth().padding(spacing.s16),
                    contentAlignment = Alignment.Center,
                ) {
                    ThreadEmpty(
                        title = "没有可显示的频道",
                        message = if (dependencies.connectors.isEmpty()) {
                            "当前来源没有可用的聊天连接器。"
                        } else {
                            "还没有关注的频道，或登录后才能读取。"
                        },
                    )
                }
            }
            LazyColumn(
                modifier = Modifier.padding(horizontal = spacing.s8),
                verticalArrangement = Arrangement.spacedBy(spacing.s2),
            ) {
                items(channels.size) { index ->
                    val row = channels[index]
                    ThreadRow(
                        title = row.channel.title,
                        meta = row.sourceId + if (row.channel.unreadCount > 0) " · ${row.channel.unreadCount} 条未读" else "",
                        description = row.channel.description,
                        unread = row.channel.unreadCount > 0,
                        selected = selected?.channel?.id == row.channel.id,
                        onClick = { scope.launch { open(row) } },
                    )
                }
            }
        }

        Box(
            Modifier.fillMaxHeight().width(1.dp).background(colors.hairline),
        )
        Column(
            modifier = Modifier.weight(1f).fillMaxHeight(),
            verticalArrangement = Arrangement.spacedBy(spacing.s8),
        ) {
            val current = selected
            ThreadPaneHeader(
                title = current?.channel?.title ?: "消息",
                subtitle = current?.channel?.description?.takeIf { it.isNotBlank() },
            )
            if (current == null) {
                Box(
                    modifier = Modifier.fillMaxSize().padding(spacing.s16),
                    contentAlignment = Alignment.Center,
                ) {
                    ThreadEmpty(
                        title = "选一个频道开始聊天",
                        message = "左侧列出的是各来源真实返回的已关注频道。",
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier.weight(1f).padding(horizontal = spacing.s16),
                    contentPadding = PaddingValues(vertical = spacing.s8),
                    verticalArrangement = Arrangement.spacedBy(spacing.s8),
                ) {
                    items(messages, key = { it.id }) { message -> MessageRow(message) }
                }
                error?.let {
                    BasicText(
                        "读取失败：$it",
                        style = typography.meta.copy(color = colors.danger),
                        modifier = Modifier.padding(horizontal = spacing.s16),
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth().padding(spacing.s16),
                    verticalAlignment = Alignment.Bottom,
                    horizontalArrangement = Arrangement.spacedBy(spacing.s8),
                ) {
                    ThreadSurface(
                        modifier = Modifier.weight(1f),
                        level = ThreadSurfaceLevel.Sunken,
                        contentPadding = spacing.s12,
                    ) {
                        BasicTextField(
                            value = draft,
                            onValueChange = { draft = it },
                            textStyle = typography.body.copy(color = colors.ink),
                            modifier = Modifier.fillMaxWidth(),
                            decorationBox = { inner ->
                                if (draft.isEmpty()) {
                                    BasicText(
                                        "发消息…",
                                        style = typography.body.copy(color = colors.inkMuted),
                                    )
                                }
                                inner()
                            },
                        )
                    }
                    ThreadButton(
                        text = "发送",
                        onClick = {
                            if (draft.isBlank() || sending) return@ThreadButton
                            sending = true
                            val entry = dependencies.connectors.first { it.sourceId == current.sourceId }
                            scope.launch {
                                entry.connector.sendMessage(current.channel.id, draft).fold(
                                    onSuccess = {
                                        draft = ""
                                        entry.connector.getMessages(current.channel.id)
                                            .onSuccess { page -> messages = page.messages }
                                    },
                                    onFailure = { failure ->
                                        error = failure.message ?: "发送失败"
                                    },
                                )
                                sending = false
                            }
                        },
                        enabled = draft.isNotBlank() && !sending,
                        variant = ThreadButtonVariant.Primary,
                        size = ThreadButtonSize.Small,
                    )
                }
            }
        }
    }
}

@Composable
private fun MessageRow(message: ChatMessage) {
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            BasicText(
                message.name ?: message.username,
                style = typography.bodyStrong.copy(color = colors.ink),
            )
            BasicText(
                ai.saniou.thread.feature.format.relativeTimeLabel(
                    nowEpochMs = Clock.System.now().toEpochMilliseconds(),
                    thenEpochMs = message.createdAt.toEpochMilliseconds(),
                ) ?: "",
                style = typography.meta.copy(color = colors.inkMuted),
            )
        }
        BasicText(message.message, style = typography.body.copy(color = colors.ink))
    }
}
