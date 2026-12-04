package ai.saniou.thread.v2.social

import ai.saniou.coreui.v2.content.ThreadRichBodyV2
import ai.saniou.coreui.v2.patterns.ThreadPopoverEntryV2
import ai.saniou.coreui.v2.patterns.ThreadPopoverMenu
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
import ai.saniou.coreui.v2.primitives.ThreadEmptyReasonV2
import ai.saniou.coreui.v2.primitives.ThreadEmptyState
import ai.saniou.coreui.v2.primitives.ThreadErrorState
import ai.saniou.coreui.v2.primitives.ThreadIconButton
import ai.saniou.coreui.v2.primitives.ThreadIconButtonSizeV2
import ai.saniou.coreui.v2.primitives.ThreadImageV2
import ai.saniou.coreui.v2.primitives.ThreadSkeletonRow
import ai.saniou.coreui.v2.primitives.ThreadSpinner
import ai.saniou.coreui.v2.theme.ThreadSourceV2
import ai.saniou.coreui.v2.theme.ThreadThemeV2
import ai.saniou.thread.domain.model.social.SocialInteraction
import ai.saniou.thread.v2.format.compactCountLabelV2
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
internal fun SocialHeaderV2(
    state: SocialStateV2,
    onEvent: (SocialEventV2) -> Unit,
    onBack: (() -> Unit)?,
) {
    val colors = ThreadThemeV2.colors
    val spacing = ThreadThemeV2.spacing
    val typography = ThreadThemeV2.typography
    val window = ThreadThemeV2.window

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
                size = ThreadIconButtonSizeV2.Compact,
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
        if (state.phase == SocialLoadPhaseV2.Refreshing) ThreadSpinner(size = 16.dp)
        ThreadIconButton(
            contentDescription = "刷新社交动态",
            onClick = { onEvent(SocialEventV2.Refresh) },
            size = ThreadIconButtonSizeV2.Compact,
            loading = state.phase == SocialLoadPhaseV2.Refreshing,
        ) { Text("↻", style = typography.sectionTitle) }
    }
}

@Composable
internal fun SocialScopeBarV2(
    state: SocialStateV2,
    onEvent: (SocialEventV2) -> Unit,
    onManageSources: (() -> Unit)?,
) {
    val spacing = ThreadThemeV2.spacing
    val typography = ThreadThemeV2.typography
    val colors = ThreadThemeV2.colors
    var menuOpen by remember { mutableStateOf(false) }
    val selected = state.selectedSource

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = ThreadThemeV2.window.panes.filterBarHeight)
            .padding(horizontal = spacing.s5),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.s2),
    ) {
        ThreadPopoverMenu(
            expanded = menuOpen,
            onDismissRequest = { menuOpen = false },
            items = buildList {
                add(
                    ThreadPopoverEntryV2.Item(
                        label = selectedLabel("全部社交来源", state.selectedSourceId == null),
                        onClick = {
                            menuOpen = false
                            onEvent(SocialEventV2.SelectSource(null))
                        },
                    ),
                )
                if (state.sources.isNotEmpty()) add(ThreadPopoverEntryV2.Divider)
                state.sources.forEach { source ->
                    add(
                        ThreadPopoverEntryV2.Item(
                            label = selectedLabel(
                                source.name,
                                source.id == state.selectedSourceId,
                            ),
                            onClick = {
                                menuOpen = false
                                onEvent(SocialEventV2.SelectSource(source.id))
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
                            source = ThreadSourceV2.Social,
                        )
                    },
                )
            },
        )
        if (state.selectedSourceId != null) {
            ThreadButton(
                onClick = { onEvent(SocialEventV2.SelectSource(null)) },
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

