package ai.saniou.thread.feature.profile

import ai.saniou.coreui.components.patterns.ThreadListRow
import ai.saniou.coreui.components.patterns.ThreadSectionHeader
import ai.saniou.coreui.components.patterns.ThreadSheetScaffold
import ai.saniou.coreui.components.primitives.ThreadBadge
import ai.saniou.coreui.components.primitives.ThreadBadgeTone
import ai.saniou.coreui.components.primitives.ThreadButton
import ai.saniou.coreui.components.primitives.ThreadButtonSize
import ai.saniou.coreui.components.primitives.ThreadButtonVariant
import ai.saniou.coreui.components.primitives.ThreadDivider
import ai.saniou.coreui.components.primitives.ThreadEmptyReason
import ai.saniou.coreui.components.primitives.ThreadEmptyState
import ai.saniou.coreui.components.primitives.ThreadFilterChip
import ai.saniou.coreui.components.primitives.ThreadSpinner
import ai.saniou.coreui.components.theme.ThreadTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/** Section/list tags the smoke tests address; kept here so the strings live in one place. */
internal const val PROFILE_PENDING_TAG = "profile-pending"
internal const val PROFILE_PENDING_HEADER_TAG = "profile-pending-header"
internal const val PROFILE_STATS_SHEET_TAG = "profile-stats-sheet"

/**
 * Owner-only moderation queue.
 *
 * The queue is a server read (`GET /posts/{u}/pending.json`) with one write
 * (`DELETE /review/{id}`); nothing here is optimistic. A withdrawn row disappears only after the
 * server answered, because the queue is the server's state, not the page's.
 */
internal fun LazyListScope.profilePendingSection(
    state: ProfileState,
    onEvent: (ProfileEvent) -> Unit,
) {
    if (!state.showsPendingPosts) return
    val pending = state.pending
    item(key = "profile-pending-header") {
        val gutter = ThreadTheme.window.pageGutter(ThreadTheme.spacing)
        Column(Modifier.testTag(PROFILE_PENDING_HEADER_TAG)) {
            ThreadSectionHeader(
                title = "待审内容",
                count = pending.items.size.takeIf { it > 0 }?.toString(),
                modifier = Modifier.padding(top = ThreadTheme.spacing.s4),
                action = if (pending.phase == ProfileSectionPhase.Ready) {
                    {
                        ThreadButton(
                            onClick = { onEvent(ProfileEvent.OpenPendingPosts) },
                            text = "刷新",
                            variant = ThreadButtonVariant.Quiet,
                            size = ThreadButtonSize.Compact,
                        )
                    }
                } else {
                    null
                },
            )
            Text(
                text = "只有你自己能看到这些内容；撤回后服务端会把它从审核队列移除。",
                style = ThreadTheme.typography.meta,
                color = ThreadTheme.colors.inkMuted,
                modifier = Modifier.padding(horizontal = gutter, vertical = ThreadTheme.spacing.s2),
            )
        }
    }
    when {
        pending.items.isEmpty() && pending.phase == ProfileSectionPhase.Idle -> {
            item(key = "profile-pending-open") {
                val gutter = ThreadTheme.window.pageGutter(ThreadTheme.spacing)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = gutter, vertical = ThreadTheme.spacing.s2),
                    horizontalArrangement = Arrangement.Start,
                ) {
                    ThreadButton(
                        onClick = { onEvent(ProfileEvent.OpenPendingPosts) },
                        text = "查看待审内容",
                        variant = ThreadButtonVariant.Secondary,
                        size = ThreadButtonSize.Compact,
                        modifier = Modifier.testTag(PROFILE_PENDING_TAG),
                    )
                }
            }
        }

        pending.items.isEmpty() && pending.phase == ProfileSectionPhase.Loading -> {
            item(key = "profile-pending-loading") {
                ProfileInlineLoading(
                    label = "加载待审内容…",
                    modifier = Modifier.padding(
                        horizontal = ThreadTheme.window.pageGutter(ThreadTheme.spacing),
                    ),
                )
            }
        }

        pending.items.isEmpty() && pending.phase == ProfileSectionPhase.Error -> {
            item(key = "profile-pending-error") {
                ProfileInlineError(
                    title = "加载待审内容失败",
                    message = pending.error,
                    onRetry = { onEvent(ProfileEvent.OpenPendingPosts) },
                    modifier = Modifier.padding(
                        horizontal = ThreadTheme.window.pageGutter(ThreadTheme.spacing),
                    ),
                )
            }
        }

        pending.items.isEmpty() -> {
            item(key = "profile-pending-empty") {
                ThreadEmptyState(
                    reason = ThreadEmptyReason.NoContent,
                    title = "没有待审内容",
                    body = "你提交的主题和回复都已通过，或还没有提交过需要审核的内容。",
                    modifier = Modifier.padding(
                        horizontal = ThreadTheme.window.pageGutter(ThreadTheme.spacing),
                    ),
                )
            }
        }

        else -> {
            items(
                items = pending.items,
                key = { post -> "profile-pending:${post.id}" },
                contentType = { "profile-pending" },
            ) { post ->
                ProfilePendingRow(
                    post = post,
                    withdrawing = pending.withdrawingId == post.id,
                    onWithdraw = { onEvent(ProfileEvent.WithdrawPendingPost(post.id)) },
                )
            }
            pending.error?.let { message ->
                item(key = "profile-pending-stale-error") {
                    Text(
                        text = message,
                        style = ThreadTheme.typography.meta,
                        color = ThreadTheme.colors.danger,
                        modifier = Modifier.padding(
                            horizontal = ThreadTheme.window.pageGutter(ThreadTheme.spacing),
                        ),
                    )
                }
            }
        }
    }
}

@Composable
private fun ProfilePendingRow(
    post: PendingPost,
    withdrawing: Boolean,
    onWithdraw: () -> Unit,
) {
    ThreadListRow(
        title = post.title ?: post.excerpt.lineSequence().firstOrNull().orEmpty().ifBlank { post.kindLabel },
        meta = post.excerpt,
        // A queued post has no reader route: for a new topic the topic does not exist yet, and
        // for a queued reply the server has not published it. The row is informational only.
        onClick = {},
        minHeight = 68.dp,
        badges = {
            ThreadBadge(text = post.kindLabel, tone = ThreadBadgeTone.Warn)
            post.timeLabel?.let { ThreadBadge(text = it, tone = ThreadBadgeTone.Neutral) }
        },
        trailing = {
            if (withdrawing) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    ThreadSpinner(size = 16.dp)
                    Spacer(Modifier.width(ThreadTheme.spacing.s2))
                    Text(
                        text = "撤回中…",
                        style = ThreadTheme.typography.meta,
                        color = ThreadTheme.colors.inkMuted,
                    )
                }
            } else {
                ThreadButton(
                    onClick = onWithdraw,
                    text = "撤回",
                    variant = ThreadButtonVariant.Quiet,
                    size = ThreadButtonSize.Compact,
                    contentDescription = "撤回${post.kindLabel}",
                )
            }
        },
        contentDescription = post.excerpt,
    )
}

/**
 * Local stat-chip preference editor.
 *
 * It edits *this device's* display only: no reference client stores a stat layout on the server
 * (CFluxDo keeps `profile_stats_config` in local storage), so the sheet says so instead of
 * implying a synced profile setting. Every key is a real field of the card it belongs to.
 */
@Composable
internal fun ProfileStatsSheet(
    state: ProfileState,
    onEvent: (ProfileEvent) -> Unit,
) {
    val editor = state.statsEditor ?: return
    val spacing = ThreadTheme.spacing
    ThreadSheetScaffold(
        title = "显示哪些统计",
        subtitle = "仅改变本机的显示；服务器不保存这项设置。",
        onDismiss = { onEvent(ProfileEvent.CloseStatsEditor) },
        dismissContentDescription = "关闭统计项设置",
        modifier = Modifier.testTag(PROFILE_STATS_SHEET_TAG),
        actions = {
            ThreadButton(
                onClick = { onEvent(ProfileEvent.ResetStats) },
                text = "恢复默认",
                variant = ThreadButtonVariant.Quiet,
                size = ThreadButtonSize.Compact,
                enabled = !editor.saving,
            )
            Spacer(Modifier.width(spacing.s2))
            ThreadButton(
                onClick = { onEvent(ProfileEvent.SaveStats) },
                text = if (editor.saving) "保存中…" else "保存",
                variant = ThreadButtonVariant.Primary,
                size = ThreadButtonSize.Compact,
                enabled = !editor.saving,
            )
        },
    ) {
        editor.error?.let { message ->
            Text(
                text = message,
                style = ThreadTheme.typography.meta,
                color = ThreadTheme.colors.danger,
                modifier = Modifier.padding(horizontal = spacing.s5, vertical = spacing.s2),
            )
        }
        ProfileStatGroup.entries.forEach { group ->
            Text(
                text = group.title,
                style = ThreadTheme.typography.label,
                color = ThreadTheme.colors.inkSecondary,
                modifier = Modifier.padding(
                    start = spacing.s5,
                    end = spacing.s5,
                    top = spacing.s4,
                    bottom = spacing.s2,
                ),
            )
            FlowRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = spacing.s5)
                    .testTag("profile-stats-group-${group.name}"),
                horizontalArrangement = Arrangement.spacedBy(spacing.s2),
                verticalArrangement = Arrangement.spacedBy(spacing.s2),
            ) {
                ProfileStatKey.of(group).forEach { key ->
                    ThreadFilterChip(
                        label = key.label,
                        selected = editor.prefs.enabled(key),
                        onClick = { onEvent(ProfileEvent.ToggleStat(key)) },
                    )
                }
            }
            ThreadDivider(
                modifier = Modifier.padding(
                    start = spacing.s5,
                    end = spacing.s5,
                    top = spacing.s4,
                ),
            )
        }
        Text(
            text = "统计值仍然只来自服务端返回的字段；被隐藏的项不会因此变成 0。",
            style = ThreadTheme.typography.meta,
            color = ThreadTheme.colors.inkMuted,
            modifier = Modifier.padding(horizontal = spacing.s5, vertical = spacing.s3),
        )
    }
}

/** Menu entry that opens the sheet; the label states the local-only scope up front. */
internal fun statsEditorMenuLabel(): String = "统计项显示…"

/** Kept for the summary card: drops the chips the user hid, keeping the rest in order. */
internal fun <T> filterStats(
    stats: List<T>,
    label: (T) -> String,
    prefs: ProfileStatsPrefs,
): List<T> = stats.filter { stat ->
    val key = ProfileStatKey.entries.firstOrNull { it.label == label(stat) } ?: return@filter true
    prefs.enabled(key)
}
