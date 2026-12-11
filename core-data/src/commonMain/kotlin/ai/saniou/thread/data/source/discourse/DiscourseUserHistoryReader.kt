package ai.saniou.thread.data.source.discourse

import ai.saniou.thread.data.paging.PagingFamily
import ai.saniou.thread.data.paging.PagingSurfaces
import ai.saniou.thread.data.paging.NumberedPageTokens
import ai.saniou.thread.domain.paging.pagingQueryFingerprint
import ai.saniou.thread.data.source.discourse.remote.dto.DiscourseBoostDto
import ai.saniou.thread.data.source.discourse.remote.dto.DiscourseBoostPostDto
import ai.saniou.thread.data.source.discourse.remote.dto.DiscoursePendingPostDto
import ai.saniou.thread.data.source.discourse.remote.dto.DiscourseUserReactionDto
import ai.saniou.thread.data.source.discourse.remote.dto.DiscourseUserSolvedPostDto
import ai.saniou.thread.data.source.discourse.remote.dto.parseDiscourseInstant
import ai.saniou.thread.data.source.discourse.remote.dto.resolveDiscourseUrl
import ai.saniou.thread.data.source.discourse.remote.dto.toDomainTopic
import ai.saniou.thread.domain.model.user.PendingPost
import ai.saniou.thread.domain.model.user.UserActionItem
import ai.saniou.thread.domain.model.user.UserHistorySlice
import ai.saniou.thread.domain.paging.Page
import ai.saniou.thread.domain.paging.PageAnchor
import ai.saniou.thread.domain.paging.PageRequest
import ai.saniou.thread.domain.paging.PageToken
import ai.saniou.thread.domain.paging.PagingKind
import ai.saniou.thread.domain.source.UserProfileConnector
import kotlin.time.Instant
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive

/**
 * The four plugin-backed activity slices and the owner's moderation queue.
 *
 * ## Why these are separate endpoints, not more `user_actions` filters
 * `/user_actions.json` answers one Discourse `UserAction` stream keyed by action type. The four
 * extra slices the reference client shows (CFluxDo `lib/pages/user_profile_page.dart:249-261`)
 * are **different endpoints from different plugins**, each with its own paging shape:
 *
 * | slice | route | paging |
 * |---|---|---|
 * | reactions | `discourse-reactions/posts/reactions.json` | cursor `before_reaction_user_id` |
 * | boosts | `discourse-boosts/users/{u}/boosts-given.json` | cursor `before_boost_id` (already implemented by `DiscourseBoostConnector`) |
 * | votes | `topics/voted-by/{u}.json` | numbered `page`, `more_topics_url` |
 * | solved | `solution/by_user.json` | offset, **no** end marker |
 *
 * Folding them into `getActions(filter = …)` would have meant inventing filter ids the server
 * does not answer. Each slice therefore owns its own paging contract, and the adapter asks the
 * connector for the first-page [PageRequest] instead of building a page number itself.
 *
 * ## Honesty rules
 * - A slice whose plugin is missing fails with the plugin message; the capability flag is what
 *   hides the chip, so a 404 only reaches the page for a site that advertised the plugin.
 * - `solved` has no continuation signal, so it reports exactly one page and never mints a token
 *   from a full page.
 * - `votes` rows carry no vote direction in that payload, so no row claims 赞成/反对.
 */
internal class DiscourseUserHistoryReader(
    private val context: DiscourseConnectorContext,
    private val family: PagingFamily,
) {
    /** First-page request for [slice]; `null` when this deployment cannot serve it. */
    fun historyRequest(slice: UserHistorySlice, username: String): PageRequest? =
        // Given boosts use the boost plugin's own cursor helper, so the first-page request has
        // to come from the same helper; a SliceTokens request would carry a different query
        // fingerprint and every follow-up read would be rejected as stale.
        if (slice == UserHistorySlice.Boosts) {
            BoostCursorTokens(family, username, PagingSurfaces.PROFILE_BOOSTS_GIVEN).request()
        } else {
            tokensOf(slice, username).request()
        }

    suspend fun history(
        slice: UserHistorySlice,
        username: String,
        request: PageRequest,
    ): Result<Page<UserActionItem>> = when (slice) {
        UserHistorySlice.Reactions -> reactions(username, request)
        UserHistorySlice.Votes -> votes(username, request)
        UserHistorySlice.Solved -> solved(username, request)
        // Given boosts reuse the boost plugin's own cursor contract (`before_boost_id`, 20 per
        // page) rather than duplicating it; only the paging *surface* differs so a token minted
        // for the per-post boost list cannot be replayed here.
        UserHistorySlice.Boosts -> boostsGiven(username, request)
    }

    /**
     * 用户发出的 Boost。
     *
     * 行负载与楼层内的 Boost 列表不同：`boosts-given` 把目标帖子包在 `post` 里，
     * 并且**不带** `post_number`（参考客户端从 `post.url` 尾段解析，见
     * `CFluxDo/lib/models/user_action.dart:155-165`）。这里同样只从 URL 取楼层号，
     * 取不到就不显示楼层号，绝不猜 1。
     */
    private suspend fun boostsGiven(
        username: String,
        request: PageRequest,
    ): Result<Page<UserActionItem>> {
        val tokens = BoostCursorTokens(family, username, PagingSurfaces.PROFILE_BOOSTS_GIVEN)
        return try {
            val cursor = tokens.cursorOf(request)
            val response = discourseCall {
                context.api.getUserBoosts(username = username, beforeBoostId = cursor)
            }.getOrThrow()
            val rows = response.boosts.mapNotNull { it.toActionItem(context.baseUrl, username) }
            // "Full page" is a fact about the server's response, so the cursor comes from the
            // last raw row: one dropped unaddressable row must not truncate the walk.
            val cursorId = response.boosts.lastOrNull { it.id != null }?.id?.toString()
            val next = tokens.nextToken(rawRowCount = response.boosts.size, cursorId = cursorId)
            Result.success(
                Page(
                    items = rows,
                    next = next,
                    previous = null,
                    hasMore = next != null,
                    totalItems = null,
                    totalPages = null,
                    pageIndex = null,
                ),
            )
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (error: Throwable) {
            Result.failure(error)
        }
    }

    private suspend fun reactions(
        username: String,
        request: PageRequest,
    ): Result<Page<UserActionItem>> {
        val tokens = tokensOf(UserHistorySlice.Reactions, username)
        return try {
            val cursor = cursorOf(tokens, request)
            val body = discourseCall {
                context.api.getUserReactions(username = username, beforeReactionUserId = cursor)
            }.getOrThrow()
            val rows = reactionRows(body)
            val mapped = rows.mapNotNull { it.toActionItem(context.baseUrl, username) }
            // The plugin has no explicit more-signal, so the last raw row id is the only cursor
            // evidence. A short page means the server had nothing more to give.
            val nextCursor = rows.lastOrNull()?.id?.takeIf { it > 0 && rows.size >= tokens.pageSize }
            Result.success(
                Page(
                    items = mapped,
                    next = nextCursor?.let { tokens.encodeCursor(it.toString()) },
                    hasMore = nextCursor != null,
                ),
            )
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (error: Throwable) {
            Result.failure(error)
        }
    }

    private suspend fun votes(
        username: String,
        request: PageRequest,
    ): Result<Page<UserActionItem>> {
        val tokens = tokensOf(UserHistorySlice.Votes, username)
        return try {
            val nativePage = tokens.nativePageOf(request)
            val response = discourseCall {
                context.api.getVotedTopics(username = username, page = nativePage)
            }.getOrThrow()
            val users = response.users.associateBy { it.id }
            val categoryNames = context.resolveCategoryNames()
            val mapped = response.topicList.topics.map { topic ->
                val domain = topic.toDomainTopic(
                    users,
                    context.sourceId,
                    context.sourceName,
                    context.baseUrl,
                    categoryNames,
                )
                UserActionItem(
                    kind = domain.id,
                    topicId = domain.id,
                    postNumber = 1,
                    postId = null,
                    title = domain.title.orEmpty(),
                    excerpt = domain.summary.orEmpty(),
                    username = username,
                    name = null,
                    avatar = null,
                    slug = "",
                    createdAt = domain.createdAt,
                    url = domain.sourceUrl,
                )
            }
            Result.success(
                tokens.page(
                    items = mapped,
                    nativePage = nativePage,
                    hasMore = response.topicList.moreTopicsUrl != null,
                ),
            )
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (error: Throwable) {
            Result.failure(error)
        }
    }

    private suspend fun solved(
        username: String,
        request: PageRequest,
    ): Result<Page<UserActionItem>> {
        val tokens = tokensOf(UserHistorySlice.Solved, username)
        return try {
            val nativePage = tokens.nativePageOf(request)
            val offset = (nativePage - tokens.pageBase) * tokens.pageSize
            val response = discourseCall {
                context.api.getUserSolvedPosts(username = username, offset = offset)
            }.getOrThrow()
            val mapped = response.userSolvedPosts.mapNotNull {
                it.toActionItem(context.baseUrl, username)
            }
            // `/solution/by_user.json` reports neither a total nor a next offset. A full page is
            // not evidence, so this surface is deliberately single-page (documented residual).
            Result.success(tokens.page(items = mapped, nativePage = nativePage, hasMore = false))
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (error: Throwable) {
            Result.failure(error)
        }
    }

    /** Queued posts of [username]; only the owner or staff can read this. */
    suspend fun pendingPosts(username: String): Result<List<PendingPost>> =
        discourseCall { context.api.getPendingPosts(username) }
            .map { response -> response.pendingPosts.mapNotNull { it.toDomain() } }

    /**
     * Withdraw one queued post.
     *
     * A 404 means the queue no longer holds that row (already approved, rejected or withdrawn),
     * which is exactly what the caller asked for — reporting it as a failure would leave the page
     * showing a row the server has already dropped.
     */
    suspend fun withdrawPendingPost(reviewableId: String): Result<Unit> {
        if (reviewableId.isBlank()) {
            return Result.failure(IllegalArgumentException("待审内容 ID 不能为空"))
        }
        return try {
            when (val result = context.api.withdrawPendingPost(reviewableId)) {
                is ai.saniou.thread.network.SaniouResult.Success -> Result.success(Unit)
                is ai.saniou.thread.network.SaniouResult.Error ->
                    if (result.ex.isNotFound()) Result.success(Unit) else Result.failure(result.ex)
            }
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (error: Throwable) {
            if (error.isNotFound()) Result.success(Unit) else Result.failure(error)
        }
    }

    private fun tokensOf(slice: UserHistorySlice, username: String): SliceTokens =
        SliceTokens(family, slice.surface, slice, username)

    private fun cursorOf(tokens: SliceTokens, request: PageRequest): String? {
        if (request.queryFingerprint != tokens.query) {
            throw ai.saniou.thread.data.paging.StalePageToken(
                "Page request fingerprint '${request.queryFingerprint}' does not describe " +
                    "the '${tokens.surface}' slice of '${tokens.username}'",
            )
        }
        if (request.limit != tokens.pageSize) {
            throw IllegalArgumentException(
                "Slice '${tokens.surface}' serves ${tokens.pageSize} rows per page; " +
                    "requested limit ${request.limit}",
            )
        }
        return when (val anchor = request.anchor) {
            PageAnchor.Start -> null
            is PageAnchor.After -> tokens.decodeCursor(anchor.token)
            is PageAnchor.Before -> throw IllegalArgumentException(
                "Slice '${tokens.surface}' is forward-only; Before anchors are not supported",
            )

            is PageAnchor.Index -> throw IllegalArgumentException(
                "Slice '${tokens.surface}' has no jump; Index anchors are not supported",
            )
        }
    }
}

/**
 * Cursor or numbered token helper for one slice.
 *
 * The surface strings are new because each endpoint pages differently; reusing
 * `PROFILE_ACTIONS` would let a `user_actions` token be replayed against a reactions read.
 */
internal class SliceTokens(
    private val family: PagingFamily,
    val surface: String,
    private val slice: UserHistorySlice,
    val username: String,
) {
    private val profile = family.profile(surface)

    val query: String = pagingQueryFingerprint(
        "source" to family.sourceId,
        "user" to username.trim(),
        "slice" to slice.name,
    )

    private val numbered: NumberedPageTokens? = if (slice.numbered) {
        NumberedPageTokens(family, surface, query)
    } else {
        null
    }

    init {
        require(
            if (slice.numbered) {
                profile.kind == PagingKind.NUMBERED
            } else {
                profile.kind == PagingKind.CURSOR
            }
        ) {
            "Surface '$surface' of '${family.family}' does not match '${slice.name}' paging"
        }
    }

    /** 服务端固定的每页条数；游标切片只能靠它判断“满页”。 */
    val pageSize: Int get() = profile.pageSize

    /** 首个 native 页码；只有 NUMBERED 切片有。 */
    val pageBase: Int get() = checkNotNull(profile.pageBase) { "Slice '$surface' has no page base" }

    fun request(): PageRequest = PageRequest(
        anchor = PageAnchor.Start,
        limit = pageSize,
        queryFingerprint = query,
    )

    fun nativePageOf(request: PageRequest): Int =
        requireNotNull(numbered) { "Slice '$surface' is not a numbered surface" }
            .nativePageOf(request)

    fun <T> page(items: List<T>, nativePage: Int, hasMore: Boolean): Page<T> =
        requireNotNull(numbered) { "Slice '$surface' is not a numbered surface" }
            .page(items = items, nativePage = nativePage, hasMore = hasMore)

    fun encodeCursor(cursor: String): PageToken = PageToken(
        ai.saniou.thread.data.paging.PageTokenCodec.encode(
            source = family.sourceId,
            surface = surface,
            query = query,
            kind = PagingKind.CURSOR,
            payload = kotlinx.serialization.json.buildJsonObject {
                put("before", kotlinx.serialization.json.JsonPrimitive(cursor))
            },
        ),
    )

    fun decodeCursor(token: PageToken): String {
        val envelope = ai.saniou.thread.data.paging.PageTokenCodec.decode(
            raw = token.value,
            expectedSource = family.sourceId,
            expectedSurface = surface,
            expectedQuery = query,
        )
        if (envelope.kind != PagingKind.CURSOR) {
            throw ai.saniou.thread.data.paging.InvalidPageToken(
                "Page token kind '${envelope.kind}' is not ${PagingKind.CURSOR}",
            )
        }
        return envelope.payload?.get("before")?.jsonPrimitive?.content
            ?: throw ai.saniou.thread.data.paging.InvalidPageToken(
                "Page token payload is missing 'before'",
            )
    }
}

/** Which paging surface each slice reads; every slice has its own, so none is `null`. */
private val UserHistorySlice.surface: String
    get() = when (this) {
        UserHistorySlice.Reactions -> PagingSurfaces.PROFILE_REACTIONS
        UserHistorySlice.Votes -> PagingSurfaces.PROFILE_VOTES
        UserHistorySlice.Solved -> PagingSurfaces.PROFILE_SOLVED
        UserHistorySlice.Boosts -> PagingSurfaces.PROFILE_BOOSTS_GIVEN
    }

private val UserHistorySlice.numbered: Boolean
    get() = this == UserHistorySlice.Votes || this == UserHistorySlice.Solved
