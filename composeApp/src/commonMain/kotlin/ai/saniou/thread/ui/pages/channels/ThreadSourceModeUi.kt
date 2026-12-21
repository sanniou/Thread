package ai.saniou.thread.ui.pages.channels

import ai.saniou.coreui.design.primitives.ThreadIcon
import ai.saniou.coreui.design.primitives.ThreadIconButton
import ai.saniou.coreui.design.primitives.ThreadIconButtonSize
import ai.saniou.coreui.design.primitives.ThreadIconButtonVariant
import ai.saniou.coreui.design.primitives.ThreadIconName
import ai.saniou.coreui.design.tokens.ThreadLayout
import ai.saniou.coreui.design.tokens.ThreadTheme
import ai.saniou.thread.feature.thread.PostKind
import ai.saniou.thread.feature.thread.ThreadEvent
import ai.saniou.thread.feature.thread.ThreadPost
import ai.saniou.thread.feature.thread.ThreadState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

private const val SOURCE_TAB_TAG = "thread-source-tab"
private const val SOURCE_ACTIVITY_TAG = "thread-source-activity"
private const val SOURCE_STATUS_TAG = "thread-source-status"
private const val SOURCE_GUTTER_TAG = "thread-source-gutter"

/** VS Code-style editor tab naming the topic file; exits source mode. */
@Composable
internal fun ThreadSourceEditorTab(state: ThreadState, onEvent: (ThreadEvent) -> Unit) {
    val colors = ThreadTheme.colors
    val spacing = ThreadTheme.spacing
    val typography = ThreadTheme.typography
    val header = state.header
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 32.dp)
            .background(colors.surfaceSunken)
            .testTag(SOURCE_TAB_TAG),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.s8),
    ) {
        Row(
            modifier = Modifier.weight(1f).padding(start = spacing.s16),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.s8),
        ) {
            BasicText(
                text = "M",
                style = typography.label.copy(color = colors.accent),
            )
            BasicText(
                text = "topic-${header?.topicId ?: "thread"}.md",
                style = typography.meta.copy(color = colors.ink),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            BasicText(
                text = "只读 · 源码",
                style = typography.label.copy(color = colors.inkMuted),
                maxLines = 1,
            )
        }
        ThreadIconButton(
            contentDescription = "退出源码模式",
            onClick = { onEvent(ThreadEvent.ToggleSourceMode) },
            variant = ThreadIconButtonVariant.Plain,
            size = ThreadIconButtonSize.Small,
        ) {
            ThreadIcon(name = ThreadIconName.Close, size = ThreadLayout.iconSmall)
        }
    }
}

/** Narrow activity strip whose entries dispatch existing reading actions. */
@Composable
internal fun ThreadSourceActivityBar(state: ThreadState, onEvent: (ThreadEvent) -> Unit) {
    val colors = ThreadTheme.colors
    val spacing = ThreadTheme.spacing
    val op = state.posts.firstOrNull { it.kind == PostKind.Original }
    Column(
        modifier = Modifier
            .width(44.dp)
            .fillMaxHeight()
            .background(colors.surface)
            .testTag(SOURCE_ACTIVITY_TAG)
            .padding(vertical = spacing.s8),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(spacing.s4),
    ) {
        ThreadIconButton(
            contentDescription = "阅读模式",
            onClick = { onEvent(ThreadEvent.ToggleSourceMode) },
            variant = ThreadIconButtonVariant.Plain,
            size = ThreadIconButtonSize.Small,
        ) {
            ThreadIcon(name = ThreadIconName.Toc, size = ThreadLayout.iconSmall)
        }
        if (state.dialect.supportsJump) {
            ThreadIconButton(
                contentDescription = "跳转楼层",
                onClick = { onEvent(ThreadEvent.OpenJumpDialog) },
                variant = ThreadIconButtonVariant.Plain,
                size = ThreadIconButtonSize.Small,
            ) {
                ThreadIcon(name = ThreadIconName.ChevronRight, size = ThreadLayout.iconSmall)
            }
        }
        if (state.firstUnreadPostId != null) {
            ThreadIconButton(
                contentDescription = "跳到首条未读",
                onClick = { onEvent(ThreadEvent.JumpToFirstUnread) },
                variant = ThreadIconButtonVariant.Plain,
                size = ThreadIconButtonSize.Small,
            ) {
                ThreadIcon(name = ThreadIconName.Reply, size = ThreadLayout.iconSmall)
            }
        }
        if (op != null) {
            ThreadIconButton(
                contentDescription = if (op.saved) "取消收藏" else "收藏原帖",
                onClick = { onEvent(ThreadEvent.ToggleSaved(op.id)) },
                variant = if (op.saved) ThreadIconButtonVariant.Tonal else ThreadIconButtonVariant.Plain,
                size = ThreadIconButtonSize.Small,
            ) {
                ThreadIcon(name = ThreadIconName.Bookmark, size = ThreadLayout.iconSmall)
            }
        }
    }
}

/** Facts the reader can verify: source, floor count, character count, mode. */
@Composable
internal fun ThreadSourceStatusBar(state: ThreadState) {
    val colors = ThreadTheme.colors
    val spacing = ThreadTheme.spacing
    val typography = ThreadTheme.typography
    val characters = state.posts.sumOf { it.body.length }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 24.dp)
            .background(colors.surfaceSunken)
            .padding(horizontal = spacing.s16)
            .testTag(SOURCE_STATUS_TAG),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.s12),
    ) {
        BasicText(
            text = state.header?.sourceName ?: "thread",
            style = typography.label.copy(color = colors.inkMuted),
            maxLines = 1,
        )
        BasicText(
            text = "${state.posts.size} 楼 · $characters 字符",
            style = typography.label.copy(color = colors.inkMuted),
            maxLines = 1,
        )
        Spacer(Modifier.weight(1f))
        BasicText(
            text = "源码模式",
            style = typography.label.copy(color = colors.inkMuted),
            maxLines = 1,
        )
    }
}

/** Raw body with a line-number gutter, exactly the text the connector delivered. */
@Composable
internal fun ThreadSourceBody(post: ThreadPost, modifier: Modifier = Modifier) {
    val colors = ThreadTheme.colors
    val spacing = ThreadTheme.spacing
    val typography = ThreadTheme.typography
    val codeStyle = typography.meta.copy(fontFamily = FontFamily.Monospace)
    val lines = post.body.lines().ifEmpty { listOf("") }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(colors.surfaceSunken)
            .padding(vertical = spacing.s4)
            .testTag("thread-source-body-${post.id}"),
        horizontalArrangement = Arrangement.spacedBy(spacing.s8),
    ) {
        Column(
            modifier = Modifier
                .width(40.dp)
                .padding(end = spacing.s4)
                .testTag(SOURCE_GUTTER_TAG),
            horizontalAlignment = Alignment.End,
        ) {
            lines.forEachIndexed { index, _ ->
                BasicText(
                    text = (index + 1).toString(),
                    style = codeStyle.copy(color = colors.inkMuted),
                    maxLines = 1,
                )
            }
        }
        Column(Modifier.weight(1f)) {
            lines.forEach { line ->
                BasicText(
                    text = line.ifEmpty { " " },
                    style = codeStyle.copy(color = colors.ink),
                )
            }
        }
    }
}
