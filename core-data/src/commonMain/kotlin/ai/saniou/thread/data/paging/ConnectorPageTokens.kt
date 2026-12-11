package ai.saniou.thread.data.paging

import ai.saniou.thread.domain.paging.Page
import ai.saniou.thread.domain.paging.PageAnchor
import ai.saniou.thread.domain.paging.PageRequest
import ai.saniou.thread.domain.paging.PageToken
import ai.saniou.thread.domain.paging.PagingKind
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonPrimitive

/**
 * 连接器表面（用户主页 / 站内信）的规范家族 id。
 *
 * 与论坛 source 家族不同：这些表面由 `UserProfileConnector` /
 * `PrivateMessageConnector` 提供，同一家族可以被多个运行期 source 实例注册，
 * 所以令牌信封的 `source` 仍是实例 id，`family` 只用于查分页档案。
 */
const val PROFILE_CONNECTOR_FAMILY: String = "profile"
const val CHAT_CONNECTOR_FAMILY: String = "chat"

/**
 * 连接器表面的 NUMBERED 令牌助手。
 *
 * 与 [NumberedPageTokens] 共用同一套信封/校验契约（source、surface、query、kind，
 * `InvalidPageToken` / `StalePageToken`），但它是**公开**的：连接器适配器在
 * composeApp 里，页码→native 参数的换算必须留在适配器内部，UI 只保存令牌。
 *
 * 与论坛 source 适配器的差别只在能力校验：
 * - 这些表面仅支持向前翻页，`PageAnchor.Before` 在 `supportsBackward == false`
 *   时被拒绝，`previous` 也总是 null；
 * - 没有声明跳页能力时拒绝 `PageAnchor.Index`，不伪造一个跳页语义。
 *
 * 令牌载荷 `page` 是**下一次请求的 native 页码**（零基或一基由档案声明）；
 * native 参数（page / offset）由适配器用 [nativePageOf] 与 [pageBase] / [pageSize]
 * 换算，绝不出现在 UI 状态里。
 */
class ConnectorPageTokens(
    private val family: PagingFamily,
    private val surface: String,
    private val query: String,
) {
    private val profile = family.profile(surface)

    init {
        require(profile.kind == PagingKind.NUMBERED && profile.pageBase != null) {
            "Surface '$surface' of '${family.family}' is not a numbered connector surface"
        }
    }

    private val numbered = NumberedPageTokens(family, surface, query)

    /** surface 声明的 native 页大小；适配器无法请求别的行数。 */
    val pageSize: Int get() = numbered.pageSize

    /** 第一个 native 页码（0 或 1）。 */
    val pageBase: Int get() = checkNotNull(profile.pageBase)

    /** 构造一个页大小与指纹都固定的请求，避免适配器各写一份。 */
    fun request(anchor: PageAnchor = PageAnchor.Start): PageRequest = PageRequest(
        anchor = anchor,
        limit = pageSize,
        queryFingerprint = query,
    )

    /**
     * 把 [request] 解析成 native 页码。
     *
     * @throws IllegalArgumentException 表面不支持该锚点（反向/跳页）或页码早于首页
     * @throws InvalidPageToken / StalePageToken 锚点令牌不合法或属于另一个查询
     */
    fun nativePageOf(request: PageRequest): Int {
        // 请求自带的指纹也必须与 surface 的查询一致：适配器传错指纹时立即暴露，
        // 而不是等到下一页令牌解码才变成“莫名过期”。
        if (request.queryFingerprint != query) {
            throw StalePageToken(
                "Page request fingerprint \"${request.queryFingerprint}\" does not describe " +
                    "the connector \"$surface\" query \"$query\""
            )
        }
        if (request.limit != pageSize) {
            throw IllegalArgumentException(
                "Surface '$surface' serves $pageSize rows per page; " +
                    "requested limit ${request.limit}"
            )
        }
        requireSupportedAnchor(request.anchor)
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

    private fun requireSupportedAnchor(anchor: PageAnchor) {
        when (anchor) {
            PageAnchor.Start, is PageAnchor.After -> Unit

            is PageAnchor.Before -> {
                if (!profile.supportsBackward) {
                    throw IllegalArgumentException(
                        "Connector surface '$surface' is forward-only; Before anchors are not supported"
                    )
                }
            }

            is PageAnchor.Index -> {
                if (!profile.supportsJump) {
                    throw IllegalArgumentException(
                        "Connector surface '$surface' declares no jump; Index anchors are not supported"
                    )
                }
            }
        }
    }

    /** 编码 native 页码（source 私有载荷只含 `page`）。 */
    fun encode(page: Int): PageToken = numbered.encode(page)

    /**
     * 解码 native 页码。
     *
     * 自己走一遍信封校验（而不是只转调），因为 NUMBERED 载荷必须配 NUMBERED
     * kind：同一个 `page` 载荷套上别的策略的令牌不能被接受。
     *
     * @throws InvalidPageToken 形状/来源/表面/kind 不合法或缺少 `page`
     * @throws StalePageToken 令牌属于另一个查询
     */
    fun decode(token: PageToken): Int {
        val envelope = PageTokenCodec.decode(
            raw = token.value,
            expectedSource = family.sourceId,
            expectedSurface = surface,
            expectedQuery = query,
        )
        if (envelope.kind != PagingKind.NUMBERED) {
            throw InvalidPageToken(
                "Page token kind '${envelope.kind}' is not ${PagingKind.NUMBERED}"
            )
        }
        val page = envelope.payload?.get("page")
            ?: throw InvalidPageToken("Page token payload is missing 'page'")
        return try {
            page.jsonPrimitive.int
        } catch (e: Exception) {
            throw InvalidPageToken("Page token 'page' is not an integer", e)
        }
    }

    /**
     * 组装一页结果。
     *
     * 只有适配器确认还有下一页时才传 `hasMore = true`（连接器的显式 more 标记或
     * 总数）；满页、非空页都不是证据。[hasMore] 为 false 时绝不产生 `next`——
     * 一页没有下一张就不伪造一个令牌。
     */
    fun <T> page(
        items: List<T>,
        nativePage: Int,
        hasMore: Boolean,
        totalItems: Long? = null,
        totalPages: Long? = null,
    ): Page<T> {
        // 空页即使带着 more 也不产生令牌：否则“加载更多”会在同一处空转。
        val next = if (hasMore && items.isNotEmpty()) encode(nativePage + 1) else null
        return Page(
            items = items,
            next = next,
            previous = if (profile.supportsBackward && nativePage > pageBase) {
                encode(nativePage - 1)
            } else {
                null
            },
            hasMore = next != null,
            totalItems = totalItems,
            totalPages = totalPages,
            pageIndex = nativePage - pageBase + 1,
        )
    }
}
