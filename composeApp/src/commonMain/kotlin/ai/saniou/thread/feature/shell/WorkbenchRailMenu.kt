package ai.saniou.thread.feature.shell

import ai.saniou.coreui.v2.patterns.ThreadPopoverEntryV2
import ai.saniou.coreui.v2.patterns.ThreadPopoverMenu
import ai.saniou.coreui.v2.primitives.ThreadAvatar
import ai.saniou.coreui.v2.primitives.ThreadAvatarSizeV2
import ai.saniou.coreui.v2.theme.ThreadThemeV2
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
    val colors = ThreadThemeV2.colors
    val typography = ThreadThemeV2.typography
    val spacing = ThreadThemeV2.spacing
    val label = statusLabel(status, strings)
    val dotColor = when (status.kind) {
        WorkbenchStatusKind.Ok -> colors.ok
        WorkbenchStatusKind.Stale -> colors.warn
        WorkbenchStatusKind.Offline -> colors.inkMuted
        WorkbenchStatusKind.Degraded -> colors.danger
        WorkbenchStatusKind.Syncing -> colors.accent
    }
    val items = listOf(
        ThreadPopoverEntryV2.Item(
            label = strings.refreshAll,
            icon = Icons.Outlined.Refresh,
            onClick = {
                open = false
                onRefresh()
            },
        ),
        ThreadPopoverEntryV2.Item(
            label = strings.statusNetwork,
            icon = Icons.Outlined.Settings,
            onClick = {
                open = false
                onAction(WorkbenchAction.OpenRoute(WorkbenchRoutes.settings))
            },
        ),
        ThreadPopoverEntryV2.Divider,
        ThreadPopoverEntryV2.Item(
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
    val spacing = ThreadThemeV2.spacing
    val items = buildList {
        add(
            ThreadPopoverEntryV2.Item(
                label = account.name,
                enabled = false,
                onClick = {},
            ),
        )
        if (account.detail != null) {
            add(
                ThreadPopoverEntryV2.Item(
                    label = account.detail,
                    enabled = false,
                    onClick = {},
                ),
            )
        }
        add(ThreadPopoverEntryV2.Divider)
        add(
            ThreadPopoverEntryV2.Item(
                label = strings.accountSwitch,
                onClick = {
                    open = false
                    onAccount(WorkbenchAccountCommand.SwitchAccount)
                },
            ),
        )
        add(
            ThreadPopoverEntryV2.Item(
                label = strings.accountManage,
                onClick = {
                    open = false
                    onAccount(WorkbenchAccountCommand.ManageAccounts)
                },
            ),
        )
        add(
            ThreadPopoverEntryV2.Item(
                label = strings.settings,
                onClick = {
                    open = false
                    onSettings()
                },
            ),
        )
        add(ThreadPopoverEntryV2.Divider)
        add(
            ThreadPopoverEntryV2.Item(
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
            ThreadAvatar(name = account.name, size = ThreadAvatarSizeV2.Sm)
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
