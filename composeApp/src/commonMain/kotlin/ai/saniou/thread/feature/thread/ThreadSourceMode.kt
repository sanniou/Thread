package ai.saniou.thread.feature.thread

import ai.saniou.coreui.components.primitives.ThreadBadge
import ai.saniou.coreui.components.primitives.ThreadBadgeTone
import ai.saniou.coreui.components.primitives.ThreadDivider
import ai.saniou.coreui.components.primitives.ThreadDividerTone
import ai.saniou.coreui.components.primitives.ThreadIconButton
import ai.saniou.coreui.components.primitives.ThreadIconButtonSize
import ai.saniou.coreui.components.theme.ThreadTheme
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
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

private const val SOURCE_TAB_TAG = "thread-source-tab"
private const val SOURCE_ACTIVITY_TAG = "thread-source-activity"
private const val SOURCE_STATUS_TAG = "thread-source-status"
private const val SOURCE_GUTTER_TAG = "thread-source-gutter"

/**
 * VS Code-style desktop reading chrome (customization, not a new navigation model).
 *
 * The reference implementation is a whole editor skin (`vscode_theme.dart`,
 * `vscode_workbench_chrome.dart`, `vscode_post_source.dart`). Thread adopts the
 * parts that change how a *reader* reads a floor instead of duplicating a second
 * app: an editor tab naming the topic file, an activity strip with the real topic
 * actions, line-numbered raw bodies, and a status bar describing the stream.
 *
 * Every control dispatches an existing [ThreadEvent]; nothing here invents an
 * action that does not already have a production path.
 */
@Composable
internal fun ThreadSourceEditorTab(
    state: ThreadState,
    onEvent: (ThreadEvent) -> Unit,
) {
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
        horizontalArrangement = Arrangement.spacedBy(spacing.s2),
    ) {
        Row(
            modifier = Modifier
                .weight(1f)
                .padding(start = spacing.s5),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.s2),
        ) {
            ThreadBadge(text = "M", tone = ThreadBadgeTone.Accent)
            Text(
                text = "topic-${header?.topicId ?: "thread"}.md",
                style = typography.code,
                color = colors.ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = "只读 · 源码",
                style = typography.micro,
                color = colors.inkMuted,
                maxLines = 1,
            )
        }
        ThreadIconButton(
            contentDescription = "退出源码模式",
            onClick = { onEvent(ThreadEvent.ToggleSourceMode) },
            size = ThreadIconButtonSize.Compact,
        ) {
            Text("×", style = typography.label, color = colors.inkSecondary)
        }
    }
    ThreadDivider(tone = ThreadDividerTone.Hairline)
}

/** A narrow activity strip; each entry is an action the reading header also offers. */
@Composable
internal fun ThreadSourceActivityBar(
    state: ThreadState,
    onEvent: (ThreadEvent) -> Unit,
) {
    val colors = ThreadTheme.colors
    val spacing = ThreadTheme.spacing
    val typography = ThreadTheme.typography
    val op = state.posts.firstOrNull { it.kind == PostKind.Original }
    Column(
        modifier = Modifier
            .width(44.dp)
            .fillMaxHeight()
            .background(colors.surface)
            .testTag(SOURCE_ACTIVITY_TAG)
            .padding(vertical = spacing.s3),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(spacing.s1),
    ) {
        ThreadIconButton(
            contentDescription = "阅读模式",
            onClick = { onEvent(ThreadEvent.ToggleSourceMode) },
            size = ThreadIconButtonSize.Compact,
        ) {
            Text("≡", style = typography.label, color = colors.inkSecondary)
        }
        if (state.dialect.supportsJump) {
            ThreadIconButton(
                contentDescription = "跳转楼层",
                onClick = { onEvent(ThreadEvent.OpenJumpDialog) },
                size = ThreadIconButtonSize.Compact,
            ) {
                Text("⇥", style = typography.label, color = colors.inkSecondary)
            }
        }
        if (state.firstUnreadPostId != null) {
            ThreadIconButton(
                contentDescription = "跳到首条未读",
                onClick = { onEvent(ThreadEvent.JumpToFirstUnread) },
                size = ThreadIconButtonSize.Compact,
            ) {
                Text("◉", style = typography.label, color = colors.inkSecondary)
            }
        }
        if (op != null) {
            ThreadIconButton(
                contentDescription = if (op.saved) "取消收藏" else "收藏原帖",
                onClick = { onEvent(ThreadEvent.ToggleSaved(op.id)) },
                selected = op.saved,
                size = ThreadIconButtonSize.Compact,
            ) {
                Text(if (op.saved) "★" else "☆", style = typography.label)
            }
        }
    }
}

/** Editor status bar: the facts the reader can verify, not a decorative footer. */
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
            .padding(horizontal = spacing.s5)
            .testTag(SOURCE_STATUS_TAG),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.s3),
    ) {
        Text(
            text = state.header?.sourceName ?: "thread",
            style = typography.micro,
            color = colors.inkMuted,
            maxLines = 1,
        )
        Text(
            text = "${state.posts.size} 楼 · $characters 字符",
            style = typography.micro,
            color = colors.inkMuted,
            maxLines = 1,
        )
        Spacer(Modifier.weight(1f))
        Text(
            text = "Markdown · 源码模式",
            style = typography.micro,
            color = colors.inkMuted,
            maxLines = 1,
        )
    }
}

/**
 * Raw body with a line-number gutter, exactly the text the connector delivered.
 * The gutter is its own per-line column so wrapped lines never renumber the next
 * paragraph, which is the only way line numbers stay truthful.
 */
@Composable
internal fun ThreadSourceBody(post: ThreadPost) {
    val colors = ThreadTheme.colors
    val spacing = ThreadTheme.spacing
    val typography = ThreadTheme.typography
    val lines = post.body.lines().ifEmpty { listOf("") }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(colors.surfaceSunken)
            .padding(vertical = spacing.s2)
            .testTag("thread-source-body-${post.id}"),
        horizontalArrangement = Arrangement.spacedBy(spacing.s3),
    ) {
        Column(
            modifier = Modifier
                .width(40.dp)
                .padding(end = spacing.s1)
                .testTag(SOURCE_GUTTER_TAG),
            horizontalAlignment = Alignment.End,
        ) {
            lines.forEachIndexed { index, _ ->
                Text(
                    text = (index + 1).toString(),
                    style = typography.code,
                    color = colors.inkMuted,
                    maxLines = 1,
                )
            }
        }
        Column(Modifier.weight(1f)) {
            lines.forEach { line ->
                Text(
                    text = line.ifEmpty { " " },
                    style = typography.code,
                    color = colors.ink,
                    softWrap = true,
                )
            }
        }
    }
}
