package ai.saniou.thread.data.source.discourse.remote.dto

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * `discourse-mini-app` 的响应体。
 *
 * 形状来自参考客户端 `CFluxDo/lib/models/mini_app.dart:84-166`（`MiniApp.fromJson` /
 * `MiniAppDirectory.fromJson`）与 `lib/services/discourse/_mini_apps.dart` 的调用点。
 * 插件是**可选**的，所以每个字段都有默认值：缺字段不能变成"服务端报告了 0 次使用"，
 * 计数一律可空。
 */
@Serializable
data class DiscourseMiniAppDirectoryResponse(
    val apps: List<DiscourseMiniAppDto> = emptyList(),
    /** 零基页码（参考客户端 `MiniAppDirectory.page`）。 */
    val page: Int? = null,
    val total: Int? = null,
    @SerialName("per_page")
    val perPage: Int? = null,
    /** 服务端实际采用的排序；请求没带 `sort` 时它是站点默认值。 */
    val sort: String? = null,
    val query: String? = null,
    val favorite: Boolean? = null,
)

/**
 * 详情端点：`{"app": {...}}`。
 *
 * [app] 可空是因为"路由存在但应用已下架"和"路由不存在"是两条不同的失败；解析层把
 * `app == null` 交给连接器变成可展示的错误，而不是一个名字为空的应用。
 */
@Serializable
data class DiscourseMiniAppInfoResponse(
    val app: DiscourseMiniAppDto? = null,
)

/**
 * 广场行 / 详情共用的应用负载。
 *
 * [ratingAverage] 与 [ratingCount] 分开保留：参考客户端只在 `rating_count > 0` 时
 * 才认 `rating_average`（`mini_app.dart:104-116`），否则"没有评分"会被显示成 0 星。
 */
@Serializable
data class DiscourseMiniAppDto(
    @SerialName("app_id")
    val appId: String = "",
    val name: String = "",
    val description: String = "",
    @SerialName("icon_url")
    val iconUrl: String? = null,
    val version: String? = null,
    @SerialName("published_at")
    val publishedAt: String? = null,
    @SerialName("rating_average")
    val ratingAverage: Double? = null,
    @SerialName("rating_count")
    val ratingCount: Int? = null,
    @SerialName("usage_count")
    val usageCount: Int? = null,
    @SerialName("recent_usage_count")
    val recentUsageCount: Int? = null,
    @SerialName("is_favorited")
    val isFavorited: Boolean = false,
    /** 只有详情端点会带；广场行没有讨论主题。 */
    @SerialName("discussion_topic_id")
    val discussionTopicId: Long? = null,
    val author: DiscourseMiniAppAuthorDto? = null,
)

@Serializable
data class DiscourseMiniAppAuthorDto(
    val id: Long? = null,
    val username: String = "",
    val name: String? = null,
    @SerialName("avatar_template")
    val avatarTemplate: String? = null,
)
