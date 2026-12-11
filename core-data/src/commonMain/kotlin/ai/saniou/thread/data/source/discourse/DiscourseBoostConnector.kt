package ai.saniou.thread.data.source.discourse

import ai.saniou.thread.data.paging.InvalidPageToken
import ai.saniou.thread.data.paging.PageTokenCodec
import ai.saniou.thread.data.paging.PagingFamily
import ai.saniou.thread.data.paging.PagingSurfaces
import ai.saniou.thread.data.paging.StalePageToken
import ai.saniou.thread.domain.paging.pagingQueryFingerprint
import ai.saniou.thread.data.source.discourse.remote.dto.toDomainBoost
import ai.saniou.thread.data.source.discourse.remote.dto.toDomainBoostOrNull
import ai.saniou.thread.domain.model.forum.BoostMutation
import ai.saniou.thread.domain.model.forum.PostBoost
import ai.saniou.thread.domain.paging.Page
import ai.saniou.thread.domain.paging.PageAnchor
import ai.saniou.thread.domain.paging.PageRequest
import ai.saniou.thread.domain.paging.PageToken
import ai.saniou.thread.domain.paging.PagingKind
import ai.saniou.thread.domain.source.BoostConnector
import ai.saniou.thread.network.HttpStatusException
import ai.saniou.thread.network.SaniouResult
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlin.coroutines.cancellation.CancellationException

/**
 * Boost（`discourse-boosts` 插件）适配器。
 *
 * 端点形状来自参考客户端（只读参考，未复制其代码）：
 * - `POST /discourse-boosts/posts/{post_id}/boosts`，表单 `raw`
 *   （`CFluxDo/lib/services/discourse/_posts.dart:465-475`）；
 * - `DELETE /discourse-boosts/boosts/{id}`（`:477-480`）；
 * - `GET /discourse-boosts/boosts/{id}`（`:482-486`）；
 * - `POST /discourse-boosts/boosts/{id}/flags`，表单 `flag_type_id` + 可选 `message`
 *   （`:488-505`）；
 * - `GET /discourse-boosts/users/{username}/boosts-given.json?before_boost_id=`
 *   （`CFluxDo/lib/services/discourse/_users.dart:206-219`）。
 *
 * 三条诚实性规则：
 * 1. 插件是**可选**的。站点没装插件时插件路由回 404，这里必须报
 *    [PLUGIN_DISABLED_MESSAGE]，绝不能返回空列表/成功——否则阅读端会以为
 *    "这个楼层没有任何 Boost"。
 * 2. 写操作只有服务端回了 Boost 本体才算 [BoostMutation.Confirmed]；
 *    只回 `{success:"OK"}` 时是 [BoostMutation.Accepted]，不构造本地行。
 * 3. 403/422 的错误文本原样上抛（服务端的 `errors[]`），客户端不改写、不截断。
 */
class DiscourseBoostConnector internal constructor(
    private val context: DiscourseConnectorContext,
    family: PagingFamily,
) : BoostConnector {
    override val sourceId: String get() = context.sourceId

    private val family: PagingFamily = family

    override suspend fun createBoost(postId: String, raw: String): Result<BoostMutation> =
        boostCall {
            context.api.createBoost(postId = postId, raw = raw)
        }.map { dto ->
            // A response without an id is the plugin's `{success:"OK"}` acknowledgement:
            // there is no row to show, and inventing one would print a boost the server
            // never confirmed.
            val id = dto.id
            if (id == null) {
                BoostMutation.Accepted
            } else {
                BoostMutation.Confirmed(dto.toDomainBoost(context.baseUrl))
            }
        }

    override suspend fun deleteBoost(boostId: String): Result<Unit> =
        boostCall { context.api.deleteBoost(boostId) }.map { }

    override suspend fun getBoost(boostId: String): Result<PostBoost> =
        boostCall { context.api.getBoost(boostId) }
            .map { it.toDomainBoost(context.baseUrl) }

    override suspend fun flagBoost(
        boostId: String,
        flagTypeId: Int,
        message: String?,
    ): Result<Unit> = boostCall {
        context.api.flagBoost(
            boostId = boostId,
            flagTypeId = flagTypeId,
            // The reference client only sends `message` when it is non-empty
            // (`_posts.dart:491-497`); an empty form field is a different request.
            message = message?.trim()?.takeIf(String::isNotBlank),
        )
    }.map { }

    /**
     * 某用户发出的 Boost，`before_boost_id` 游标。
     *
     * 服务端每页 20 条且没有 `has_more` 标记，所以这里用**满页**推断还有下一页：
     * 只有 20 行时才把最后一行的 id 编进令牌，短页直接结束。这是本项目唯一允许
     * "满页即证据"的地方，因为服务端没有给出别的信号；注释写在这里是为了让后来者
     * 不要把它推广到别的表面（那里满页确实不是证据）。
     */
    override suspend fun getUserBoosts(
        username: String,
        request: PageRequest,
    ): Result<Page<PostBoost>> = try {
        val tokens = BoostCursorTokens(family, username)
        val cursor = tokens.cursorOf(request)
        val response = boostCall {
            context.api.getUserBoosts(username = username, beforeBoostId = cursor)
        }.getOrThrow()
        val rows = response.boosts.mapNotNull { dto ->
            // A row without an id or an author cannot be addressed (no delete/flag target) and
            // cannot be a cursor; dropping it is honest, inventing one is not. `boosts-given`
            // rows name the author in the path, so the fallback is the requested username.
            dto.toDomainBoostOrNull(context.baseUrl, fallbackAuthor = username)
        }
        // "Full page" is a fact about the **server's** response, not about the rows that
        // survived mapping: if one unaddressable row is dropped from a full page, `rows.size`
        // is 19 and the walk would end early, silently truncating a user's boost history.
        // The cursor is therefore taken from the last raw row the server sent.
        Result.success(
            tokens.page(
                rows = rows,
                rawRowCount = response.boosts.size,
                cursorId = response.boosts.lastOrNull { it.id != null }?.id?.toString(),
            ),
        )
    } catch (cancellation: CancellationException) {
        throw cancellation
    } catch (error: Exception) {
        Result.failure<Page<PostBoost>>(error)
    }
}

/**
 * `discourse-boosts` 的 CURSOR 令牌助手。
 *
 * 令牌载荷 `before` 是**下一页请求的 `before_boost_id`**（服务端私有语义），UI 只保存
 * 不透明令牌。查询指纹绑定用户与实例 source：另一个用户的令牌在解码时是
 * [StalePageToken]（指纹不同），另一个站点的令牌是 [InvalidPageToken]（source 不同），
 * 两者都不会被当成自己的游标。
 *
 * 仅向前：`PageAnchor.Before` 与 `Index` 都被拒绝，`previous` 恒为 null。
 */
internal class BoostCursorTokens(
    private val family: PagingFamily,
    private val username: String,
    /**
     * 哪个表面在用这套游标。楼层内 Boost 列表用 [PagingSurfaces.BOOSTS]，
     * 用户发出的 Boost 用 [PagingSurfaces.PROFILE_BOOSTS_GIVEN]；两者的令牌
     * 不可互换，所以表面名必须显式传入而不是写死。
     */
    private val surface: String = PagingSurfaces.BOOSTS,
) {
    private val profile = family.profile(surface)

    init {
        require(profile.kind == PagingKind.CURSOR) {
            "Surface '$surface' of '${family.family}' is not a cursor surface"
        }
    }

    /** 服务端固定的每页条数；"满页"判断依赖它。 */
    val pageSize: Int get() = profile.pageSize

    /** 令牌与请求共用的查询指纹：实例 source + 用户。 */
    private val query: String = pagingQueryFingerprint(
        "source" to family.sourceId,
        "user" to username.trim(),
    )

    /** 首页请求（游标为 null）。适配器与测试用它构造请求，避免各写一份指纹。 */
    fun request(): PageRequest = PageRequest(
        anchor = PageAnchor.Start,
        limit = pageSize,
        queryFingerprint = query,
    )

    /**
     * 把 [request] 解成 `before_boost_id`：`Start` → null（最新一页）。
     *
     * @throws StalePageToken 指纹不属于这个用户/实例
     * @throws InvalidPageToken 锚点令牌被篡改
     * @throws IllegalArgumentException 使用了不支持的方向/跳页，或页大小不符
     */
    fun cursorOf(request: PageRequest): String? {
        if (request.queryFingerprint != query) {
            throw StalePageToken(
                "Page request fingerprint '${request.queryFingerprint}' does not describe " +
                    "boosts given by '${username.trim()}' on '${family.sourceId}'",
            )
        }
        if (request.limit != pageSize) {
            throw IllegalArgumentException(
                "Surface '$surface' serves $pageSize rows per page; " +
                    "requested limit ${request.limit}",
            )
        }
        return when (val anchor = request.anchor) {
            PageAnchor.Start -> null
            is PageAnchor.After -> decode(anchor.token)
            is PageAnchor.Before -> throw IllegalArgumentException(
                "Boosts given is forward-only; Before anchors are not supported",
            )

            is PageAnchor.Index -> throw IllegalArgumentException(
                "Boosts given has no jump; Index anchors are not supported",
            )
        }
    }

    private fun encode(before: String): PageToken = PageToken(
        PageTokenCodec.encode(
            source = family.sourceId,
            surface = surface,
            query = query,
            kind = PagingKind.CURSOR,
            payload = buildJsonObject { put("before", before) },
        ),
    )

    private fun decode(token: PageToken): String {
        val envelope = PageTokenCodec.decode(
            raw = token.value,
            expectedSource = family.sourceId,
            expectedSurface = surface,
            expectedQuery = query,
        )
        if (envelope.kind != PagingKind.CURSOR) {
            throw InvalidPageToken("Page token kind '${envelope.kind}' is not ${PagingKind.CURSOR}")
        }
        val before = try {
            envelope.payload?.get("before")?.jsonPrimitive?.contentOrNull
        } catch (error: Exception) {
            throw InvalidPageToken("Page token payload 'before' is not a string", error)
        }?.takeIf { it.isNotBlank() }
            ?: throw InvalidPageToken("Page token payload is missing 'before'")
        return before
    }

    /**
     * 用服务端返回的行组装一页。
     *
     * 只有**满页**才产生 `next`：短页说明服务端已经没有更多，空页永远不产生令牌
     * （否则"加载更多"会在同一处空转）。`previous` 恒为 null。
     *
     * [rawRowCount] 是服务端这一页**原始**行数，[cursorId] 是原始最后一行的 id：
     * 两者都取自响应而不是映射后的列表。映射会丢掉无法寻址的行（没有 id 或作者），
     * 若用映射后的条数判断"满页"，一个被丢的行就会让游标提前结束，把用户后面的
     * Boost 静默截断。
     */
    fun page(
        rows: List<PostBoost>,
        rawRowCount: Int = rows.size,
        cursorId: String? = rows.lastOrNull()?.id,
    ): Page<PostBoost> {
        val next = nextToken(rawRowCount = rawRowCount, cursorId = cursorId)
        return Page(
            items = rows,
            next = next,
            previous = null,
            hasMore = next != null,
            // 服务端没有给条数/页数：不伪造。
            totalItems = null,
            totalPages = null,
            pageIndex = null,
        )
    }

    /**
     * 下一页令牌，或 `null`。
     *
     * 单独暴露是因为同一套游标也被"用户发出的 Boost"复用，而那个切片映射成
     * [ai.saniou.thread.domain.model.user.UserActionItem] 而不是 [PostBoost]；
     * 两处必须共用同一个"满页才算还有"的判断，不能各写一份。
     */
    fun nextToken(rawRowCount: Int, cursorId: String?): PageToken? =
        if (rawRowCount >= pageSize) {
            cursorId?.takeIf(String::isNotBlank)?.let(::encode)
        } else {
            null
        }
}

/**
 * 一次插件调用的结果转换。
 *
 * 404 = 站点没装插件（**不是**空成功）；其余非 2xx 保留服务端 `errors[]` 文本。
 */
private suspend fun <T> boostCall(block: suspend () -> SaniouResult<T>): Result<T> = try {
    when (val result = block()) {
        is SaniouResult.Success -> Result.success(result.data)
        is SaniouResult.Error -> Result.failure(result.ex.toBoostFailure())
    }
} catch (cancellation: CancellationException) {
    throw cancellation
} catch (error: Exception) {
    Result.failure(error)
}

/**
 * 把 HTTP 失败翻译成阅读端能显示的一句话。
 *
 * 404 是插件缺失（服务端不会为未注册的路由返回别的状态）；403/422 携带服务端自己的
 * `errors[]`，原样透出。其它状态保留原始异常，避免吞掉限流/网关错误。
 */
private fun Throwable.toBoostFailure(): Throwable = when {
    isPluginRouteMissing() -> IllegalStateException(PLUGIN_DISABLED_MESSAGE, this)
    this is HttpStatusException -> {
        val serverText = serverErrorsText()
        if (serverText != null) IllegalStateException(serverText, this) else this
    }

    else -> this
}

private fun Throwable.isPluginRouteMissing(): Boolean =
    this is HttpStatusException && statusCode == 404

/** Discourse 的 `{"errors":["..."]}` 正文，拼成一行；没有就返回 null。 */
private fun HttpStatusException.serverErrorsText(): String? = runCatching {
    val body = Json.parseToJsonElement(responseBody).jsonObject
    body["errors"]?.jsonArray
        ?.mapNotNull { it.jsonPrimitive.contentOrNull }
        ?.filter(String::isNotBlank)
        ?.joinToString("；")
        ?.takeIf(String::isNotBlank)
}.getOrNull()

internal const val PLUGIN_DISABLED_MESSAGE = "该站点未启用 discourse-boosts 插件"
