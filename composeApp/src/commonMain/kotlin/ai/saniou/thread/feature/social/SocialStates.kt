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
internal fun SocialSkeleton() {
    Column(Modifier.fillMaxSize()) {
        repeat(6) {
            ThreadSkeletonRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 76.dp),
            )
        }
    }
}

@Composable
internal fun SocialEmpty(
    state: SocialState,
    onEvent: (SocialEvent) -> Unit,
    onManageSources: (() -> Unit)? = null,
) {
    val reason = state.emptyReason() ?: return
    ThreadEmptyState(
        reason = reason,
        title = when {
            !state.hasSources -> "还没有社交来源"
            state.errorMessage != null -> "加载失败"
            state.selectedSourceId != null -> "该来源还没有动态"
            else -> reason.defaultTitle
        },
        body = when {
            !state.hasSources ->
                "当前没有已启用的社交来源；接入来源后这里会显示真实的时间线。"

            state.errorMessage != null -> state.errorMessage
            state.sourceFailures.isNotEmpty() -> state.sourceFailures.joinToString("；") {
                "${it.sourceName}：${it.message}"
            }

            else -> "还没有从社交来源同步到动态，刷新后会显示最新的时间线。"
        },
        primaryAction = {
            if (!state.hasSources && onManageSources != null) {
                ThreadButton(
                    onClick = onManageSources,
                    text = "添加社交来源",
                    size = ThreadButtonSize.Compact,
                )
            } else if (state.hasSources) {
                ThreadButton(
                    onClick = { onEvent(SocialEvent.Refresh) },
                    text = "刷新",
                    size = ThreadButtonSize.Compact,
                )
            }
        },
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
internal fun SocialNotice(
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
            .background(colors.surfaceSunken)
            .padding(start = spacing.s5, end = spacing.s2),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.s3),
    ) {
        Text(
            text = message,
            style = typography.uiBody,
            color = colors.inkSecondary,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        ThreadIconButton(
            contentDescription = "关闭提示",
            onClick = onDismiss,
            size = ThreadIconButtonSize.Compact,
        ) { Text("×", style = typography.label) }
    }
}

@Composable
internal fun SocialInlineBanner(
    message: String,
    onRetry: () -> Unit,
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
        ThreadButton(
            onClick = onRetry,
            text = "重试",
            variant = ThreadButtonVariant.Quiet,
            size = ThreadButtonSize.Compact,
        )
        ThreadIconButton(
            contentDescription = "关闭提示",
            onClick = onDismiss,
            size = ThreadIconButtonSize.Compact,
        ) { Text("×", style = typography.label) }
    }
}

/** Partial sync failure: names, per-source messages and a retry that re-syncs. */
@Composable
internal fun SocialSourceFailuresBanner(
    state: SocialState,
    onEvent: (SocialEvent) -> Unit,
) {
    val colors = ThreadTheme.colors
    val spacing = ThreadTheme.spacing
    val typography = ThreadTheme.typography
    var expanded by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(colors.warnSoft),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 44.dp)
                .padding(start = spacing.s5, end = spacing.s2),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.s3),
        ) {
            Text(
                text = "${state.sourceFailures.size} 个来源刷新失败",
                style = typography.uiBody,
                color = colors.warn,
                maxLines = 1,
            )
            Text(
                text = state.failedSourceNames,
                style = typography.meta,
                color = colors.warn,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            ThreadButton(
                onClick = { expanded = !expanded },
                text = if (expanded) "收起" else "详情",
                variant = ThreadButtonVariant.Quiet,
                size = ThreadButtonSize.Compact,
            )
            ThreadButton(
                onClick = { onEvent(SocialEvent.Refresh) },
                text = "重试",
                variant = ThreadButtonVariant.Quiet,
                size = ThreadButtonSize.Compact,
            )
            ThreadIconButton(
                contentDescription = "关闭提示",
                onClick = { onEvent(SocialEvent.DismissBanner) },
                size = ThreadIconButtonSize.Compact,
            ) { Text("×", style = typography.label) }
        }
        if (expanded) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(horizontal = spacing.s5, vertical = spacing.s2),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                state.sourceFailures.forEach { failure ->
                    Text(
                        text = "${failure.sourceName}：${failure.message}",
                        style = typography.meta,
                        color = colors.warn,
                    )
                }
            }
        }
    }
}

/** Shared markup body renderer for the social detail and its parent cards. */
@Composable
internal fun SocialBody(
    item: SocialPost,
    maxLines: Int = Int.MAX_VALUE,
    modifier: Modifier = Modifier,
) {
    ThreadRichBody(
        source = item.body,
        modifier = modifier,
        style = ThreadTheme.typography.uiBody,
        color = ThreadTheme.colors.inkSecondary,
        maxLines = maxLines,
        overflow = if (maxLines == Int.MAX_VALUE) TextOverflow.Clip else TextOverflow.Ellipsis,
    )
}
