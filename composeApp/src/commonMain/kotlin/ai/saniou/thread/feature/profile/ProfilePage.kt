package ai.saniou.thread.feature.profile

import ai.saniou.coreui.components.patterns.ThreadListRow
import ai.saniou.coreui.components.patterns.ThreadPopoverEntry
import ai.saniou.coreui.components.patterns.ThreadPopoverMenu
import ai.saniou.coreui.components.patterns.ThreadSectionHeader
import ai.saniou.coreui.components.patterns.ThreadSheetScaffold
import ai.saniou.coreui.components.primitives.ThreadAvatar
import ai.saniou.coreui.components.primitives.ThreadAvatarSize
import ai.saniou.coreui.components.primitives.ThreadBadge
import ai.saniou.coreui.components.primitives.ThreadBadgeDot
import ai.saniou.coreui.components.primitives.ThreadBadgeTone
import ai.saniou.coreui.components.primitives.ThreadButton
import ai.saniou.coreui.components.primitives.ThreadButtonSize
import ai.saniou.coreui.components.primitives.ThreadButtonVariant
import ai.saniou.coreui.components.primitives.ThreadChip
import ai.saniou.coreui.components.primitives.ThreadDivider
import ai.saniou.coreui.components.primitives.ThreadDividerInset
import ai.saniou.coreui.components.primitives.ThreadEmptyReason
import ai.saniou.coreui.components.primitives.ThreadEmptyState
import ai.saniou.coreui.components.primitives.ThreadErrorState
import ai.saniou.coreui.components.primitives.ThreadIconButton
import ai.saniou.coreui.components.primitives.ThreadIconButtonSize
import ai.saniou.coreui.components.primitives.ThreadImage
import ai.saniou.coreui.components.primitives.ThreadSegmentedTabs
import ai.saniou.coreui.components.primitives.ThreadSkeletonAvatar
import ai.saniou.coreui.components.primitives.ThreadSkeletonLine
import ai.saniou.coreui.components.primitives.ThreadSkeletonRow
import ai.saniou.coreui.components.primitives.ThreadSpinner
import ai.saniou.coreui.components.primitives.ThreadSurface
import ai.saniou.coreui.components.primitives.ThreadTag
import ai.saniou.coreui.components.primitives.ThreadTextField
import ai.saniou.coreui.components.primitives.ThreadTextFieldAppearance
import ai.saniou.coreui.components.theme.ThreadTheme
import ai.saniou.thread.feature.format.compactCountLabel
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

private const val PROFILE_PAGE_TAG = "thread-profile-page"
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
fun ProfileScreen(
    sourceId: String,
    userId: String,
    dependencies: ProfileDependencies,
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null,
) {
    val scope = rememberCoroutineScope()
    val store = remember(dependencies, sourceId, userId) {
        ProfileStore(
            dependencies = dependencies,
            scope = scope,
            initialState = ProfileState(sourceId = sourceId, userId = userId),
        )
    }
    LaunchedEffect(store) { store.start() }
    DisposableEffect(store) { onDispose { store.stop() } }
    val state by store.state.collectAsState()

    ProfilePage(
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
fun ProfilePage(
    state: ProfileState,
    onEvent: (ProfileEvent) -> Unit,
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null,
) {
    val colors = ThreadTheme.colors

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(colors.canvas)
            .testTag(PROFILE_PAGE_TAG),
    ) {
        Column(Modifier.fillMaxSize()) {
            ProfileTopBar(state = state, onEvent = onEvent, onBack = onBack)
            ThreadDivider()
            Box(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentAlignment = Alignment.TopCenter,
            ) {
                when (state.phase) {
                    ProfilePhase.Loading -> ProfileLoading()
                    ProfilePhase.Error -> ProfileError(state, onEvent)
                    ProfilePhase.Unsupported -> ProfileUnsupported(onEvent)
                    ProfilePhase.Empty -> ProfileEmpty(onEvent)
                    ProfilePhase.Ready, ProfilePhase.Refreshing ->
                        ProfileBody(state = state, onEvent = onEvent)
                }
            }
        }

        val edit = state.edit
        if (edit != null) {
            ProfileEditSheet(
                state = state,
                onEvent = onEvent,
            )
        }
        if (state.badgeCatalog != null) {
            ProfileBadgeCatalogSheet(state = state, onEvent = onEvent)
        }
        val badgeDetail = state.badgeDetail
        if (badgeDetail != null) {
            ProfileBadgeSheet(
                badge = badgeDetail,
                onEvent = onEvent,
            )
        }
        if (state.followList != null) {
            ProfileFollowSheet(state = state, onEvent = onEvent)
        }
        if (state.statsEditor != null) {
            ProfileStatsSheet(state = state, onEvent = onEvent)
        }
    }
}

@Composable
private fun ProfileTopBar(
    state: ProfileState,
    onEvent: (ProfileEvent) -> Unit,
    onBack: (() -> Unit)?,
) {
    val colors = ThreadTheme.colors
    val spacing = ThreadTheme.spacing
    val typography = ThreadTheme.typography
    var menuOpen by remember { mutableStateOf(false) }
    val profile = state.profile

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = ThreadTheme.window.panes.headerHeight)
            .padding(horizontal = spacing.s5),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.s2),
    ) {
        if (onBack != null) {
            ThreadIconButton(
                contentDescription = "返回",
                onClick = onBack,
                size = ThreadIconButtonSize.Compact,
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
        if (state.phase == ProfilePhase.Ready || state.phase == ProfilePhase.Refreshing) {
            ThreadIconButton(
                contentDescription = "刷新用户主页",
                onClick = { onEvent(ProfileEvent.Refresh) },
                loading = state.phase == ProfilePhase.Refreshing,
                size = ThreadIconButtonSize.Compact,
            ) {
                Text("↻", style = typography.sectionTitle)
            }
        }
        if (state.canEditProfile &&
            (state.phase == ProfilePhase.Ready || state.phase == ProfilePhase.Refreshing)
        ) {
            ThreadButton(
                onClick = { onEvent(ProfileEvent.OpenEditProfile) },
                text = "编辑",
                variant = ThreadButtonVariant.Secondary,
                size = ThreadButtonSize.Compact,
                contentDescription = "编辑我的资料",
                modifier = Modifier.testTag(PROFILE_EDIT_ACTION_TAG),
            )
        }
        if (profile != null &&
            (state.phase == ProfilePhase.Ready || state.phase == ProfilePhase.Refreshing)
        ) {
            ThreadPopoverMenu(
                expanded = menuOpen,
                onDismissRequest = { menuOpen = false },
                items = profileMenuItems(state, onEvent) {
                    menuOpen = false
                },
                anchor = {
                    ThreadIconButton(
                        contentDescription = "更多操作",
                        onClick = { menuOpen = true },
                        size = ThreadIconButtonSize.Compact,
                        modifier = Modifier.testTag("profile-overflow"),
                    ) {
                        Text("⋯", style = typography.sectionTitle)
                    }
                },
            )
        }
    }
}

private fun profileMenuItems(
    state: ProfileState,
    onEvent: (ProfileEvent) -> Unit,
    dismiss: () -> Unit,
): List<ThreadPopoverEntry> = buildList {
    if (state.canEditProfile) {
        add(
            ThreadPopoverEntry.Item(
                label = "编辑资料",
                onClick = {
                    dismiss()
                    onEvent(ProfileEvent.OpenEditProfile)
                },
            ),
        )
    }
    add(
        ThreadPopoverEntry.Item(
            label = "复制用户 ID",
            onClick = {
                dismiss()
                onEvent(ProfileEvent.CopyId)
            },
        ),
    )
    if (state.showsStatsEditor) {
        add(
            ThreadPopoverEntry.Item(
                label = statsEditorMenuLabel(),
                onClick = {
                    dismiss()
                    onEvent(ProfileEvent.OpenStatsEditor)
                },
            ),
        )
    }
    val profile = state.profile
    if (profile != null && profile.canReport && !state.isCurrentUser) {
        add(
            ThreadPopoverEntry.Item(
                label = "举报用户",
                onClick = {
                    dismiss()
                    onEvent(ProfileEvent.ReportUser)
                },
                destructive = true,
            ),
        )
    }
    if (!state.isCurrentUser && !state.isBlocked) {
        add(
            ThreadPopoverEntry.Item(
                label = "屏蔽用户（仅本机）",
                onClick = {
                    dismiss()
                    onEvent(ProfileEvent.BlockClicked)
                },
                enabled = !state.blockPending,
                destructive = true,
            ),
        )
    }
}

@Composable
private fun ProfileBody(
    state: ProfileState,
    onEvent: (ProfileEvent) -> Unit,
) {
    val spacing = ThreadTheme.spacing
    val gutter = ThreadTheme.window.pageGutter(spacing)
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
                ProfileHero(state = state, profile = profile, onEvent = onEvent)
            }
            item(key = "profile-hero-divider") { ThreadDivider() }
            state.bannerMessage?.let { message ->
                item(key = "profile-banner") {
                    ProfileBanner(
                        message = message,
                        onDismiss = { onEvent(ProfileEvent.DismissBanner) },
                        modifier = Modifier.padding(
                            start = gutter,
                            end = gutter,
                            top = spacing.s4,
                        ),
                    )
                }
            }
            if (state.showsBadges) {
                profileBadgesSection(state = state, onEvent = onEvent)
            }
            if (state.showsFollowLists) {
                profileFollowLinksSection(state = state, onEvent = onEvent)
            }
            profilePendingSection(state = state, onEvent = onEvent)
            if (state.isRelationOnly) {
                item(key = "profile-relation-only") {
                    ThreadEmptyState(
                        reason = ThreadEmptyReason.NoContent,
                        title = "该来源仅提供关注资料",
                        body = "没有摘要、主题、回复或动态接口；这里只显示连接器实际返回的资料与关注状态。",
                    )
                }
            } else if (state.showsTabs) {
                item(key = "profile-tabs") {
                    ThreadSegmentedTabs(
                        options = ProfileTab.entries.toList(),
                        selected = state.activeTab,
                        onSelect = { onEvent(ProfileEvent.SelectTab(it)) },
                        label = { it.label },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = gutter, vertical = spacing.s3)
                            .testTag("profile-tabs"),
                    )
                }
                item(key = "profile-tabs-divider") { ThreadDivider() }
                when (state.activeTab) {
                    ProfileTab.Summary -> profileSummarySection(state, onEvent)
                    ProfileTab.Topics -> profileTopicsSection(state, onEvent)
                    ProfileTab.Replies -> profileActionListSection(
                        list = state.replies,
                        tab = ProfileTab.Replies,
                        emptyTitle = "还没有回复",
                        emptyBody = "该用户还没有可显示的回帖。",
                        onEvent = onEvent,
                    )

                    ProfileTab.Activity -> profileActivitySection(
                        state = state,
                        onEvent = onEvent,
                    )
                }
            }
        }
    }
}

@Composable
private fun ProfileHero(
    state: ProfileState,
    profile: Profile,
    onEvent: (ProfileEvent) -> Unit,
) {
    val colors = ThreadTheme.colors
    val spacing = ThreadTheme.spacing
    val typography = ThreadTheme.typography
    val window = ThreadTheme.window
    val gutter = window.pageGutter(spacing)
    val showFollow = state.canFollow && !state.isCurrentUser && !profile.isCurrentUser
    val stats = filterStats(profileStats(profile), { it.label }, state.statsPrefs)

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
            ProfileAvatar(profile)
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
                ProfileIdentityBadges(profile = profile, blocked = state.isBlocked)
                profile.trustLevel?.takeIf { it > 0 }?.let {
                    // Discourse's public payload carries the current level only. Promotion
                    // requirements live in the site's admin settings and have no public
                    // endpoint, so the page states that instead of offering a dead button.
                    Text(
                        text = "信任等级由站点授予；晋升条件只在站点管理设置中，公开 API 不提供。",
                        style = typography.micro,
                        color = colors.inkMuted,
                        modifier = Modifier.testTag("profile-trust-note"),
                    )
                }
            }
            if (showFollow && !window.isPhone) {
                ProfileFollowButton(state = state, onEvent = onEvent)
            }
        }

        if (showFollow && window.isPhone) {
            Spacer(Modifier.height(spacing.s4))
            ProfileFollowButton(state = state, onEvent = onEvent)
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

        val meta = profileMetaLine(profile)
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
                stats.forEach { stat -> ProfileStatChip(stat) }
            }
        }
    }
}

@Composable
private fun ProfileAvatar(profile: Profile) {
    Box(Modifier.size(ThreadAvatarSize.Xl.size)) {
        ThreadAvatar(
            name = profile.displayName.ifBlank { profile.username.ifBlank { profile.userId } },
            size = ThreadAvatarSize.Xl,
            source = profile.accent,
        )
        if (!profile.avatarUrl.isNullOrBlank()) {
            ThreadImage(
                url = profile.avatarUrl,
                contentDescription = "${profile.displayName} 的头像",
                modifier = Modifier.matchParentSize().clip(CircleShape),
            )
        }
    }
}

@Composable
private fun ProfileIdentityBadges(profile: Profile, blocked: Boolean) {
    val spacing = ThreadTheme.spacing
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
private fun ProfileFollowButton(
    state: ProfileState,
    onEvent: (ProfileEvent) -> Unit,
) {
    ThreadButton(
        onClick = { onEvent(ProfileEvent.ToggleFollow) },
        text = if (state.isFollowing) "已关注" else "关注",
        variant = if (state.isFollowing) ThreadButtonVariant.Secondary else ThreadButtonVariant.Primary,
        size = ThreadButtonSize.Regular,
        loading = state.followPending,
        contentDescription = if (state.isFollowing) "取消关注" else "关注该用户",
        modifier = Modifier.testTag("profile-follow"),
    )
}

@Composable
private fun ProfileStatChip(stat: ProfileStat) {
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val spacing = ThreadTheme.spacing
    ThreadSurface(
        color = colors.surface,
        shape = ThreadTheme.radii.smShape,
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
private fun LazyListScope.profileBadgesSection(
    state: ProfileState,
    onEvent: (ProfileEvent) -> Unit,
) {
    val badges = state.badges
    item(key = "profile-badges-header") {
        ThreadSectionHeader(
            title = "徽章",
            count = badges.items.size.takeIf { it > 0 }?.toString(),
            modifier = Modifier.padding(top = ThreadTheme.spacing.s4),
            action = if (state.showsBadgeCatalog &&
                state.badges.phase == ProfileSectionPhase.Ready
            ) {
                {
                    ThreadButton(
                        onClick = { onEvent(ProfileEvent.OpenBadgeCatalog) },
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
            (badges.phase == ProfileSectionPhase.Idle ||
                badges.phase == ProfileSectionPhase.Loading) -> {
            item(key = "profile-badges-loading") {
                ProfileInlineLoading(
                    label = "加载徽章…",
                    modifier = Modifier.padding(
                        horizontal = ThreadTheme.window.pageGutter(ThreadTheme.spacing),
                        vertical = ThreadTheme.spacing.s3,
                    ),
                )
            }
        }

        badges.items.isEmpty() && badges.phase == ProfileSectionPhase.Error -> {
            item(key = "profile-badges-error") {
                ProfileInlineError(
                    title = "加载徽章失败",
                    message = badges.error,
                    onRetry = { onEvent(ProfileEvent.RetryBadges) },
                    modifier = Modifier.padding(
                        horizontal = ThreadTheme.window.pageGutter(ThreadTheme.spacing),
                    ),
                )
            }
        }

        badges.items.isEmpty() -> {
            item(key = "profile-badges-empty") {
                ThreadEmptyState(
                    reason = ThreadEmptyReason.NoContent,
                    title = "还没有徽章",
                    body = "该用户尚未获得任何徽章。",
                    modifier = Modifier.padding(
                        horizontal = ThreadTheme.window.pageGutter(ThreadTheme.spacing),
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
                            horizontal = ThreadTheme.window.pageGutter(ThreadTheme.spacing),
                        )
                        .testTag("profile-badges"),
                    horizontalArrangement = Arrangement.spacedBy(ThreadTheme.spacing.s2),
                    verticalArrangement = Arrangement.spacedBy(ThreadTheme.spacing.s1),
                ) {
                    badges.items.forEach { badge ->
                        ThreadChip(
                            label = badge.name,
                            onClick = { onEvent(ProfileEvent.OpenBadge(badge)) },
                            count = badge.count,
                            leadingIcon = if (badge.iconImageUrl.isNullOrBlank()) {
                                null
                            } else {
                                { badgeIcon(badge) }
                            },
                        )
                    }
                }
            }
            if (badges.error != null) {
                item(key = "profile-badges-stale-error") {
                    ProfileInlineError(
                        title = "徽章刷新失败",
                        message = badges.error,
                        onRetry = { onEvent(ProfileEvent.RetryBadges) },
                        modifier = Modifier
                            .padding(
                                horizontal = ThreadTheme.window.pageGutter(ThreadTheme.spacing),
                            )
                            .padding(top = ThreadTheme.spacing.s2),
                    )
                }
            }
        }
    }
    item(key = "profile-badges-divider") {
        Box(Modifier.padding(top = ThreadTheme.spacing.s4)) { ThreadDivider() }
    }
}

/**
 * Follower/following entry rows. Counts come from [Profile]; when the source
 * omitted them the row still opens the real list, it just shows no fake zero.
 */
private fun LazyListScope.profileFollowLinksSection(
    state: ProfileState,
    onEvent: (ProfileEvent) -> Unit,
) {
    val profile = state.profile ?: return
    item(key = "profile-follow-links-header") {
        ThreadSectionHeader(
            title = "社交",
            modifier = Modifier.padding(top = ThreadTheme.spacing.s4),
        )
    }
    item(key = "profile-follow-links") {
        Column(Modifier.testTag("profile-follow-links")) {
            ProfileFollowLinkRow(
                title = ProfileFollowKind.Followers.label,
                count = profile.followerCount,
                detail = "查看关注该用户的账号",
                onClick = {
                    onEvent(ProfileEvent.OpenFollowList(ProfileFollowKind.Followers))
                },
            )
            ThreadDivider(inset = ThreadDividerInset.Start16)
            ProfileFollowLinkRow(
                title = ProfileFollowKind.Following.label,
                count = profile.followingCount,
                detail = "查看该用户关注的账号",
                onClick = {
                    onEvent(ProfileEvent.OpenFollowList(ProfileFollowKind.Following))
                },
            )
        }
    }
    item(key = "profile-follow-links-divider") { ThreadDivider() }
}

@Composable
private fun ProfileFollowLinkRow(
    title: String,
    count: Int?,
    detail: String,
    onClick: () -> Unit,
) {
    val meta = count?.let { "${compactCountLabel(it.toLong().coerceAtLeast(0))} 位用户" } ?: detail
    ThreadListRow(
        title = title,
        meta = meta,
        onClick = onClick,
        minHeight = if (ThreadTheme.window.isPhone) 56.dp else 60.dp,
        trailing = {
            Text(
                text = "›",
                style = ThreadTheme.typography.sectionTitle,
                color = ThreadTheme.colors.inkMuted,
            )
        },
        contentDescription = "打开${title}列表",
    )
}

private fun LazyListScope.profileSummarySection(
    state: ProfileState,
    onEvent: (ProfileEvent) -> Unit,
) {
    when {
        state.summaryPhase == ProfileSectionPhase.Idle ||
            state.summaryPhase == ProfileSectionPhase.Loading -> {
            item(key = "profile-summary-loading") {
                ProfileSectionSkeleton(rows = 4)
            }
        }

        state.summary == null -> {
            item(key = "profile-summary-error") {
                ProfileSectionError(
                    title = "加载用户摘要失败",
                    message = state.summaryError,
                    onRetry = { onEvent(ProfileEvent.Retry) },
                )
            }
        }

        else -> {
            item(key = "profile-summary-heading") {
                Text(
                    text = "社区数据",
                    style = ThreadTheme.typography.sectionTitle,
                    color = ThreadTheme.colors.ink,
                    modifier = Modifier.padding(
                        start = ThreadTheme.window.pageGutter(ThreadTheme.spacing),
                        end = ThreadTheme.window.pageGutter(ThreadTheme.spacing),
                        top = ThreadTheme.spacing.s5,
                        bottom = ThreadTheme.spacing.s3,
                    ),
                )
            }
            item(key = "profile-summary-grid") {
                ProfileSummaryGrid(
                    summary = state.summary,
                    prefs = state.statsPrefs,
                    modifier = Modifier.padding(
                        horizontal = ThreadTheme.window.pageGutter(ThreadTheme.spacing),
                    ),
                )
            }
            if (state.summaryPhase == ProfileSectionPhase.Error) {
                item(key = "profile-summary-stale-error") {
                    ProfileBanner(
                        message = state.summaryError ?: "摘要刷新失败",
                        onDismiss = { onEvent(ProfileEvent.DismissBanner) },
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
private fun ProfileSummaryGrid(
    summary: ProfileSummary,
    prefs: ProfileStatsPrefs,
    modifier: Modifier = Modifier,
) {
    val stats = filterStats(summaryStats(summary), { it.label }, prefs)
    if (stats.isEmpty()) return
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(ThreadTheme.spacing.s2),
    ) {
        stats.chunked(2).forEach { row ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(ThreadTheme.spacing.s2),
            ) {
                row.forEach { stat ->
                    ThreadSurface(
                        modifier = Modifier.weight(1f),
                        color = ThreadTheme.colors.surface,
                        shape = ThreadTheme.radii.smShape,
                        borderColor = ThreadTheme.colors.hairline,
                    ) {
                        Column(
                            modifier = Modifier.padding(ThreadTheme.spacing.s4),
                            verticalArrangement = Arrangement.spacedBy(ThreadTheme.spacing.s1),
                        ) {
                            Text(
                                text = stat.value,
                                style = ThreadTheme.typography.sectionTitle,
                                color = ThreadTheme.colors.ink,
                                maxLines = 1,
                            )
                            Text(
                                text = stat.label,
                                style = ThreadTheme.typography.meta,
                                color = ThreadTheme.colors.inkMuted,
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

private fun LazyListScope.profileTopicsSection(
    state: ProfileState,
    onEvent: (ProfileEvent) -> Unit,
) {
    when {
        state.topics.phase == ProfileSectionPhase.Idle ||
            state.topics.phase == ProfileSectionPhase.Loading -> {
            item(key = "profile-topics-loading") { ProfileSectionSkeleton(rows = 4) }
        }

        state.topics.items.isEmpty() && state.topics.phase == ProfileSectionPhase.Error -> {
            item(key = "profile-topics-error") {
                ProfileSectionError(
                    title = "加载主题失败",
                    message = state.topics.error,
                    onRetry = { onEvent(ProfileEvent.Retry) },
                )
            }
        }

        state.topics.items.isEmpty() -> {
            item(key = "profile-topics-empty") {
                ThreadEmptyState(
                    reason = ThreadEmptyReason.NoContent,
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
                ProfileTopicRow(topic = topic, state = state, onEvent = onEvent)
            }
            profilePagingFooter(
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
private fun ProfileTopicRow(
    topic: ProfileTopic,
    state: ProfileState,
    onEvent: (ProfileEvent) -> Unit,
) {
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val feed = topic.feed
    val meta = feed.excerpt.ifBlank { feed.channelName }
    ThreadListRow(
        title = feed.title,
        meta = meta,
        onClick = { onEvent(ProfileEvent.OpenTopic(topic.topicId)) },
        minHeight = if (ThreadTheme.window.isPhone) 72.dp else 76.dp,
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
                    text = "${compactCountLabel(feed.replyCount)} 回复",
                    style = typography.micro,
                    color = colors.inkMuted,
                    maxLines = 1,
                )
            }
        },
        contentDescription = "主题：${feed.title}",
    )
}

@Composable
fun ProfileEditSheet(
    state: ProfileState,
    onEvent: (ProfileEvent) -> Unit,
    modifier: Modifier = Modifier,
) {
    val draft = state.edit ?: return
    val colors = ThreadTheme.colors
    val spacing = ThreadTheme.spacing
    val typography = ThreadTheme.typography
    val profile = state.profile
    val avatarUrl = profile?.avatarUrl
    val validation = validateProfileEdit(
        nickname = draft.nickname,
        intro = draft.intro,
        birthdayLabel = draft.birthdayLabel,
    )
    val showValidation = draft.showValidation

    ThreadSheetScaffold(
        title = "编辑资料",
        subtitle = "仅修改 ${profile?.sourceName ?: state.sourceId} 上的公开资料",
        onDismiss = { onEvent(ProfileEvent.CloseEditProfile) },
        dismissContentDescription = "关闭编辑资料",
        modifier = modifier.testTag(PROFILE_EDIT_SHEET_TAG),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.s4),
        ) {
            Box(Modifier.size(ThreadAvatarSize.Xl.size)) {
                ThreadAvatar(
                    name = draft.nickname.ifBlank {
                        profile?.displayName.orEmpty().ifBlank { state.userId }
                    },
                    size = ThreadAvatarSize.Xl,
                    source = profile?.accent,
                )
                if (!avatarUrl.isNullOrBlank()) {
                    ThreadImage(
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
                onClick = { onEvent(ProfileEvent.UploadAvatar) },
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
            onValueChange = { onEvent(ProfileEvent.EditNicknameChanged(it)) },
            label = "昵称",
            placeholder = "必填，最多 $PROFILE_NICKNAME_MAX 个字符",
            error = if (showValidation) validation.nickname else null,
            enabled = !draft.saving,
            maxLength = PROFILE_NICKNAME_MAX,
            fieldModifier = Modifier.testTag("profile-edit-nickname"),
        )

        Spacer(Modifier.height(spacing.s4))
        ThreadTextField(
            value = draft.intro,
            onValueChange = { onEvent(ProfileEvent.EditIntroChanged(it)) },
            label = "简介",
            placeholder = "介绍一下自己（可选）",
            error = if (showValidation) validation.intro else null,
            enabled = !draft.saving,
            singleLine = false,
            appearance = ThreadTextFieldAppearance.Boxed,
            maxLength = PROFILE_INTRO_MAX,
            fieldModifier = Modifier.testTag("profile-edit-intro"),
        )

        Spacer(Modifier.height(spacing.s4))
        Text("性别", style = typography.meta, color = colors.inkSecondary)
        Spacer(Modifier.height(spacing.s2))
        ThreadSegmentedTabs(
            options = PROFILE_SEX_OPTIONS,
            selected = draft.sex,
            onSelect = { onEvent(ProfileEvent.EditSexChanged(it)) },
            label = { sex -> profileSexLabel(sex) },
            enabled = !draft.saving,
            modifier = Modifier.fillMaxWidth().testTag("profile-edit-sex"),
        )

        Spacer(Modifier.height(spacing.s4))
        ThreadTextField(
            value = draft.birthdayLabel,
            onValueChange = { onEvent(ProfileEvent.EditBirthdayChanged(it)) },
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
                onClick = { onEvent(ProfileEvent.CloseEditProfile) },
                text = "取消",
                variant = ThreadButtonVariant.Secondary,
                size = ThreadButtonSize.Regular,
                enabled = !draft.saving,
            )
            ThreadButton(
                onClick = { onEvent(ProfileEvent.SubmitProfileEdit) },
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

private val PROFILE_SEX_OPTIONS = listOf(0, 1, 2)

private fun profileSexLabel(sex: Int): String = when (sex.coerceIn(0, 2)) {
    1 -> "男"
    2 -> "女"
    else -> "未设置"
}

@Composable
internal fun ProfileBanner(
    message: String,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = ThreadTheme.colors
    val spacing = ThreadTheme.spacing
    val typography = ThreadTheme.typography
    ThreadSurface(
        modifier = modifier.fillMaxWidth(),
        color = colors.surfaceRaised,
        shape = ThreadTheme.radii.smShape,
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
                size = ThreadIconButtonSize.Compact,
            ) {
                Text("×", style = typography.label, color = colors.inkMuted)
            }
        }
    }
}

@Composable
internal fun ProfileSectionSkeleton(rows: Int) {
    val spacing = ThreadTheme.spacing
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
internal fun ProfileSectionError(
    title: String,
    message: String?,
    onRetry: () -> Unit,
) {
    ThreadErrorState(
        title = title,
        message = message,
        onRetry = onRetry,
        // Ceiling first, then fill: the other order fixes the width and drops the cap.
        modifier = Modifier.widthIn(max = 560.dp).fillMaxWidth(),
    )
}

@Composable
private fun ProfileLoading() {
    val spacing = ThreadTheme.spacing
    val gutter = ThreadTheme.window.pageGutter(spacing)
    Column(
        modifier = Modifier
            .widthIn(max = PROFILE_READING_MEASURE_MAX.dp)
            .fillMaxWidth()
            .padding(horizontal = gutter, vertical = spacing.s6),
        verticalArrangement = Arrangement.spacedBy(spacing.s4),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(spacing.s4)) {
            ThreadSkeletonAvatar(size = ThreadAvatarSize.Xl.size)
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
private fun ProfileError(
    state: ProfileState,
    onEvent: (ProfileEvent) -> Unit,
) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        ThreadErrorState(
            title = "加载用户主页失败",
            message = state.errorMessage,
            onRetry = { onEvent(ProfileEvent.Retry) },
            modifier = Modifier.widthIn(max = 560.dp).padding(top = ThreadTheme.spacing.s8),
        )
    }
}

@Composable
private fun ProfileUnsupported(onEvent: (ProfileEvent) -> Unit) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        ThreadEmptyState(
            reason = ThreadEmptyReason.NoContent,
            title = "该来源不提供用户主页",
            body = "当前来源既没有用户资料连接器，也没有关注连接器；这里不会显示虚构的资料。",
            secondaryAction = {
                ThreadButton(
                    onClick = { onEvent(ProfileEvent.Retry) },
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
private fun ProfileEmpty(onEvent: (ProfileEvent) -> Unit) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        ThreadEmptyState(
            reason = ThreadEmptyReason.NoContent,
            title = "没有可显示的资料",
            body = "连接器没有返回昵称、头像或简介；这可能是一个空账号或临时故障。",
            primaryAction = {
                ThreadButton(
                    onClick = { onEvent(ProfileEvent.Refresh) },
                    text = "刷新",
                    size = ThreadButtonSize.Compact,
                )
            },
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

private data class ProfileStat(val label: String, val value: String)

/**
 * Only real connector fields become stats. A null count is omitted rather than
 * rendered as a fake zero.
 */
private fun profileStats(profile: Profile): List<ProfileStat> = buildList {
    profile.topicCount?.let { add(ProfileStat("主题", compactCountLabel(it.toLong().coerceAtLeast(0)))) }
    profile.postCount?.let { add(ProfileStat("回复", compactCountLabel(it.toLong().coerceAtLeast(0)))) }
    profile.likesReceived?.let { add(ProfileStat("获赞", compactCountLabel(it.toLong().coerceAtLeast(0)))) }
    profile.followerCount?.let { add(ProfileStat("关注者", compactCountLabel(it.toLong().coerceAtLeast(0)))) }
    profile.followingCount?.let { add(ProfileStat("关注", compactCountLabel(it.toLong().coerceAtLeast(0)))) }
}

private fun profileMetaLine(profile: Profile): String {
    val parts = buildList {
        profile.joinedLabel?.takeIf { it.isNotBlank() }?.let { add("加入于 $it") }
        profile.lastSeenLabel?.takeIf { it.isNotBlank() }?.let { add("最近活跃 $it") }
    }
    return parts.joinToString(" · ")
}

private fun summaryStats(summary: ProfileSummary): List<ProfileStat> = listOf(
    ProfileStat("访问天数", "${summary.daysVisited} 天"),
    ProfileStat("阅读帖子", compactCountLabel(summary.postsReadCount.toLong().coerceAtLeast(0))),
    ProfileStat("浏览主题", compactCountLabel(summary.topicsEntered.toLong().coerceAtLeast(0))),
    ProfileStat("收到赞", compactCountLabel(summary.likesReceived.toLong().coerceAtLeast(0))),
    ProfileStat("发出赞", compactCountLabel(summary.likesGiven.toLong().coerceAtLeast(0))),
    ProfileStat("阅读时长", readDurationLabel(summary.timeReadSeconds)),
    ProfileStat("书签", compactCountLabel(summary.bookmarkCount.toLong().coerceAtLeast(0))),
)

private fun readDurationLabel(seconds: Long): String {
    val safe = seconds.coerceAtLeast(0L)
    return when {
        safe < 60 -> "不足 1 分钟"
        safe < 3_600 -> "${safe / 60} 分钟"
        safe < 86_400 -> "${safe / 3_600} 小时"
        else -> "${safe / 86_400} 天"
    }
}
