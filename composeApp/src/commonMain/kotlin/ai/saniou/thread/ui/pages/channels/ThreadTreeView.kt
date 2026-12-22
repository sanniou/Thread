package ai.saniou.thread.ui.pages.channels

import ai.saniou.coreui.design.primitives.ThreadButton
import ai.saniou.coreui.design.primitives.ThreadButtonSize
import ai.saniou.coreui.design.primitives.ThreadButtonVariant
import ai.saniou.coreui.design.primitives.ThreadSpinner
import ai.saniou.coreui.design.tokens.ThreadTheme
import ai.saniou.thread.feature.thread.LocalNestedTreePreferences
import ai.saniou.thread.feature.thread.NestedChildrenState
import ai.saniou.thread.feature.thread.NestedNode
import ai.saniou.thread.feature.thread.NestedTreeState
import ai.saniou.thread.feature.thread.ThreadEvent
import ai.saniou.thread.feature.thread.ThreadState
import ai.saniou.thread.ui.app.ThreadListAutoLoad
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
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import kotlinx.coroutines.delay
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

private const val MAX_TREE_INDENT = 4

private sealed interface TreeRow {
    val key: String

    data class Node(val node: NestedNode, val level: Int) : TreeRow {
        override val key: String get() = "tree-node-${node.postId}"
    }

    data class UnloadedChildren(val postId: String, val level: Int) : TreeRow {
        override val key: String get() = "tree-unloaded-$postId"
    }

    data class LoadingChildren(val postId: String, val level: Int) : TreeRow {
        override val key: String get() = "tree-loading-$postId"
    }

    data class ChildrenFailure(val postId: String, val message: String, val level: Int) : TreeRow {
        override val key: String get() = "tree-failure-$postId"
    }

    data class MoreChildren(
        val postId: String,
        val token: String,
        val level: Int,
    ) : TreeRow {
        override val key: String get() = "tree-more-$postId-$token"
    }

    data class NoChildren(val postId: String, val level: Int) : TreeRow {
        override val key: String get() = "tree-empty-$postId"
    }
}

/**
 * 树形话题视图（`/n/topic/...` 插件）。
 *
 * 根节点是无卡片的行：作者、楼层、时间、正文，然后是本节点的展开/收起行。展开不会一次
 * 拉完整棵树：每个节点的子回复按不透明令牌分页读回，失败只影响该节点，兄弟节点保持已
 * 加载的行。`childCount == null` 只渲染不带数字的「展开」；0 是服务端确认的"没有子回复"，
 * 控件直接隐藏。
 */
@Composable
internal fun ThreadTreeView(
    state: ThreadState,
    listState: LazyListState,
    onEvent: (ThreadEvent) -> Unit,
    onOpenProfile: ((String, String) -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val spacing = ThreadTheme.spacing
    val tree = state.nestedTree
    val rows = remember(tree) { flattenTree(tree) }
    val preferences = LocalNestedTreePreferences.current
    val seeded = remember(state.header?.topicId) { mutableSetOf<String>() }
    LaunchedEffect(tree.roots, preferences.defaultExpanded, preferences.autoLoadChildren) {
        if (!preferences.defaultExpanded) return@LaunchedEffect
        tree.roots.forEach { node ->
            if (node.childCount == 0) return@forEach
            if (!seeded.add(node.postId)) return@forEach
            if (!tree.isExpanded(node.postId)) {
                onEvent(
                    ThreadEvent.ExpandNestedNode(
                        node.postId,
                        loadChildren = preferences.autoLoadChildren,
                    ),
                )
            }
        }
    }

    ThreadListAutoLoad(
        listState = listState,
        enabled = tree.nextToken != null && !tree.loading && tree.error == null,
        loadKey = Triple(state.header?.topicId, tree.roots.size, tree.nextToken?.value),
        onLoad = { onEvent(ThreadEvent.LoadMoreNestedRoots) },
    )
    LazyColumn(
        state = listState,
        modifier = modifier.fillMaxSize().testTag(THREAD_TREE_TAG),
        contentPadding = PaddingValues(bottom = spacing.s24),
    ) {
        item(key = "tree-title") {
            ReaderTitleBlock(state = state, onEvent = onEvent, onOpenProfile = onOpenProfile)
        }
        if (tree.context != null || tree.contextLoading || tree.contextError != null) {
            item(key = "tree-ancestor-chain") {
                AncestorChain(state = state, onEvent = onEvent)
            }
        }
        items(rows, key = { it.key }) { row ->
            when (row) {
                is TreeRow.Node -> TreeNodeRow(
                    node = row.node,
                    level = row.level,
                    state = state,
                    onEvent = onEvent,
                )

                is TreeRow.UnloadedChildren -> TreeChildNote(level = row.level) {
                    ThreadButton(
                        onClick = {
                            onEvent(
                                ThreadEvent.ExpandNestedNode(
                                    row.postId,
                                    loadChildren = true,
                                ),
                            )
                        },
                        text = "读取回复",
                        variant = ThreadButtonVariant.Ghost,
                        size = ThreadButtonSize.Small,
                    )
                }

                is TreeRow.LoadingChildren -> TreeChildNote(level = row.level) {
                    ThreadSpinner(size = 14.dp)
                    Spacer(Modifier.width(spacing.s8))
                    BasicText(
                        text = "加载子回复…",
                        style = ThreadTheme.typography.meta.copy(
                            color = ThreadTheme.colors.inkMuted,
                        ),
                    )
                }

                is TreeRow.ChildrenFailure -> TreeChildNote(level = row.level) {
                    Column(verticalArrangement = Arrangement.spacedBy(spacing.s4)) {
                        BasicText(
                            text = "子回复加载失败：${row.message}",
                            style = ThreadTheme.typography.meta.copy(
                                color = ThreadTheme.colors.danger,
                            ),
                        )
                        ThreadButton(
                            onClick = { onEvent(ThreadEvent.RetryNestedChildren(row.postId)) },
                            text = "重试",
                            variant = ThreadButtonVariant.Ghost,
                            size = ThreadButtonSize.Small,
                        )
                    }
                }

                is TreeRow.MoreChildren -> {
                    LaunchedEffect(row.key) {
                        delay(160)
                        onEvent(ThreadEvent.LoadMoreNestedChildren(row.postId))
                    }
                    TreeChildNote(level = row.level) {
                        ThreadSpinner(size = 14.dp)
                        Spacer(Modifier.width(spacing.s8))
                        BasicText(
                            text = "正在加载更多回复…",
                            style = ThreadTheme.typography.meta.copy(
                                color = ThreadTheme.colors.inkMuted,
                            ),
                        )
                    }
                }

                is TreeRow.NoChildren -> TreeChildNote(level = row.level) {
                    BasicText(
                        text = "暂无子回复",
                        style = ThreadTheme.typography.meta.copy(
                            color = ThreadTheme.colors.inkMuted,
                        ),
                    )
                }
            }
        }
        item(key = "tree-roots-footer") {
            TreeRootsFooter(state = state, onEvent = onEvent)
        }
    }
}

private fun flattenTree(tree: NestedTreeState): List<TreeRow> {
    val rows = mutableListOf<TreeRow>()
    val visited = mutableSetOf<String>()

    fun emit(nodes: List<NestedNode>, level: Int) {
        nodes.forEach { node ->
            if (!visited.add(node.postId)) return@forEach
            rows += TreeRow.Node(node = node, level = level)
            if (!tree.isExpanded(node.postId)) return@forEach
            val entry = tree.childrenOf(node.postId)
            if (entry == null) {
                rows += TreeRow.UnloadedChildren(node.postId, level + 1)
                return@forEach
            }
            emit(entry.nodes, level + 1)
            when {
                entry.loading -> rows += TreeRow.LoadingChildren(node.postId, level + 1)
                entry.error != null ->
                    rows += TreeRow.ChildrenFailure(node.postId, entry.error, level + 1)

                entry.nextToken != null -> rows += TreeRow.MoreChildren(
                    postId = node.postId,
                    token = entry.nextToken.value,
                    level = level + 1,
                )
                entry.nodes.isEmpty() -> rows += TreeRow.NoChildren(node.postId, level + 1)
            }
        }
    }

    emit(tree.roots, 0)
    return rows
}

@Composable
private fun TreeNodeRow(
    node: NestedNode,
    level: Int,
    state: ThreadState,
    onEvent: (ThreadEvent) -> Unit,
) {
    val colors = ThreadTheme.colors
    val spacing = ThreadTheme.spacing
    val typography = ThreadTheme.typography
    val preferences = LocalNestedTreePreferences.current
    val expanded = state.nestedTree.isExpanded(node.postId)
    val cappedLevel = level.coerceAtMost(MAX_TREE_INDENT)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(
                start = spacing.s16 + spacing.s12 * cappedLevel,
                end = spacing.s16,
                top = spacing.s8,
                bottom = spacing.s8,
            ),
        verticalArrangement = Arrangement.spacedBy(spacing.s4),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.s8),
        ) {
            BasicText(
                text = node.authorName,
                style = typography.label.copy(color = colors.inkSecondary),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            BasicText(
                text = "#${node.postNumber}",
                style = typography.label.copy(color = colors.accent),
                maxLines = 1,
            )
            if (node.timeLabel.isNotBlank()) {
                BasicText(
                    text = node.timeLabel,
                    style = typography.meta.copy(color = colors.inkMuted),
                    maxLines = 1,
                )
            }
            if (level > MAX_TREE_INDENT) {
                ai.saniou.coreui.design.primitives.ThreadChip(
                    label = "更深层级",
                    variant = ai.saniou.coreui.design.primitives.ThreadChipVariant.Tag,
                )
            }
        }
        if (node.body.isNotBlank()) {
            ThreadRichBody(source = node.body, modifier = Modifier.fillMaxWidth())
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.s8),
        ) {
            if (node.parentPostNumber != null) {
                ThreadButton(
                    onClick = { onEvent(ThreadEvent.OpenNestedContext(node.postNumber)) },
                    text = "祖先链",
                    variant = ThreadButtonVariant.Ghost,
                    size = ThreadButtonSize.Small,
                )
            }
            when {
                node.childCount == null -> ThreadButton(
                    onClick = {
                        onEvent(
                            if (expanded) {
                                ThreadEvent.CollapseNestedNode(node.postId)
                            } else {
                                ThreadEvent.ExpandNestedNode(
                                    node.postId,
                                    loadChildren = preferences.autoLoadChildren,
                                )
                            },
                        )
                    },
                    text = if (expanded) "收起" else "展开",
                    variant = ThreadButtonVariant.Ghost,
                    size = ThreadButtonSize.Small,
                )

                node.childCount > 0 -> ThreadButton(
                    onClick = {
                        onEvent(
                            if (expanded) {
                                ThreadEvent.CollapseNestedNode(node.postId)
                            } else {
                                ThreadEvent.ExpandNestedNode(
                                    node.postId,
                                    loadChildren = preferences.autoLoadChildren,
                                )
                            },
                        )
                    },
                    text = if (expanded) "收起" else "展开 ${node.childCount} 条",
                    variant = ThreadButtonVariant.Ghost,
                    size = ThreadButtonSize.Small,
                )

                else -> Unit
            }
        }
    }
}

@Composable
private fun TreeChildNote(level: Int, content: @Composable () -> Unit) {
    val spacing = ThreadTheme.spacing
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(
                start = spacing.s16 + spacing.s12 * level.coerceAtMost(MAX_TREE_INDENT),
                end = spacing.s16,
                bottom = spacing.s8,
            ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        content()
    }
}

@Composable
private fun AncestorChain(state: ThreadState, onEvent: (ThreadEvent) -> Unit) {
    val colors = ThreadTheme.colors
    val spacing = ThreadTheme.spacing
    val typography = ThreadTheme.typography
    val tree = state.nestedTree
    val context = tree.context
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = spacing.s16, vertical = spacing.s12),
        verticalArrangement = Arrangement.spacedBy(spacing.s4),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BasicText(
                text = "祖先链",
                style = typography.label.copy(color = colors.inkSecondary),
            )
            Spacer(Modifier.weight(1f))
            ThreadButton(
                onClick = { onEvent(ThreadEvent.DismissNestedContext) },
                text = "收起",
                variant = ThreadButtonVariant.Ghost,
                size = ThreadButtonSize.Small,
            )
        }
        if (context?.ancestorsTruncated == true) {
            BasicText(
                text = "上方祖先未全部显示",
                style = typography.meta.copy(color = colors.warning),
            )
        }
        context?.ancestors?.forEach { ancestor -> AncestorRow(node = ancestor) }
        if (context != null) {
            BasicText(
                text = "目标楼层",
                style = typography.label.copy(color = colors.inkMuted),
            )
            AncestorRow(node = context.target)
        }
        if (tree.contextLoading) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.s8),
            ) {
                ThreadSpinner(size = 14.dp)
                BasicText(
                    text = "加载祖先链…",
                    style = typography.meta.copy(color = colors.inkMuted),
                )
            }
        }
        tree.contextError?.let { message ->
            ReaderBanner(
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
        verticalArrangement = Arrangement.spacedBy(spacing.s2),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(spacing.s8)) {
            BasicText(
                text = node.authorName,
                style = typography.meta.copy(color = colors.inkSecondary),
                maxLines = 1,
            )
            BasicText(
                text = "#${node.postNumber}",
                style = typography.label.copy(color = colors.accent),
                maxLines = 1,
            )
        }
        if (node.body.isNotBlank()) {
            ThreadRichBody(
                source = node.body,
                modifier = Modifier.fillMaxWidth(),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun TreeRootsFooter(state: ThreadState, onEvent: (ThreadEvent) -> Unit) {
    val colors = ThreadTheme.colors
    val spacing = ThreadTheme.spacing
    val typography = ThreadTheme.typography
    val tree = state.nestedTree
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = spacing.s16, vertical = spacing.s12),
        verticalArrangement = Arrangement.spacedBy(spacing.s8),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        tree.error?.let { message ->
            ReaderBanner(
                message = "树形回复加载失败：$message",
                actionLabel = "重试",
                onAction = { onEvent(ThreadEvent.RetryNestedRoots) },
            )
        }
        when {
            tree.loading -> Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.s8),
            ) {
                ThreadSpinner(size = 14.dp)
                BasicText(
                    text = "加载树形回复…",
                    style = typography.meta.copy(color = colors.inkMuted),
                )
            }

            tree.roots.isEmpty() && tree.error == null -> BasicText(
                text = "本主题还没有树形回复",
                style = typography.meta.copy(color = colors.inkMuted),
            )

            tree.nextToken != null -> Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.s8),
            ) {
                ThreadSpinner(size = 14.dp)
                BasicText(
                    text = "正在加载更多根回复…",
                    style = typography.meta.copy(color = colors.inkMuted),
                )
            }

            else -> BasicText(
                text = "没有更多根回复了",
                style = typography.meta.copy(color = colors.inkMuted),
            )
        }
    }
}
