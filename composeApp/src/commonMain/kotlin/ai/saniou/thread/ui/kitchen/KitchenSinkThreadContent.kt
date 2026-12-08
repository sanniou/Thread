package ai.saniou.thread.ui.kitchen

import ai.saniou.coreui.design.primitives.ThreadButton
import ai.saniou.coreui.design.primitives.ThreadButtonVariant
import ai.saniou.coreui.design.primitives.ThreadChip
import ai.saniou.coreui.design.primitives.ThreadEmpty
import ai.saniou.coreui.design.primitives.ThreadEmptyKind
import ai.saniou.coreui.design.primitives.ThreadIconButton
import ai.saniou.coreui.design.primitives.ThreadIconButtonSize
import ai.saniou.coreui.design.primitives.ThreadIconButtonVariant
import ai.saniou.coreui.design.primitives.ThreadRow
import ai.saniou.coreui.design.primitives.ThreadRowOverflowButton
import ai.saniou.coreui.design.primitives.ThreadRowVariant
import ai.saniou.coreui.design.primitives.ThreadSegmented
import ai.saniou.coreui.design.primitives.ThreadSkeleton
import ai.saniou.coreui.design.primitives.ThreadSkeletonRow
import ai.saniou.coreui.design.primitives.ThreadSurface
import ai.saniou.coreui.design.primitives.ThreadTabItem
import ai.saniou.coreui.design.primitives.ThreadTabs
import ai.saniou.coreui.design.primitives.ThreadToastTone
import ai.saniou.coreui.design.primitives.ThreadToolbar
import ai.saniou.coreui.design.tokens.ThreadSurfaceLevel
import ai.saniou.coreui.design.tokens.ThreadTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier

/** Rows, toolbars, surfaces, states, tabs and the overlay triggers. */
@Composable
internal fun KitchenContent(
    reducedMotion: Boolean,
    onReducedMotion: (Boolean) -> Unit,
) {
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val spacing = ThreadTheme.spacing

    Section("Row — thread / channel / notification / setting / member") {
        ThreadRow(
            title = "A thread with a long title that must truncate on one line",
            meta = "12 replies · 2h ago",
            variant = ThreadRowVariant.Thread,
            unread = true,
            trailing = {
                ThreadIconButton(
                    contentDescription = "Reply",
                    onClick = {},
                    variant = ThreadIconButtonVariant.Plain,
                    size = ThreadIconButtonSize.Small,
                ) {
                    BasicText("↩", style = typography.bodyStrong.copy(color = colors.ink))
                }
                ThreadRowOverflowButton(onClick = {})
            },
        )
        ThreadRow(title = "Selected thread", meta = "Read · 3h ago", selected = true, onClick = {})
        ThreadRow(
            title = "Channels",
            meta = "Forum workspace",
            variant = ThreadRowVariant.Channel,
            unread = true,
            onClick = {},
        )
        ThreadRow(
            title = "Ada replied to your thread",
            meta = "2m ago",
            variant = ThreadRowVariant.Notification,
            unread = true,
            onClick = {},
        )
        ThreadRow(
            title = "Reduce motion",
            description = "Fades only, no displacement",
            variant = ThreadRowVariant.Setting,
            trailing = {
                ThreadChip(
                    label = "On",
                    selected = reducedMotion,
                    onClick = { onReducedMotion(!reducedMotion) },
                )
            },
        )
        ThreadRow(
            title = "Lin Wei",
            meta = "Maintainer",
            variant = ThreadRowVariant.Member,
            trailing = { ThreadRowOverflowButton(onClick = {}) },
        )
    }

    Section("Toolbar — expanded / collapsed") {
        ThreadToolbar(
            title = "Page title",
            subtitle = "56dp, back + title + ≤3 actions",
            onBack = {},
            actions = {
                ThreadIconButton(
                    contentDescription = "Search",
                    onClick = {},
                    size = ThreadIconButtonSize.Small,
                ) {
                    BasicText("⌕", style = typography.bodyStrong.copy(color = colors.ink))
                }
                ThreadRowOverflowButton(onClick = {})
            },
        )
        ThreadToolbar(
            title = "Collapsed title",
            collapsed = true,
            onBack = {},
            actions = { ThreadRowOverflowButton(onClick = {}) },
        )
    }

    Section("Surface — base / raised / sunken") {
        ThreadSurfaceLevel.entries.forEach { level ->
            ThreadSurface(level = level, modifier = Modifier.fillMaxWidth()) {
                BasicText(
                    text = "surface · ${level.name}",
                    style = typography.body.copy(color = colors.ink),
                )
            }
        }
    }

    Section("Empty / Error / Skeleton") {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(spacing.s24),
        ) {
            ThreadEmpty(
                title = "No channels yet",
                message = "Join a channel to see its topics here.",
                actionLabel = "Browse channels",
                onAction = {},
                modifier = Modifier.weight(1f),
            )
            ThreadEmpty(
                title = "Could not load",
                message = "The server did not answer.",
                kind = ThreadEmptyKind.Error,
                actionLabel = "Retry",
                onAction = {},
                secondaryLabel = "Diagnostics",
                onSecondary = {},
                modifier = Modifier.weight(1f),
            )
        }
        ThreadSkeletonRow()
        ThreadSkeletonRow()
        ThreadSkeleton(height = spacing.s20, width = spacing.s48 * 3 + spacing.s16)
    }

    Section("Tabs / Segmented") {
        var tab by remember { mutableStateOf("all") }
        var segment by remember { mutableStateOf("latest") }
        ThreadTabs(
            items = listOf(
                ThreadTabItem("all", "All"),
                ThreadTabItem("unread", "Unread"),
                ThreadTabItem("mine", "Mine"),
                ThreadTabItem("saved", "Saved"),
            ),
            selectedId = tab,
            onSelect = { tab = it },
        )
        ThreadSegmented(
            items = listOf(
                ThreadTabItem("latest", "Latest"),
                ThreadTabItem("top", "Top"),
            ),
            selectedId = segment,
            onSelect = { segment = it },
        )
    }
}

/** Sheet/dialog/toast triggers; the overlays themselves live at the page root. */
@Composable
internal fun KitchenOverlayTriggers(
    onOpenSheet: () -> Unit,
    onOpenBottomSheet: () -> Unit,
    onOpenDialog: () -> Unit,
    onToast: (String, ThreadToastTone) -> Unit,
) {
    val spacing = ThreadTheme.spacing
    Section("Sheet / Dialog / Toast") {
        Row(horizontalArrangement = Arrangement.spacedBy(spacing.s8)) {
            ThreadButton("Open sheet", onOpenSheet)
            ThreadButton("Open bottom sheet", onOpenBottomSheet, variant = ThreadButtonVariant.Secondary)
            ThreadButton("Open dialog", onOpenDialog, variant = ThreadButtonVariant.Ghost)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(spacing.s8)) {
            ThreadButton(
                text = "Neutral toast",
                onClick = { onToast("Draft saved", ThreadToastTone.Neutral) },
                variant = ThreadButtonVariant.Secondary,
            )
            ThreadButton(
                text = "Success toast",
                onClick = { onToast("Published", ThreadToastTone.Success) },
                variant = ThreadButtonVariant.Ghost,
            )
            ThreadButton(
                text = "Danger toast",
                onClick = { onToast("Upload failed", ThreadToastTone.Danger) },
                variant = ThreadButtonVariant.Danger,
            )
        }
    }
}
