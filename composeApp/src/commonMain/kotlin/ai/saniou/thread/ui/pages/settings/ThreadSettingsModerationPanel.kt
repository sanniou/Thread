package ai.saniou.thread.ui.pages.settings

import ai.saniou.coreui.components.primitives.ThreadSpinner
import ai.saniou.coreui.design.primitives.ThreadButton
import ai.saniou.coreui.design.primitives.ThreadButtonSize
import ai.saniou.coreui.design.primitives.ThreadButtonVariant
import ai.saniou.coreui.design.primitives.ThreadChip
import ai.saniou.coreui.design.primitives.ThreadChipVariant
import ai.saniou.coreui.design.primitives.ThreadEmpty
import ai.saniou.coreui.design.primitives.ThreadEmptyKind
import ai.saniou.coreui.design.primitives.ThreadRow
import ai.saniou.coreui.design.primitives.ThreadRowVariant
import ai.saniou.coreui.design.primitives.ThreadSurface
import ai.saniou.coreui.design.tokens.ThreadSurfaceLevel
import ai.saniou.coreui.design.tokens.ThreadTheme
import ai.saniou.thread.feature.profile.PendingPost
import ai.saniou.thread.ui.pages.profile.ThreadModerationSupport
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

/** Tags the moderation tests and the E8d screenshot address. */
object ThreadModerationTestTags {
    const val Panel: String = "thread-settings-moderation"
    const val Error: String = "thread-settings-moderation-error"
    const val Refresh: String = "thread-settings-moderation-refresh"
    const val Retry: String = "thread-settings-moderation-retry"

    fun row(reviewableId: String): String = "thread-settings-moderation-row-$reviewableId"
    fun withdraw(reviewableId: String): String = "thread-settings-moderation-withdraw-$reviewableId"
}

private enum class ModerationPhase { Loading, Ready, Error }

/**
 * 举报与审核：the signed-in account's own review queue.
 *
 * What the API really offers is narrow, and the panel says so instead of padding the board's
 * 未处理 / 已处理 tabs: `getPendingPosts` answers the caller's **own** queued posts and
 * `withdrawPendingPost` is the only write. There is no approve, reject, edit or
 * other-people's-queue route in any connector, so no row offers one and there is no 已处理
 * tab that would have to invent its contents.
 *
 * Every row comes from the payload: title, excerpt, whether it is a queued new topic or a
 * reply (`topic_id` absent/present) and the server's own `created_at`. The serializer carries
 * no author (the queue is self-scoped) and no review reason, so neither is printed.
 *
 * A withdraw is never optimistic: the row disappears only after the connector answered, and
 * the queue is then re-read, because the queue is server state.
 */
@Composable
internal fun ModerationPanel(
    support: ThreadModerationSupport,
    modifier: Modifier = Modifier,
) {
    val spacing = ThreadTheme.spacing
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val scope = rememberCoroutineScope()
    var items by remember(support) { mutableStateOf<List<PendingPost>>(emptyList()) }
    var phase by remember(support) { mutableStateOf(ModerationPhase.Loading) }
    var error by remember(support) { mutableStateOf<String?>(null) }
    var withdrawingId by remember(support) { mutableStateOf<String?>(null) }
    var loadTick by remember(support) { mutableIntStateOf(0) }

    LaunchedEffect(support, loadTick) {
        phase = ModerationPhase.Loading
        support.load().fold(
            onSuccess = { posts ->
                items = posts
                error = null
                phase = ModerationPhase.Ready
            },
            onFailure = { failure ->
                error = failure.message?.takeIf { it.isNotBlank() } ?: "读取待审内容失败"
                phase = ModerationPhase.Error
            },
        )
    }

    fun withdraw(reviewableId: String) {
        if (withdrawingId != null) return
        withdrawingId = reviewableId
        error = null
        scope.launch {
            support.withdraw(reviewableId).fold(
                onSuccess = {
                    withdrawingId = null
                    // Re-read instead of dropping the row locally: only the server's next
                    // answer proves the queue no longer holds it.
                    loadTick += 1
                },
                onFailure = { failure ->
                    withdrawingId = null
                    error = failure.message?.takeIf { it.isNotBlank() } ?: "撤回失败"
                },
            )
        }
    }

    Column(
        modifier = modifier.fillMaxWidth().testTag(ThreadModerationTestTags.Panel),
        verticalArrangement = Arrangement.spacedBy(spacing.s12),
    ) {
        PanelTitle("举报与审核", "维护社区秩序，共建友好讨论环境")
        ThreadSurface(level = ThreadSurfaceLevel.Sunken) {
            Column(verticalArrangement = Arrangement.spacedBy(spacing.s4)) {
                BasicText(
                    text = "你是该站点的${support.staffLabel}。这里的列表仍只包含你自己的待审内容：" +
                        "连接器没有审核他人内容的接口，审核他人的主题与回复请使用站点自己的审核页。",
                    style = typography.body.copy(color = colors.inkSecondary),
                )
                BasicText(
                    text = "接口只提供撤回：没有审核通过、驳回或编辑的调用，因此这里不显示这些操作，" +
                        "也没有「已处理」页签。",
                    style = typography.meta.copy(color = colors.inkMuted),
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(spacing.s8),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BasicText(
                text = "未处理",
                style = typography.bodyStrong.copy(color = colors.inkSecondary),
            )
            if (phase == ModerationPhase.Ready && items.isNotEmpty()) {
                ThreadChip(
                    label = items.size.toString(),
                    variant = ThreadChipVariant.Tag,
                )
            }
            ThreadButton(
                text = "刷新",
                onClick = { loadTick += 1 },
                variant = ThreadButtonVariant.Ghost,
                size = ThreadButtonSize.Small,
                enabled = withdrawingId == null && phase != ModerationPhase.Loading,
                modifier = Modifier.testTag(ThreadModerationTestTags.Refresh),
            )
        }

        when {
            phase == ModerationPhase.Loading && items.isEmpty() -> Row(
                modifier = Modifier.fillMaxWidth().padding(vertical = spacing.s16),
                horizontalArrangement = Arrangement.spacedBy(spacing.s8),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ThreadSpinner(size = 16.dp)
                BasicText(
                    text = "正在读取待审内容…",
                    style = typography.meta.copy(color = colors.inkMuted),
                )
            }

            phase == ModerationPhase.Error && items.isEmpty() -> ThreadEmpty(
                title = "读取待审内容失败",
                message = error ?: "来源没有返回可显示的内容。",
                kind = ThreadEmptyKind.Error,
                actionLabel = "重试",
                onAction = { loadTick += 1 },
                modifier = Modifier.testTag(ThreadModerationTestTags.Retry),
            )

            items.isEmpty() -> ThreadEmpty(
                title = "没有待审内容",
                message = "你提交的主题和回复都已通过，或还没有需要审核的内容。",
            )

            else -> Column(verticalArrangement = Arrangement.spacedBy(spacing.s2)) {
                items.forEach { post ->
                    ModerationRow(
                        post = post,
                        withdrawing = withdrawingId == post.id,
                        enabled = withdrawingId == null,
                        onWithdraw = { withdraw(post.id) },
                    )
                }
            }
        }

        // A failure with rows still on screen keeps the list (the server still holds them)
        // and prints the server's own message verbatim below it.
        error?.takeIf { items.isNotEmpty() || phase != ModerationPhase.Error }?.let { message ->
            BasicText(
                text = message,
                style = typography.meta.copy(color = colors.danger),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag(ThreadModerationTestTags.Error),
            )
        }
    }
}

@Composable
private fun ModerationRow(
    post: PendingPost,
    withdrawing: Boolean,
    enabled: Boolean,
    onWithdraw: () -> Unit,
) {
    val title = post.title
        ?: post.excerpt.lineSequence().firstOrNull().orEmpty().ifBlank { post.kindLabel }
    ThreadRow(
        title = title,
        meta = null,
        // The excerpt is the one free-form line the payload carries; kind and time are facts
        // from the same payload, so they ride as chips instead of a second invented line.
        description = post.excerpt.takeIf { it.isNotBlank() && it != title },
        variant = ThreadRowVariant.Notification,
        enabled = enabled,
        modifier = Modifier.testTag(ThreadModerationTestTags.row(post.id)),
        trailing = {
            BasicText(
                text = listOfNotNull(post.kindLabel, post.timeLabel).joinToString(" · "),
                style = ThreadTheme.typography.label.copy(
                    color = ThreadTheme.colors.inkMuted,
                ),
                maxLines = 1,
            )
            if (withdrawing) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(ThreadTheme.spacing.s4),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    ThreadSpinner(size = 14.dp)
                    BasicText(
                        text = "撤回中…",
                        style = ThreadTheme.typography.meta.copy(
                            color = ThreadTheme.colors.inkMuted,
                        ),
                    )
                }
            } else {
                ThreadButton(
                    text = "撤回",
                    onClick = onWithdraw,
                    variant = ThreadButtonVariant.Secondary,
                    size = ThreadButtonSize.Small,
                    enabled = enabled,
                    contentDescription = "撤回${post.kindLabel}",
                    modifier = Modifier.testTag(ThreadModerationTestTags.withdraw(post.id)),
                )
            }
        },
    )
}
