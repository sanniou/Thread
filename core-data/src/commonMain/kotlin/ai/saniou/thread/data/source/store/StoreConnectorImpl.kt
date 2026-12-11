package ai.saniou.thread.data.source.store

import ai.saniou.thread.data.paging.NumberedPageTokens
import ai.saniou.thread.data.paging.PagingFamily
import ai.saniou.thread.data.paging.PagingSurfaces
import ai.saniou.thread.domain.paging.pagingQueryFingerprint
import ai.saniou.thread.domain.model.source.SourceType
import ai.saniou.thread.domain.paging.Page
import ai.saniou.thread.domain.paging.PageRequest
import ai.saniou.thread.domain.source.StoreAvailability
import ai.saniou.thread.domain.source.StoreCategory
import ai.saniou.thread.domain.source.StoreConnector
import ai.saniou.thread.domain.source.StoreProductDetail
import ai.saniou.thread.domain.source.StoreProductSummary
import ai.saniou.thread.domain.source.StoreSort
import ai.saniou.thread.network.HttpStatusException
import ai.saniou.thread.network.SaniouResult
import kotlinx.coroutines.CancellationException

/**
 * 商城失败：把服务端的 `error.message` 原样带出来。
 *
 * [status] 是 HTTP 状态码（0 表示没有响应），[code] 是服务端的业务码
 * （`UNSUPPORTED_PRODUCT_TYPE`、`NOT_FOUND` 等）。[isMaintenance] 是 503 ——
 * 参考客户端用它显示"维护中"而不是"出错了"。
 */
class StoreException(
    message: String,
    val status: Int = 0,
    val code: String? = null,
) : RuntimeException(message) {
    val isMaintenance: Boolean get() = status == 503
}

/**
 * 商城适配器（匿名可读部分）。
 *
 * 三条线上实测出来的硬约束（2026-12-07，本机对 `api2.ldspro.qzz.io`）：
 * 1. 匿名可读的分类/商品/详情返回 200；订单与优惠券返回 401。
 * 2. `external-link` 对没有外链的商品返回 **200 + `success:false`**，所以解包必须看
 *    `success` 而不是只看状态码 —— 只看状态码会把失败报成成功，而这正好是支付入口。
 * 3. 字段 snake_case，商品 id 数字与 UUID 混用。
 */
class StoreConnectorImpl(
    private val api: StoreApi,
    override val sourceId: String,
    sourceType: SourceType = SourceType.DISCOURSE,
) : StoreConnector {

    private val pagingFamily = PagingFamily.of(sourceId, sourceType)

    override suspend fun probe(): Result<StoreAvailability> = storeCall {
        when (val response = api.categories().toResponse()) {
            is StoreResponse.Success -> StoreAvailability.Available
            is StoreResponse.Failure -> when (response.status) {
                // 404/403 = 这个站点没有商城（或对匿名用户不可见）。其余都是"现在读不到"，
                // 不能据此永久隐藏入口。
                404, 403 -> StoreAvailability.Absent(response.message)
                503 -> StoreAvailability.Unknown("商城维护中")
                in 400..499 -> StoreAvailability.Absent(response.message)
                else -> StoreAvailability.Unknown(response.message)
            }
        }
    }

    override suspend fun categories(): Result<List<StoreCategory>> = storeCall {
        api.categories().toResponse().dataOrThrow().categories.map { dto ->
            StoreCategory(
                id = dto.id?.toString().orEmpty(),
                name = dto.name,
                icon = dto.icon?.takeIf { it.isNotBlank() },
                productCount = dto.productCount,
            )
        }
    }

    override suspend fun products(
        categoryId: String?,
        search: String,
        sort: StoreSort,
        inStockOnly: Boolean,
        request: PageRequest,
    ): Result<Page<StoreProductSummary>> = storeCall {
        val term = search.trim()
        val tokens = NumberedPageTokens(
            pagingFamily,
            PagingSurfaces.STORE,
            pagingQueryFingerprint(
                request,
                "category" to categoryId,
                "keyword" to term,
                "sort" to sort.name,
                "inStock" to inStockOnly,
            ),
        )
        val page = tokens.nativePageOf(request)
        val payload = api.products(
            page = page,
            pageSize = tokens.pageSize,
            categoryId = categoryId?.takeIf { it.isNotBlank() },
            search = term.ifEmpty { null },
            sortBy = sort.sortBy,
            sortOrder = sort.sortOrder,
            inStock = true.takeIf { inStockOnly },
        ).toResponse().dataOrThrow()
        val items = payload.products.mapNotNull { it.toSummary() }
        val total = payload.pagination?.total
        val hasMore = if (total != null) {
            page * tokens.pageSize < total
        } else {
            items.size >= tokens.pageSize
        }
        tokens.page(items, page, hasMore, totalItems = total?.toLong())
    }

    override suspend fun product(productId: String): Result<StoreProductDetail> = storeCall {
        val id = productId.trim()
        require(id.isNotEmpty()) { "商品 id 不能为空" }
        val dto = api.product(id).toResponse().dataOrThrow().product
            ?: throw StoreException("商品不存在或已下架", status = 404)
        val summary = dto.toSummary()
            ?: throw StoreException("商品不存在或已下架", status = 404)
        StoreProductDetail(summary = summary, canPurchase = dto.canPurchase)
    }

    override suspend fun externalPaymentUrl(productId: String): Result<String> = storeCall {
        val id = productId.trim()
        require(id.isNotEmpty()) { "商品 id 不能为空" }
        val payload = api.externalLink(id).toResponse().dataOrThrow()
        // 走到这里说明服务端认为有链接（`success != false`）；两个字段都空仍然要报错，
        // 不能返回空串让调用方以为拿到了地址。
        payload.paymentLink?.takeIf { it.isNotBlank() }
            ?: payload.url?.takeIf { it.isNotBlank() }
            ?: throw StoreException("该商品没有外部支付链接", status = 200)
    }

    private fun StoreProductDto.toSummary(): StoreProductSummary? {
        val productId = id.trim().takeIf { it.isNotEmpty() } ?: return null
        return StoreProductSummary(
            id = productId,
            name = name.trim().ifEmpty { productId },
            description = description.trim(),
            price = price?.trim()?.takeIf { it.isNotEmpty() },
            finalPrice = finalPrice?.trim()?.takeIf { it.isNotEmpty() },
            imageUrl = imageUrl?.trim()?.takeIf { it.isNotEmpty() },
            categoryId = categoryId?.trim()?.takeIf { it.isNotEmpty() },
            categoryName = categoryName?.trim()?.takeIf { it.isNotEmpty() },
            stock = stock,
            soldCount = soldCount,
            productType = productType?.trim()?.takeIf { it.isNotEmpty() },
            sellerName = sellerName?.trim()?.takeIf { it.isNotEmpty() },
        )
    }

    private fun <T> StoreResponse<T>.dataOrThrow(): T = when (this) {
        is StoreResponse.Success -> data
            ?: throw StoreException("商城返回了空数据", status = 200)

        is StoreResponse.Failure -> throw StoreException(
            message = message,
            status = status,
            code = code,
        )
    }
}

/** 一次商城读的结果：成功带 `data`，失败带状态码、业务码与服务端原文。 */
sealed interface StoreResponse<out T> {
    data class Success<T>(val data: T?) : StoreResponse<T>

    data class Failure(
        val message: String,
        val status: Int,
        val code: String? = null,
    ) : StoreResponse<Nothing>
}

/**
 * 把 Ktorfit 的 `SaniouResult<StoreEnvelope<T>>` 解成 [StoreResponse]。
 *
 * 这是"2xx 也可能是业务失败"唯一被处理的地方：`SaniouResult.Success` 只说明 HTTP
 * 成功，还要看包络里的 `success`。`success == false` 时错误文案优先
 * `error.message`，其次顶层 `message`，都取不到才用兜底文案。
 */
internal fun <T> SaniouResult<StoreEnvelope<T>>.toResponse(
    fallback: String = "商城返回了业务失败",
): StoreResponse<T> = when (this) {
    is SaniouResult.Success -> {
        val envelope = data
        if (envelope.success == false) {
            StoreResponse.Failure(
                message = envelope.error?.message?.takeIf { it.isNotBlank() }
                    ?: envelope.message?.takeIf { it.isNotBlank() }
                    ?: fallback,
                status = envelope.error?.status ?: 200,
                code = envelope.error?.code ?: envelope.code,
            )
        } else {
            StoreResponse.Success(envelope.data)
        }
    }

    is SaniouResult.Error -> {
        val http = ex as? HttpStatusException
        if (http == null) {
            return StoreResponse.Failure(
                message = ex.message?.takeIf { it.isNotBlank() } ?: fallback,
                status = 0,
            )
        }
        // Never fall back to `HttpStatusException.message`: it embeds the response body,
        // so a Cloudflare interstitial would be shown to the reader as the error text.
        // Only a parsed `message` from a JSON envelope is human-readable.
        StoreResponse.Failure(
            message = storeMessageFromBody(http.responseBody)
                ?: "商城请求失败（HTTP ${http.statusCode}）",
            status = http.statusCode,
        )
    }
}

private suspend fun <T> storeCall(block: suspend () -> T): Result<T> = try {
    Result.success(block())
} catch (cancellation: CancellationException) {
    throw cancellation
} catch (error: Throwable) {
    Result.failure(error)
}
