package ai.saniou.thread.v3.kitchen

import ai.saniou.coreui.v3.primitives.V3Button
import ai.saniou.coreui.v3.primitives.V3ButtonVariant
import ai.saniou.coreui.v3.primitives.V3Chip
import ai.saniou.coreui.v3.primitives.V3Empty
import ai.saniou.coreui.v3.primitives.V3EmptyKind
import ai.saniou.coreui.v3.primitives.V3IconButton
import ai.saniou.coreui.v3.primitives.V3IconButtonSize
import ai.saniou.coreui.v3.primitives.V3IconButtonVariant
import ai.saniou.coreui.v3.primitives.V3Row
import ai.saniou.coreui.v3.primitives.V3RowOverflowButton
import ai.saniou.coreui.v3.primitives.V3RowVariant
import ai.saniou.coreui.v3.primitives.V3Segmented
import ai.saniou.coreui.v3.primitives.V3Skeleton
import ai.saniou.coreui.v3.primitives.V3SkeletonRow
import ai.saniou.coreui.v3.primitives.V3Surface
import ai.saniou.coreui.v3.primitives.V3TabItem
import ai.saniou.coreui.v3.primitives.V3Tabs
import ai.saniou.coreui.v3.primitives.V3ToastTone
import ai.saniou.coreui.v3.primitives.V3Toolbar
import ai.saniou.coreui.v3.tokens.ThreadV3SurfaceLevel
import ai.saniou.coreui.v3.tokens.ThreadV3Theme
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
    val colors = ThreadV3Theme.colors
    val typography = ThreadV3Theme.typography
    val spacing = ThreadV3Theme.spacing

    Section("Row — thread / channel / notification / setting / member") {
        V3Row(
            title = "A thread with a long title that must truncate on one line",
            meta = "12 replies · 2h ago",
            variant = V3RowVariant.Thread,
            unread = true,
            trailing = {
                V3IconButton(
                    contentDescription = "Reply",
                    onClick = {},
                    variant = V3IconButtonVariant.Plain,
                    size = V3IconButtonSize.Small,
                ) {
                    BasicText("↩", style = typography.bodyStrong.copy(color = colors.ink))
                }
                V3RowOverflowButton(onClick = {})
            },
        )
        V3Row(title = "Selected thread", meta = "Read · 3h ago", selected = true, onClick = {})
        V3Row(
            title = "Channels",
            meta = "Forum workspace",
            variant = V3RowVariant.Channel,
            unread = true,
            onClick = {},
        )
        V3Row(
            title = "Ada replied to your thread",
            meta = "2m ago",
            variant = V3RowVariant.Notification,
            unread = true,
            onClick = {},
        )
        V3Row(
            title = "Reduce motion",
            description = "Fades only, no displacement",
            variant = V3RowVariant.Setting,
            trailing = {
                V3Chip(
                    label = "On",
                    selected = reducedMotion,
                    onClick = { onReducedMotion(!reducedMotion) },
                )
            },
        )
        V3Row(
            title = "Lin Wei",
            meta = "Maintainer",
            variant = V3RowVariant.Member,
            trailing = { V3RowOverflowButton(onClick = {}) },
        )
    }

    Section("Toolbar — expanded / collapsed") {
        V3Toolbar(
            title = "Page title",
            subtitle = "56dp, back + title + ≤3 actions",
            onBack = {},
            actions = {
                V3IconButton(
                    contentDescription = "Search",
                    onClick = {},
                    size = V3IconButtonSize.Small,
                ) {
                    BasicText("⌕", style = typography.bodyStrong.copy(color = colors.ink))
                }
                V3RowOverflowButton(onClick = {})
            },
        )
        V3Toolbar(
            title = "Collapsed title",
            collapsed = true,
            onBack = {},
            actions = { V3RowOverflowButton(onClick = {}) },
        )
    }

    Section("Surface — base / raised / sunken") {
        ThreadV3SurfaceLevel.entries.forEach { level ->
            V3Surface(level = level, modifier = Modifier.fillMaxWidth()) {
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
            V3Empty(
                title = "No channels yet",
                message = "Join a channel to see its topics here.",
                actionLabel = "Browse channels",
                onAction = {},
                modifier = Modifier.weight(1f),
            )
            V3Empty(
                title = "Could not load",
                message = "The server did not answer.",
                kind = V3EmptyKind.Error,
                actionLabel = "Retry",
                onAction = {},
                secondaryLabel = "Diagnostics",
                onSecondary = {},
                modifier = Modifier.weight(1f),
            )
        }
        V3SkeletonRow()
        V3SkeletonRow()
        V3Skeleton(height = spacing.s20, width = spacing.s48 * 3 + spacing.s16)
    }

    Section("Tabs / Segmented") {
        var tab by remember { mutableStateOf("all") }
        var segment by remember { mutableStateOf("latest") }
        V3Tabs(
            items = listOf(
                V3TabItem("all", "All"),
                V3TabItem("unread", "Unread"),
                V3TabItem("mine", "Mine"),
                V3TabItem("saved", "Saved"),
            ),
            selectedId = tab,
            onSelect = { tab = it },
        )
        V3Segmented(
            items = listOf(
                V3TabItem("latest", "Latest"),
                V3TabItem("top", "Top"),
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
    onToast: (String, V3ToastTone) -> Unit,
) {
    val spacing = ThreadV3Theme.spacing
    Section("Sheet / Dialog / Toast") {
        Row(horizontalArrangement = Arrangement.spacedBy(spacing.s8)) {
            V3Button("Open sheet", onOpenSheet)
            V3Button("Open bottom sheet", onOpenBottomSheet, variant = V3ButtonVariant.Secondary)
            V3Button("Open dialog", onOpenDialog, variant = V3ButtonVariant.Ghost)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(spacing.s8)) {
            V3Button(
                text = "Neutral toast",
                onClick = { onToast("Draft saved", V3ToastTone.Neutral) },
                variant = V3ButtonVariant.Secondary,
            )
            V3Button(
                text = "Success toast",
                onClick = { onToast("Published", V3ToastTone.Success) },
                variant = V3ButtonVariant.Ghost,
            )
            V3Button(
                text = "Danger toast",
                onClick = { onToast("Upload failed", V3ToastTone.Danger) },
                variant = V3ButtonVariant.Danger,
            )
        }
    }
}
