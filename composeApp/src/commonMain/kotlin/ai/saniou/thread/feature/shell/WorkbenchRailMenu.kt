package ai.saniou.thread.feature.shell

import ai.saniou.coreui.components.patterns.ThreadPopoverEntry
import ai.saniou.coreui.components.patterns.ThreadPopoverMenu
import ai.saniou.coreui.components.primitives.ThreadAvatar
import ai.saniou.coreui.components.primitives.ThreadAvatarSize
import ai.saniou.coreui.components.theme.ThreadTheme
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue

/**
 * The rail's two popovers: the connection-status pill and the account menu. Both are
 * conditional chrome (no status store, no account ⇒ no entry), so they live apart
 * from the always-present rail items.
 */

@Composable
internal fun StatusPill(
    status: WorkbenchStatus,
    strings: WorkbenchStrings,
    expanded: Boolean,
    onRefresh: () -> Unit,
    onAction: (WorkbenchAction) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val spacing = ThreadTheme.spacing
    val label = statusLabel(status, strings)
    val dotColor = when (status.kind) {
        WorkbenchStatusKind.Ok -> colors.ok
        WorkbenchStatusKind.Stale -> colors.warn
        WorkbenchStatusKind.Offline -> colors.inkMuted
        WorkbenchStatusKind.Degraded -> colors.danger
        WorkbenchStatusKind.Syncing -> colors.accent
    }
    val items = listOf(
        ThreadPopoverEntry.Item(
            label = strings.refreshAll,
            icon = Icons.Outlined.Refresh,
            onClick = {
                open = false
                onRefresh()
            },
        ),
        ThreadPopoverEntry.Item(
            label = strings.statusNetwork,
            icon = Icons.Outlined.Settings,
            onClick = {
                open = false
                onAction(WorkbenchAction.OpenRoute(WorkbenchRoutes.settings))
            },
        ),
        ThreadPopoverEntry.Divider,
        ThreadPopoverEntry.Item(
            label = strings.statusDetails,
            icon = Icons.Outlined.ErrorOutline,
            onClick = {
                open = false
                onAction(WorkbenchAction.OpenRoute(WorkbenchRoutes.settings))
            },
        ),
    )
    ThreadPopoverMenu(
        expanded = open,
        onDismissRequest = { open = false },
        items = items,
        modifier = Modifier.padding(horizontal = spacing.s3),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 44.dp)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    role = Role.Button,
                    onClick = { open = true },
                )
                .testTag("workbench-status-pill")
                .semantics { contentDescription = strings.statusDetails + ": " + label }
                .padding(horizontal = if (expanded) spacing.s2 else 0.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.s3),
        ) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .background(dotColor, CircleShape),
            )
            if (expanded) {
                Text(
                    text = label,
                    style = typography.meta,
                    color = colors.inkSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
internal fun AccountMenu(
    account: WorkbenchAccount?,
    strings: WorkbenchStrings,
    expanded: Boolean,
    onAccount: (WorkbenchAccountCommand) -> Unit,
    onSettings: () -> Unit,
) {
    if (account == null) return
    var open by remember { mutableStateOf(false) }
    val spacing = ThreadTheme.spacing
    val items = buildList {
        add(
            ThreadPopoverEntry.Item(
                label = account.name,
                enabled = false,
                onClick = {},
            ),
        )
        if (account.detail != null) {
            add(
                ThreadPopoverEntry.Item(
                    label = account.detail,
                    enabled = false,
                    onClick = {},
                ),
            )
        }
        add(ThreadPopoverEntry.Divider)
        add(
            ThreadPopoverEntry.Item(
                label = strings.accountSwitch,
                onClick = {
                    open = false
                    onAccount(WorkbenchAccountCommand.SwitchAccount)
                },
            ),
        )
        add(
            ThreadPopoverEntry.Item(
                label = strings.accountManage,
                onClick = {
                    open = false
                    onAccount(WorkbenchAccountCommand.ManageAccounts)
                },
            ),
        )
        add(
            ThreadPopoverEntry.Item(
                label = strings.settings,
                onClick = {
                    open = false
                    onSettings()
                },
            ),
        )
        add(ThreadPopoverEntry.Divider)
        add(
            ThreadPopoverEntry.Item(
                label = strings.accountSignOut,
                destructive = true,
                onClick = {
                    open = false
                    onAccount(WorkbenchAccountCommand.SignOut)
                },
            ),
        )
    }
    ThreadPopoverMenu(
        expanded = open,
        onDismissRequest = { open = false },
        items = items,
        modifier = Modifier.padding(horizontal = spacing.s3),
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
                .testTag("workbench-account-menu")
                .semantics { contentDescription = strings.account + ": " + account.name }
                .padding(horizontal = if (expanded) spacing.s2 else 0.dp),
            contentAlignment = Alignment.CenterStart,
        ) {
            ThreadAvatar(name = account.name, size = ThreadAvatarSize.Sm)
        }
    }
}

private fun statusLabel(status: WorkbenchStatus, strings: WorkbenchStrings): String = when (status.kind) {
    WorkbenchStatusKind.Ok -> strings.statusOk
    WorkbenchStatusKind.Stale -> status.detail?.let { strings.staleLabel(it) } ?: strings.statusStale
    WorkbenchStatusKind.Offline -> strings.statusOffline
    WorkbenchStatusKind.Degraded -> status.detail ?: strings.statusDegraded
    WorkbenchStatusKind.Syncing -> strings.statusSyncing
}
