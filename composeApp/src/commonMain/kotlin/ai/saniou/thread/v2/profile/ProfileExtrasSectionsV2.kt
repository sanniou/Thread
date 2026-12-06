package ai.saniou.thread.v2.profile

import ai.saniou.coreui.v2.patterns.ThreadListRow
import ai.saniou.coreui.v2.patterns.ThreadSectionHeader
import ai.saniou.coreui.v2.patterns.ThreadSheetScaffold
import ai.saniou.coreui.v2.primitives.ThreadBadge
import ai.saniou.coreui.v2.primitives.ThreadBadgeTone
import ai.saniou.coreui.v2.primitives.ThreadButton
import ai.saniou.coreui.v2.primitives.ThreadButtonSize
import ai.saniou.coreui.v2.primitives.ThreadButtonVariant
import ai.saniou.coreui.v2.primitives.ThreadDivider
import ai.saniou.coreui.v2.primitives.ThreadEmptyReasonV2
import ai.saniou.coreui.v2.primitives.ThreadEmptyState
import ai.saniou.coreui.v2.primitives.ThreadFilterChip
import ai.saniou.coreui.v2.primitives.ThreadSpinner
import ai.saniou.coreui.v2.theme.ThreadThemeV2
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
internal fun LazyListScope.profilePendingSectionV2(
    state: ProfileStateV2,
    onEvent: (ProfileEventV2) -> Unit,
) {
    if (!state.showsPendingPosts) return
    val pending = state.pending
    item(key = "profile-pending-header") {
        val gutter = ThreadThemeV2.window.pageGutter(ThreadThemeV2.spacing)
        Column(Modifier.testTag(PROFILE_PENDING_HEADER_TAG)) {
            ThreadSectionHeader(
                title = "待审内容",
                count = pending.items.size.takeIf { it > 0 }?.toString(),
                modifier = Modifier.padding(top = ThreadThemeV2.spacing.s4),
                action = if (pending.phase == ProfileSectionPhaseV2.Ready) {
                    {
                        ThreadButton(
                            onClick = { onEvent(ProfileEventV2.OpenPendingPosts) },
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
                style = ThreadThemeV2.typography.meta,
                color = ThreadThemeV2.colors.inkMuted,
                modifier = Modifier.padding(horizontal = gutter, vertical = ThreadThemeV2.spacing.s2),
            )
        }
    }
    when {
        pending.items.isEmpty() && pending.phase == ProfileSectionPhaseV2.Idle -> {
            item(key = "profile-pending-open") {
                val gutter = ThreadThemeV2.window.pageGutter(ThreadThemeV2.spacing)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = gutter, vertical = ThreadThemeV2.spacing.s2),
                    horizontalArrangement = Arrangement.Start,
                ) {
                    ThreadButton(
                        onClick = { onEvent(ProfileEventV2.OpenPendingPosts) },
                        text = "查看待审内容",
                        variant = ThreadButtonVariant.Secondary,
                        size = ThreadButtonSize.Compact,
                        modifier = Modifier.testTag(PROFILE_PENDING_TAG),
                    )
                }
            }
        }

        pending.items.isEmpty() && pending.phase == ProfileSectionPhaseV2.Loading -> {
            item(key = "profile-pending-loading") {
                ProfileInlineLoadingV2(
                    label = "加载待审内容…",
                    modifier = Modifier.padding(
                        horizontal = ThreadThemeV2.window.pageGutter(ThreadThemeV2.spacing),
                    ),
                )
            }
        }

        pending.items.isEmpty() && pending.phase == ProfileSectionPhaseV2.Error -> {
            item(key = "profile-pending-error") {
                ProfileInlineErrorV2(
                    title = "加载待审内容失败",
                    message = pending.error,
                    onRetry = { onEvent(ProfileEventV2.OpenPendingPosts) },
                    modifier = Modifier.padding(
                        horizontal = ThreadThemeV2.window.pageGutter(ThreadThemeV2.spacing),
                    ),
                )
            }
        }

        pending.items.isEmpty() -> {
            item(key = "profile-pending-empty") {
                ThreadEmptyState(
                    reason = ThreadEmptyReasonV2.NoContent,
                    title = "没有待审内容",
                    body = "你提交的主题和回复都已通过，或还没有提交过需要审核的内容。",
                    modifier = Modifier.padding(
                        horizontal = ThreadThemeV2.window.pageGutter(ThreadThemeV2.spacing),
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
                ProfilePendingRowV2(
                    post = post,
                    withdrawing = pending.withdrawingId == post.id,
                    onWithdraw = { onEvent(ProfileEventV2.WithdrawPendingPost(post.id)) },
                )
            }
            pending.error?.let { message ->
                item(key = "profile-pending-stale-error") {
                    Text(
                        text = message,
                        style = ThreadThemeV2.typography.meta,
                        color = ThreadThemeV2.colors.danger,
                        modifier = Modifier.padding(
                            horizontal = ThreadThemeV2.window.pageGutter(ThreadThemeV2.spacing),
                        ),
                    )
                }
            }
        }
    }
}

@Composable
private fun ProfilePendingRowV2(
    post: PendingPostV2,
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
                    Spacer(Modifier.width(ThreadThemeV2.spacing.s2))
                    Text(
                        text = "撤回中…",
                        style = ThreadThemeV2.typography.meta,
                        color = ThreadThemeV2.colors.inkMuted,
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
internal fun ProfileStatsSheetV2(
    state: ProfileStateV2,
    onEvent: (ProfileEventV2) -> Unit,
) {
    val editor = state.statsEditor ?: return
    val spacing = ThreadThemeV2.spacing
    ThreadSheetScaffold(
        title = "显示哪些统计",
        subtitle = "仅改变本机的显示；服务器不保存这项设置。",
        onDismiss = { onEvent(ProfileEventV2.CloseStatsEditor) },
        dismissContentDescription = "关闭统计项设置",
        modifier = Modifier.testTag(PROFILE_STATS_SHEET_TAG),
        actions = {
            ThreadButton(
                onClick = { onEvent(ProfileEventV2.ResetStats) },
                text = "恢复默认",
                variant = ThreadButtonVariant.Quiet,
                size = ThreadButtonSize.Compact,
                enabled = !editor.saving,
            )
            Spacer(Modifier.width(spacing.s2))
            ThreadButton(
                onClick = { onEvent(ProfileEventV2.SaveStats) },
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
                style = ThreadThemeV2.typography.meta,
                color = ThreadThemeV2.colors.danger,
                modifier = Modifier.padding(horizontal = spacing.s5, vertical = spacing.s2),
            )
        }
        ProfileStatGroupV2.entries.forEach { group ->
            Text(
                text = group.title,
                style = ThreadThemeV2.typography.label,
                color = ThreadThemeV2.colors.inkSecondary,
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
                ProfileStatKeyV2.of(group).forEach { key ->
                    ThreadFilterChip(
                        label = key.label,
                        selected = editor.prefs.enabled(key),
                        onClick = { onEvent(ProfileEventV2.ToggleStat(key)) },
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
            style = ThreadThemeV2.typography.meta,
            color = ThreadThemeV2.colors.inkMuted,
            modifier = Modifier.padding(horizontal = spacing.s5, vertical = spacing.s3),
        )
    }
}

/** Menu entry that opens the sheet; the label states the local-only scope up front. */
internal fun statsEditorMenuLabelV2(): String = "统计项显示…"

/** Kept for the summary card: drops the chips the user hid, keeping the rest in order. */
internal fun <T> filterStatsV2(
    stats: List<T>,
    label: (T) -> String,
    prefs: ProfileStatsPrefsV2,
): List<T> = stats.filter { stat ->
    val key = ProfileStatKeyV2.entries.firstOrNull { it.label == label(stat) } ?: return@filter true
    prefs.enabled(key)
}
