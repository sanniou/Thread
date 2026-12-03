package ai.saniou.thread.v2.profile

import ai.saniou.coreui.v2.patterns.ThreadListRow
import ai.saniou.coreui.v2.patterns.ThreadSheetScaffold
import ai.saniou.coreui.v2.primitives.ThreadAvatar
import ai.saniou.coreui.v2.primitives.ThreadAvatarSizeV2
import ai.saniou.coreui.v2.primitives.ThreadButton
import ai.saniou.coreui.v2.primitives.ThreadButtonSize
import ai.saniou.coreui.v2.primitives.ThreadButtonVariant
import ai.saniou.coreui.v2.primitives.ThreadDivider
import ai.saniou.coreui.v2.primitives.ThreadEmptyReasonV2
import ai.saniou.coreui.v2.primitives.ThreadEmptyState
import ai.saniou.coreui.v2.primitives.ThreadErrorState
import ai.saniou.coreui.v2.primitives.ThreadImageV2
import ai.saniou.coreui.v2.primitives.ThreadSpinner
import ai.saniou.coreui.v2.primitives.ThreadTag
import ai.saniou.coreui.v2.theme.ThreadThemeV2
import ai.saniou.thread.v2.format.compactCountLabelV2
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
internal fun badgeIconV2(badge: ProfileBadgeV2, size: Int = 16) {
    val url = badge.iconImageUrl ?: return
    ThreadImageV2(
        url = url,
        contentDescription = null,
        modifier = Modifier
            .size(size.dp)
            .clip(ThreadThemeV2.radii.xsShape),
    )
}

/**
 * Badge detail. The sheet shows exactly the fields the connector returned: a
 * name and description always exist, granted time/count/icon only when known.
 */
@Composable
internal fun ProfileBadgeSheetV2(
    badge: ProfileBadgeV2,
    onEvent: (ProfileEventV2) -> Unit,
) {
    val colors = ThreadThemeV2.colors
    val spacing = ThreadThemeV2.spacing
    val typography = ThreadThemeV2.typography
    val hasDescription = badge.description.isNotBlank()

    ThreadSheetScaffold(
        title = badge.name,
        subtitle = "徽章详情",
        onDismiss = { onEvent(ProfileEventV2.CloseBadge) },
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
                    .clip(ThreadThemeV2.radii.smShape)
                    .background(colors.surfaceSunken),
                contentAlignment = Alignment.Center,
            ) {
                if (!badge.iconImageUrl.isNullOrBlank()) {
                    badgeIconV2(badge, size = 32)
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
                ThreadTag(text = "获得 ${compactCountLabelV2(count.toLong().coerceAtLeast(0))} 次")
            }
            badge.iconName?.takeIf { it.isNotBlank() }?.let { name ->
                ThreadTag(text = "图标 $name")
            }
            badgeTypeLabelV2(badge.badgeTypeId)?.let { label ->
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
                onClick = { onEvent(ProfileEventV2.CloseBadge) },
                text = "关闭",
                variant = ThreadButtonVariant.Secondary,
                size = ThreadButtonSize.Regular,
                contentDescription = "关闭徽章详情",
            )
        }
    }
}

/** Discourse badge type ids; unknown ids stay unnamed rather than invented. */
internal fun badgeTypeLabelV2(typeId: Int): String? = when (typeId) {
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
internal fun ProfileFollowSheetV2(
    state: ProfileStateV2,
    onEvent: (ProfileEventV2) -> Unit,
) {
    val list = state.followList ?: return
    val colors = ThreadThemeV2.colors
    val spacing = ThreadThemeV2.spacing
    val typography = ThreadThemeV2.typography

    ThreadSheetScaffold(
        title = list.kind.label,
        subtitle = state.displayName.takeIf { it.isNotBlank() }?.let { "$it 的${list.kind.label}" }
            ?: "来自 ${state.sourceName}",
        onDismiss = { onEvent(ProfileEventV2.CloseFollowList) },
        dismissContentDescription = "关闭${list.kind.label}列表",
        scrollable = false,
        modifier = Modifier.testTag(PROFILE_FOLLOW_SHEET_TAG),
    ) {
        when {
            list.users.isEmpty() &&
                (list.phase == ProfileSectionPhaseV2.Idle ||
                    list.phase == ProfileSectionPhaseV2.Loading) -> {
                ProfileInlineLoadingV2(label = "加载${list.kind.label}…")
            }

            list.users.isEmpty() && list.phase == ProfileSectionPhaseV2.Error -> {
                ThreadErrorState(
                    title = "加载${list.kind.label}失败",
                    message = list.error,
                    onRetry = { onEvent(ProfileEventV2.OpenFollowList(list.kind)) },
                )
            }

            list.users.isEmpty() -> {
                ThreadEmptyState(
                    reason = ThreadEmptyReasonV2.NoContent,
                    title = "还没有${list.kind.label}",
                    body = "连接器返回了空列表。",
                )
            }

            else -> {
                list.error?.takeIf { it.isNotBlank() }?.let { message ->
                    ProfileBannerV2(
                        message = message,
                        onDismiss = { onEvent(ProfileEventV2.CloseFollowList) },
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
                        ProfileFollowUserRowV2(
                            user = user,
                            onOpen = {
                                onEvent(ProfileEventV2.OpenFollowUser(user.routeId))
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
                                list.phase == ProfileSectionPhaseV2.LoadingMore -> {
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
                                            onEvent(ProfileEventV2.LoadMoreFollowList)
                                        },
                                        text = "重试",
                                        variant = ThreadButtonVariant.Quiet,
                                        size = ThreadButtonSize.Compact,
                                    )
                                }

                                list.hasMore -> ThreadButton(
                                    onClick = { onEvent(ProfileEventV2.LoadMoreFollowList) },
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
private fun ProfileFollowUserRowV2(
    user: ProfileFollowUserV2,
    onOpen: () -> Unit,
) {
    val meta = user.title?.takeIf { it.isNotBlank() }
        ?: user.username.takeIf { it.isNotBlank() }?.let { "@$it" }
        ?: "用户"
    ThreadListRow(
        title = user.displayName,
        meta = meta,
        onClick = onOpen,
        minHeight = if (ThreadThemeV2.window.isPhone) 64.dp else 68.dp,
        avatar = {
            Box(Modifier.size(ThreadAvatarSizeV2.Sm.size)) {
                ThreadAvatar(
                    name = user.displayName,
                    size = ThreadAvatarSizeV2.Sm,
                    contentDescription = null,
                )
                if (!user.avatarUrl.isNullOrBlank()) {
                    ThreadImageV2(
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
                style = ThreadThemeV2.typography.sectionTitle,
                color = ThreadThemeV2.colors.inkMuted,
            )
        },
        contentDescription = "打开 ${user.displayName} 的主页",
    )
}

@Composable
internal fun ProfileInlineLoadingV2(label: String, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 44.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        ThreadSpinner(size = 16.dp)
        Spacer(Modifier.width(ThreadThemeV2.spacing.s3))
        Text(
            text = label,
            style = ThreadThemeV2.typography.meta,
            color = ThreadThemeV2.colors.inkMuted,
        )
    }
}

@Composable
internal fun ProfileInlineErrorV2(
    title: String,
    message: String?,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = ThreadThemeV2.spacing.s3),
        verticalArrangement = Arrangement.spacedBy(ThreadThemeV2.spacing.s2),
    ) {
        Text(
            text = title,
            style = ThreadThemeV2.typography.label,
            color = ThreadThemeV2.colors.ink,
        )
        message?.takeIf { it.isNotBlank() }?.let { detail ->
            Text(
                text = detail,
                style = ThreadThemeV2.typography.meta,
                color = ThreadThemeV2.colors.danger,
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

