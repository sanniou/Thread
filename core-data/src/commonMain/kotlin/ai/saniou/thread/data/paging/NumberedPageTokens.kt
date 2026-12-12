package ai.saniou.thread.data.paging

import ai.saniou.thread.domain.paging.Page
import ai.saniou.thread.domain.paging.PageAnchor
import ai.saniou.thread.domain.paging.PageRequest
import ai.saniou.thread.domain.paging.PageToken
import ai.saniou.thread.domain.paging.PagingKind
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

/**
 * NUMBERED surface 的令牌助手：整个代码库里唯一知道页码基准（零基/一基）的地方。
 *
 * 令牌语义：载荷 `page` 是**下一次请求的 native 页码**（source 私有），因此
 * `next` 指向下一页、`previous` 指向前一页；`PageAnchor.After`/`Before` 都直接请求
 * 令牌携带的页码（方向已由 `next`/`previous` 本身表达）。`pageIndex` 才是用户可见的
 * 1-based 页码。
 *
 * 适配器只把 native 参数交给远端，UI 只保存令牌字符串：
 * `nativePage = pageIndex - 1 + pageBase`。
 *
 * 查询指纹来自调用方的 [PageRequest.queryFingerprint]（契约把它放在请求里）；
 * 本类只负责把它写进令牌并在解码时交给 [PageTokenCodec] 校验：令牌属于别的查询
 * 就是过期的。
 */
internal class NumberedPageTokens(
    private val family: PagingFamily,
    private val surface: String,
    private val query: String,
) {
    private val profile = family.profile(surface)

    init {
        require(profile.kind == PagingKind.NUMBERED && profile.pageBase != null) {
            "Surface '$surface' of '${family.family}' is not a numbered page surface"
        }
    }

    /** surface 声明的页大小（native 页大小，适配器无法给出别的行数）。 */
    val pageSize: Int get() = profile.pageSize

    private val pageBase: Int get() = checkNotNull(profile.pageBase)

    /**
     * The first native page of this surface.
     *
     * Callers that must attach a single-page side payload (Tieba's `searchUser` /
     * `searchForum` hits) compare against this instead of hardcoding a base, so the
     * "first page only" rule keeps working when a surface's base changes.
     */
    val firstNativePage: Int get() = pageBase

    /**
     * 把 [request] 解析成 native 页码，并校验页大小。
     *
     * @throws IllegalArgumentException 页大小不匹配或页码早于首页
     * @throws InvalidPageToken / StalePageToken 锚点令牌不合法或属于另一个查询
     */
    fun nativePageOf(request: PageRequest): Int {
        if (request.limit != profile.pageSize) {
            throw IllegalArgumentException(
                "Surface '$surface' serves ${profile.pageSize} rows per page; " +
                    "requested limit ${request.limit}"
            )
        }
        val page = when (val anchor = request.anchor) {
            PageAnchor.Start -> pageBase
            is PageAnchor.Index -> anchor.page - 1 + pageBase
            is PageAnchor.After -> decode(anchor.token)
            is PageAnchor.Before -> decode(anchor.token)
        }
        if (page < pageBase) {
            throw IllegalArgumentException("Page $page is before the first page of '$surface'")
        }
        return page
    }

    /** 编解码令牌（source 私有载荷只含 native 页码）。 */
    fun encode(page: Int): PageToken = PageToken(
        PageTokenCodec.encode(
            source = family.sourceId,
            surface = surface,
            query = query,
            kind = PagingKind.NUMBERED,
            payload = buildJsonObject { put("page", page) },
        )
    )

    /**
     * 解出令牌里的 native 页码。
     *
     * @throws InvalidPageToken 形状/来源/表面不合法或缺少 `page`
     * @throws StalePageToken 令牌属于另一个查询
     */
    fun decode(token: PageToken): Int {
        val envelope = PageTokenCodec.decode(
            raw = token.value,
            expectedSource = family.sourceId,
            expectedSurface = surface,
            expectedQuery = query,
        )
        val page = envelope.payload?.get("page")
            ?: throw InvalidPageToken("Page token payload is missing 'page'")
        return try {
            page.jsonPrimitive.int
        } catch (e: Exception) {
            throw InvalidPageToken("Page token 'page' is not an integer", e)
        }
    }

    /**
     * 用 native 页码构造一页结果：`next`/`previous` 只在确有相邻页时给出，
     * `hasMore` 由适配器按 source 的明确信号传入（满页不是证据）。
     *
     * [totalItems] 与 [totalPages] 必须分开传：条数与页数是不同单位的事实，
     * 混用一个字段会让调用方按错的单位换算。
     */
    fun <T> page(
        items: List<T>,
        nativePage: Int,
        hasMore: Boolean,
        totalItems: Long? = null,
        totalPages: Long? = null,
        /**
         * The server's own `has_prev`, when the payload reports one.
         *
         * Tieba answers `page.has_prev` on `frsPage` and `pbPage`, and a backwards read can be
         * refused even on a page whose ordinal is past the base (a reverse/po-only window, a
         * deleted page, a filtered list). Guessing `previous` from `nativePage > pageBase`
         * therefore offered a 上一页 the server would not serve. `null` keeps the arithmetic
         * fallback for surfaces whose payload carries no flag.
         */
        hasPrevious: Boolean? = null,
    ): Page<T> = Page(
        items = items,
        next = if (hasMore) encode(nativePage + 1) else null,
        previous = when {
            // A backwards token only exists for a page that is not the first one; `has_prev=1`
            // on the first page cannot be honoured and would mint a token for page 0.
            hasPrevious == false -> null
            hasPrevious == true && nativePage > pageBase -> encode(nativePage - 1)
            hasPrevious == true -> null
            nativePage > pageBase -> encode(nativePage - 1)
            else -> null
        },
        hasMore = hasMore,
        totalItems = totalItems,
        totalPages = totalPages,
        pageIndex = nativePage - pageBase + 1,
    )
}
