package ai.saniou.thread.v2.thread

import ai.saniou.coreui.v2.content.ThreadRichBodyV2
import ai.saniou.coreui.v2.primitives.ThreadButton
import ai.saniou.coreui.v2.primitives.ThreadButtonSize
import ai.saniou.coreui.v2.primitives.ThreadButtonVariant
import ai.saniou.coreui.v2.primitives.ThreadSpinner
import ai.saniou.coreui.v2.theme.ThreadThemeV2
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
 * 单独成文件是为了让 [ThreadTreeV2] 只负责节点行；这里没有任何新状态：祖先链的截断标志
 * 与服务端消息都来自 [NestedTreeStateV2]，页脚只决定显示加载行、重试、还是下一个根令牌。
 */
// ---------------------------------------------------------------------------------------------
// Ancestor chain
// ---------------------------------------------------------------------------------------------

@Composable
internal fun AncestorChainV2(state: ThreadStateV2, onEvent: (ThreadEventV2) -> Unit) {
    val colors = ThreadThemeV2.colors
    val spacing = ThreadThemeV2.spacing
    val typography = ThreadThemeV2.typography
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
                onClick = { onEvent(ThreadEventV2.DismissNestedContext) },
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
            AncestorRowV2(node = ancestor)
        }
        if (context != null) {
            Text(
                text = "目标楼层",
                style = typography.micro,
                color = colors.inkMuted,
            )
            AncestorRowV2(node = context.target)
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
            ThreadBannerV2(
                message = "祖先链加载失败：$message",
                actionLabel = if (tree.contextPostNumber != null) "重试" else null,
                onAction = tree.contextPostNumber?.let { postNumber ->
                    { onEvent(ThreadEventV2.OpenNestedContext(postNumber)) }
                },
            )
        }
    }
}

@Composable
private fun AncestorRowV2(node: NestedNodeV2) {
    val colors = ThreadThemeV2.colors
    val spacing = ThreadThemeV2.spacing
    val typography = ThreadThemeV2.typography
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
        ThreadRichBodyV2(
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
internal fun TreeRootsFooterV2(state: ThreadStateV2, onEvent: (ThreadEventV2) -> Unit) {
    val colors = ThreadThemeV2.colors
    val spacing = ThreadThemeV2.spacing
    val typography = ThreadThemeV2.typography
    val tree = state.nestedTree

    Column(
        modifier = Modifier.fillMaxWidth().padding(vertical = spacing.s3),
        verticalArrangement = Arrangement.spacedBy(spacing.s2),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        tree.error?.let { message ->
            ThreadBannerV2(
                message = "树形回复加载失败：$message",
                actionLabel = "重试",
                onAction = { onEvent(ThreadEventV2.RetryNestedRoots) },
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
                onClick = { onEvent(ThreadEventV2.LoadMoreNestedRoots) },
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