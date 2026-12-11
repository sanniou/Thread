package ai.saniou.thread.data.source.discourse

import ai.saniou.thread.data.paging.NumberedPageTokens
import ai.saniou.thread.data.paging.PagingFamily
import ai.saniou.thread.data.paging.PagingSurfaces
import ai.saniou.thread.domain.paging.pagingQueryFingerprint
import ai.saniou.thread.data.source.discourse.remote.dto.DiscourseMiniAppAuthorDto
import ai.saniou.thread.data.source.discourse.remote.dto.DiscourseMiniAppDto
import ai.saniou.thread.data.source.discourse.remote.dto.DiscourseMiniAppInfoResponse
import ai.saniou.thread.domain.model.source.SourceType
import ai.saniou.thread.domain.paging.Page
import ai.saniou.thread.domain.paging.PageRequest
import ai.saniou.thread.domain.source.MiniAppAuthor
import ai.saniou.thread.domain.source.MiniAppConnector
import ai.saniou.thread.domain.source.MiniAppDetail
import ai.saniou.thread.domain.source.MiniAppSort
import ai.saniou.thread.domain.source.MiniAppSummary
import ai.saniou.thread.network.SaniouResult
import kotlinx.coroutines.CancellationException
import kotlin.time.Instant

/**
 * 应用广场：`discourse-mini-app` 插件的 `/mini-app-api` 路由族。
 *
 * 两条路由（形状来自参考客户端 `CFluxDo/lib/services/discourse/_mini_apps.dart`）：
 * - `GET /mini-app-api/apps.json?sort=&q=&page=&favorite=` —— 页码**零基**，
 *   与网页端 `/apps` 一致，所以 [PagingSurfaces.MINI_APPS] 声明 `pageBase = 0`。
 * - `GET /mini-app-api/{channel}/{appId}/info` —— `channel` 在已登录时是
 *   `production`、未登录时是 `public`。这个选择放在连接器里：UI 不该为了发一个请求
 *   去猜登录状态，而连接器已经握着凭据。
 *
 * 插件缺失时路由 404，[directory] / [detail] 如实失败（不是空广场、不是空应用）。
 */
class DiscourseMiniAppConnector internal constructor(
    private val context: DiscourseConnectorContext,
    sourceType: SourceType = SourceType.DISCOURSE,
    /** 是否已登录；决定详情走 `production` 还是 `public` 通道。 */
    private val isAuthenticated: () -> Boolean = { false },
) : MiniAppConnector {
    override val sourceId: String get() = context.sourceId

    private val pagingFamily = PagingFamily.of(context.sourceId, sourceType)

    override suspend fun directory(
        sort: MiniAppSort?,
        query: String,
        favoriteOnly: Boolean,
        request: PageRequest,
    ): Result<Page<MiniAppSummary>> = miniAppCall {
        val term = query.trim()
        val tokens = NumberedPageTokens(
            pagingFamily,
            PagingSurfaces.MINI_APPS,
            pagingQueryFingerprint(
                request,
                "sort" to sort?.wireValue,
                "keyword" to term,
                "favorite" to favoriteOnly,
            ),
        )
        val page = tokens.nativePageOf(request)
        val response = context.api.getMiniAppDirectory(
            sort = sort?.wireValue,
            query = term.ifEmpty { null },
            page = page,
            // Only send `favorite` when the reader asked for it: a bare `favorite=false`
            // would be a second, contradictory way to say "the whole directory".
            favorite = true.takeIf { favoriteOnly },
        ).dataOrThrowMiniApps()
        val apps = response.apps.mapNotNull { it.toSummary(context.baseUrl) }
        // The directory reports a real total, so `hasMore` is arithmetic on the server's
        // numbers rather than a guess from a full page.
        val total = response.total
        val hasMore = if (total != null) {
            (page + 1) * tokens.pageSize < total
        } else {
            apps.size >= tokens.pageSize
        }
        tokens.page(apps, page, hasMore, totalItems = total?.toLong())
    }

    override suspend fun detail(appId: String): Result<MiniAppDetail> = miniAppCall {
        val id = appId.trim()
        require(id.isNotEmpty()) { "应用 id 不能为空" }
        val channel = if (isAuthenticated()) CHANNEL_PRODUCTION else CHANNEL_PUBLIC
        val response: DiscourseMiniAppInfoResponse =
            context.api.getMiniApp(channel, id).dataOrThrowMiniApps()
        // A 200 with no `app` is "no such app", not an app with an empty name.
        val app = response.app ?: throw MiniAppNotFoundException(id)
        val summary = app.toSummary(context.baseUrl) ?: throw MiniAppNotFoundException(id)
        MiniAppDetail(
            summary = summary,
            discussionTopicId = app.discussionTopicId?.toString(),
        )
    }

    private companion object {
        /** 已登录：应用作者发布的正式版本。 */
        const val CHANNEL_PRODUCTION = "production"

        /** 未登录：公开版本，能力可能被站点裁剪。 */
        const val CHANNEL_PUBLIC = "public"
    }
}

/**
 * 应用不存在或已下架。
 *
 * 与"网络失败"分开：前者是最终答案（列表里那条已经没了），后者可以重试。
 */
class MiniAppNotFoundException(val appId: String) :
    Exception("应用不存在或已下架（$appId）")

private fun DiscourseMiniAppDto.toSummary(baseUrl: String): MiniAppSummary? {
    // An entry without an id cannot be opened or de-duplicated, so it is dropped instead of
    // rendering a row that leads nowhere.
    val id = appId.trim().takeIf(String::isNotEmpty) ?: return null
    val ratingCount = ratingCount?.takeIf { it > 0 }
    return MiniAppSummary(
        appId = id,
        name = name.trim().ifEmpty { id },
        description = description.trim(),
        iconUrl = iconUrl?.trim()?.takeIf(String::isNotEmpty)?.resolveMiniAppUrl(baseUrl),
        version = version?.trim()?.takeIf(String::isNotEmpty),
        publishedAtMillis = publishedAt?.let(::parseMiniAppInstant),
        // "No ratings" and "0 stars" are different facts: keep the average only when the
        // server reported at least one rating (CFluxDo `mini_app.dart:104-116`).
        ratingAverage = ratingAverage?.takeIf { ratingCount != null },
        ratingCount = ratingCount,
        usageCount = usageCount,
        recentUsageCount = recentUsageCount,
        isFavorited = isFavorited,
        author = author?.toAuthor(baseUrl),
    )
}

private fun DiscourseMiniAppAuthorDto.toAuthor(baseUrl: String): MiniAppAuthor? {
    val handle = username.trim().takeIf(String::isNotEmpty) ?: return null
    return MiniAppAuthor(
        id = id?.toString() ?: handle,
        username = handle,
        name = name?.trim()?.takeIf(String::isNotEmpty),
        avatarUrl = avatarTemplate
            ?.replace("{size}", "80")
            ?.takeIf(String::isNotEmpty)
            ?.resolveMiniAppUrl(baseUrl),
    )
}

private fun parseMiniAppInstant(raw: String): Long? = try {
    Instant.parse(raw).toEpochMilliseconds()
} catch (_: Exception) {
    null
}

private fun String.resolveMiniAppUrl(baseUrl: String): String = when {
    startsWith("https://") || startsWith("http://") -> this
    startsWith("//") -> "https:$this"
    else -> baseUrl.trimEnd('/') + "/" + trimStart('/')
}

/**
 * 跑一次广场读取并把异常转成 [Result]。
 *
 * 与 [discourseCall] 的区别只在返回类型：广场的响应要先映射成领域对象再进 [Page]，
 * 所以这里接收映射后的值而不是 [ai.saniou.thread.network.SaniouResult]。取消必须原样
 * 抛出，理由与 [discourseCall] 相同：被丢弃的页面不能继续跑完再往死掉的 store 派发。
 */
private suspend fun <T> miniAppCall(block: suspend () -> T): Result<T> = try {
    Result.success(block())
} catch (cancellation: CancellationException) {
    throw cancellation
} catch (error: Exception) {
    Result.failure(error)
}

private fun <T> SaniouResult<T>.dataOrThrowMiniApps(): T = when (this) {
    is SaniouResult.Success -> data
    is SaniouResult.Error -> throw ex as? Exception ?: RuntimeException(ex.message, ex)
}
