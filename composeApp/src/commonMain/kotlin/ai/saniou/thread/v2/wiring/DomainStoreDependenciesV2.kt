package ai.saniou.thread.v2.wiring

import ai.saniou.thread.data.paging.ConnectorPageTokens
import ai.saniou.thread.data.paging.PagingFamily
import ai.saniou.thread.data.paging.PagingSurfaces
import ai.saniou.thread.domain.model.source.SourceType
import ai.saniou.thread.domain.paging.PageAnchor
import ai.saniou.thread.domain.paging.PageToken
import ai.saniou.thread.domain.repository.SourceRepository
import ai.saniou.thread.domain.source.ConnectorRegistry
import ai.saniou.thread.domain.source.StoreAvailability
import ai.saniou.thread.domain.source.StoreCategory
import ai.saniou.thread.domain.source.StoreConnector
import ai.saniou.thread.domain.source.StoreProductDetail
import ai.saniou.thread.domain.source.StoreSort
import ai.saniou.thread.v2.store.StoreDependenciesV2
import ai.saniou.thread.v2.store.StoreProductsPageV2
import ai.saniou.thread.v2.store.StoreUnsupportedExceptionV2
import ai.saniou.thread.v2.store.StoreUnsupportedReasonV2
import kotlinx.coroutines.CancellationException

/**
 * 商城的生产适配器：能力位 + 已注册连接器 + 分页令牌，三者都在这里。
 *
 * 页码换算只发生在本文件：`ConnectorPageTokens` 把不透明令牌解成 native 页码，页面拿到
 * 的是 `Page.next` 编出来的令牌，永远不知道是第几页。查询指纹把分类、关键词、排序与
 * 有货过滤绑进令牌，所以切换筛选后旧令牌会被判过期而不是继续下一页。
 *
 * 商城用的是**独立**的 HTTP 客户端（组合根为 linux.do 建的那一个），不带论坛 cookie
 * 与 CSRF；这里只是把连接器的 `Result` 原样转给页面，不改写服务端文案。
 */
class DomainStoreDependenciesV2(
    private val sourceRepository: SourceRepository,
    private val registry: ConnectorRegistry,
    private val onOpenInBrowser: (url: String) -> Unit = {},
) : StoreDependenciesV2 {

    override fun supported(sourceId: String): Boolean {
        if (sourceId.isBlank()) return false
        val source = sourceRepository.getSource(sourceId) ?: return false
        return source.capabilities.supportsStore && registry.store(sourceId) != null
    }

    override suspend fun probe(sourceId: String): StoreAvailability {
        val connector = connector(sourceId)
            ?: return StoreAvailability.Absent(StoreUnsupportedReasonV2)
        return storeCall { connector.probe().getOrThrow() }.getOrElse { error ->
            // 读失败不是"没有商城"的证据：入口不能因为一次超时永久消失。
            StoreAvailability.Unknown(error.reasonOr("读取商城状态失败"))
        }
    }

    override suspend fun categories(sourceId: String): Result<List<StoreCategory>> {
        val connector = connector(sourceId)
            ?: return Result.failure(StoreUnsupportedExceptionV2())
        return storeCall { connector.categories().getOrThrow() }
    }

    override suspend fun products(
        sourceId: String,
        categoryId: String?,
        search: String,
        sort: StoreSort,
        inStockOnly: Boolean,
        token: String?,
    ): Result<StoreProductsPageV2> {
        val connector = connector(sourceId)
            ?: return Result.failure(StoreUnsupportedExceptionV2())
        // 搜索词只在这里 trim 一次：带空格是另一个查询，也是另一个令牌指纹。
        val term = search.trim()
        return storeCall {
            val tokens = storeTokens(sourceId, categoryId, term, sort, inStockOnly)
            val anchor = token?.let { PageAnchor.After(PageToken(it)) } ?: PageAnchor.Start
            val page = connector.products(
                categoryId = categoryId?.takeIf { it.isNotBlank() },
                search = term,
                sort = sort,
                inStockOnly = inStockOnly,
                request = tokens.request(anchor),
            ).getOrThrow()
            StoreProductsPageV2(
                products = page.items,
                // 连接器已经判断过有没有下一页；这里只重新编码它的令牌，绝不自己发明一个。
                nextToken = page.next?.value,
                totalCount = page.totalItems,
            )
        }
    }

    override suspend fun product(
        sourceId: String,
        productId: String,
    ): Result<StoreProductDetail> {
        val connector = connector(sourceId)
            ?: return Result.failure(StoreUnsupportedExceptionV2())
        if (productId.isBlank()) {
            return Result.failure(IllegalArgumentException("商品 id 不能为空"))
        }
        return storeCall { connector.product(productId).getOrThrow() }
    }

    override suspend fun externalPaymentUrl(
        sourceId: String,
        productId: String,
    ): Result<String> {
        val connector = connector(sourceId)
            ?: return Result.failure(StoreUnsupportedExceptionV2())
        if (productId.isBlank()) {
            return Result.failure(IllegalArgumentException("商品 id 不能为空"))
        }
        // 原样返回未校验的地址：校验必须发生在打开它的那一刻（StorePaymentUrl.parse）。
        return storeCall { connector.externalPaymentUrl(productId).getOrThrow() }
    }

    override fun openInBrowser(url: String) = onOpenInBrowser(url)

    private fun connector(sourceId: String): StoreConnector? {
        if (!supported(sourceId)) return null
        return registry.store(sourceId)
    }

    private fun storeTokens(
        sourceId: String,
        categoryId: String?,
        search: String,
        sort: StoreSort,
        inStockOnly: Boolean,
    ): ConnectorPageTokens = ConnectorPageTokens(
        // 分页档案按家族查找；商城只挂在 Discourse 家族上（见 StoreEndpoints）。
        family = PagingFamily.of(sourceId, SourceType.DISCOURSE),
        surface = PagingSurfaces.STORE,
        query = buildString {
            append(sourceId)
            append('|')
            append(categoryId.orEmpty())
            append('|')
            append(search)
            append('|')
            append(sort.name)
            append('|')
            append(inStockOnly)
        },
    )
}

/** 把一次挂起读取折成 [Result]；取消照常抛出，其余异常成为失败。 */
private suspend fun <T> storeCall(block: suspend () -> T): Result<T> = try {
    Result.success(block())
} catch (cancelled: CancellationException) {
    throw cancelled
} catch (error: Throwable) {
    Result.failure(error)
}

private fun Throwable.reasonOr(fallback: String): String =
    message?.takeIf { it.isNotBlank() } ?: fallback
