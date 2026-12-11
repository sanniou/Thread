package ai.saniou.thread.feature.home

import ai.saniou.coreui.components.patterns.ThreadListRow
import ai.saniou.coreui.components.patterns.ThreadSectionHeader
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
import ai.saniou.coreui.components.primitives.ThreadSkeletonRow
import ai.saniou.coreui.components.primitives.ThreadSpinner
import ai.saniou.coreui.components.primitives.threadFocusRing
import ai.saniou.coreui.components.primitives.threadKeyboardFocus
import ai.saniou.thread.feature.shell.WorkbenchStrings
import ai.saniou.coreui.components.theme.ThreadTheme
import ai.saniou.thread.domain.model.activity.ActivityState
import ai.saniou.thread.domain.model.activity.ProductActionRequest
import ai.saniou.thread.domain.model.activity.ProductActionType
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/**
 * T1 Home / Workbench (spec §6.1).
 *
 * Content first: continue reading, unread per source, recent activity and
 * discoverable sources. There is no greeting, no KPI hero and no card wall. The
 * page is a pure function of [state]; navigation is reported through the four
 * row callbacks plus compose/add-source/refresh.
 *
 * Keyboard: `J`/`↓` and `K`/`↑` walk every row across sections in visual order
 * (the same order as the focus list below); `Enter`/`Space` activate the focused
 * row through the row's own click semantics.
 */
@Composable
fun WorkbenchHomePage(
    state: WorkbenchHomeUiState,
    modifier: Modifier = Modifier,
    strings: WorkbenchStrings = WorkbenchStrings.Default,
    onContinue: (WorkbenchContinueItem) -> Unit = {},
    onUnreadSource: (WorkbenchUnreadSourceItem) -> Unit = {},
    onActivity: (WorkbenchActivityItem) -> Unit = {},
    /** Executes the repository-built retry/enable/dismiss action of an activity row. */
    onActivityAction: (ProductActionRequest) -> Unit = {},
    /** Clears completed action records (`ActivityCenterRepository.clearCompletedActions`). */
    onClearCompletedActivities: () -> Unit = {},
    onDiscover: (WorkbenchDiscoveryItem) -> Unit = {},
    onCompose: () -> Unit = {},
    onAddSource: () -> Unit = {},
    onRefresh: () -> Unit = {},
) {
    val window = ThreadTheme.window
    val targets = homeFocusTargets(state, onContinue, onUnreadSource, onActivity, onDiscover)
    val keys = targets.map { it.key }
    val requesters = remember(keys) { keys.associateWith { FocusRequester() } }
    var focusedIndex by remember(keys) { mutableIntStateOf(-1) }
    val rootFocus = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        rootFocus.requestFocus()
    }

    fun focusAt(index: Int) {
        if (targets.isEmpty()) return
        val next = index.coerceIn(0, targets.lastIndex)
        focusedIndex = next
        requesters[targets[next].key]?.requestFocus()
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .testTag("workbench-home")
            .focusRequester(rootFocus)
            .focusable()
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) {
                    false
                } else {
                    when (event.key) {
                        Key.J, Key.DirectionDown -> {
                            focusAt(focusedIndex + 1)
                            true
                        }

                        Key.K, Key.DirectionUp -> {
                            focusAt(if (focusedIndex < 0) 0 else focusedIndex - 1)
                            true
                        }

                        else -> false
                    }
                }
            },
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .testTag("workbench-home-scroll"),
        ) {
            if (state.error != null) {
                HomeErrorBanner(strings = strings, onRefresh = onRefresh)
            }
            when {
                state.loading && state.content.isEmpty -> HomeLoading(strings = strings)
                state.showEmpty -> HomeEmpty(
                    strings = strings,
                    onAddSource = onAddSource,
                    onRefresh = onRefresh,
                )

                else -> {
                    val content = state.content
                    ContinueSection(
                        items = content.continueReading,
                        strings = strings,
                        phone = window.isPhone,
                        requesters = requesters,
                        onOpen = onContinue,
                        onFocus = { key ->
                            focusedIndex = keys.indexOf(key).coerceAtLeast(0)
                        },
                    )
                    UnreadSection(
                        items = content.unreadSources,
                        strings = strings,
                        requesters = requesters,
                        onOpen = onUnreadSource,
                        onFocus = { key ->
                            focusedIndex = keys.indexOf(key).coerceAtLeast(0)
                        },
                    )
                    ActivitySection(
                        items = content.activity,
                        strings = strings,
                        requesters = requesters,
                        onOpen = onActivity,
                        onAction = onActivityAction,
                        onClearCompleted = onClearCompletedActivities,
                        onFocus = { key ->
                            focusedIndex = keys.indexOf(key).coerceAtLeast(0)
                        },
                    )
                    DiscoverSection(
                        items = content.discoveries,
                        strings = strings,
                        requesters = requesters,
                        onOpen = onDiscover,
                        onFocus = { key ->
                            focusedIndex = keys.indexOf(key).coerceAtLeast(0)
                        },
                        onAddSource = onAddSource,
                    )
                }
            }
            Spacer(Modifier.height(96.dp))
        }
        if (state.showContent) {
            ThreadButton(
                onClick = onCompose,
                text = strings.compose,
                size = ThreadButtonSize.Large,
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Outlined.Add,
                        contentDescription = null,
                        tint = ThreadTheme.colors.onAccent,
                        modifier = Modifier.size(18.dp),
                    )
                },
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(ThreadTheme.spacing.s5)
                    .testTag("workbench-home-compose"),
            )
        }
    }
}

private data class HomeFocusTarget(
    val key: String,
    val open: () -> Unit,
)

private fun homeFocusTargets(
    state: WorkbenchHomeUiState,
    onContinue: (WorkbenchContinueItem) -> Unit,
    onUnreadSource: (WorkbenchUnreadSourceItem) -> Unit,
    onActivity: (WorkbenchActivityItem) -> Unit,
    onDiscover: (WorkbenchDiscoveryItem) -> Unit,
): List<HomeFocusTarget> = buildList {
    state.content.continueReading.forEach { item ->
        add(HomeFocusTarget("continue:" + item.id) { onContinue(item) })
    }
    state.content.unreadSources.forEach { item ->
        add(HomeFocusTarget("unread:" + item.sourceId) { onUnreadSource(item) })
    }
    state.content.activity.forEach { item ->
        add(HomeFocusTarget("activity:" + item.id) { onActivity(item) })
    }
    state.content.discoveries.forEach { item ->
        add(HomeFocusTarget("discover:" + item.id) { onDiscover(item) })
    }
}

@Composable
private fun ContinueSection(
    items: List<WorkbenchContinueItem>,
    strings: WorkbenchStrings,
    phone: Boolean,
    requesters: Map<String, FocusRequester>,
    onOpen: (WorkbenchContinueItem) -> Unit,
    onFocus: (String) -> Unit,
) {
    if (items.isEmpty()) return
    val spacing = ThreadTheme.spacing
    ThreadSectionHeader(
        title = strings.continueReading,
        count = items.size.toString(),
    )
    if (phone) {
        LazyRow(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("workbench-home-continue-row"),
            contentPadding = PaddingValues(horizontal = spacing.s5),
            horizontalArrangement = Arrangement.spacedBy(spacing.s3),
        ) {
            items(items, key = { it.id }) { item ->
                ContinueCard(
                    item = item,
                    strings = strings,
                    modifier = Modifier
                        .width(260.dp)
                        .height(120.dp)
                        .focusRequester(requesters.getValue("continue:" + item.id))
                        .testTag("home-row-continue:" + item.id),
                    onClick = { onOpen(item) },
                    onFocused = { onFocus("continue:" + item.id) },
                )
            }
        }
        Spacer(Modifier.height(spacing.s3))
        return
    }
    items.forEach { item ->
        Column(modifier = Modifier.fillMaxWidth()) {
            ThreadListRow(
                title = item.title,
                meta = item.meta,
                onClick = { onOpen(item) },
                avatarName = item.sourceName,
                avatarSource = item.source,
                minHeight = 88.dp,
                trailing = if (item.progress > 0f) {
                    {
                        Text(
                            text = strings.continueReadingProgress((item.progress * 100).toInt()),
                            style = ThreadTheme.typography.meta,
                            color = ThreadTheme.colors.inkMuted,
                            maxLines = 1,
                        )
                    }
                } else {
                    null
                },
                modifier = Modifier
                    .focusRequester(requesters.getValue("continue:" + item.id))
                    .onFocusChanged { if (it.isFocused) onFocus("continue:" + item.id) }
                    .testTag("home-row-continue:" + item.id),
            )
            if (item.progress > 0f) {
                ReadingProgress(
                    progress = item.progress,
                    modifier = Modifier.padding(start = 64.dp, end = spacing.s5, bottom = spacing.s2),
                )
            }
        }
        ThreadDivider(inset = ThreadDividerInset.Start64)
    }
}

@Composable
private fun ContinueCard(
    item: WorkbenchContinueItem,
    strings: WorkbenchStrings,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
    onFocused: () -> Unit,
) {
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val spacing = ThreadTheme.spacing
    var focused by remember { mutableStateOf(false) }
    val keyboardFocus = threadKeyboardFocus(focused)
    Column(
        modifier = modifier
            .onFocusChanged {
                focused = it.isFocused
                if (it.isFocused) onFocused()
            }
            .threadFocusRing(
                visible = keyboardFocus,
                cornerRadius = ThreadTheme.radii.md,
                color = colors.focusRing,
            )
            .background(colors.surface, RoundedCornerShape(ThreadTheme.radii.md))
            .border(
                width = 1.dp,
                color = colors.hairline,
                shape = RoundedCornerShape(ThreadTheme.radii.md),
            )
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            )
            .padding(spacing.s4),
        verticalArrangement = Arrangement.spacedBy(spacing.s3),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.s2),
        ) {
            ThreadBadgeDot(
                tone = ThreadBadgeTone.Source,
                source = item.source,
                size = 6.dp,
            )
            Text(
                text = item.sourceName,
                style = typography.meta,
                color = colors.inkMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (item.title.isNotBlank()) {
            Text(
                text = item.title,
                style = typography.rowTitle,
                color = colors.ink,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
        }
        ReadingProgress(progress = item.progress)
        Text(
            text = strings.continueReadingProgress((item.progress * 100).toInt()),
            style = typography.meta,
            color = colors.inkMuted,
            maxLines = 1,
        )
    }
}

@Composable
private fun ReadingProgress(
    progress: Float,
    modifier: Modifier = Modifier,
) {
    val colors = ThreadTheme.colors
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(2.dp)
            .background(colors.surfaceSunken),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(progress.coerceIn(0f, 1f))
                .height(2.dp)
                .background(colors.accent),
        )
    }
}

@Composable
private fun UnreadSection(
    items: List<WorkbenchUnreadSourceItem>,
    strings: WorkbenchStrings,
    requesters: Map<String, FocusRequester>,
    onOpen: (WorkbenchUnreadSourceItem) -> Unit,
    onFocus: (String) -> Unit,
) {
    ThreadSectionHeader(
        title = strings.unread,
        count = items.sumOf { it.unread }.takeIf { it > 0 }?.toString(),
    )
    if (items.isEmpty()) {
        SectionHint(text = strings.unreadSourcesEmpty)
    } else {
        items.forEach { item ->
            ThreadListRow(
                title = item.name,
                meta = strings.unreadCount(item.unread),
                onClick = { onOpen(item) },
                avatarName = item.name,
                avatarSource = item.source,
                unread = item.unread > 0,
                minHeight = 56.dp,
                trailing = {
                    if (item.unread > 0) {
                        ThreadBadge(
                            text = item.unread.toString(),
                            tone = ThreadBadgeTone.Accent,
                        )
                    }
                },
                modifier = Modifier
                    .focusRequester(requesters.getValue("unread:" + item.sourceId))
                    .onFocusChanged { if (it.isFocused) onFocus("unread:" + item.sourceId) }
                    .testTag("home-row-unread:" + item.sourceId),
            )
        }
    }
    ThreadDivider(inset = ThreadDividerInset.Start64, modifier = Modifier.padding(top = 4.dp))
    Spacer(Modifier.height(ThreadTheme.spacing.s6))
}

@Composable
private fun ActivitySection(
    items: List<WorkbenchActivityItem>,
    strings: WorkbenchStrings,
    requesters: Map<String, FocusRequester>,
    onOpen: (WorkbenchActivityItem) -> Unit,
    onAction: (ProductActionRequest) -> Unit,
    onClearCompleted: () -> Unit,
    onFocus: (String) -> Unit,
) {
    val hasCompleted = items.any { it.state == ActivityState.COMPLETED }
    ThreadSectionHeader(
        title = strings.activity,
        count = items.size.takeIf { it > 0 }?.toString(),
        action = if (hasCompleted) {
            {
                ThreadButton(
                    onClick = onClearCompleted,
                    text = "清理已完成",
                    variant = ThreadButtonVariant.Quiet,
                    size = ThreadButtonSize.Compact,
                )
            }
        } else {
            null
        },
    )
    if (items.isEmpty()) {
        SectionHint(text = strings.activityEmpty)
    } else {
        items.forEach { item ->
            ThreadListRow(
                title = item.title,
                meta = item.meta,
                onClick = { onOpen(item) },
                // No deep link means the row has no addressable destination; it stays
                // visible but is not a dead click target.
                enabled = item.canOpen,
                avatar = {
                    Box(
                        modifier = Modifier.size(24.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        ThreadBadgeDot(
                            tone = if (item.unread) ThreadBadgeTone.Accent else ThreadBadgeTone.Source,
                            source = item.source,
                            size = if (item.unread) 8.dp else 6.dp,
                        )
                    }
                },
                badges = if (item.canOpen) {
                    null
                } else {
                    { ThreadBadge(text = "只读", tone = ThreadBadgeTone.Neutral) }
                },
                trailing = item.primaryAction?.let { action ->
                    {
                        if (item.state == ActivityState.RUNNING) {
                            ThreadSpinner(size = 16.dp)
                        } else {
                            ThreadButton(
                                onClick = { onAction(action) },
                                text = action.homeActionLabel(),
                                variant = ThreadButtonVariant.Quiet,
                                size = ThreadButtonSize.Compact,
                            )
                        }
                    }
                },
                unread = item.unread,
                minHeight = 56.dp,
                modifier = Modifier
                    .focusRequester(requesters.getValue("activity:" + item.id))
                    .onFocusChanged { if (it.isFocused) onFocus("activity:" + item.id) }
                    .testTag("home-row-activity:" + item.id),
            )
        }
    }
    ThreadDivider(inset = ThreadDividerInset.Start64, modifier = Modifier.padding(top = 4.dp))
    Spacer(Modifier.height(ThreadTheme.spacing.s6))
}

/** Copy for the repository's real action type; never a generic dead button. */
internal fun ProductActionRequest.homeActionLabel(): String = when (type) {
    ProductActionType.REFRESH_SOURCE -> "重试"
    ProductActionType.SET_SOURCE_ENABLED -> if (enabledValue == false) "停用" else "启用"
    ProductActionType.CLEAR_SOURCE_DIAGNOSTIC -> "清除"
    ProductActionType.DISCARD_DRAFT -> "丢弃"
    else -> "执行"
}

@Composable
private fun DiscoverSection(
    items: List<WorkbenchDiscoveryItem>,
    strings: WorkbenchStrings,
    requesters: Map<String, FocusRequester>,
    onOpen: (WorkbenchDiscoveryItem) -> Unit,
    onFocus: (String) -> Unit,
    onAddSource: () -> Unit,
) {
    val spacing = ThreadTheme.spacing
    ThreadSectionHeader(title = strings.discover)
    if (items.isEmpty()) {
        SectionHint(text = strings.discoverEmpty)
    } else {
        FlowRow(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = spacing.s5, vertical = spacing.s2),
            horizontalArrangement = Arrangement.spacedBy(spacing.s3),
            verticalArrangement = Arrangement.spacedBy(spacing.s3),
        ) {
            items.forEach { item ->
                ThreadChip(
                    label = item.name,
                    onClick = { onOpen(item) },
                    count = item.count.takeIf { it > 0 },
                    leadingIcon = {
                        ThreadBadgeDot(
                            tone = ThreadBadgeTone.Source,
                            source = item.source,
                            size = 6.dp,
                        )
                    },
                    modifier = Modifier
                        .focusRequester(requesters.getValue("discover:" + item.id))
                        .onFocusChanged { if (it.isFocused) onFocus("discover:" + item.id) }
                        .testTag("home-row-discover:" + item.id),
                )
            }
        }
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = spacing.s5, vertical = spacing.s3),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.s3),
    ) {
        ThreadButton(
            onClick = onAddSource,
            text = strings.addSource,
            variant = ThreadButtonVariant.Secondary,
            size = ThreadButtonSize.Compact,
            leadingIcon = {
                Icon(
                    imageVector = Icons.Outlined.Add,
                    contentDescription = null,
                    tint = ThreadTheme.colors.inkSecondary,
                    modifier = Modifier.size(16.dp),
                )
            },
        )
    }
}

@Composable
private fun SectionHint(text: String) {
    val spacing = ThreadTheme.spacing
    Text(
        text = text,
        style = ThreadTheme.typography.uiBody,
        color = ThreadTheme.colors.inkMuted,
        modifier = Modifier.padding(horizontal = spacing.s5, vertical = spacing.s3),
    )
}

@Composable
private fun HomeLoading(strings: WorkbenchStrings) {
    val spacing = ThreadTheme.spacing
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("workbench-home-loading")
            .semantics { contentDescription = strings.loading },
    ) {
        listOf(strings.continueReading, strings.unread, strings.activity).forEach { title ->
            ThreadSectionHeader(title = title)
            repeat(3) {
                ThreadSkeletonRow()
            }
            Spacer(Modifier.height(spacing.s4))
        }
    }
}

@Composable
private fun HomeEmpty(
    strings: WorkbenchStrings,
    onAddSource: () -> Unit,
    onRefresh: () -> Unit,
) {
    ThreadEmptyState(
        reason = ThreadEmptyReason.NoContent,
        title = strings.homeEmptyTitle,
        body = strings.homeEmptyBody,
        modifier = Modifier.testTag("workbench-home-empty"),
        primaryAction = {
            ThreadButton(onClick = onAddSource, text = strings.addSource)
        },
        secondaryAction = {
            ThreadButton(
                onClick = onRefresh,
                text = strings.homeRetry,
                variant = ThreadButtonVariant.Quiet,
            )
        },
    )
}

@Composable
private fun HomeErrorBanner(
    strings: WorkbenchStrings,
    onRefresh: () -> Unit,
) {
    val colors = ThreadTheme.colors
    val spacing = ThreadTheme.spacing
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(colors.warnSoft)
            .padding(horizontal = spacing.s5, vertical = spacing.s3)
            .testTag("workbench-home-error"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.s3),
    ) {
        Icon(
            imageVector = Icons.Outlined.ErrorOutline,
            contentDescription = null,
            tint = colors.warn,
            modifier = Modifier.size(20.dp),
        )
        Text(
            text = strings.homeErrorTitle,
            style = ThreadTheme.typography.uiBody,
            color = colors.ink,
            maxLines = 2,
            modifier = Modifier.weight(1f),
        )
        ThreadButton(
            onClick = onRefresh,
            text = strings.homeRetry,
            variant = ThreadButtonVariant.Quiet,
            size = ThreadButtonSize.Compact,
        )
    }
}
