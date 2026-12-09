package ai.saniou.thread.feature.social

import ai.saniou.coreui.components.content.ThreadRichBody
import ai.saniou.coreui.components.patterns.ThreadPopoverEntry
import ai.saniou.coreui.components.patterns.ThreadPopoverMenu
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
import ai.saniou.coreui.components.primitives.ThreadEmptyReason
import ai.saniou.coreui.components.primitives.ThreadEmptyState
import ai.saniou.coreui.components.primitives.ThreadErrorState
import ai.saniou.coreui.components.primitives.ThreadIconButton
import ai.saniou.coreui.components.primitives.ThreadIconButtonSize
import ai.saniou.coreui.components.primitives.ThreadImage
import ai.saniou.coreui.components.primitives.ThreadSkeletonRow
import ai.saniou.coreui.components.primitives.ThreadSpinner
import ai.saniou.coreui.components.theme.ThreadSource
import ai.saniou.coreui.components.theme.ThreadTheme
import ai.saniou.thread.domain.model.social.SocialInteraction
import ai.saniou.thread.feature.format.compactCountLabel
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/** Test tag of the social timeline surface. */

@Composable
internal fun SocialHeader(
    state: SocialState,
    onEvent: (SocialEvent) -> Unit,
    onBack: (() -> Unit)?,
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
        if (onBack != null) {
            ThreadIconButton(
                contentDescription = "返回动态",
                onClick = onBack,
                size = ThreadIconButtonSize.Compact,
            ) { Text("‹", style = typography.sectionTitle) }
        }
        Text(
            text = "社交",
            style = if (window.usesLargePageTitle) typography.pageTitle else typography.sectionTitle,
            color = colors.ink,
            maxLines = 1,
        )
        Text(
            text = "(${state.items.size})",
            style = typography.meta,
            color = colors.inkMuted,
            maxLines = 1,
        )
        Spacer(Modifier.weight(1f))
        val syncLabel = state.lastSyncLabel
        if (syncLabel != null) {
            Text(
                text = syncLabel,
                style = typography.micro,
                color = if (state.offline) colors.warn else colors.inkMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (state.phase == SocialLoadPhase.Refreshing) ThreadSpinner(size = 16.dp)
        ThreadIconButton(
            contentDescription = "刷新社交动态",
            onClick = { onEvent(SocialEvent.Refresh) },
            size = ThreadIconButtonSize.Compact,
            loading = state.phase == SocialLoadPhase.Refreshing,
        ) { Text("↻", style = typography.sectionTitle) }
    }
}

@Composable
internal fun SocialScopeBar(
    state: SocialState,
    onEvent: (SocialEvent) -> Unit,
    onManageSources: (() -> Unit)?,
) {
    val spacing = ThreadTheme.spacing
    val typography = ThreadTheme.typography
    val colors = ThreadTheme.colors
    var menuOpen by remember { mutableStateOf(false) }
    val selected = state.selectedSource

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = ThreadTheme.window.panes.filterBarHeight)
            .padding(horizontal = spacing.s5),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.s2),
    ) {
        ThreadPopoverMenu(
            expanded = menuOpen,
            onDismissRequest = { menuOpen = false },
            items = buildList {
                add(
                    ThreadPopoverEntry.Item(
                        label = selectedLabel("全部社交来源", state.selectedSourceId == null),
                        onClick = {
                            menuOpen = false
                            onEvent(SocialEvent.SelectSource(null))
                        },
                    ),
                )
                if (state.sources.isNotEmpty()) add(ThreadPopoverEntry.Divider)
                state.sources.forEach { source ->
                    add(
                        ThreadPopoverEntry.Item(
                            label = selectedLabel(
                                source.name,
                                source.id == state.selectedSourceId,
                            ),
                            onClick = {
                                menuOpen = false
                                onEvent(SocialEvent.SelectSource(source.id))
                            },
                        ),
                    )
                }
            },
            anchor = {
                ThreadChip(
                    label = (selected?.name ?: "全部社交来源") + " ▾",
                    onClick = { menuOpen = true },
                    leadingIcon = {
                        ThreadBadgeDot(
                            tone = ThreadBadgeTone.Source,
                            source = ThreadSource.Social,
                        )
                    },
                )
            },
        )
        if (state.selectedSourceId != null) {
            ThreadButton(
                onClick = { onEvent(SocialEvent.SelectSource(null)) },
                text = "全部来源",
                variant = ThreadButtonVariant.Quiet,
                size = ThreadButtonSize.Compact,
            )
        }
        Spacer(Modifier.weight(1f))
        if (onManageSources != null) {
            ThreadButton(
                onClick = onManageSources,
                text = "管理来源",
                variant = ThreadButtonVariant.Quiet,
                size = ThreadButtonSize.Compact,
                contentDescription = "管理社交来源",
                modifier = Modifier.testTag(SOCIAL_SOURCES_OPEN_TAG),
            )
        } else {
            Text(
                text = if (state.offline) "离线 · 已缓存" else "本地缓存",
                style = typography.micro,
                color = colors.inkMuted,
                maxLines = 1,
            )
        }
    }
}

private fun selectedLabel(label: String, selected: Boolean): String =
    if (selected) "✓ $label" else label

