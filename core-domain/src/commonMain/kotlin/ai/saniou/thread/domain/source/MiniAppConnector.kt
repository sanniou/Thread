package ai.saniou.thread.domain.source

import ai.saniou.thread.domain.paging.Page
import ai.saniou.thread.domain.paging.PageRequest

/**
 * 应用广场（`discourse-mini-app` 插件，linux.do 的 `/apps`）。
 *
 * 插件是**可选**的：站点没装时 `/mini-app-api/apps.json` 不存在，所以入口由
 * [ai.saniou.thread.domain.model.SourceCapabilities.supportsMiniApps] 决定；
 * 缺少连接器时必须诚实失败，不能渲染一个空广场（那会声称"这个站点没有应用"，
 * 而服务端从未这样回答）。
 *
 * 详情通道由连接器自己决定，调用方不传：参考客户端在已登录时读 `production`
 * 通道、未登录时读 `public` 通道（CFluxDo `lib/services/discourse/_mini_apps.dart:31`），
 * 把通道交给 UI 会让两个页面各猜一次登录状态。
 */
interface MiniAppConnector : SourceConnector {
    /**
     * 广场的一页。[sort] 为 `null` 时用站点默认排序；[favoriteOnly] 只看自己收藏的
     * （需要登录，未登录时服务端会忽略或返回空，连接器不自行伪造）。
     */
    suspend fun directory(
        sort: MiniAppSort?,
        query: String,
        favoriteOnly: Boolean,
        request: PageRequest,
    ): Result<Page<MiniAppSummary>>

    /**
     * 应用详情。应用不存在时失败并带出可展示的原因（`404` → "应用不存在或已下架"），
     * 而不是返回一个名字为空的应用。
     */
    suspend fun detail(appId: String): Result<MiniAppDetail>
}

/**
 * 广场排序（与网页端 `/apps` 的四种一致，CFluxDo `lib/models/mini_app.dart:7-33`）。
 *
 * [wireValue] 是接口里的取值，不是本地化的标签。
 */
enum class MiniAppSort(val wireValue: String) {
    /** 近 7 天去重使用量。 */
    Hot("hot"),

    /** 当前版本首次上线时间。 */
    Latest("latest"),

    /** 平均评分，同分时评分人数多的优先。 */
    Rating("rating"),

    /** 累计去重使用量。 */
    Used("used"),
    ;

    companion object {
        fun fromWire(value: String?): MiniAppSort? =
            entries.firstOrNull { it.wireValue == value }
    }
}

/**
 * 广场里的一行。
 *
 * 每个计数都可能为 `null`：服务端没报告就是没报告，UI 不得把 `null` 显示成 `0`
 * （"0 次使用" 与 "使用量未提供" 是两条不同的信息）。
 * [ratingAverage] 只在 [ratingCount] 大于 0 时才有值，与参考客户端的解析一致
 * （CFluxDo `lib/models/mini_app.dart:104-116`）。
 */
data class MiniAppSummary(
    val appId: String,
    val name: String,
    val description: String = "",
    val iconUrl: String? = null,
    val version: String? = null,
    val publishedAtMillis: Long? = null,
    val ratingAverage: Double? = null,
    val ratingCount: Int? = null,
    val usageCount: Int? = null,
    val recentUsageCount: Int? = null,
    val isFavorited: Boolean = false,
    val author: MiniAppAuthor? = null,
)

/**
 * 应用详情：广场行的全部字段，外加只有详情端点才有的讨论主题。
 *
 * [discussionTopicId] 为 `null` 表示该应用没有挂讨论主题；此时"讨论"入口不显示，
 * 而不是链到一个猜出来的主题 id。
 */
data class MiniAppDetail(
    val summary: MiniAppSummary,
    val discussionTopicId: String? = null,
)

/** 微应用作者。 */
data class MiniAppAuthor(
    val id: String,
    val username: String,
    val name: String? = null,
    val avatarUrl: String? = null,
)
