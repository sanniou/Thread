package ai.saniou.thread.feature.feed

import ai.saniou.coreui.components.primitives.ThreadButton
import ai.saniou.coreui.components.primitives.ThreadButtonSize
import ai.saniou.coreui.components.primitives.ThreadButtonVariant
import ai.saniou.coreui.components.primitives.ThreadIconButton
import ai.saniou.coreui.components.primitives.ThreadIconButtonSize
import ai.saniou.coreui.components.theme.ThreadTheme
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/**
 * C18 inline banner for a page-level load problem. Cached rows stay visible.
 */
@Composable
internal fun FeedInlineBanner(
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

/**
 * Compact partial-source failure banner: one line with the failed count and
 * names, expandable per-source messages, and a retry that re-requests only
 * [FeedState.retryingSourceIds]. Loaded rows above/below stay untouched.
 */
@Composable
internal fun FeedSourceFailuresBanner(
    state: FeedState,
    onEvent: (FeedEvent) -> Unit,
) {
    val colors = ThreadTheme.colors
    val spacing = ThreadTheme.spacing
    val typography = ThreadTheme.typography
    var expanded by remember { mutableStateOf(false) }
    val retrying = state.retryingSourceIds.isNotEmpty()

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
                text = "${state.sourceFailures.size} 个来源加载失败",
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
                onClick = { onEvent(FeedEvent.RetryFailedSources) },
                text = "重试",
                variant = ThreadButtonVariant.Quiet,
                size = ThreadButtonSize.Compact,
                loading = retrying,
            )
            ThreadIconButton(
                contentDescription = "关闭来源失败提示",
                onClick = { onEvent(FeedEvent.DismissBanner) },
                size = ThreadIconButtonSize.Compact,
            ) { Text("×", style = typography.label) }
        }
        if (expanded) {
            state.sourceFailures.forEach { failure ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = spacing.s5, end = spacing.s5, bottom = spacing.s2),
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.spacedBy(spacing.s2),
                ) {
                    Text(
                        text = "· ${failure.sourceName}",
                        style = typography.meta,
                        color = colors.warn,
                        maxLines = 1,
                    )
                    Text(
                        text = failure.message,
                        style = typography.meta,
                        color = colors.inkMuted,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
        val retryError = state.retryError
        if (retryError != null) {
            Text(
                text = retryError,
                style = typography.meta,
                color = colors.danger,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(
                    start = spacing.s5,
                    end = spacing.s5,
                    bottom = spacing.s2,
                ),
            )
        }
    }
}

/**
 * Stale strip: the rows on screen came from the session cache because the last read failed.
 *
 * It is a strip, not a pane swap: the reader keeps the list they had, sees why it is old, and
 * can retry. The text is the label the adapter produced, never a locally invented timestamp.
 */
@Composable
internal fun FeedStaleStrip(
    state: FeedState,
    onEvent: (FeedEvent) -> Unit,
) {
    val colors = ThreadTheme.colors
    val spacing = ThreadTheme.spacing
    val typography = ThreadTheme.typography
    val label = state.staleLabel ?: "显示上次加载的内容"
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 36.dp)
            .background(colors.surfaceSunken)
            .padding(start = spacing.s5, end = spacing.s2),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.s3),
    ) {
        Text(
            text = label,
            style = typography.meta,
            color = colors.inkSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        ThreadButton(
            onClick = { onEvent(FeedEvent.Refresh) },
            text = "重新加载",
            variant = ThreadButtonVariant.Quiet,
            size = ThreadButtonSize.Compact,
            loading = state.phase == FeedLoadPhase.Refreshing,
        )
    }
}
