package ai.saniou.thread.v2.profile

import ai.saniou.coreui.v2.patterns.ThreadListRow
import ai.saniou.coreui.v2.primitives.ThreadBadge
import ai.saniou.coreui.v2.primitives.ThreadBadgeTone
import ai.saniou.coreui.v2.primitives.ThreadButton
import ai.saniou.coreui.v2.primitives.ThreadButtonSize
import ai.saniou.coreui.v2.primitives.ThreadButtonVariant
import ai.saniou.coreui.v2.primitives.ThreadEmptyReasonV2
import ai.saniou.coreui.v2.primitives.ThreadEmptyState
import ai.saniou.coreui.v2.primitives.ThreadFilterChip
import ai.saniou.coreui.v2.primitives.ThreadSpinner
import ai.saniou.coreui.v2.theme.ThreadThemeV2
import androidx.compose.foundation.layout.Arrangement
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

internal const val PROFILE_ACTIVITY_FILTERS_TAG = "profile-activity-filters"

/**
 * The activity tab: an optional chip row over the user-actions stream plus the rows.
 *
 * The chips exist only for a source that declared real named filters
 * ([ProfileStateV2.showsActivityFilters]); every other source keeps the single
 * unfiltered list it always had. No chip carries a count because `/user_actions.json`
 * does not report per-filter totals — a count would have to be invented.
 */
internal fun LazyListScope.profileActivitySectionV2(
    state: ProfileStateV2,
    onEvent: (ProfileEventV2) -> Unit,
) {
    if (state.showsActivityFilters) {
        item(key = "profile-activity-filters", contentType = "profile-filters") {
            val spacing = ThreadThemeV2.spacing
            val gutter = ThreadThemeV2.window.pageGutter(spacing)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = gutter, vertical = spacing.s3)
                    .testTag(PROFILE_ACTIVITY_FILTERS_TAG),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.s2),
            ) {
                // Only chips this source can really serve: a chip whose endpoint the site
                // does not have would be a dead button, and the reducer's guard would only
                // hide the failure after the user pressed it.
                state.activityFilters.forEach { filter ->
                    ThreadFilterChip(
                        label = filter.label,
                        selected = state.activityFilter == filter,
                        // A repeat tap is a no-op in the reducer; the selected chip is a
                        // radio choice over one stream, not an additive filter set.
                        onClick = { onEvent(ProfileEventV2.SelectActivityFilter(filter)) },
                    )
                }
            }
        }
    }
    val (emptyTitle, emptyBody) = activityEmptyCopyV2(state)
    profileActionListSectionV2(
        list = state.activity,
        tab = ProfileTabV2.Activity,
        emptyTitle = emptyTitle,
        emptyBody = emptyBody,
        onEvent = onEvent,
    )
}

/** Empty copy that names the active slice instead of claiming the user has no activity. */
private fun activityEmptyCopyV2(state: ProfileStateV2): Pair<String, String> =
    when (state.activityFilter) {
        ProfileActivityFilterV2.All -> "还没有动态" to "该用户还没有可显示的活动。"
        ProfileActivityFilterV2.Likes -> "还没有点赞动态" to "该用户没有公开的点赞记录。"
        ProfileActivityFilterV2.Reactions -> "还没有表情回应" to
            "该用户没有公开的表情回应记录（站点需启用 discourse-reactions）。"
        ProfileActivityFilterV2.Boosts -> "还没有 Boost" to
            "该用户没有发出过 Boost（站点需启用 discourse-boosts）。"
        ProfileActivityFilterV2.Votes -> "还没有投票记录" to
            "该用户没有给任何主题投过票（站点需启用 discourse-topic-voting）。"
        ProfileActivityFilterV2.Solved -> "还没有已解决记录" to
            "该用户没有公开的已解决记录（站点需启用 discourse-solved）。"
    }

/** One bounded actions page shared by the replies tab and the activity stream. */
internal fun LazyListScope.profileActionListSectionV2(
    list: ProfileActionListV2,
    tab: ProfileTabV2,
    emptyTitle: String,
    emptyBody: String,
    onEvent: (ProfileEventV2) -> Unit,
) {
    when {
        list.phase == ProfileSectionPhaseV2.Idle || list.phase == ProfileSectionPhaseV2.Loading -> {
            item(key = "profile-${tab.name}-loading") { ProfileSectionSkeletonV2(rows = 4) }
        }

        list.items.isEmpty() && list.phase == ProfileSectionPhaseV2.Error -> {
            item(key = "profile-${tab.name}-error") {
                ProfileSectionErrorV2(
                    title = "加载动态失败",
                    message = list.error,
                    onRetry = { onEvent(ProfileEventV2.Retry) },
                )
            }
        }

        list.items.isEmpty() -> {
            item(key = "profile-${tab.name}-empty") {
                ThreadEmptyState(
                    reason = ThreadEmptyReasonV2.NoContent,
                    title = emptyTitle,
                    body = emptyBody,
                )
            }
        }

        else -> {
            items(
                items = list.items,
                key = { "profile-action:${tab.name}:${it.id}" },
                contentType = { "profile-action" },
            ) { action ->
                ProfileActionRowV2(action = action, onEvent = onEvent)
            }
            profilePagingFooterV2(
                keyPrefix = "profile-${tab.name}",
                phase = list.phase,
                error = list.error,
                hasMore = list.hasMore,
                itemCount = list.items.size,
                onEvent = onEvent,
            )
        }
    }
}

@Composable
private fun ProfileActionRowV2(
    action: ProfileActionV2,
    onEvent: (ProfileEventV2) -> Unit,
) {
    val colors = ThreadThemeV2.colors
    val typography = ThreadThemeV2.typography
    val title = action.title.ifBlank {
        action.excerpt.lineSequence().firstOrNull().orEmpty()
    }.ifBlank { action.label }
    val meta = action.excerpt.ifBlank { action.label }
    ThreadListRow(
        title = title,
        meta = meta,
        onClick = { onEvent(ProfileEventV2.OpenTopic(action.topicId)) },
        minHeight = if (ThreadThemeV2.window.isPhone) 64.dp else 68.dp,
        badges = {
            ThreadBadge(text = action.label, tone = ThreadBadgeTone.Neutral)
        },
        trailing = {
            Text(
                text = action.timeLabel,
                style = typography.meta,
                color = colors.inkMuted,
                maxLines = 1,
            )
        },
        contentDescription = "打开主题：${action.title.ifBlank { action.label }}",
    )
}

internal fun LazyListScope.profilePagingFooterV2(
    keyPrefix: String,
    phase: ProfileSectionPhaseV2,
    error: String?,
    hasMore: Boolean,
    itemCount: Int,
    onEvent: (ProfileEventV2) -> Unit,
) {
    if (itemCount == 0) return
    item(key = "$keyPrefix-footer", contentType = "profile-footer") {
        val colors = ThreadThemeV2.colors
        val typography = ThreadThemeV2.typography
        val spacing = ThreadThemeV2.spacing
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 44.dp)
                .padding(horizontal = spacing.s5, vertical = spacing.s2),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            when {
                phase == ProfileSectionPhaseV2.LoadingMore -> {
                    ThreadSpinner(size = 16.dp)
                    Spacer(Modifier.width(spacing.s3))
                    Text("加载中…", style = typography.meta, color = colors.inkMuted)
                }

                error != null -> {
                    Text(
                        text = error,
                        style = typography.meta,
                        color = colors.danger,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    Spacer(Modifier.width(spacing.s3))
                    ThreadButton(
                        onClick = { onEvent(ProfileEventV2.LoadMore) },
                        text = "重试",
                        variant = ThreadButtonVariant.Quiet,
                        size = ThreadButtonSize.Compact,
                    )
                }

                hasMore -> ThreadButton(
                    onClick = { onEvent(ProfileEventV2.LoadMore) },
                    text = "加载更多",
                    variant = ThreadButtonVariant.Quiet,
                    size = ThreadButtonSize.Compact,
                )

                else -> Text(
                    text = "没有更多了",
                    style = typography.meta,
                    color = colors.inkMuted,
                )
            }
        }
    }
}
