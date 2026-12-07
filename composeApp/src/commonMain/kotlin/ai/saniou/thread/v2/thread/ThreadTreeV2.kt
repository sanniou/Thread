package ai.saniou.thread.v2.thread

import ai.saniou.coreui.v2.content.ThreadRichBodyV2
import ai.saniou.coreui.v2.primitives.ThreadButton
import ai.saniou.coreui.v2.primitives.ThreadButtonSize
import ai.saniou.coreui.v2.primitives.ThreadButtonVariant
import ai.saniou.coreui.v2.primitives.ThreadDivider
import ai.saniou.coreui.v2.primitives.ThreadSpinner
import ai.saniou.coreui.v2.primitives.ThreadTag
import ai.saniou.coreui.v2.theme.ThreadThemeV2
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

internal const val THREAD_TREE_TAG = "v2-thread-tree"

/**
 * 缩进停止加深的层级。
 *
 * 服务端的树可以任意深，但阅读列的宽度是有限的：超过 4 层后只保留同样的缩进并标一条
 * 「更深层级」，而不是把正文挤出屏幕。层级是页面按展开关系推导的展示层级，不是服务端
 * `depth`（那个值是相对请求的），所以只在这里使用。
 */
private const val MAX_TREE_INDENT = 4

/**
 * 树形话题视图（`/n/topic/...` 插件）。
 *
 * 根节点是无卡片的行：作者、楼层、时间、正文（[ThreadRichBodyV2]，剧透块照常可用），
 * 然后是本节点的展开/收起行。展开不会一次拉完整棵树：每个节点的子回复按不透明令牌
 * 分页读回，失败只影响该节点，兄弟节点保持已加载的行。
 *
 * 页面从不把 `childCount == null` 写成某个数字：null 只渲染不带数字的「展开」，0 是
 * 服务端确认的"没有子回复"，控件直接隐藏。
 */
@Composable
internal fun ThreadTreeV2(
    state: ThreadStateV2,
    listState: LazyListState,
    onEvent: (ThreadEventV2) -> Unit,
) {
    val spacing = ThreadThemeV2.spacing
    val tree = state.nestedTree
    val rows = remember(tree) { flattenTreeV2(tree) }
    val preferences = LocalNestedTreePreferencesV2.current
    // 默认展开: seed the first roots page once per topic. The set is local to the
    // composition so a reader who collapses a root is not re-expanded by the next
    // recomposition; a newly appended roots page can still seed its own new nodes.
    val seeded = remember(state.header?.topicId) { mutableSetOf<String>() }
    LaunchedEffect(tree.roots, preferences.defaultExpanded, preferences.autoLoadChildren) {
        if (!preferences.defaultExpanded) return@LaunchedEffect
        tree.roots.forEach { node ->
            if (node.childCount == 0) return@forEach
            if (!seeded.add(node.postId)) return@forEach
            if (!tree.isExpanded(node.postId)) {
                onEvent(
                    ThreadEventV2.ExpandNestedNode(
                        node.postId,
                        loadChildren = preferences.autoLoadChildren,
                    ),
                )
            }
        }
    }

    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize().testTag(THREAD_TREE_TAG),
        contentPadding = PaddingValues(bottom = spacing.s5),
    ) {
        item(key = "tree-title") {
            ReadingColumnV2(state = state) { ThreadTitleBlockV2(state = state) }
        }
        item(key = "tree-title-divider") { ThreadDivider() }
        if (tree.context != null || tree.contextLoading || tree.contextError != null) {
            item(key = "tree-ancestor-chain") {
                ReadingColumnV2(state = state) { AncestorChainV2(state = state, onEvent = onEvent) }
            }
        }
        items(rows, key = { it.key }) { row ->
            ReadingColumnV2(state = state) {
                when (row) {
                    is TreeRowV2.Node -> TreeNodeRowV2(
                        node = row.node,
                        level = row.level,
                        state = state,
                        onEvent = onEvent,
                    )

                    is TreeRowV2.UnloadedChildren -> TreeChildNoteV2(level = row.level) {
                        ThreadButton(
                            onClick = {
                                onEvent(
                                    ThreadEventV2.ExpandNestedNode(
                                        row.postId,
                                        loadChildren = true,
                                    ),
                                )
                            },
                            text = "读取回复",
                            variant = ThreadButtonVariant.Quiet,
                            size = ThreadButtonSize.Compact,
                        )
                    }

                    is TreeRowV2.LoadingChildren -> TreeChildNoteV2(level = row.level) {
                        ThreadSpinner(size = 14.dp)
                        Spacer(Modifier.width(spacing.s2))
                        Text(
                            text = "加载子回复…",
                            style = ThreadThemeV2.typography.meta,
                            color = ThreadThemeV2.colors.inkMuted,
                        )
                    }

                    is TreeRowV2.ChildrenFailure -> TreeChildNoteV2(level = row.level) {
                        Column(verticalArrangement = Arrangement.spacedBy(spacing.s1)) {
                            Text(
                                text = "子回复加载失败：${row.message}",
                                style = ThreadThemeV2.typography.meta,
                                color = ThreadThemeV2.colors.danger,
                            )
                            ThreadButton(
                                onClick = { onEvent(ThreadEventV2.RetryNestedChildren(row.postId)) },
                                text = "重试",
                                variant = ThreadButtonVariant.Quiet,
                                size = ThreadButtonSize.Compact,
                            )
                        }
                    }

                    is TreeRowV2.MoreChildren -> TreeChildNoteV2(level = row.level) {
                        ThreadButton(
                            onClick = { onEvent(ThreadEventV2.LoadMoreNestedChildren(row.postId)) },
                            text = "加载更多回复",
                            variant = ThreadButtonVariant.Quiet,
                            size = ThreadButtonSize.Compact,
                        )
                    }

                    is TreeRowV2.NoChildren -> TreeChildNoteV2(level = row.level) {
                        Text(
                            text = "暂无子回复",
                            style = ThreadThemeV2.typography.meta,
                            color = ThreadThemeV2.colors.inkMuted,
                        )
                    }
                }
            }
        }
        item(key = "tree-roots-footer") {
            ReadingColumnV2(state = state) { TreeRootsFooterV2(state = state, onEvent = onEvent) }
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Rows
// ---------------------------------------------------------------------------------------------

private sealed interface TreeRowV2 {
    val key: String

    data class Node(val node: NestedNodeV2, val level: Int) : TreeRowV2 {
        override val key: String get() = "tree-node-${node.postId}"
    }

    data class UnloadedChildren(val postId: String, val level: Int) : TreeRowV2 {
        override val key: String get() = "tree-unloaded-$postId"
    }

    data class LoadingChildren(val postId: String, val level: Int) : TreeRowV2 {
        override val key: String get() = "tree-loading-$postId"
    }

    data class ChildrenFailure(val postId: String, val message: String, val level: Int) : TreeRowV2 {
        override val key: String get() = "tree-failure-$postId"
    }

    data class MoreChildren(val postId: String, val level: Int) : TreeRowV2 {
        override val key: String get() = "tree-more-$postId"
    }

    data class NoChildren(val postId: String, val level: Int) : TreeRowV2 {
        override val key: String get() = "tree-empty-$postId"
    }
}

/**
 * 把展开关系压平成 LazyColumn 的行。
 *
 * 用已加载的子回复页递归；[visited] 防住服务端返回的环或重复行，环路不会再展开一次。
 * 未展开的节点不展开其 children 条目——即使条目还在缓存里，也不渲染。
 */
private fun flattenTreeV2(tree: NestedTreeStateV2): List<TreeRowV2> {
    val rows = mutableListOf<TreeRowV2>()
    val visited = mutableSetOf<String>()

    fun emit(nodes: List<NestedNodeV2>, level: Int) {
        nodes.forEach { node ->
            if (!visited.add(node.postId)) return@forEach
            rows += TreeRowV2.Node(node = node, level = level)
            if (!tree.isExpanded(node.postId)) return@forEach
            val entry = tree.childrenOf(node.postId)
            if (entry == null) {
                // Expanded but never requested (默认展开 + 自动加载关闭): the row is an
                // explicit request, not an endless spinner.
                rows += TreeRowV2.UnloadedChildren(node.postId, level + 1)
                return@forEach
            }
            emit(entry.nodes, level + 1)
            when {
                entry.loading -> rows += TreeRowV2.LoadingChildren(node.postId, level + 1)
                entry.error != null ->
                    rows += TreeRowV2.ChildrenFailure(node.postId, entry.error, level + 1)

                entry.nextToken != null -> rows += TreeRowV2.MoreChildren(node.postId, level + 1)
                entry.nodes.isEmpty() -> rows += TreeRowV2.NoChildren(node.postId, level + 1)
            }
        }
    }

    emit(tree.roots, 0)
    return rows
}

@Composable
private fun TreeNodeRowV2(
    node: NestedNodeV2,
    level: Int,
    state: ThreadStateV2,
    onEvent: (ThreadEventV2) -> Unit,
) {
    val colors = ThreadThemeV2.colors
    val spacing = ThreadThemeV2.spacing
    val typography = ThreadThemeV2.typography
    val preferences = LocalNestedTreePreferencesV2.current
    val expanded = state.nestedTree.isExpanded(node.postId)
    val cappedLevel = level.coerceAtMost(MAX_TREE_INDENT)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = spacing.s4 * cappedLevel, top = spacing.s4, bottom = spacing.s3),
        verticalArrangement = Arrangement.spacedBy(spacing.s2),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.s2),
        ) {
            Text(
                text = node.authorName,
                style = typography.label,
                color = colors.inkSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = "#${node.postNumber}",
                style = typography.numeric,
                color = colors.accent,
                maxLines = 1,
            )
            if (node.timeLabel.isNotBlank()) {
                Text("·", style = typography.meta, color = colors.inkMuted)
                Text(
                    text = node.timeLabel,
                    style = typography.meta,
                    color = colors.inkMuted,
                    maxLines = 1,
                )
            }
            // 缩进已经在第 4 层封顶；更深的层级必须说出来，而不是假装没有更深。
            if (level > MAX_TREE_INDENT) ThreadTag(text = "更深层级")
        }
        ThreadRichBodyV2(
            source = node.body,
            style = scaleReadingBodyStyleV2(
                typography.postBody,
                LocalThreadReadingV2.current.bodyScale,
            ),
            color = colors.ink,
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.s2),
        ) {
            // 祖先链只有服务端知道：一个节点在树里能看到的只是已展开的分支，所以按需请求，
            // 不在每次展开时都多打一次网络。根节点没有祖先，不出现该入口。
            if (node.parentPostNumber != null) {
                ThreadButton(
                    onClick = { onEvent(ThreadEventV2.OpenNestedContext(node.postNumber)) },
                    text = "祖先链",
                    variant = ThreadButtonVariant.Quiet,
                    size = ThreadButtonSize.Compact,
                )
            }
            when {
                // 服务端报告了数量才带数字；null 只给"展开"。
                node.childCount == null -> ThreadButton(
                    onClick = {
                        onEvent(
                            if (expanded) {
                                ThreadEventV2.CollapseNestedNode(node.postId)
                            } else {
                                ThreadEventV2.ExpandNestedNode(
                                    node.postId,
                                    loadChildren = preferences.autoLoadChildren,
                                )
                            },
                        )
                    },
                    text = if (expanded) "收起" else "展开",
                    variant = ThreadButtonVariant.Quiet,
                    size = ThreadButtonSize.Compact,
                )

                node.childCount > 0 -> ThreadButton(
                    onClick = {
                        onEvent(
                            if (expanded) {
                                ThreadEventV2.CollapseNestedNode(node.postId)
                            } else {
                                ThreadEventV2.ExpandNestedNode(
                                    node.postId,
                                    loadChildren = preferences.autoLoadChildren,
                                )
                            },
                        )
                    },
                    text = if (expanded) "收起" else "展开 ${node.childCount} 条",
                    variant = ThreadButtonVariant.Quiet,
                    size = ThreadButtonSize.Compact,
                )

                // childCount == 0 是服务端确认的"没有子回复"：不渲染一个点了只会空的控件。
                else -> Unit
            }
        }
    }
}

@Composable
private fun TreeChildNoteV2(level: Int, content: @Composable () -> Unit) {
    val spacing = ThreadThemeV2.spacing
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(
                start = spacing.s4 * level.coerceAtMost(MAX_TREE_INDENT),
                bottom = spacing.s3,
            ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        content()
    }
}
