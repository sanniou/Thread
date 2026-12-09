package ai.saniou.thread.feature.thread

import ai.saniou.coreui.components.content.ThreadRichBody
import ai.saniou.coreui.components.primitives.ThreadButton
import ai.saniou.coreui.components.primitives.ThreadButtonSize
import ai.saniou.coreui.components.primitives.ThreadButtonVariant
import ai.saniou.coreui.components.primitives.ThreadSpinner
import ai.saniou.coreui.components.theme.ThreadTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/**
 * 树形视图的祖先链与根分页页脚。
 *
 * 单独成文件是为了让 [ThreadTree] 只负责节点行；这里没有任何新状态：祖先链的截断标志
 * 与服务端消息都来自 [NestedTreeState]，页脚只决定显示加载行、重试、还是下一个根令牌。
 */
// ---------------------------------------------------------------------------------------------
// Ancestor chain
// ---------------------------------------------------------------------------------------------

@Composable
internal fun AncestorChain(state: ThreadState, onEvent: (ThreadEvent) -> Unit) {
    val colors = ThreadTheme.colors
    val spacing = ThreadTheme.spacing
    val typography = ThreadTheme.typography
    val tree = state.nestedTree
    val context = tree.context

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = spacing.s3),
        verticalArrangement = Arrangement.spacedBy(spacing.s2),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "祖先链",
                style = typography.label,
                color = colors.inkSecondary,
            )
            Spacer(Modifier.weight(1f))
            ThreadButton(
                onClick = { onEvent(ThreadEvent.DismissNestedContext) },
                text = "收起",
                variant = ThreadButtonVariant.Quiet,
                size = ThreadButtonSize.Compact,
            )
        }
        // 服务端主动截断时必须先说明，不能让一条缺头的链看起来像完整上下文。
        if (context?.ancestorsTruncated == true) {
            Text(
                text = "上方祖先未全部显示",
                style = typography.meta,
                color = colors.warn,
            )
        }
        context?.ancestors?.forEach { ancestor ->
            AncestorRow(node = ancestor)
        }
        if (context != null) {
            Text(
                text = "目标楼层",
                style = typography.micro,
                color = colors.inkMuted,
            )
            AncestorRow(node = context.target)
        }
        if (tree.contextLoading) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.s2),
            ) {
                ThreadSpinner(size = 14.dp)
                Text(
                    text = "加载祖先链…",
                    style = typography.meta,
                    color = colors.inkMuted,
                )
            }
        }
        tree.contextError?.let { message ->
            ThreadBanner(
                message = "祖先链加载失败：$message",
                actionLabel = if (tree.contextPostNumber != null) "重试" else null,
                onAction = tree.contextPostNumber?.let { postNumber ->
                    { onEvent(ThreadEvent.OpenNestedContext(postNumber)) }
                },
            )
        }
    }
}

@Composable
private fun AncestorRow(node: NestedNode) {
    val colors = ThreadTheme.colors
    val spacing = ThreadTheme.spacing
    val typography = ThreadTheme.typography
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(spacing.s1),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(spacing.s2)) {
            Text(
                text = node.authorName,
                style = typography.meta,
                color = colors.inkSecondary,
                maxLines = 1,
            )
            Text(
                text = "#${node.postNumber}",
                style = typography.numeric,
                color = colors.accent,
                maxLines = 1,
            )
        }
        ThreadRichBody(
            source = node.body,
            style = typography.meta,
            color = colors.ink,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

// ---------------------------------------------------------------------------------------------
// Root paging
// ---------------------------------------------------------------------------------------------

@Composable
internal fun TreeRootsFooter(state: ThreadState, onEvent: (ThreadEvent) -> Unit) {
    val colors = ThreadTheme.colors
    val spacing = ThreadTheme.spacing
    val typography = ThreadTheme.typography
    val tree = state.nestedTree

    Column(
        modifier = Modifier.fillMaxWidth().padding(vertical = spacing.s3),
        verticalArrangement = Arrangement.spacedBy(spacing.s2),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        tree.error?.let { message ->
            ThreadBanner(
                message = "树形回复加载失败：$message",
                actionLabel = "重试",
                onAction = { onEvent(ThreadEvent.RetryNestedRoots) },
            )
        }
        when {
            tree.loading -> Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.s2),
            ) {
                ThreadSpinner(size = 14.dp)
                Text(
                    text = "加载树形回复…",
                    style = typography.meta,
                    color = colors.inkMuted,
                )
            }

            tree.roots.isEmpty() && tree.error == null -> Text(
                text = "本主题还没有树形回复",
                style = typography.meta,
                color = colors.inkMuted,
            )

            tree.nextToken != null -> ThreadButton(
                onClick = { onEvent(ThreadEvent.LoadMoreNestedRoots) },
                text = "加载更多根回复",
                variant = ThreadButtonVariant.Quiet,
                size = ThreadButtonSize.Compact,
            )

            else -> Text(
                text = "没有更多根回复了",
                style = typography.meta,
                color = colors.inkMuted,
            )
        }
    }
}