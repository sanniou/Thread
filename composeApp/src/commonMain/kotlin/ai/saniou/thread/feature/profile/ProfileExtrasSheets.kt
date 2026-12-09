package ai.saniou.thread.feature.profile

import ai.saniou.coreui.components.patterns.ThreadListRow
import ai.saniou.coreui.components.patterns.ThreadSheetScaffold
import ai.saniou.coreui.components.primitives.ThreadAvatar
import ai.saniou.coreui.components.primitives.ThreadAvatarSize
import ai.saniou.coreui.components.primitives.ThreadButton
import ai.saniou.coreui.components.primitives.ThreadButtonSize
import ai.saniou.coreui.components.primitives.ThreadButtonVariant
import ai.saniou.coreui.components.primitives.ThreadDivider
import ai.saniou.coreui.components.primitives.ThreadEmptyReason
import ai.saniou.coreui.components.primitives.ThreadEmptyState
import ai.saniou.coreui.components.primitives.ThreadErrorState
import ai.saniou.coreui.components.primitives.ThreadImage
import ai.saniou.coreui.components.primitives.ThreadSpinner
import ai.saniou.coreui.components.primitives.ThreadTag
import ai.saniou.coreui.components.theme.ThreadTheme
import ai.saniou.thread.feature.format.compactCountLabel
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

private const val PROFILE_BADGE_SHEET_TAG = "profile-badge-sheet"
private const val PROFILE_FOLLOW_SHEET_TAG = "profile-follow-sheet"

/** Height cap for the paged follower/following list inside its sheet. */
private const val PROFILE_FOLLOW_SHEET_MAX_DP = 560

@Composable
internal fun badgeIcon(badge: ProfileBadge, size: Int = 16) {
    val url = badge.iconImageUrl ?: return
    ThreadImage(
        url = url,
        contentDescription = null,
        modifier = Modifier
            .size(size.dp)
            .clip(ThreadTheme.radii.xsShape),
    )
}

/**
 * Badge detail. The sheet shows exactly the fields the connector returned: a
 * name and description always exist, granted time/count/icon only when known.
 */
@Composable
internal fun ProfileBadgeSheet(
    badge: ProfileBadge,
    onEvent: (ProfileEvent) -> Unit,
) {
    val colors = ThreadTheme.colors
    val spacing = ThreadTheme.spacing
    val typography = ThreadTheme.typography
    val hasDescription = badge.description.isNotBlank()

    ThreadSheetScaffold(
        title = badge.name,
        subtitle = "徽章详情",
        onDismiss = { onEvent(ProfileEvent.CloseBadge) },
        dismissContentDescription = "关闭徽章详情",
        modifier = Modifier.testTag(PROFILE_BADGE_SHEET_TAG),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.s4),
        ) {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(ThreadTheme.radii.smShape)
                    .background(colors.surfaceSunken),
                contentAlignment = Alignment.Center,
            ) {
                if (!badge.iconImageUrl.isNullOrBlank()) {
                    badgeIcon(badge, size = 32)
                } else {
                    Text(
                        text = badge.name.take(1).uppercase().ifEmpty { "徽" },
                        style = typography.sectionTitle,
                        color = colors.inkMuted,
                    )
                }
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(spacing.s1),
            ) {
                Text(
                    text = badge.name,
                    style = typography.sectionTitle,
                    color = colors.ink,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                badge.grantedLabel?.takeIf { it.isNotBlank() }?.let { granted ->
                    Text(text = granted, style = typography.meta, color = colors.inkMuted)
                }
            }
        }

        if (hasDescription) {
            Spacer(Modifier.height(spacing.s4))
            Text(
                text = badge.description,
                style = typography.articleBody,
                color = colors.inkSecondary,
                modifier = Modifier.testTag("profile-badge-description"),
            )
        }
        badge.longDescription
            ?.takeIf { it.isNotBlank() && it != badge.description }
            ?.let { long ->
                Spacer(Modifier.height(spacing.s3))
                Text(
                    text = long,
                    style = typography.uiBody,
                    color = colors.inkMuted,
                    modifier = Modifier.testTag("profile-badge-long-description"),
                )
            }

        Spacer(Modifier.height(spacing.s4))
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(spacing.s2),
            verticalArrangement = Arrangement.spacedBy(spacing.s2),
        ) {
            badge.count?.let { count ->
                ThreadTag(text = "获得 ${compactCountLabel(count.toLong().coerceAtLeast(0))} 次")
            }
            badge.iconName?.takeIf { it.isNotBlank() }?.let { name ->
                ThreadTag(text = "图标 $name")
            }
            badgeTypeLabel(badge.badgeTypeId)?.let { label ->
                ThreadTag(text = label)
            }
        }

        Spacer(Modifier.height(spacing.s5))
        ThreadDivider()
        Spacer(Modifier.height(spacing.s4))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(spacing.s3, Alignment.End),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ThreadButton(
                onClick = { onEvent(ProfileEvent.CloseBadge) },
                text = "关闭",
                variant = ThreadButtonVariant.Secondary,
                size = ThreadButtonSize.Regular,
                contentDescription = "关闭徽章详情",
            )
        }
    }
}

/** Discourse badge type ids; unknown ids stay unnamed rather than invented. */
internal fun badgeTypeLabel(typeId: Int): String? = when (typeId) {
    1 -> "徽章类型：金"
    2 -> "徽章类型：银"
    3 -> "徽章类型：铜"
    else -> null
}

/**
 * Paged follower/following sheet. The list owns its scroll (the sheet does not)
 * so `more`/page reads append rows instead of collapsing to a single page.
 */
@Composable
internal fun ProfileFollowSheet(
    state: ProfileState,
    onEvent: (ProfileEvent) -> Unit,
) {
    val list = state.followList ?: return
    val colors = ThreadTheme.colors
    val spacing = ThreadTheme.spacing
    val typography = ThreadTheme.typography

    ThreadSheetScaffold(
        title = list.kind.label,
        subtitle = state.displayName.takeIf { it.isNotBlank() }?.let { "$it 的${list.kind.label}" }
            ?: "来自 ${state.sourceName}",
        onDismiss = { onEvent(ProfileEvent.CloseFollowList) },
        dismissContentDescription = "关闭${list.kind.label}列表",
        scrollable = false,
        modifier = Modifier.testTag(PROFILE_FOLLOW_SHEET_TAG),
    ) {
        when {
            list.users.isEmpty() &&
                (list.phase == ProfileSectionPhase.Idle ||
                    list.phase == ProfileSectionPhase.Loading) -> {
                ProfileInlineLoading(label = "加载${list.kind.label}…")
            }

            list.users.isEmpty() && list.phase == ProfileSectionPhase.Error -> {
                ThreadErrorState(
                    title = "加载${list.kind.label}失败",
                    message = list.error,
                    onRetry = { onEvent(ProfileEvent.OpenFollowList(list.kind)) },
                )
            }

            list.users.isEmpty() -> {
                ThreadEmptyState(
                    reason = ThreadEmptyReason.NoContent,
                    title = "还没有${list.kind.label}",
                    body = "连接器返回了空列表。",
                )
            }

            else -> {
                list.error?.takeIf { it.isNotBlank() }?.let { message ->
                    ProfileBanner(
                        message = message,
                        onDismiss = { onEvent(ProfileEvent.CloseFollowList) },
                        modifier = Modifier.padding(bottom = spacing.s2),
                    )
                }
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = PROFILE_FOLLOW_SHEET_MAX_DP.dp)
                        .testTag("profile-follow-list"),
                ) {
                    items(
                        items = list.users,
                        key = { "follow-user:${it.routeId}" },
                        contentType = { "follow-user" },
                    ) { user ->
                        ProfileFollowUserRow(
                            user = user,
                            onOpen = {
                                onEvent(ProfileEvent.OpenFollowUser(user.routeId))
                            },
                        )
                    }
                    item(key = "profile-follow-footer") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 44.dp)
                                .padding(vertical = spacing.s2),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center,
                        ) {
                            when {
                                list.phase == ProfileSectionPhase.LoadingMore -> {
                                    ThreadSpinner(size = 16.dp)
                                    Spacer(Modifier.width(spacing.s3))
                                    Text(
                                        text = "加载中…",
                                        style = typography.meta,
                                        color = colors.inkMuted,
                                    )
                                }

                                list.error != null -> {
                                    Text(
                                        text = list.error,
                                        style = typography.meta,
                                        color = colors.danger,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false),
                                    )
                                    Spacer(Modifier.width(spacing.s3))
                                    ThreadButton(
                                        onClick = {
                                            onEvent(ProfileEvent.LoadMoreFollowList)
                                        },
                                        text = "重试",
                                        variant = ThreadButtonVariant.Quiet,
                                        size = ThreadButtonSize.Compact,
                                    )
                                }

                                list.hasMore -> ThreadButton(
                                    onClick = { onEvent(ProfileEvent.LoadMoreFollowList) },
                                    text = "加载更多",
                                    variant = ThreadButtonVariant.Quiet,
                                    size = ThreadButtonSize.Compact,
                                    modifier = Modifier.testTag("profile-follow-more"),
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
            }
        }
    }
}

@Composable
private fun ProfileFollowUserRow(
    user: ProfileFollowUser,
    onOpen: () -> Unit,
) {
    val meta = user.title?.takeIf { it.isNotBlank() }
        ?: user.username.takeIf { it.isNotBlank() }?.let { "@$it" }
        ?: "用户"
    ThreadListRow(
        title = user.displayName,
        meta = meta,
        onClick = onOpen,
        minHeight = if (ThreadTheme.window.isPhone) 64.dp else 68.dp,
        avatar = {
            Box(Modifier.size(ThreadAvatarSize.Sm.size)) {
                ThreadAvatar(
                    name = user.displayName,
                    size = ThreadAvatarSize.Sm,
                    contentDescription = null,
                )
                if (!user.avatarUrl.isNullOrBlank()) {
                    ThreadImage(
                        url = user.avatarUrl,
                        contentDescription = null,
                        modifier = Modifier.matchParentSize().clip(CircleShape),
                    )
                }
            }
        },
        trailing = {
            Text(
                text = "›",
                style = ThreadTheme.typography.sectionTitle,
                color = ThreadTheme.colors.inkMuted,
            )
        },
        contentDescription = "打开 ${user.displayName} 的主页",
    )
}

@Composable
internal fun ProfileInlineLoading(label: String, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 44.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        ThreadSpinner(size = 16.dp)
        Spacer(Modifier.width(ThreadTheme.spacing.s3))
        Text(
            text = label,
            style = ThreadTheme.typography.meta,
            color = ThreadTheme.colors.inkMuted,
        )
    }
}

@Composable
internal fun ProfileInlineError(
    title: String,
    message: String?,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = ThreadTheme.spacing.s3),
        verticalArrangement = Arrangement.spacedBy(ThreadTheme.spacing.s2),
    ) {
        Text(
            text = title,
            style = ThreadTheme.typography.label,
            color = ThreadTheme.colors.ink,
        )
        message?.takeIf { it.isNotBlank() }?.let { detail ->
            Text(
                text = detail,
                style = ThreadTheme.typography.meta,
                color = ThreadTheme.colors.danger,
            )
        }
        ThreadButton(
            onClick = onRetry,
            text = "重试",
            variant = ThreadButtonVariant.Quiet,
            size = ThreadButtonSize.Compact,
        )
    }
}

