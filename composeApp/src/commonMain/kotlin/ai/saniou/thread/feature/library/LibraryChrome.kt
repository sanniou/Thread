package ai.saniou.thread.feature.library

import ai.saniou.coreui.components.patterns.ThreadPopoverEntry
import ai.saniou.coreui.components.patterns.ThreadPopoverMenu
import ai.saniou.coreui.components.primitives.ThreadBadgeDot
import ai.saniou.coreui.components.primitives.ThreadBadgeTone
import ai.saniou.coreui.components.primitives.ThreadButton
import ai.saniou.coreui.components.primitives.ThreadButtonSize
import ai.saniou.coreui.components.primitives.ThreadButtonVariant
import ai.saniou.coreui.components.primitives.ThreadChip
import ai.saniou.coreui.components.primitives.ThreadFilterChip
import ai.saniou.coreui.components.primitives.ThreadIconButton
import ai.saniou.coreui.components.primitives.ThreadIconButtonSize
import ai.saniou.coreui.components.primitives.ThreadSearchField
import ai.saniou.coreui.components.theme.ThreadTheme
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Checklist
import androidx.compose.material.icons.outlined.CloudSync
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DynamicFeed
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

internal const val LIBRARY_SELECTION_BAR_TAG = "thread-library-selection-bar"
internal const val LIBRARY_DUE_BANNER_TAG = "thread-library-due-banner"

/** Library header, filter chips and inline banner: chrome only, no data decisions. */
@Composable
internal fun LibraryHeader(
    state: LibraryState,
    onEvent: (LibraryEvent) -> Unit,
    onOpenReader: (() -> Unit)?,
) {
    val colors = ThreadTheme.colors
    val spacing = ThreadTheme.spacing
    val typography = ThreadTheme.typography
    val window = ThreadTheme.window

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = window.panes.headerHeight)
            .padding(horizontal = spacing.s5),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.s3),
    ) {
        if (state.searchOpen) {
            ThreadSearchField(
                value = state.searchQuery,
                onValueChange = { onEvent(LibraryEvent.SearchQueryChanged(it)) },
                onSearch = { onEvent(LibraryEvent.SearchSubmitted) },
                placeholder = "搜索收藏",
                modifier = Modifier.weight(1f),
            )
            ThreadIconButton(
                contentDescription = "关闭搜索",
                onClick = { onEvent(LibraryEvent.SearchDismissed) },
                size = ThreadIconButtonSize.Compact,
            ) {
                Icon(Icons.Outlined.Close, contentDescription = null)
            }
        } else {
            Text(
                text = "资料库",
                style = if (window.usesLargePageTitle) typography.pageTitle else typography.sectionTitle,
                color = colors.ink,
                maxLines = 1,
            )
            Text(
                text = "(${state.totalCount})",
                style = typography.meta,
                color = colors.inkMuted,
                maxLines = 1,
            )
            Spacer(Modifier.weight(1f))
            if (onOpenReader != null) {
                ThreadIconButton(
                    contentDescription = "打开订阅",
                    onClick = onOpenReader,
                    size = ThreadIconButtonSize.Compact,
                ) {
                    Icon(Icons.Outlined.DynamicFeed, contentDescription = null)
                }
            }
            ThreadIconButton(
                contentDescription = "搜索收藏",
                onClick = { onEvent(LibraryEvent.ToggleSearch) },
                size = ThreadIconButtonSize.Compact,
            ) {
                Icon(Icons.Outlined.Search, contentDescription = null)
            }
            if (state.syncAvailable) {
                ThreadIconButton(
                    contentDescription = "云端订阅同步",
                    onClick = { onEvent(LibraryEvent.OpenSync) },
                    size = ThreadIconButtonSize.Compact,
                ) {
                    Icon(Icons.Outlined.CloudSync, contentDescription = null)
                }
            }
            if (state.items.isNotEmpty()) {
                ThreadIconButton(
                    contentDescription = if (state.selectionMode) "退出多选" else "多选收藏",
                    onClick = { onEvent(LibraryEvent.ToggleSelectionMode) },
                    selected = state.selectionMode,
                    size = ThreadIconButtonSize.Compact,
                ) {
                    Icon(Icons.Outlined.Checklist, contentDescription = null)
                }
            }
            ThreadIconButton(
                contentDescription = "刷新收藏",
                onClick = { onEvent(LibraryEvent.Refresh) },
                loading = state.phase == LibraryLoadPhase.Refreshing,
                size = ThreadIconButtonSize.Compact,
            ) {
                Icon(Icons.Outlined.Refresh, contentDescription = null)
            }
        }
    }
}

/**
 * Multi-select bar, replacing the header while selection mode is on.
 *
 * 全选 selects exactly the loaded rows (never the unloaded tail: those ids are
 * unknown), and 移除 asks for the confirmation sheet instead of writing directly.
 */
@Composable
internal fun LibrarySelectionBar(
    state: LibraryState,
    onEvent: (LibraryEvent) -> Unit,
) {
    val colors = ThreadTheme.colors
    val spacing = ThreadTheme.spacing
    val typography = ThreadTheme.typography
    val count = state.selectedItems.size
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = ThreadTheme.window.panes.headerHeight)
            .background(colors.surfaceSunken)
            .testTag(LIBRARY_SELECTION_BAR_TAG)
            .padding(horizontal = spacing.s5),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.s2),
    ) {
        ThreadIconButton(
            contentDescription = "退出多选",
            onClick = { onEvent(LibraryEvent.ToggleSelectionMode) },
            size = ThreadIconButtonSize.Compact,
        ) {
            Icon(Icons.Outlined.Close, contentDescription = null)
        }
        Text(
            text = "已选 $count 条",
            style = typography.sectionTitle,
            color = colors.ink,
            maxLines = 1,
        )
        Spacer(Modifier.weight(1f))
        ThreadButton(
            onClick = { onEvent(LibraryEvent.SelectAllLoaded) },
            text = if (count == state.items.size) "取消全选" else "全选",
            variant = ThreadButtonVariant.Quiet,
            size = ThreadButtonSize.Compact,
        )
        ThreadButton(
            onClick = { onEvent(LibraryEvent.RequestBulkRemove) },
            text = "移除",
            variant = ThreadButtonVariant.Destructive,
            size = ThreadButtonSize.Compact,
            enabled = count > 0,
        )
    }
}

/**
 * Due-reminder banner.
 *
 * The count is a real SQL read of rows whose `reminderAt` has passed. 清除提醒
 * clears exactly those rows; dismissing the banner would leave the reminders due
 * and the banner would return on the next read, so there is no dismiss.
 */
@Composable
internal fun LibraryDueReminderBanner(
    state: LibraryState,
    onEvent: (LibraryEvent) -> Unit,
) {
    if (state.dueReminderCount <= 0) return
    val colors = ThreadTheme.colors
    val spacing = ThreadTheme.spacing
    val typography = ThreadTheme.typography
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 44.dp)
            .background(colors.warnSoft)
            .testTag(LIBRARY_DUE_BANNER_TAG)
            .padding(horizontal = spacing.s5),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.s3),
    ) {
        Text(
            text = "${state.dueReminderCount} 条收藏提醒已到期",
            style = typography.uiBody,
            color = colors.warn,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        ThreadButton(
            onClick = { onEvent(LibraryEvent.ClearDueReminders) },
            text = "清除提醒",
            variant = ThreadButtonVariant.Quiet,
            size = ThreadButtonSize.Compact,
        )
    }
}

@Composable
internal fun LibraryFilterRow(
    state: LibraryState,
    onEvent: (LibraryEvent) -> Unit,
) {
    val spacing = ThreadTheme.spacing
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    var tagMenuOpen by remember { mutableStateOf(false) }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = ThreadTheme.window.panes.filterBarHeight)
            .padding(horizontal = spacing.s5),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.s2),
    ) {
        Row(
            modifier = Modifier
                .weight(1f)
                .horizontalScroll(rememberScrollState()),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.s3),
        ) {
            LibraryType.entries.forEach { type ->
                ThreadFilterChip(
                    label = type.label,
                    selected = state.type == type,
                    onClick = { onEvent(LibraryEvent.SelectType(type)) },
                    count = state.count(type),
                )
            }
            ThreadPopoverMenu(
                expanded = tagMenuOpen,
                onDismissRequest = { tagMenuOpen = false },
                items = buildList {
                    add(
                        ThreadPopoverEntry.Item(
                            label = (if (state.selectedTag == null) "✓ " else "   ") + "全部标签",
                            onClick = {
                                tagMenuOpen = false
                                onEvent(LibraryEvent.SelectTag(null))
                            },
                        ),
                    )
                    if (state.knownTags.isNotEmpty()) add(ThreadPopoverEntry.Divider)
                    state.knownTags.forEach { tag ->
                        add(
                            ThreadPopoverEntry.Item(
                                label = (if (tag == state.selectedTag) "✓ " else "   ") + tag,
                                onClick = {
                                    tagMenuOpen = false
                                    onEvent(LibraryEvent.SelectTag(tag))
                                },
                            ),
                        )
                    }
                },
                anchor = {
                    ThreadChip(
                        label = (state.selectedTag ?: "全部标签") + " ▾",
                        onClick = { tagMenuOpen = true },
                        selected = state.selectedTag != null,
                        leadingIcon = {
                            ThreadBadgeDot(
                                tone = ThreadBadgeTone.Accent,
                                source = state.items.firstOrNull()?.source,
                            )
                        },
                    )
                },
            )
        }
        if (state.hasActiveFilters) {
            ThreadButton(
                onClick = { onEvent(LibraryEvent.ClearFilters) },
                text = "清除",
                variant = ThreadButtonVariant.Quiet,
                size = ThreadButtonSize.Compact,
            )
        }
        if (state.type != LibraryType.All && state.visibleItems.isEmpty() && state.items.isEmpty() &&
            state.phase == LibraryLoadPhase.Ready && state.totalCount == 0
        ) {
            Text(
                text = "此类型暂无收藏",
                style = typography.micro,
                color = colors.inkMuted,
            )
        }
    }
}

@Composable
internal fun LibraryInlineBanner(
    message: String,
    onDismiss: () -> Unit,
) {
    val colors = ThreadTheme.colors
    val spacing = ThreadTheme.spacing
    val typography = ThreadTheme.typography
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 44.dp)
            .background(colors.warnSoft)
            .padding(start = spacing.s5, end = spacing.s2),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.s3),
    ) {
        Text(
            text = message,
            style = typography.uiBody,
            color = colors.warn,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        ThreadIconButton(
            contentDescription = "关闭提示",
            onClick = onDismiss,
            size = ThreadIconButtonSize.Compact,
        ) {
            Icon(Icons.Outlined.Close, contentDescription = null)
        }
    }
}

