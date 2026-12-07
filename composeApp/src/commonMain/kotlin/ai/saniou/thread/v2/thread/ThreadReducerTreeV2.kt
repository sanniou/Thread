package ai.saniou.thread.v2.thread

/**
 * 平铺 / 树形 阅读模式与嵌套话题的 reducer。
 *
 * 两条硬规则贯穿全部转移：
 * 1. 树形状态只对 `dialect.supportsNestedTree` 的来源生效；其他来源的事件是空操作，
 *    不会出现"控件不渲染但状态被改"的假开关。
 * 2. 每次翻页只传 [PageToken]，reducer 从不解析、递增或比较令牌；页面级错误不会
 *    覆盖已加载的行，单个节点的失败只写回该节点。
 */
object ThreadReducerTreeV2 {

    fun reduce(state: ThreadStateV2, event: ThreadEventV2): ThreadReductionV2 = when (event) {
        is ThreadEventV2.SetViewMode -> setViewMode(state, event.mode)
        ThreadEventV2.LoadMoreNestedRoots -> loadMoreRoots(state)
        ThreadEventV2.RetryNestedRoots -> retryRoots(state)
        is ThreadEventV2.NestedRootsLoaded -> onRootsLoaded(state, event)
        is ThreadEventV2.NestedRootsFailed -> onRootsFailed(state, event)
        is ThreadEventV2.ExpandNestedNode -> expand(state, event.postId, event.loadChildren)
        is ThreadEventV2.CollapseNestedNode -> collapse(state, event.postId)
        is ThreadEventV2.LoadMoreNestedChildren -> loadMoreChildren(state, event.postId)
        is ThreadEventV2.RetryNestedChildren -> retryChildren(state, event.postId)
        is ThreadEventV2.NestedChildrenLoaded -> onChildrenLoaded(state, event)
        is ThreadEventV2.NestedChildrenFailed -> onChildrenFailed(state, event)
        is ThreadEventV2.OpenNestedContext -> openContext(state, event.postNumber)
        is ThreadEventV2.NestedContextLoaded -> onContextLoaded(state, event)
        is ThreadEventV2.NestedContextFailed -> onContextFailed(state, event)
        ThreadEventV2.DismissNestedContext -> dismissContext(state)
        else -> state.reduction()
    }

    // ---------------------------------------------------------------------------------------------
    // 模式切换
    // ---------------------------------------------------------------------------------------------

    private fun setViewMode(state: ThreadStateV2, mode: ThreadViewModeV2): ThreadReductionV2 {
        if (!state.dialect.supportsNestedTree) return state.reduction()
        if (state.viewMode == mode) return state.reduction()
        val topicId = state.header?.topicId ?: return state.reduction()
        return when (mode) {
            ThreadViewModeV2.Tree -> {
                // 平铺的续页令牌/边界在树形里没有意义；继续翻平铺页会从树形看板上无端发出
                // 请求，所以先清空，再只请求根节点。
                val tree = state.nestedTree.copy(
                    loading = true,
                    error = null,
                    expanded = emptySet(),
                    children = emptyMap(),
                    context = null,
                    contextPostNumber = null,
                    contextLoading = false,
                    contextError = null,
                )
                val next = state.copy(
                    viewMode = ThreadViewModeV2.Tree,
                    nextToken = null,
                    previousToken = null,
                    hasNext = false,
                    hasPrevious = false,
                    loadingPage = null,
                    pageErrors = emptyList(),
                    windowError = null,
                    nestedTree = tree,
                )
                next.reduction(
                    ThreadEffectV2.LoadNestedRoots(
                        topicId = topicId,
                        sort = tree.sort,
                        token = null,
                        append = false,
                    ),
                )
            }

            ThreadViewModeV2.Flat -> {
                // 切回平铺是一次正常的第一页请求：树形的根不能当成楼层流继续用。
                val next = state.copy(
                    viewMode = ThreadViewModeV2.Flat,
                    phase = if (state.posts.isEmpty()) ThreadPhaseV2.Loading else ThreadPhaseV2.Ready,
                    loadingPage = ThreadPageLoadV2.Refresh,
                    nestedTree = state.nestedTree.copy(
                        loading = false,
                        context = null,
                        contextPostNumber = null,
                        contextLoading = false,
                        contextError = null,
                    ),
                )
                next.reduction(
                    ThreadEffectV2.CancelNestedLoads,
                    ThreadEffectV2.LoadPage(next.request(), ThreadPageLoadV2.Refresh),
                )
            }
        }
    }

    // ---------------------------------------------------------------------------------------------
    // 根节点
    // ---------------------------------------------------------------------------------------------

    private fun loadMoreRoots(state: ThreadStateV2): ThreadReductionV2 {
        if (!treeEnabled(state)) return state.reduction()
        val tree = state.nestedTree
        if (tree.loading) return state.reduction()
        val token = tree.nextToken ?: return state.reduction()
        val topicId = state.header?.topicId ?: return state.reduction()
        val next = state.copy(nestedTree = tree.copy(loading = true, error = null))
        return next.reduction(
            ThreadEffectV2.LoadNestedRoots(topicId, tree.sort, token = token, append = true),
        )
    }

    /**
     * Retry after a failed roots request.
     *
     * A failed continuation keeps [NestedTreeStateV2.nextToken] (nothing was consumed), so
     * the retry asks for that page again. A failed first page has no token and re-reads the
     * roots from the start.
     */
    private fun retryRoots(state: ThreadStateV2): ThreadReductionV2 {
        if (!treeEnabled(state)) return state.reduction()
        val tree = state.nestedTree
        if (tree.loading) return state.reduction()
        val topicId = state.header?.topicId ?: return state.reduction()
        val token = tree.nextToken
        val append = token != null && tree.roots.isNotEmpty()
        val next = state.copy(nestedTree = tree.copy(loading = true, error = null))
        return next.reduction(
            ThreadEffectV2.LoadNestedRoots(topicId, tree.sort, token = token, append = append),
        )
    }

    private fun onRootsLoaded(
        state: ThreadStateV2,
        event: ThreadEventV2.NestedRootsLoaded,
    ): ThreadReductionV2 {
        if (state.viewMode != ThreadViewModeV2.Tree) return state.reduction()
        val tree = state.nestedTree
        val roots = if (event.append) mergeNodes(tree.roots, event.page.roots) else event.page.roots
        return state.copy(
            nestedTree = tree.copy(
                roots = roots,
                nextToken = event.page.nextToken,
                loading = false,
                error = null,
            ),
        ).reduction()
    }

    private fun onRootsFailed(
        state: ThreadStateV2,
        event: ThreadEventV2.NestedRootsFailed,
    ): ThreadReductionV2 {
        if (state.viewMode != ThreadViewModeV2.Tree) return state.reduction()
        return state.copy(
            nestedTree = state.nestedTree.copy(
                loading = false,
                error = event.message.takeIf(String::isNotBlank) ?: "根节点加载失败",
            ),
        ).reduction()
    }

    // ---------------------------------------------------------------------------------------------
    // 子回复
    // ---------------------------------------------------------------------------------------------

    /**
     * Expand one node and ask for its first children page.
     *
     * `depth = 1` is the plugin's own depth for one level down. `childCount == 0` is a verified
     * "no children" answer, so no request is issued; a `null` child count is unknown and still
     * expands (the server may have children it did not count).
     */
    private fun expand(
        state: ThreadStateV2,
        postId: String,
        loadChildren: Boolean,
    ): ThreadReductionV2 {
        if (!treeEnabled(state)) return state.reduction()
        val tree = state.nestedTree
        val node = tree.node(postId) ?: return state.reduction()
        // `childCount == 0` is a verified "no children" answer; never expand into nothing.
        if (node.childCount == 0) return state.reduction()
        val current = tree.children[postId]
        if (current?.loading == true) return state.reduction()
        val alreadyExpanded = postId in tree.expanded
        if (!loadChildren) {
            // 默认展开 without auto-load: mark the node open, leave the page for the
            // explicit 「读取回复」 row. A second expand click is a no-op.
            if (alreadyExpanded) return state.reduction()
            return state.copy(
                nestedTree = tree.copy(expanded = tree.expanded + postId),
            ).reduction()
        }
        // Already expanded with a page (loaded or failed): the visible control is 收起.
        // With no entry yet this is the 「读取回复」 request, so loading still runs.
        if (alreadyExpanded && current != null) return state.reduction()
        val topicId = state.header?.topicId ?: return state.reduction()
        val entry = (current ?: NestedChildrenStateV2()).copy(loading = true, error = null)
        val next = state.copy(
            nestedTree = tree.copy(
                expanded = tree.expanded + postId,
                children = tree.children + (postId to entry),
            ),
        )
        return next.reduction(
            ThreadEffectV2.LoadNestedChildren(
                topicId = topicId,
                postId = postId,
                postNumber = node.postNumber,
                depth = 1,
                sort = tree.sort,
                token = null,
                append = false,
            ),
        )
    }

    /** Collapse drops the whole loaded subtree, including descendants expanded below it. */
    private fun collapse(state: ThreadStateV2, postId: String): ThreadReductionV2 {
        if (state.viewMode != ThreadViewModeV2.Tree) return state.reduction()
        val tree = state.nestedTree
        if (postId !in tree.expanded) return state.reduction()
        val dropped = loadedSubtree(tree, postId)
        return state.copy(
            nestedTree = tree.copy(
                expanded = tree.expanded - dropped - postId,
                children = tree.children - dropped - postId,
            ),
        ).reduction()
    }

    private fun loadMoreChildren(state: ThreadStateV2, postId: String): ThreadReductionV2 {
        if (!treeEnabled(state)) return state.reduction()
        val tree = state.nestedTree
        val entry = tree.children[postId] ?: return state.reduction()
        // A failed page is retried through the inline retry row, never by an implicit append.
        if (entry.loading || entry.error != null) return state.reduction()
        val token = entry.nextToken ?: return state.reduction()
        val node = tree.node(postId) ?: return state.reduction()
        val topicId = state.header?.topicId ?: return state.reduction()
        val next = state.copy(
            nestedTree = tree.copy(
                children = tree.children + (postId to entry.copy(loading = true)),
            ),
        )
        return next.reduction(
            ThreadEffectV2.LoadNestedChildren(
                topicId = topicId,
                postId = postId,
                postNumber = node.postNumber,
                depth = 1,
                sort = tree.sort,
                token = token,
                append = true,
            ),
        )
    }

    /**
     * Retry the page that failed for one node.
     *
     * A failure after loaded rows keeps them and re-asks the same continuation token; a failed
     * first page starts over. Only this node's entry changes.
     */
    private fun retryChildren(state: ThreadStateV2, postId: String): ThreadReductionV2 {
        if (!treeEnabled(state)) return state.reduction()
        val tree = state.nestedTree
        val entry = tree.children[postId] ?: return state.reduction()
        if (entry.loading || entry.error == null) return state.reduction()
        val node = tree.node(postId) ?: return state.reduction()
        val topicId = state.header?.topicId ?: return state.reduction()
        val append = entry.nodes.isNotEmpty() && entry.nextToken != null
        val next = state.copy(
            nestedTree = tree.copy(
                children = tree.children + (postId to entry.copy(loading = true, error = null)),
            ),
        )
        return next.reduction(
            ThreadEffectV2.LoadNestedChildren(
                topicId = topicId,
                postId = postId,
                postNumber = node.postNumber,
                depth = 1,
                sort = tree.sort,
                token = if (append) entry.nextToken else null,
                append = append,
            ),
        )
    }

    private fun onChildrenLoaded(
        state: ThreadStateV2,
        event: ThreadEventV2.NestedChildrenLoaded,
    ): ThreadReductionV2 {
        if (state.viewMode != ThreadViewModeV2.Tree) return state.reduction()
        val tree = state.nestedTree
        // Collapsed while the request was in flight: the subtree is gone, so the page is stale.
        if (event.postId !in tree.expanded) return state.reduction()
        val previous = tree.children[event.postId] ?: return state.reduction()
        val nodes = if (event.append) {
            mergeNodes(previous.nodes, event.page.nodes)
        } else {
            event.page.nodes
        }
        val entry = previous.copy(
            nodes = nodes,
            nextToken = event.page.nextToken,
            loading = false,
            error = null,
        )
        return state.copy(
            nestedTree = tree.copy(children = tree.children + (event.postId to entry)),
        ).reduction()
    }

    private fun onChildrenFailed(
        state: ThreadStateV2,
        event: ThreadEventV2.NestedChildrenFailed,
    ): ThreadReductionV2 {
        if (state.viewMode != ThreadViewModeV2.Tree) return state.reduction()
        val tree = state.nestedTree
        if (event.postId !in tree.expanded) return state.reduction()
        val previous = tree.children[event.postId] ?: return state.reduction()
        val entry = previous.copy(
            loading = false,
            error = event.message?.takeIf(String::isNotBlank) ?: "子回复加载失败",
        )
        return state.copy(
            nestedTree = tree.copy(children = tree.children + (event.postId to entry)),
        ).reduction()
    }

    // ---------------------------------------------------------------------------------------------
    // 祖先链
    // ---------------------------------------------------------------------------------------------

    private fun openContext(state: ThreadStateV2, postNumber: Long): ThreadReductionV2 {
        if (!treeEnabled(state) || postNumber <= 0) return state.reduction()
        val tree = state.nestedTree
        if (tree.contextLoading) return state.reduction()
        val topicId = state.header?.topicId ?: return state.reduction()
        return state.copy(
            nestedTree = tree.copy(
                contextLoading = true,
                contextError = null,
                contextPostNumber = postNumber,
            ),
        ).reduction(
            ThreadEffectV2.LoadNestedContext(topicId, postNumber, tree.sort),
        )
    }

    private fun onContextLoaded(
        state: ThreadStateV2,
        event: ThreadEventV2.NestedContextLoaded,
    ): ThreadReductionV2 {
        if (state.viewMode != ThreadViewModeV2.Tree) return state.reduction()
        // Dismissed while the request was in flight: the reader no longer wants this chain.
        if (!state.nestedTree.contextLoading) return state.reduction()
        val page = event.context
        return state.copy(
            nestedTree = state.nestedTree.copy(
                context = NestedContextV2(
                    ancestors = page.ancestors,
                    target = page.target,
                    ancestorsTruncated = page.ancestorsTruncated,
                ),
                contextLoading = false,
                contextError = null,
            ),
        ).reduction()
    }

    private fun onContextFailed(
        state: ThreadStateV2,
        event: ThreadEventV2.NestedContextFailed,
    ): ThreadReductionV2 {
        if (state.viewMode != ThreadViewModeV2.Tree) return state.reduction()
        if (!state.nestedTree.contextLoading) return state.reduction()
        return state.copy(
            nestedTree = state.nestedTree.copy(
                // The old chain described a different node; keeping it would attach one
                // floor's ancestry to another.
                context = null,
                contextLoading = false,
                contextError = event.message?.takeIf(String::isNotBlank) ?: "祖先链加载失败",
            ),
        ).reduction()
    }

    private fun dismissContext(state: ThreadStateV2): ThreadReductionV2 {
        return state.copy(
            nestedTree = state.nestedTree.copy(
                context = null,
                contextPostNumber = null,
                contextLoading = false,
                contextError = null,
            ),
        ).reduction()
    }

    // ---------------------------------------------------------------------------------------------
    // Helpers
    // ---------------------------------------------------------------------------------------------

    private fun treeEnabled(state: ThreadStateV2): Boolean =
        state.viewMode == ThreadViewModeV2.Tree && state.dialect.supportsNestedTree

    /** Loaded descendants of [rootId]; used to drop exactly the subtree on collapse. */
    private fun loadedSubtree(tree: NestedTreeStateV2, rootId: String): Set<String> {
        val dropped = mutableSetOf<String>()
        val queue = ArrayDeque<String>()
        queue.add(rootId)
        while (queue.isNotEmpty()) {
            val id = queue.removeFirst()
            tree.children[id]?.nodes.orEmpty().forEach { node ->
                if (dropped.add(node.postId)) queue.add(node.postId)
            }
        }
        return dropped
    }

    /**
     * Merge a page into the loaded rows by post id.
     *
     * A page boundary can repeat the last row when new replies arrive between two requests;
     * the repeated row updates the existing one instead of duplicating it.
     */
    private fun mergeNodes(
        existing: List<NestedNodeV2>,
        incoming: List<NestedNodeV2>,
    ): List<NestedNodeV2> {
        if (existing.isEmpty()) return incoming
        val byId = LinkedHashMap<String, NestedNodeV2>(existing.size + incoming.size)
        existing.forEach { byId[it.postId] = it }
        incoming.forEach { byId[it.postId] = it }
        return byId.values.toList()
    }
}