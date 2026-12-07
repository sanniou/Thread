package ai.saniou.thread.domain.source

import ai.saniou.thread.domain.paging.Page
import ai.saniou.thread.domain.paging.PageRequest

/**
 * 第三方商城（LD士多，`ldcstore.com` + `api2.ldspro.qzz.io`）。
 *
 * 商城是社区成员运营的独立站点，接口族是 `/api/shop` 路由族，与 Discourse、Tieba 的
 * API 没有重叠（参考客户端 `CFluxDo/lib/services/ld_store/ld_store_shop_service.dart:70-611`）。
 * 所以它必须显式开通才存在：来源的 `SourceCapabilities.supportsStore` 为 true、组合根
 * 注册了本连接器、并且 [probe] 在运行时确认过这个站点确实有商城。三条都成立才允许渲染
 * 任何商城入口 —— 一个点开就报错的商店按钮比没有按钮更糟。
 *
 * 商城用自己的鉴权（`Authorization: Bearer`，**不带**论坛 cookie 与 CSRF），而本接口只
 * 声明匿名可读的那部分：分类、商品列表、商品详情、商品的外部支付链接。下单/订单/优惠券
 * 需要商城自己的账号，不属于本接口。
 */
interface StoreConnector : SourceConnector {
    /**
     * 探测这个站点有没有商城。
     *
     * 只读一个匿名端点（`GET /api/shop/categories`）；成功即"有"。任何失败都必须区分
     * "站点说没有"（[StoreAvailability.Absent]）与"现在读不到"
     * （[StoreAvailability.Unknown]）—— 把后者当成"没有"会让一次网络抖动永久隐藏入口。
     */
    suspend fun probe(): Result<StoreAvailability>

    suspend fun categories(): Result<List<StoreCategory>>

    suspend fun products(
        categoryId: String?,
        search: String,
        sort: StoreSort,
        inStockOnly: Boolean,
        request: PageRequest,
    ): Result<Page<StoreProductSummary>>

    suspend fun product(productId: String): Result<StoreProductDetail>

    /**
     * 商品的站外支付链接（`GET /api/shop/products/{id}/external-link`）。
     *
     * 返回**未校验**的原文：校验必须发生在打开它的那一刻（[StorePaymentUrl.parse]），
     * 而不是读取它的时候，否则中途被替换的地址会漏过去。
     */
    suspend fun externalPaymentUrl(productId: String): Result<String>
}

/** 探测结果。 */
sealed interface StoreAvailability {
    /** 站点确实有商城。 */
    data object Available : StoreAvailability

    /** 站点回答"这里没有商城"（404 或明确的能力缺失）。 */
    data class Absent(val reason: String) : StoreAvailability

    /** 现在读不到（网络/维护中），不能据此判断有没有。 */
    data class Unknown(val reason: String) : StoreAvailability
}

/** 商城分类。 */
data class StoreCategory(
    val id: String,
    val name: String,
    val icon: String? = null,
    val productCount: Int? = null,
)

/**
 * 商品排序。
 *
 * [sortBy]/[sortOrder] 是两个真实的查询参数（参考客户端
 * `LdShopSort.defaults('updated_at','DESC')` 等），不是本地排序。
 */
enum class StoreSort(val sortBy: String, val sortOrder: String) {
    Default("updated_at", "DESC"),
    Newest("created_at", "DESC"),
    PriceAsc("final_price", "ASC"),
    PriceDesc("final_price", "DESC"),
    Sales("sold_count", "DESC"),
}

/**
 * 商城里的一个商品。
 *
 * 价格保持字符串原文：`final_price` 是站点自己的积分，值多少钱只有站点知道，客户端换算
 * 成货币会凭空发明一个汇率。计数可空 —— 服务端没报告就是没报告。
 */
data class StoreProductSummary(
    val id: String,
    val name: String,
    val description: String = "",
    val price: String? = null,
    val finalPrice: String? = null,
    val imageUrl: String? = null,
    val categoryId: String? = null,
    val categoryName: String? = null,
    val stock: Int? = null,
    val soldCount: Int? = null,
    val productType: String? = null,
    val sellerName: String? = null,
)

/** 商品详情：与广场行同形，另加服务端自己报告的"能不能买"。 */
data class StoreProductDetail(
    val summary: StoreProductSummary,
    /** 服务端明确说了才能显示购买入口；null 表示它没有报告。 */
    val canPurchase: Boolean? = null,
)

/**
 * 支付地址策略 —— 整个商城唯一"点错就丢钱"的地方。
 *
 * 规则是硬编码的、可穷举测试的，逐字来自参考客户端
 * `LdShopService.trustedPaymentUri`（`CFluxDo/lib/services/ld_store/ld_store_shop_service.dart:79-92`）：
 * scheme 必须是 `https`，host 必须**恰好**是 `credit.linux.do`，端口必须缺省或 443，
 * 不允许 userinfo。
 *
 * 为什么是精确相等而不是后缀匹配：`credit.linux.do.evil.com` 与
 * `evil-credit.linux.do` 都以后者结尾，但都不是那个主机。为什么拒绝 `@`：URL 里的
 * userinfo 是最容易骗过眼睛的部分，`https://credit.linux.do@evil.com/` 的真实主机是
 * `evil.com`。
 */
object StorePaymentUrl {
    /** 唯一允许的支付主机。 */
    const val HOST: String = "credit.linux.do"

    /**
     * 校验 [raw]；不合法返回 null。
     *
     * 返回 null 的调用方**必须什么都不打开**，并把原因告诉用户 —— 静默失败会让人以为
     * 支付页正在加载。
     */
    fun parse(raw: String?): String? {
        val text = raw?.trim().orEmpty()
        if (text.isEmpty()) return null
        // 只接受 ASCII 的 `https://`：unicode 同形字符（西里尔 `е` U+0435、`ѕ` U+0455）
        // 在不少字体里和 ASCII 一样，但主机名不同。先在最外层挡掉非 ASCII scheme。
        if (!text.startsWith("https://", ignoreCase = true)) return null
        val afterScheme = text.substring("https://".length)
        val authority = afterScheme
            .substringBefore('/')
            .substringBefore('?')
            .substringBefore('#')
        if (authority.isEmpty()) return null
        // userinfo 一律拒绝，不做"看起来像对"的解析。
        if (authority.contains('@')) return null
        val host = authority.substringBefore(':')
        val port = if (authority.contains(':')) authority.substringAfter(':') else ""
        if (port.isNotEmpty() && port != "443") return null
        if (host.isEmpty() || !host.all { it.code in 0x21..0x7E }) return null
        if (!host.equals(HOST, ignoreCase = true)) return null
        return text
    }

    /** `true` 表示这个地址可以交给系统浏览器。 */
    fun isTrusted(raw: String?): Boolean = parse(raw) != null
}
