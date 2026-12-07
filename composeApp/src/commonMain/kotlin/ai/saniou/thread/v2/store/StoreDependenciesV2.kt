package ai.saniou.thread.v2.store

import ai.saniou.thread.domain.source.StoreAvailability
import ai.saniou.thread.domain.source.StoreCategory
import ai.saniou.thread.domain.source.StoreProductDetail
import ai.saniou.thread.domain.source.StoreProductSummary
import ai.saniou.thread.domain.source.StoreSort

/**
 * 商城的窄端口。
 *
 * [supported] 同时检查能力位与已注册连接器（组合根只为 linux.do 注册），
 * [probe] 才是"这个站点现在真的有商城"的运行时答案。三条都成立入口才出现；
 * `Absent` 隐藏入口，`Unknown` 保留入口并允许重试（一次网络抖动不能永久隐藏商城）。
 *
 * 所有读取都返回连接器自己的错误文本，页面不重写服务端的话 —— 尤其是
 * `200 + success:false` 的业务失败（`externalPaymentUrl` 的常态）。
 */
interface StoreDependenciesV2 {
    /** 能力位 + 已注册连接器。纯检查，不发请求。 */
    fun supported(sourceId: String): Boolean

    /**
     * 探测商城是否存在。
     *
     * 任何内部错误都必须是 [StoreAvailability.Unknown]：读失败不是"没有商城"的证据。
     */
    suspend fun probe(sourceId: String): StoreAvailability

    suspend fun categories(sourceId: String): Result<List<StoreCategory>>

    /**
     * 读一页商品。[token] 为 null 表示第一页；非 null 是连接器返回的不透明令牌，
     * 页面只回传，不做页码算术。
     */
    suspend fun products(
        sourceId: String,
        categoryId: String?,
        search: String,
        sort: StoreSort,
        inStockOnly: Boolean,
        token: String?,
    ): Result<StoreProductsPageV2>

    suspend fun product(sourceId: String, productId: String): Result<StoreProductDetail>

    /** 未校验的支付地址原文；校验只在打开它的那一刻发生。 */
    suspend fun externalPaymentUrl(sourceId: String, productId: String): Result<String>

    /** 把**已校验**的地址交给系统浏览器。 */
    fun openInBrowser(url: String) = Unit

    /** 诚实空端口：入口永远不可用，每次读取都带原因失败。 */
    object Unavailable : StoreDependenciesV2 {
        override fun supported(sourceId: String): Boolean = false

        override suspend fun probe(sourceId: String): StoreAvailability =
            StoreAvailability.Absent("该来源没有商城")

        override suspend fun categories(sourceId: String): Result<List<StoreCategory>> =
            Result.failure(StoreUnsupportedExceptionV2())

        override suspend fun products(
            sourceId: String,
            categoryId: String?,
            search: String,
            sort: StoreSort,
            inStockOnly: Boolean,
            token: String?,
        ): Result<StoreProductsPageV2> = Result.failure(StoreUnsupportedExceptionV2())

        override suspend fun product(
            sourceId: String,
            productId: String,
        ): Result<StoreProductDetail> = Result.failure(StoreUnsupportedExceptionV2())

        override suspend fun externalPaymentUrl(
            sourceId: String,
            productId: String,
        ): Result<String> = Result.failure(StoreUnsupportedExceptionV2())
    }
}

/** 当前来源没有商城（能力位或连接器缺失）。 */
class StoreUnsupportedExceptionV2(
    message: String = "该来源没有商城",
) : IllegalStateException(message)

/** 一页商品：行 + 不透明续页令牌 + 服务端报告的总数。 */
data class StoreProductsPageV2(
    val products: List<StoreProductSummary>,
    val nextToken: String? = null,
    val totalCount: Long? = null,
)
