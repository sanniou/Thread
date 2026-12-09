package ai.saniou.thread.feature.shell

import ai.saniou.coreui.components.patterns.ThreadPaneHeader
import ai.saniou.coreui.components.patterns.ThreadPopoverEntry
import ai.saniou.coreui.components.patterns.ThreadPopoverMenu
import ai.saniou.coreui.components.primitives.ThreadAvatar
import ai.saniou.coreui.components.primitives.ThreadAvatarSize
import ai.saniou.coreui.components.primitives.ThreadChip
import ai.saniou.coreui.components.primitives.ThreadIconButton
import ai.saniou.coreui.components.primitives.ThreadIconButtonSize
import ai.saniou.coreui.components.primitives.ThreadSearchGlyph
import ai.saniou.coreui.components.theme.ThreadTheme
import ai.saniou.thread.feature.store.StoreEntry
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.MoreHoriz
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.Storefront
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue

/**
 * The list pane and its header chrome: title, count, source chip (phone), search
 * affordance, refresh and the ⋯ overflow menu.
 */

@Composable
internal fun ListPane(
    state: WorkbenchNavState,
    chrome: WorkbenchChrome,
    strings: WorkbenchStrings,
    onAction: (WorkbenchAction) -> Unit,
    onRefresh: () -> Unit,
    onAccount: (WorkbenchAccountCommand) -> Unit,
    listHeaderActions: (@Composable RowScope.() -> Unit)?,
    showHeader: Boolean,
    diagnostics: ShellDiagnosticsMenu?,
    list: @Composable () -> Unit,
) {
    val colors = ThreadTheme.colors
    val window = ThreadTheme.window
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.canvas)
            .testTag("workbench-list-pane"),
    ) {
        if (showHeader) ThreadPaneHeader(
            title = chrome.listTitle,
            count = chrome.listCount,
            showDivider = true,
            leading = if (window.isPhone) {
                {
                    PhoneSourceChip(
                        chrome = chrome,
                        strings = strings,
                        onAction = onAction,
                    )
                }
            } else {
                null
            },
            search = {
                SearchAffordance(
                    strings = strings,
                    onClick = { onAction(WorkbenchAction.OpenSearch) },
                )
            },
            actions = {
                ThreadIconButton(
                    contentDescription = strings.refresh,
                    onClick = onRefresh,
                    loading = chrome.refreshing,
                    size = ThreadIconButtonSize.Compact,
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Refresh,
                        contentDescription = null,
                        tint = if (chrome.refreshing) colors.inkMuted else colors.inkSecondary,
                        modifier = Modifier.size(20.dp),
                    )
                }
                ListOverflowMenu(
                    strings = strings,
                    onAction = onAction,
                    diagnostics = diagnostics,
                    storeEntry = chrome.storeEntry,
                    storeSourceId = chrome.sourceId,
                )
                listHeaderActions?.invoke(this)
            },
        )
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            list()
        }
    }
}

@Composable
private fun PhoneSourceChip(
    chrome: WorkbenchChrome,
    strings: WorkbenchStrings,
    onAction: (WorkbenchAction) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    val items = buildList {
        chrome.sources.forEach { source ->
            add(
                ThreadPopoverEntry.Item(
                    label = source.name,
                    onClick = {
                        open = false
                        onAction(WorkbenchAction.SelectSource(source.id))
                    },
                ),
            )
        }
        if (chrome.sources.isNotEmpty()) add(ThreadPopoverEntry.Divider)
        add(
            ThreadPopoverEntry.Item(
                label = strings.addSource,
                icon = Icons.Outlined.Add,
                onClick = {
                    open = false
                    onAction(WorkbenchAction.OpenRoute(WorkbenchRoutes.settings))
                },
            ),
        )
    }
    ThreadPopoverMenu(
        expanded = open,
        onDismissRequest = { open = false },
        items = items,
    ) {
        Box(
            modifier = Modifier
                .heightIn(min = 44.dp)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    role = Role.Button,
                    onClick = { open = true },
                )
                .testTag("workbench-phone-source")
                .semantics { contentDescription = strings.sources + ": " + chrome.sourceName },
            contentAlignment = Alignment.Center,
        ) {
            ThreadAvatar(
                name = chrome.sourceName,
                size = ThreadAvatarSize.Sm,
                source = chrome.sourceKind,
            )
        }
    }
}

@Composable
private fun SearchAffordance(
    strings: WorkbenchStrings,
    onClick: () -> Unit,
) {
    val window = ThreadTheme.window
    if (window.isPhone) {
        ThreadIconButton(
            contentDescription = strings.search,
            onClick = onClick,
            size = ThreadIconButtonSize.Compact,
        ) {
            ThreadSearchGlyph()
        }
    } else {
        ThreadChip(
            label = strings.search,
            onClick = onClick,
            leadingIcon = { ThreadSearchGlyph() },
        )
    }
}

@Composable
private fun ListOverflowMenu(
    strings: WorkbenchStrings,
    onAction: (WorkbenchAction) -> Unit,
    diagnostics: ShellDiagnosticsMenu? = null,
    /**
     * 商城入口的三态。`Hidden` 不渲染菜单项 —— 一个点开才报"没有商城"的菜单项，
     * 正是 brief 禁止的控件。
     */
    storeEntry: StoreEntry = StoreEntry.Hidden,
    /** 商城路由要带上当前来源，否则恢复后的入口会落在另一个站点上。 */
    storeSourceId: String = "",
) {
    var open by remember { mutableStateOf(false) }
    val colors = ThreadTheme.colors
    ThreadPopoverMenu(
        expanded = open,
        onDismissRequest = { open = false },
        items = buildList {
            add(
                ThreadPopoverEntry.Item(
                    label = strings.toggleRail,
                    onClick = {
                        open = false
                        onAction(WorkbenchAction.ToggleRail)
                    },
                ),
            )
            add(
                ThreadPopoverEntry.Item(
                    label = strings.toggleSourceColumn,
                    onClick = {
                        open = false
                        onAction(WorkbenchAction.ToggleSourceColumn)
                    },
                ),
            )
            // 商城是第三方站点，不属于任何目的地；⋯菜单是它的指针入口，
            // 命令面板是键盘入口，两者由同一个三态决定。
            storeCommand(storeEntry)?.let { command ->
                add(
                    ThreadPopoverEntry.Item(
                        label = command.label,
                        icon = Icons.Outlined.Storefront,
                        onClick = {
                            open = false
                            onAction(
                                WorkbenchAction.OpenRoute(
                                    route = WorkbenchRoutes.store(storeSourceId),
                                    destination = WorkbenchDestination.Feed,
                                ),
                            )
                        },
                    ),
                )
            }
            add(ThreadPopoverEntry.Divider)
            add(
                ThreadPopoverEntry.Item(
                    label = strings.settings,
                    icon = Icons.Outlined.Settings,
                    onClick = {
                        open = false
                        onAction(WorkbenchAction.OpenRoute(WorkbenchRoutes.settings))
                    },
                ),
            )
            // 帧诊断 only appears when the host installed a diagnostics store: a
            // menu item that toggles nothing is worse than no item at all.
            diagnostics?.let { menu ->
                add(ThreadPopoverEntry.Divider)
                add(
                    ThreadPopoverEntry.Item(
                        label = if (menu.enabled) "关闭帧诊断" else "开启帧诊断",
                        icon = Icons.Outlined.Speed,
                        onClick = {
                            open = false
                            menu.onToggle()
                        },
                    ),
                )
            }
        },
    ) {
        ThreadIconButton(
            contentDescription = strings.more,
            onClick = { open = true },
            size = ThreadIconButtonSize.Compact,
            modifier = Modifier.testTag("workbench-overflow-menu"),
        ) {
            Icon(
                imageVector = Icons.Outlined.MoreHoriz,
                contentDescription = null,
                tint = colors.inkSecondary,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}
