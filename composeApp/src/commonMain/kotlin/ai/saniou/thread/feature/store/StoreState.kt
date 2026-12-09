package ai.saniou.thread.feature.store

import ai.saniou.thread.domain.source.StoreCategory
import ai.saniou.thread.domain.source.StoreProductSummary
import ai.saniou.thread.domain.source.StoreSort
import androidx.compose.runtime.Immutable

/** 商城的读取阶段。 */
enum class StorePhase {
    /** 正在探测/读第一页。 */
    Checking,

    /** 有数据可显示（也可能合法为空）。 */
    Ready,

    /** 读失败（分类或商品的第一次读取）。 */
    Error,

    /** 站点说没有商城：入口隐藏，页面如实说明"商城未开通"。 */
    Unavailable,

    /** 现在读不到（网络/维护）：不是"没有"，页面给重试。 */
    Unknown,

    /** 能力位或连接器缺失（通常是恢复到一条旧路由）。 */
    Unsupported,
}

/**
 * 商城的单一不可变状态。
 *
 * [rows] 只在 [phase] 为 Ready 时有意义；[loadingMore] / [pageError] 是追加页的独立
 * 状态 —— 追加失败**不清空**已经读到的行，也不丢令牌。价格全部保持服务端字符串，
 * 这里没有任何货币换算字段。
 */
@Immutable
data class StoreState(
    val sourceId: String,
    val phase: StorePhase = StorePhase.Checking,
    val categories: List<StoreCategory> = emptyList(),
    val selectedCategoryId: String? = null,
    val rows: List<StoreProductSummary> = emptyList(),
    val search: String = "",
    val sort: StoreSort = StoreSort.Default,
    val inStockOnly: Boolean = false,
    val nextToken: String? = null,
    val loadingMore: Boolean = false,
    val pageError: String? = null,
    val error: String? = null,
    /** Unavailable / Unknown / Unsupported 的说明（服务端原文或站点原因）。 */
    val reason: String? = null,
    val totalCount: Long? = null,
) {
    val hasMore: Boolean get() = nextToken != null

    /** 空状态只在真的读完了、且确实没有行的时候显示。 */
    val isEmpty: Boolean
        get() = phase == StorePhase.Ready && rows.isEmpty() && !loadingMore

    val isInitialLoading: Boolean get() = phase == StorePhase.Checking

    /** 分类、搜索或有货过滤生效时，空状态要说清"是筛选的结果"。 */
    val isFiltered: Boolean
        get() = search.isNotBlank() || selectedCategoryId != null || inStockOnly

    val selectedCategoryName: String?
        get() = selectedCategoryId?.let { id -> categories.firstOrNull { it.id == id }?.name }
}

/** 商城事件。所有状态变化都经过 [StoreReducer]。 */
sealed interface StoreEvent {
    data object Load : StoreEvent

    data object Refresh : StoreEvent

    data object LoadMore : StoreEvent

    data class CategorySelected(val categoryId: String?) : StoreEvent

    data class SortChanged(val sort: StoreSort) : StoreEvent

    data class SearchChanged(val query: String) : StoreEvent

    data object ToggleInStock : StoreEvent

    /** 清空分类/搜索/有货过滤，保留排序（排序不是筛选）。 */
    data object ClearFilters : StoreEvent

    data class Loaded(
        val categories: List<StoreCategory>,
        val page: StoreProductsPage,
    ) : StoreEvent

    data class PageLoaded(val page: StoreProductsPage) : StoreEvent

    data class Failed(val message: String) : StoreEvent

    data class PageFailed(val message: String) : StoreEvent

    data class Unavailable(val reason: String) : StoreEvent

    data class Unknown(val reason: String) : StoreEvent

    data class Unsupported(val reason: String) : StoreEvent

    /** 打开一个商品；详情由路由承载，列表本身不内嵌第二份详情状态。 */
    data class OpenProduct(val productId: String) : StoreEvent
}

/** 商城副作用；只有 store 执行它们。 */
sealed interface StoreEffect {
    data class Load(
        val sourceId: String,
        val categoryId: String?,
        val search: String,
        val sort: StoreSort,
        val inStockOnly: Boolean,
        val token: String?,
        /**
         * 搜索是边打字边发请求的；只有搜索触发的第一页需要防抖，分类/排序点击不走它。
         */
        val debounce: Boolean = false,
    ) : StoreEffect

    data class OpenProduct(val productId: String) : StoreEffect
}

@Immutable
data class StoreReduction(
    val state: StoreState,
    val effects: List<StoreEffect> = emptyList(),
)
