package ai.saniou.thread.feature.store

import ai.saniou.thread.domain.source.StoreProductSummary
import ai.saniou.thread.domain.source.StoreSort

/**
 * 商品价格的展示文本。
 *
 * 全部是服务端字符串的**原文**：`final_price` 是站点自己的积分，值多少钱只有站点
 * 知道，客户端解析成数字或换算货币都会凭空发明一个汇率。`null` 表示服务端没有报告，
 * 页面显示"价格未提供"而不是 `0`。
 */
internal fun StoreProductSummary.priceLabel(): String? = finalPrice ?: price

/**
 * 划线原价：只有服务端同时给了两个**不同**的字符串才显示。
 *
 * 比较的是字符串，不是浮点数：`"99.00"` 与 `"99"` 是同一个数字，但客户端没有资格
 * 判断它们相等 —— 那需要解析，而解析正是这里要避免的事。
 */
internal fun StoreProductSummary.originalPriceLabel(): String? {
    val original = price ?: return null
    val final = finalPrice ?: return null
    return original.takeIf { it != final }
}

/** 库存：服务端没报告就是 null（页面不显示），报告了 0 才叫缺货。 */
internal fun StoreProductSummary.stockLabel(): String? {
    val value = stock ?: return null
    return if (value <= 0) "缺货" else "库存 $value"
}

/** 销量：0 不显示（"已售 0" 是噪音），负数视为未报告。 */
internal fun StoreProductSummary.soldLabel(): String? =
    soldCount?.takeIf { it > 0 }?.let { "已售 $it" }

/** 排序标签；枚举值本身是接口参数，标签只是展示。 */
internal val StoreSort.label: String
    get() = when (this) {
        StoreSort.Default -> "默认"
        StoreSort.Newest -> "最新"
        StoreSort.PriceAsc -> "价格从低到高"
        StoreSort.PriceDesc -> "价格从高到低"
        StoreSort.Sales -> "销量"
    }
