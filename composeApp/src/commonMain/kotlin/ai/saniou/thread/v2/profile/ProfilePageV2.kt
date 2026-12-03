package ai.saniou.thread.v2.profile

import ai.saniou.coreui.v2.patterns.ThreadListRow
import ai.saniou.coreui.v2.patterns.ThreadPopoverEntryV2
import ai.saniou.coreui.v2.patterns.ThreadPopoverMenu
import ai.saniou.coreui.v2.patterns.ThreadSectionHeader
import ai.saniou.coreui.v2.patterns.ThreadSheetScaffold
import ai.saniou.coreui.v2.primitives.ThreadAvatar
import ai.saniou.coreui.v2.primitives.ThreadAvatarSizeV2
import ai.saniou.coreui.v2.primitives.ThreadBadge
import ai.saniou.coreui.v2.primitives.ThreadBadgeDot
import ai.saniou.coreui.v2.primitives.ThreadBadgeTone
import ai.saniou.coreui.v2.primitives.ThreadButton
import ai.saniou.coreui.v2.primitives.ThreadButtonSize
import ai.saniou.coreui.v2.primitives.ThreadButtonVariant
import ai.saniou.coreui.v2.primitives.ThreadChip
import ai.saniou.coreui.v2.primitives.ThreadDivider
import ai.saniou.coreui.v2.primitives.ThreadDividerInset
import ai.saniou.coreui.v2.primitives.ThreadEmptyReasonV2
import ai.saniou.coreui.v2.primitives.ThreadEmptyState
import ai.saniou.coreui.v2.primitives.ThreadErrorState
import ai.saniou.coreui.v2.primitives.ThreadIconButton
import ai.saniou.coreui.v2.primitives.ThreadIconButtonSizeV2
import ai.saniou.coreui.v2.primitives.ThreadImageV2
import ai.saniou.coreui.v2.primitives.ThreadSegmentedTabs
import ai.saniou.coreui.v2.primitives.ThreadSkeletonAvatar
import ai.saniou.coreui.v2.primitives.ThreadSkeletonLine
import ai.saniou.coreui.v2.primitives.ThreadSkeletonRow
import ai.saniou.coreui.v2.primitives.ThreadSpinner
import ai.saniou.coreui.v2.primitives.ThreadSurface
import ai.saniou.coreui.v2.primitives.ThreadTag
import ai.saniou.coreui.v2.primitives.ThreadTextField
import ai.saniou.coreui.v2.primitives.ThreadTextFieldAppearanceV2
import ai.saniou.coreui.v2.theme.ThreadThemeV2
import ai.saniou.thread.v2.format.compactCountLabelV2
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

private const val PROFILE_PAGE_TAG = "v2-profile-page"
private const val PROFILE_EDIT_SHEET_TAG = "profile-edit-sheet"
private const val PROFILE_EDIT_ACTION_TAG = "profile-edit-action"
private const val PROFILE_READING_MEASURE_MAX = 720
private const val PROFILE_BIO_MEASURE_MAX = 640

/**
 * Stateful profile entry point. The shell mounts this for `WorkbenchRoutes.User`;
 * the page owns its own 56dp back header because the shell's reading header is
 * hidden for this route.
 */
@Composable
fun ProfileScreenV2(
    sourceId: String,
    userId: String,
    dependencies: ProfileDependenciesV2,
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null,
) {
    val scope = rememberCoroutineScope()
    val store = remember(dependencies, sourceId, userId) {
        ProfileStoreV2(
            dependencies = dependencies,
            scope = scope,
            initialState = ProfileStateV2(sourceId = sourceId, userId = userId),
        )
    }
    LaunchedEffect(store) { store.start() }
    DisposableEffect(store) { onDispose { store.stop() } }
    val state by store.state.collectAsState()

    ProfilePageV2(
        state = state,
        onEvent = store::dispatch,
        modifier = modifier,
        onBack = onBack,
    )
}

/**
 * T2 / User profile. Reading-pane surface: a 56dp back header, then a centered
 * 720dp measure with the identity hero, real counts, tabs and bounded content.
 *
 * The page never renders a second large title, never invents a stat the connector
 * did not return, and shows only what the relation connector provides when the
 * source has no full profile connector.
 */
@Composable
fun ProfilePageV2(
    state: ProfileStateV2,
    onEvent: (ProfileEventV2) -> Unit,
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null,
) {
    val colors = ThreadThemeV2.colors

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(colors.canvas)
            .testTag(PROFILE_PAGE_TAG),
    ) {
        Column(Modifier.fillMaxSize()) {
            ProfileTopBarV2(state = state, onEvent = onEvent, onBack = onBack)
            ThreadDivider()
            Box(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentAlignment = Alignment.TopCenter,
            ) {
                when (state.phase) {
                    ProfilePhaseV2.Loading -> ProfileLoadingV2()
                    ProfilePhaseV2.Error -> ProfileErrorV2(state, onEvent)
                    ProfilePhaseV2.Unsupported -> ProfileUnsupportedV2(onEvent)
                    ProfilePhaseV2.Empty -> ProfileEmptyV2(onEvent)
                    ProfilePhaseV2.Ready, ProfilePhaseV2.Refreshing ->
                        ProfileBodyV2(state = state, onEvent = onEvent)
                }
            }
        }

        val edit = state.edit
        if (edit != null) {
            ProfileEditSheetV2(
                state = state,
                onEvent = onEvent,
            )
        }
        if (state.badgeCatalog != null) {
            ProfileBadgeCatalogSheetV2(state = state, onEvent = onEvent)
        }
        val badgeDetail = state.badgeDetail
        if (badgeDetail != null) {
            ProfileBadgeSheetV2(
                badge = badgeDetail,
                onEvent = onEvent,
            )
        }
        if (state.followList != null) {
            ProfileFollowSheetV2(state = state, onEvent = onEvent)
        }
    }
}

@Composable
private fun ProfileTopBarV2(
    state: ProfileStateV2,
    onEvent: (ProfileEventV2) -> Unit,
    onBack: (() -> Unit)?,
) {
    val colors = ThreadThemeV2.colors
    val spacing = ThreadThemeV2.spacing
    val typography = ThreadThemeV2.typography
    var menuOpen by remember { mutableStateOf(false) }
    val profile = state.profile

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
                modifier = Modifier.testTag("profile-back"),
            ) {
                Text("‹", style = typography.sectionTitle, color = colors.ink)
            }
        }
        Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.s2),
        ) {
            ThreadBadgeDot(tone = ThreadBadgeTone.Source, source = state.accent)
            Text(
                text = state.sourceName,
                style = typography.meta,
                color = colors.inkSecondary,
                maxLines = 1,
            )
            Text("›", style = typography.meta, color = colors.inkMuted)
            Text(
                text = state.displayName.ifBlank { "用户主页" },
                style = typography.label,
                color = colors.ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (state.phase == ProfilePhaseV2.Ready || state.phase == ProfilePhaseV2.Refreshing) {
            ThreadIconButton(
                contentDescription = "刷新用户主页",
                onClick = { onEvent(ProfileEventV2.Refresh) },
                loading = state.phase == ProfilePhaseV2.Refreshing,
                size = ThreadIconButtonSizeV2.Compact,
            ) {
                Text("↻", style = typography.sectionTitle)
            }
        }
        if (state.canEditProfile &&
            (state.phase == ProfilePhaseV2.Ready || state.phase == ProfilePhaseV2.Refreshing)
        ) {
            ThreadButton(
                onClick = { onEvent(ProfileEventV2.OpenEditProfile) },
                text = "编辑",
                variant = ThreadButtonVariant.Secondary,
                size = ThreadButtonSize.Compact,
                contentDescription = "编辑我的资料",
                modifier = Modifier.testTag(PROFILE_EDIT_ACTION_TAG),
            )
        }
        if (profile != null &&
            (state.phase == ProfilePhaseV2.Ready || state.phase == ProfilePhaseV2.Refreshing)
        ) {
            ThreadPopoverMenu(
                expanded = menuOpen,
                onDismissRequest = { menuOpen = false },
                items = profileMenuItemsV2(state, onEvent) {
                    menuOpen = false
                },
                anchor = {
                    ThreadIconButton(
                        contentDescription = "更多操作",
                        onClick = { menuOpen = true },
                        size = ThreadIconButtonSizeV2.Compact,
                        modifier = Modifier.testTag("profile-overflow"),
                    ) {
                        Text("⋯", style = typography.sectionTitle)
                    }
                },
            )
        }
    }
}

private fun profileMenuItemsV2(
    state: ProfileStateV2,
    onEvent: (ProfileEventV2) -> Unit,
    dismiss: () -> Unit,
): List<ThreadPopoverEntryV2> = buildList {
    if (state.canEditProfile) {
        add(
            ThreadPopoverEntryV2.Item(
                label = "编辑资料",
                onClick = {
                    dismiss()
                    onEvent(ProfileEventV2.OpenEditProfile)
                },
            ),
        )
    }
    add(
        ThreadPopoverEntryV2.Item(
            label = "复制用户 ID",
            onClick = {
                dismiss()
                onEvent(ProfileEventV2.CopyId)
            },
        ),
    )
    val profile = state.profile
    if (profile != null && profile.canReport && !state.isCurrentUser) {
        add(
            ThreadPopoverEntryV2.Item(
                label = "举报用户",
                onClick = {
                    dismiss()
                    onEvent(ProfileEventV2.ReportUser)
                },
                destructive = true,
            ),
        )
    }
    if (!state.isCurrentUser && !state.isBlocked) {
        add(
            ThreadPopoverEntryV2.Item(
                label = "屏蔽用户（仅本机）",
                onClick = {
                    dismiss()
                    onEvent(ProfileEventV2.BlockClicked)
                },
                enabled = !state.blockPending,
                destructive = true,
            ),
        )
    }
}

@Composable
private fun ProfileBodyV2(
    state: ProfileStateV2,
    onEvent: (ProfileEventV2) -> Unit,
) {
    val spacing = ThreadThemeV2.spacing
    val gutter = ThreadThemeV2.window.pageGutter(spacing)
    val profile = state.profile ?: return

    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            modifier = Modifier
                .widthIn(max = PROFILE_READING_MEASURE_MAX.dp)
                .fillMaxWidth()
                .fillMaxHeight(),
            contentPadding = PaddingValues(bottom = spacing.s6),
        ) {
            item(key = "profile-hero") {
                ProfileHeroV2(state = state, profile = profile, onEvent = onEvent)
            }
            item(key = "profile-hero-divider") { ThreadDivider() }
            state.bannerMessage?.let { message ->
                item(key = "profile-banner") {
                    ProfileBannerV2(
                        message = message,
                        onDismiss = { onEvent(ProfileEventV2.DismissBanner) },
                        modifier = Modifier.padding(
                            start = gutter,
                            end = gutter,
                            top = spacing.s4,
                        ),
                    )
                }
            }
            if (state.showsBadges) {
                profileBadgesSectionV2(state = state, onEvent = onEvent)
            }
            if (state.showsFollowLists) {
                profileFollowLinksSectionV2(state = state, onEvent = onEvent)
            }
            if (state.isRelationOnly) {
                item(key = "profile-relation-only") {
                    ThreadEmptyState(
                        reason = ThreadEmptyReasonV2.NoContent,
                        title = "该来源仅提供关注资料",
                        body = "没有摘要、主题、回复或动态接口；这里只显示连接器实际返回的资料与关注状态。",
                    )
                }
            } else if (state.showsTabs) {
                item(key = "profile-tabs") {
                    ThreadSegmentedTabs(
                        options = ProfileTabV2.entries.toList(),
                        selected = state.activeTab,
                        onSelect = { onEvent(ProfileEventV2.SelectTab(it)) },
                        label = { it.label },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = gutter, vertical = spacing.s3)
                            .testTag("profile-tabs"),
                    )
                }
                item(key = "profile-tabs-divider") { ThreadDivider() }
                when (state.activeTab) {
                    ProfileTabV2.Summary -> profileSummarySectionV2(state, onEvent)
                    ProfileTabV2.Topics -> profileTopicsSectionV2(state, onEvent)
                    ProfileTabV2.Replies -> profileActionsSectionV2(
                        state = state,
                        list = state.replies,
                        tab = ProfileTabV2.Replies,
                        emptyTitle = "还没有回复",
                        emptyBody = "该用户还没有可显示的回帖。",
                        onEvent = onEvent,
                    )

                    ProfileTabV2.Activity -> profileActionsSectionV2(
                        state = state,
                        list = state.activity,
                        tab = ProfileTabV2.Activity,
                        emptyTitle = "还没有动态",
                        emptyBody = "该用户还没有可显示的活动。",
                        onEvent = onEvent,
                    )
                }
            }
        }
    }
}

@Composable
private fun ProfileHeroV2(
    state: ProfileStateV2,
    profile: ProfileV2,
    onEvent: (ProfileEventV2) -> Unit,
) {
    val colors = ThreadThemeV2.colors
    val spacing = ThreadThemeV2.spacing
    val typography = ThreadThemeV2.typography
    val window = ThreadThemeV2.window
    val gutter = window.pageGutter(spacing)
    val showFollow = state.canFollow && !state.isCurrentUser && !profile.isCurrentUser
    val stats = profileStatsV2(profile)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = gutter, vertical = spacing.s6),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(spacing.s4),
        ) {
            ProfileAvatarV2(profile)
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(spacing.s1),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(spacing.s2),
                ) {
                    Text(
                        text = profile.displayName.ifBlank { profile.username.ifBlank { state.userId } },
                        style = typography.sectionTitle,
                        color = colors.ink,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (state.isCurrentUser) {
                        ThreadBadge(text = "这是你自己", tone = ThreadBadgeTone.Accent)
                    }
                }
                val handle = profile.username
                if (handle.isNotBlank() && handle != profile.displayName) {
                    Text(
                        text = "@$handle",
                        style = typography.meta,
                        color = colors.inkMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                ProfileIdentityBadgesV2(profile = profile, blocked = state.isBlocked)
            }
            if (showFollow && !window.isPhone) {
                ProfileFollowButtonV2(state = state, onEvent = onEvent)
            }
        }

        if (showFollow && window.isPhone) {
            Spacer(Modifier.height(spacing.s4))
            ProfileFollowButtonV2(state = state, onEvent = onEvent)
        }

        profile.bio?.takeIf { it.isNotBlank() }?.let { bio ->
            Spacer(Modifier.height(spacing.s4))
            Box(Modifier.fillMaxWidth()) {
                Text(
                    text = bio,
                    style = typography.articleBody,
                    color = colors.inkSecondary,
                    maxLines = 8,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .widthIn(max = PROFILE_BIO_MEASURE_MAX.dp)
                        .testTag("profile-bio"),
                )
            }
        }

        val meta = profileMetaLineV2(profile)
        if (meta.isNotBlank()) {
            Spacer(Modifier.height(spacing.s3))
            Text(
                text = meta,
                style = typography.meta,
                color = colors.inkMuted,
                maxLines = 2,
            )
        }

        if (stats.isNotEmpty()) {
            Spacer(Modifier.height(spacing.s4))
            FlowRow(
                modifier = Modifier.fillMaxWidth().testTag("profile-stats"),
                horizontalArrangement = Arrangement.spacedBy(spacing.s3),
                verticalArrangement = Arrangement.spacedBy(spacing.s3),
            ) {
                stats.forEach { stat -> ProfileStatChipV2(stat) }
            }
        }
    }
}

@Composable
private fun ProfileAvatarV2(profile: ProfileV2) {
    Box(Modifier.size(ThreadAvatarSizeV2.Xl.size)) {
        ThreadAvatar(
            name = profile.displayName.ifBlank { profile.username.ifBlank { profile.userId } },
            size = ThreadAvatarSizeV2.Xl,
            source = profile.accent,
        )
        if (!profile.avatarUrl.isNullOrBlank()) {
            ThreadImageV2(
                url = profile.avatarUrl,
                contentDescription = "${profile.displayName} 的头像",
                modifier = Modifier.matchParentSize().clip(CircleShape),
            )
        }
    }
}

@Composable
private fun ProfileIdentityBadgesV2(profile: ProfileV2, blocked: Boolean) {
    val spacing = ThreadThemeV2.spacing
    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(spacing.s2),
        verticalArrangement = Arrangement.spacedBy(spacing.s2),
    ) {
        ThreadBadge(
            text = profile.sourceName,
            tone = ThreadBadgeTone.Source,
            source = profile.accent,
        )
        if (profile.isAdmin) ThreadBadge(text = "管理员", tone = ThreadBadgeTone.Warn)
        if (profile.isModerator) ThreadBadge(text = "版主", tone = ThreadBadgeTone.Accent)
        profile.trustLevel?.takeIf { it > 0 }?.let { level ->
            ThreadBadge(text = "信任等级 $level", tone = ThreadBadgeTone.Neutral)
        }
        profile.title?.takeIf { it.isNotBlank() }?.let { title ->
            ThreadBadge(text = title, tone = ThreadBadgeTone.Neutral)
        }
        if (blocked) ThreadBadge(text = "已本地屏蔽", tone = ThreadBadgeTone.Warn)
    }
}

@Composable
private fun ProfileFollowButtonV2(
    state: ProfileStateV2,
    onEvent: (ProfileEventV2) -> Unit,
) {
    ThreadButton(
        onClick = { onEvent(ProfileEventV2.ToggleFollow) },
        text = if (state.isFollowing) "已关注" else "关注",
        variant = if (state.isFollowing) ThreadButtonVariant.Secondary else ThreadButtonVariant.Primary,
        size = ThreadButtonSize.Regular,
        loading = state.followPending,
        contentDescription = if (state.isFollowing) "取消关注" else "关注该用户",
        modifier = Modifier.testTag("profile-follow"),
    )
}

@Composable
private fun ProfileStatChipV2(stat: ProfileStatV2) {
    val colors = ThreadThemeV2.colors
    val typography = ThreadThemeV2.typography
    val spacing = ThreadThemeV2.spacing
    ThreadSurface(
        color = colors.surface,
        shape = ThreadThemeV2.radii.smShape,
        borderColor = colors.hairline,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = spacing.s4, vertical = spacing.s3),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.s2),
        ) {
            Text(
                text = stat.value,
                style = typography.label,
                color = colors.ink,
                maxLines = 1,
            )
            Text(
                text = stat.label,
                style = typography.meta,
                color = colors.inkMuted,
                maxLines = 1,
            )
        }
    }
}

/**
 * Earned badges: a hero-level block with its own loading/error/empty state.
 * Every chip is a real connector row; tapping it opens the detail sheet.
 */
private fun LazyListScope.profileBadgesSectionV2(
    state: ProfileStateV2,
    onEvent: (ProfileEventV2) -> Unit,
) {
    val badges = state.badges
    item(key = "profile-badges-header") {
        ThreadSectionHeader(
            title = "徽章",
            count = badges.items.size.takeIf { it > 0 }?.toString(),
            modifier = Modifier.padding(top = ThreadThemeV2.spacing.s4),
            action = if (state.showsBadgeCatalog &&
                state.badges.phase == ProfileSectionPhaseV2.Ready
            ) {
                {
                    ThreadButton(
                        onClick = { onEvent(ProfileEventV2.OpenBadgeCatalog) },
                        text = "全部徽章",
                        variant = ThreadButtonVariant.Quiet,
                        size = ThreadButtonSize.Compact,
                    )
                }
            } else {
                null
            },
        )
    }
    when {
        badges.items.isEmpty() &&
            (badges.phase == ProfileSectionPhaseV2.Idle ||
                badges.phase == ProfileSectionPhaseV2.Loading) -> {
            item(key = "profile-badges-loading") {
                ProfileInlineLoadingV2(
                    label = "加载徽章…",
                    modifier = Modifier.padding(
                        horizontal = ThreadThemeV2.window.pageGutter(ThreadThemeV2.spacing),
                        vertical = ThreadThemeV2.spacing.s3,
                    ),
                )
            }
        }

        badges.items.isEmpty() && badges.phase == ProfileSectionPhaseV2.Error -> {
            item(key = "profile-badges-error") {
                ProfileInlineErrorV2(
                    title = "加载徽章失败",
                    message = badges.error,
                    onRetry = { onEvent(ProfileEventV2.RetryBadges) },
                    modifier = Modifier.padding(
                        horizontal = ThreadThemeV2.window.pageGutter(ThreadThemeV2.spacing),
                    ),
                )
            }
        }

        badges.items.isEmpty() -> {
            item(key = "profile-badges-empty") {
                ThreadEmptyState(
                    reason = ThreadEmptyReasonV2.NoContent,
                    title = "还没有徽章",
                    body = "该用户尚未获得任何徽章。",
                    modifier = Modifier.padding(
                        horizontal = ThreadThemeV2.window.pageGutter(ThreadThemeV2.spacing),
                    ),
                )
            }
        }

        else -> {
            item(key = "profile-badges") {
                FlowRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(
                            horizontal = ThreadThemeV2.window.pageGutter(ThreadThemeV2.spacing),
                        )
                        .testTag("profile-badges"),
                    horizontalArrangement = Arrangement.spacedBy(ThreadThemeV2.spacing.s2),
                    verticalArrangement = Arrangement.spacedBy(ThreadThemeV2.spacing.s1),
                ) {
                    badges.items.forEach { badge ->
                        ThreadChip(
                            label = badge.name,
                            onClick = { onEvent(ProfileEventV2.OpenBadge(badge)) },
                            count = badge.count,
                            leadingIcon = if (badge.iconImageUrl.isNullOrBlank()) {
                                null
                            } else {
                                { badgeIconV2(badge) }
                            },
                        )
                    }
                }
            }
            if (badges.error != null) {
                item(key = "profile-badges-stale-error") {
                    ProfileInlineErrorV2(
                        title = "徽章刷新失败",
                        message = badges.error,
                        onRetry = { onEvent(ProfileEventV2.RetryBadges) },
                        modifier = Modifier
                            .padding(
                                horizontal = ThreadThemeV2.window.pageGutter(ThreadThemeV2.spacing),
                            )
                            .padding(top = ThreadThemeV2.spacing.s2),
                    )
                }
            }
        }
    }
    item(key = "profile-badges-divider") {
        Box(Modifier.padding(top = ThreadThemeV2.spacing.s4)) { ThreadDivider() }
    }
}

/**
 * Follower/following entry rows. Counts come from [ProfileV2]; when the source
 * omitted them the row still opens the real list, it just shows no fake zero.
 */
private fun LazyListScope.profileFollowLinksSectionV2(
    state: ProfileStateV2,
    onEvent: (ProfileEventV2) -> Unit,
) {
    val profile = state.profile ?: return
    item(key = "profile-follow-links-header") {
        ThreadSectionHeader(
            title = "社交",
            modifier = Modifier.padding(top = ThreadThemeV2.spacing.s4),
        )
    }
    item(key = "profile-follow-links") {
        Column(Modifier.testTag("profile-follow-links")) {
            ProfileFollowLinkRowV2(
                title = ProfileFollowKindV2.Followers.label,
                count = profile.followerCount,
                detail = "查看关注该用户的账号",
                onClick = {
                    onEvent(ProfileEventV2.OpenFollowList(ProfileFollowKindV2.Followers))
                },
            )
            ThreadDivider(inset = ThreadDividerInset.Start16)
            ProfileFollowLinkRowV2(
                title = ProfileFollowKindV2.Following.label,
                count = profile.followingCount,
                detail = "查看该用户关注的账号",
                onClick = {
                    onEvent(ProfileEventV2.OpenFollowList(ProfileFollowKindV2.Following))
                },
            )
        }
    }
    item(key = "profile-follow-links-divider") { ThreadDivider() }
}

@Composable
private fun ProfileFollowLinkRowV2(
    title: String,
    count: Int?,
    detail: String,
    onClick: () -> Unit,
) {
    val meta = count?.let { "${compactCountLabelV2(it.toLong().coerceAtLeast(0))} 位用户" } ?: detail
    ThreadListRow(
        title = title,
        meta = meta,
        onClick = onClick,
        minHeight = if (ThreadThemeV2.window.isPhone) 56.dp else 60.dp,
        trailing = {
            Text(
                text = "›",
                style = ThreadThemeV2.typography.sectionTitle,
                color = ThreadThemeV2.colors.inkMuted,
            )
        },
        contentDescription = "打开${title}列表",
    )
}

private fun LazyListScope.profileSummarySectionV2(
    state: ProfileStateV2,
    onEvent: (ProfileEventV2) -> Unit,
) {
    when {
        state.summaryPhase == ProfileSectionPhaseV2.Idle ||
            state.summaryPhase == ProfileSectionPhaseV2.Loading -> {
            item(key = "profile-summary-loading") {
                ProfileSectionSkeletonV2(rows = 4)
            }
        }

        state.summary == null -> {
            item(key = "profile-summary-error") {
                ProfileSectionErrorV2(
                    title = "加载用户摘要失败",
                    message = state.summaryError,
                    onRetry = { onEvent(ProfileEventV2.Retry) },
                )
            }
        }

        else -> {
            item(key = "profile-summary-heading") {
                Text(
                    text = "社区数据",
                    style = ThreadThemeV2.typography.sectionTitle,
                    color = ThreadThemeV2.colors.ink,
                    modifier = Modifier.padding(
                        start = ThreadThemeV2.window.pageGutter(ThreadThemeV2.spacing),
                        end = ThreadThemeV2.window.pageGutter(ThreadThemeV2.spacing),
                        top = ThreadThemeV2.spacing.s5,
                        bottom = ThreadThemeV2.spacing.s3,
                    ),
                )
            }
            item(key = "profile-summary-grid") {
                ProfileSummaryGridV2(
                    summary = state.summary,
                    modifier = Modifier.padding(
                        horizontal = ThreadThemeV2.window.pageGutter(ThreadThemeV2.spacing),
                    ),
                )
            }
            if (state.summaryPhase == ProfileSectionPhaseV2.Error) {
                item(key = "profile-summary-stale-error") {
                    ProfileBannerV2(
                        message = state.summaryError ?: "摘要刷新失败",
                        onDismiss = { onEvent(ProfileEventV2.DismissBanner) },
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
private fun ProfileSummaryGridV2(
    summary: ProfileSummaryV2,
    modifier: Modifier = Modifier,
) {
    val stats = summaryStatsV2(summary)
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(ThreadThemeV2.spacing.s2),
    ) {
        stats.chunked(2).forEach { row ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(ThreadThemeV2.spacing.s2),
            ) {
                row.forEach { stat ->
                    ThreadSurface(
                        modifier = Modifier.weight(1f),
                        color = ThreadThemeV2.colors.surface,
                        shape = ThreadThemeV2.radii.smShape,
                        borderColor = ThreadThemeV2.colors.hairline,
                    ) {
                        Column(
                            modifier = Modifier.padding(ThreadThemeV2.spacing.s4),
                            verticalArrangement = Arrangement.spacedBy(ThreadThemeV2.spacing.s1),
                        ) {
                            Text(
                                text = stat.value,
                                style = ThreadThemeV2.typography.sectionTitle,
                                color = ThreadThemeV2.colors.ink,
                                maxLines = 1,
                            )
                            Text(
                                text = stat.label,
                                style = ThreadThemeV2.typography.meta,
                                color = ThreadThemeV2.colors.inkMuted,
                                maxLines = 1,
                            )
                        }
                    }
                }
                if (row.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

private fun LazyListScope.profileTopicsSectionV2(
    state: ProfileStateV2,
    onEvent: (ProfileEventV2) -> Unit,
) {
    when {
        state.topics.phase == ProfileSectionPhaseV2.Idle ||
            state.topics.phase == ProfileSectionPhaseV2.Loading -> {
            item(key = "profile-topics-loading") { ProfileSectionSkeletonV2(rows = 4) }
        }

        state.topics.items.isEmpty() && state.topics.phase == ProfileSectionPhaseV2.Error -> {
            item(key = "profile-topics-error") {
                ProfileSectionErrorV2(
                    title = "加载主题失败",
                    message = state.topics.error,
                    onRetry = { onEvent(ProfileEventV2.Retry) },
                )
            }
        }

        state.topics.items.isEmpty() -> {
            item(key = "profile-topics-empty") {
                ThreadEmptyState(
                    reason = ThreadEmptyReasonV2.NoContent,
                    title = "还没有主题",
                    body = "该用户还没有创建主题。",
                )
            }
        }

        else -> {
            items(
                items = state.topics.items,
                key = { "profile-topic:${it.id}" },
                contentType = { "profile-topic" },
            ) { topic ->
                ProfileTopicRowV2(topic = topic, state = state, onEvent = onEvent)
            }
            profilePagingFooterV2(
                keyPrefix = "profile-topics",
                phase = state.topics.phase,
                error = state.topics.error,
                hasMore = state.topics.hasMore,
                itemCount = state.topics.items.size,
                onEvent = onEvent,
            )
        }
    }
}

@Composable
private fun ProfileTopicRowV2(
    topic: ProfileTopicV2,
    state: ProfileStateV2,
    onEvent: (ProfileEventV2) -> Unit,
) {
    val colors = ThreadThemeV2.colors
    val typography = ThreadThemeV2.typography
    val feed = topic.feed
    val meta = feed.excerpt.ifBlank { feed.channelName }
    ThreadListRow(
        title = feed.title,
        meta = meta,
        onClick = { onEvent(ProfileEventV2.OpenTopic(topic.topicId)) },
        minHeight = if (ThreadThemeV2.window.isPhone) 72.dp else 76.dp,
        badges = {
            feed.tags.take(2).forEach { tag -> ThreadTag(text = tag) }
        },
        trailing = {
            Column(
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = feed.timeLabel,
                    style = typography.meta,
                    color = colors.inkMuted,
                    maxLines = 1,
                )
                Text(
                    text = "${compactCountLabelV2(feed.replyCount)} 回复",
                    style = typography.micro,
                    color = colors.inkMuted,
                    maxLines = 1,
                )
            }
        },
        contentDescription = "主题：${feed.title}",
    )
}

private fun LazyListScope.profileActionsSectionV2(
    state: ProfileStateV2,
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

private fun LazyListScope.profilePagingFooterV2(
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

@Composable
fun ProfileEditSheetV2(
    state: ProfileStateV2,
    onEvent: (ProfileEventV2) -> Unit,
    modifier: Modifier = Modifier,
) {
    val draft = state.edit ?: return
    val colors = ThreadThemeV2.colors
    val spacing = ThreadThemeV2.spacing
    val typography = ThreadThemeV2.typography
    val profile = state.profile
    val avatarUrl = profile?.avatarUrl
    val validation = validateProfileEditV2(
        nickname = draft.nickname,
        intro = draft.intro,
        birthdayLabel = draft.birthdayLabel,
    )
    val showValidation = draft.showValidation

    ThreadSheetScaffold(
        title = "编辑资料",
        subtitle = "仅修改 ${profile?.sourceName ?: state.sourceId} 上的公开资料",
        onDismiss = { onEvent(ProfileEventV2.CloseEditProfile) },
        dismissContentDescription = "关闭编辑资料",
        modifier = modifier.testTag(PROFILE_EDIT_SHEET_TAG),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.s4),
        ) {
            Box(Modifier.size(ThreadAvatarSizeV2.Xl.size)) {
                ThreadAvatar(
                    name = draft.nickname.ifBlank {
                        profile?.displayName.orEmpty().ifBlank { state.userId }
                    },
                    size = ThreadAvatarSizeV2.Xl,
                    source = profile?.accent,
                )
                if (!avatarUrl.isNullOrBlank()) {
                    ThreadImageV2(
                        url = avatarUrl,
                        contentDescription = "当前头像",
                        modifier = Modifier.matchParentSize().clip(CircleShape),
                    )
                }
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(spacing.s1),
            ) {
                Text("头像", style = typography.label, color = colors.ink)
                Text(
                    text = "支持 PNG / JPEG / WebP，最大 10 MiB。",
                    style = typography.meta,
                    color = colors.inkMuted,
                )
            }
            ThreadButton(
                onClick = { onEvent(ProfileEventV2.UploadAvatar) },
                text = if (state.avatarUploading) "上传中…" else "更换头像",
                variant = ThreadButtonVariant.Secondary,
                size = ThreadButtonSize.Regular,
                enabled = !state.avatarUploading && !draft.saving,
                loading = state.avatarUploading,
                contentDescription = "上传新头像",
                modifier = Modifier.testTag("profile-edit-avatar"),
            )
        }
        state.avatarError?.takeIf { it.isNotBlank() }?.let { message ->
            Spacer(Modifier.height(spacing.s2))
            Text(
                text = message,
                style = typography.meta,
                color = colors.danger,
                modifier = Modifier.testTag("profile-edit-avatar-error"),
            )
        }

        Spacer(Modifier.height(spacing.s5))
        ThreadTextField(
            value = draft.nickname,
            onValueChange = { onEvent(ProfileEventV2.EditNicknameChanged(it)) },
            label = "昵称",
            placeholder = "必填，最多 $PROFILE_NICKNAME_MAX_V2 个字符",
            error = if (showValidation) validation.nickname else null,
            enabled = !draft.saving,
            maxLength = PROFILE_NICKNAME_MAX_V2,
            fieldModifier = Modifier.testTag("profile-edit-nickname"),
        )

        Spacer(Modifier.height(spacing.s4))
        ThreadTextField(
            value = draft.intro,
            onValueChange = { onEvent(ProfileEventV2.EditIntroChanged(it)) },
            label = "简介",
            placeholder = "介绍一下自己（可选）",
            error = if (showValidation) validation.intro else null,
            enabled = !draft.saving,
            singleLine = false,
            appearance = ThreadTextFieldAppearanceV2.Boxed,
            maxLength = PROFILE_INTRO_MAX_V2,
            fieldModifier = Modifier.testTag("profile-edit-intro"),
        )

        Spacer(Modifier.height(spacing.s4))
        Text("性别", style = typography.meta, color = colors.inkSecondary)
        Spacer(Modifier.height(spacing.s2))
        ThreadSegmentedTabs(
            options = PROFILE_SEX_OPTIONS_V2,
            selected = draft.sex,
            onSelect = { onEvent(ProfileEventV2.EditSexChanged(it)) },
            label = { sex -> profileSexLabelV2(sex) },
            enabled = !draft.saving,
            modifier = Modifier.fillMaxWidth().testTag("profile-edit-sex"),
        )

        Spacer(Modifier.height(spacing.s4))
        ThreadTextField(
            value = draft.birthdayLabel,
            onValueChange = { onEvent(ProfileEventV2.EditBirthdayChanged(it)) },
            label = "生日",
            placeholder = "YYYY-MM-DD（可留空）",
            helper = "留空表示不设置；仅发送日期，不包含时区。",
            error = if (showValidation) validation.birthday else null,
            enabled = !draft.saving,
            singleLine = true,
            fieldModifier = Modifier.testTag("profile-edit-birthday"),
        )

        draft.error?.takeIf { it.isNotBlank() }?.let { message ->
            Spacer(Modifier.height(spacing.s4))
            Text(
                text = message,
                style = typography.uiBody,
                color = colors.danger,
                modifier = Modifier.testTag("profile-edit-error"),
            )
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
                onClick = { onEvent(ProfileEventV2.CloseEditProfile) },
                text = "取消",
                variant = ThreadButtonVariant.Secondary,
                size = ThreadButtonSize.Regular,
                enabled = !draft.saving,
            )
            ThreadButton(
                onClick = { onEvent(ProfileEventV2.SubmitProfileEdit) },
                text = "保存",
                size = ThreadButtonSize.Regular,
                loading = draft.saving,
                enabled = !draft.saving && !state.avatarUploading,
                contentDescription = "保存资料",
                modifier = Modifier.testTag("profile-edit-save"),
            )
        }
    }
}

private val PROFILE_SEX_OPTIONS_V2 = listOf(0, 1, 2)

private fun profileSexLabelV2(sex: Int): String = when (sex.coerceIn(0, 2)) {
    1 -> "男"
    2 -> "女"
    else -> "未设置"
}

@Composable
internal fun ProfileBannerV2(
    message: String,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = ThreadThemeV2.colors
    val spacing = ThreadThemeV2.spacing
    val typography = ThreadThemeV2.typography
    ThreadSurface(
        modifier = modifier.fillMaxWidth(),
        color = colors.surfaceRaised,
        shape = ThreadThemeV2.radii.smShape,
        borderColor = colors.hairline,
    ) {
        Row(
            modifier = Modifier.padding(
                start = spacing.s4,
                top = spacing.s2,
                end = spacing.s2,
                bottom = spacing.s2,
            ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.s3),
        ) {
            Text(
                text = message,
                style = typography.uiBody,
                color = colors.inkSecondary,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            ThreadIconButton(
                contentDescription = "关闭提示",
                onClick = onDismiss,
                size = ThreadIconButtonSizeV2.Compact,
            ) {
                Text("×", style = typography.label, color = colors.inkMuted)
            }
        }
    }
}

@Composable
private fun ProfileSectionSkeletonV2(rows: Int) {
    val spacing = ThreadThemeV2.spacing
    Column(Modifier.fillMaxWidth()) {
        repeat(rows.coerceAtLeast(1)) {
            ThreadSkeletonRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = spacing.s3),
            )
        }
    }
}

@Composable
private fun ProfileSectionErrorV2(
    title: String,
    message: String?,
    onRetry: () -> Unit,
) {
    ThreadErrorState(
        title = title,
        message = message,
        onRetry = onRetry,
        modifier = Modifier.fillMaxWidth().widthIn(max = 560.dp),
    )
}

@Composable
private fun ProfileLoadingV2() {
    val spacing = ThreadThemeV2.spacing
    val gutter = ThreadThemeV2.window.pageGutter(spacing)
    Column(
        modifier = Modifier
            .widthIn(max = PROFILE_READING_MEASURE_MAX.dp)
            .fillMaxWidth()
            .padding(horizontal = gutter, vertical = spacing.s6),
        verticalArrangement = Arrangement.spacedBy(spacing.s4),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(spacing.s4)) {
            ThreadSkeletonAvatar(size = ThreadAvatarSizeV2.Xl.size)
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(spacing.s3),
            ) {
                ThreadSkeletonLine(widthFraction = 0.55f, height = 20.dp)
                ThreadSkeletonLine(widthFraction = 0.35f, height = 12.dp)
                ThreadSkeletonLine(widthFraction = 0.7f, height = 12.dp)
            }
        }
        ThreadSkeletonLine(widthFraction = 1f, height = 14.dp)
        ThreadSkeletonLine(widthFraction = 0.92f, height = 14.dp)
        Spacer(Modifier.height(spacing.s3))
        repeat(4) { ThreadSkeletonRow(modifier = Modifier.fillMaxWidth()) }
    }
}

@Composable
private fun ProfileErrorV2(
    state: ProfileStateV2,
    onEvent: (ProfileEventV2) -> Unit,
) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        ThreadErrorState(
            title = "加载用户主页失败",
            message = state.errorMessage,
            onRetry = { onEvent(ProfileEventV2.Retry) },
            modifier = Modifier.widthIn(max = 560.dp).padding(top = ThreadThemeV2.spacing.s8),
        )
    }
}

@Composable
private fun ProfileUnsupportedV2(onEvent: (ProfileEventV2) -> Unit) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        ThreadEmptyState(
            reason = ThreadEmptyReasonV2.NoContent,
            title = "该来源不提供用户主页",
            body = "当前来源既没有用户资料连接器，也没有关注连接器；这里不会显示虚构的资料。",
            secondaryAction = {
                ThreadButton(
                    onClick = { onEvent(ProfileEventV2.Retry) },
                    text = "重试",
                    variant = ThreadButtonVariant.Quiet,
                    size = ThreadButtonSize.Compact,
                )
            },
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun ProfileEmptyV2(onEvent: (ProfileEventV2) -> Unit) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        ThreadEmptyState(
            reason = ThreadEmptyReasonV2.NoContent,
            title = "没有可显示的资料",
            body = "连接器没有返回昵称、头像或简介；这可能是一个空账号或临时故障。",
            primaryAction = {
                ThreadButton(
                    onClick = { onEvent(ProfileEventV2.Refresh) },
                    text = "刷新",
                    size = ThreadButtonSize.Compact,
                )
            },
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

private data class ProfileStatV2(val label: String, val value: String)

/**
 * Only real connector fields become stats. A null count is omitted rather than
 * rendered as a fake zero.
 */
private fun profileStatsV2(profile: ProfileV2): List<ProfileStatV2> = buildList {
    profile.topicCount?.let { add(ProfileStatV2("主题", compactCountLabelV2(it.toLong().coerceAtLeast(0)))) }
    profile.postCount?.let { add(ProfileStatV2("回复", compactCountLabelV2(it.toLong().coerceAtLeast(0)))) }
    profile.likesReceived?.let { add(ProfileStatV2("获赞", compactCountLabelV2(it.toLong().coerceAtLeast(0)))) }
    profile.followerCount?.let { add(ProfileStatV2("关注者", compactCountLabelV2(it.toLong().coerceAtLeast(0)))) }
    profile.followingCount?.let { add(ProfileStatV2("关注", compactCountLabelV2(it.toLong().coerceAtLeast(0)))) }
}

private fun profileMetaLineV2(profile: ProfileV2): String {
    val parts = buildList {
        profile.joinedLabel?.takeIf { it.isNotBlank() }?.let { add("加入于 $it") }
        profile.lastSeenLabel?.takeIf { it.isNotBlank() }?.let { add("最近活跃 $it") }
    }
    return parts.joinToString(" · ")
}

private fun summaryStatsV2(summary: ProfileSummaryV2): List<ProfileStatV2> = listOf(
    ProfileStatV2("访问天数", "${summary.daysVisited} 天"),
    ProfileStatV2("阅读帖子", compactCountLabelV2(summary.postsReadCount.toLong().coerceAtLeast(0))),
    ProfileStatV2("浏览主题", compactCountLabelV2(summary.topicsEntered.toLong().coerceAtLeast(0))),
    ProfileStatV2("收到赞", compactCountLabelV2(summary.likesReceived.toLong().coerceAtLeast(0))),
    ProfileStatV2("发出赞", compactCountLabelV2(summary.likesGiven.toLong().coerceAtLeast(0))),
    ProfileStatV2("阅读时长", readDurationLabelV2(summary.timeReadSeconds)),
    ProfileStatV2("书签", compactCountLabelV2(summary.bookmarkCount.toLong().coerceAtLeast(0))),
)

private fun readDurationLabelV2(seconds: Long): String {
    val safe = seconds.coerceAtLeast(0L)
    return when {
        safe < 60 -> "不足 1 分钟"
        safe < 3_600 -> "${safe / 60} 分钟"
        safe < 86_400 -> "${safe / 3_600} 小时"
        else -> "${safe / 86_400} 天"
    }
}
