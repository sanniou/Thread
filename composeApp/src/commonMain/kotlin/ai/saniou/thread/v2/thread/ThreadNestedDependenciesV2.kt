package ai.saniou.thread.v2.thread

import ai.saniou.thread.domain.paging.PageToken

/**
 * 树形视图与话题内搜索的窄端口。
 *
 * 这两个能力都来自可选插件（`/n/topic/...` 与 `search.json?...topic:N`），与阅读/写作路径
 * 无关，所以接线单独成文件：`DomainThreadNestedDependenciesV2` 实现它，
 * [ThreadDependenciesV2] 只把端口作为委托暴露给页面。未接入的来源保留
 * [Unsupported]：每个方法都诚实失败，绝不返回空页冒充"没有内容"。
 */
interface ThreadNestedDependenciesV2 {
    suspend fun loadNestedRoots(
        topicId: String,
        sort: String,
        token: PageToken? = null,
    ): Result<NestedRootsPageV2> = Result.failure(
        UnsupportedOperationException("该来源未接入嵌套视图"),
    )

    suspend fun loadNestedChildren(
        topicId: String,
        postNumber: Long,
        depth: Int,
        sort: String,
        token: PageToken? = null,
    ): Result<NestedChildrenPageV2> = Result.failure(
        UnsupportedOperationException("该来源未接入嵌套视图"),
    )

    /**
     * 从 [postNumber] 进入时的祖先链。
     *
     * 单独一个请求是因为树里只渲染已展开的分支：一个深楼层的完整来路只有服务端知道，
     * 客户端不能凭已加载的节点拼一个"看起来完整"的链。
     */
    suspend fun loadNestedContext(
        topicId: String,
        postNumber: Long,
        sort: String,
    ): Result<NestedContextPageV2> = Result.failure(
        UnsupportedOperationException("该来源未接入嵌套视图"),
    )

    suspend fun searchInTopic(
        topicId: String,
        term: String,
        token: PageToken? = null,
    ): Result<TopicSearchPageV2> = Result.failure(
        UnsupportedOperationException("该来源未接入话题内搜索"),
    )

    companion object {
        /** 未注册任何插件连接器时的端口；每一项都是诚实的失败。 */
        val Unsupported: ThreadNestedDependenciesV2 = object : ThreadNestedDependenciesV2 {}
    }
}