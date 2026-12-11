package ai.saniou.thread.data.paging

import ai.saniou.thread.domain.paging.JumpAccuracy
import ai.saniou.thread.domain.paging.JumpCapability
import ai.saniou.thread.domain.paging.JumpTarget
import ai.saniou.thread.domain.paging.PagingKind
import ai.saniou.thread.domain.paging.PagingProfile

/**
 * source 家族 × surface 的分页档案注册表（Wave 1 契约声明）。
 *
 * 各档案的页大小与页码基准与现有 source 常量一致：
 * - Discourse feed/channel 零基 30；Discourse 搜索一基 30；
 * - Discourse comments 一基 20；Discourse topic 为窗口策略；
 * - Tieba feed/channel/topic 一基 30；comments 的 pbPage `pn` 零基 30；topic/comments 暴露 `total_page`（页数）；
 * - NMB 全表面一基 19，无可靠 total；
 * - ActivityPub 社交时间线 40 游标；
 * - 本地 Library / Inbox / Reader / History / 稍后读 为 keyset（不再用 offset），带条数 total，仅向前；
 *   页大小分别为 30 / 50 / 40 / 30 / 30，与 v2 表面的页大小常量一致。
 *
 * 跳页能力按真实可达性声明：
 * - Discourse topic：POST_NUMBER 精确（服务端直接解析楼层）；
 * - Discourse feed/channel/search：PAGE 精确；
 * - Discourse comments：契约未声明跳页，按不支持处理；
 * - Tieba topic/comments：POST_NUMBER 最近页（pn 只能到页，`poOnly`
 *   使楼层不连续，无法由页反推楼层）；
 * - Tieba/NMB feed/channel：PAGE 精确；
 * - NMB comments：PAGE 精确；`ReplyCount` 同时给出回复总数与 `ceil(/19)` 页数，
 *   越界页由调用方按 `totalPages` 拒绝，适配器不偷偷钳制；
 * - 社交与本地表面：不支持跳页，只有"加载更多"。
 *
 * 对未知 source 或未知 surface 提供确定性的保守回退。
 */
object PagingProfileRegistry {

    // ---- 页大小常量（与现有 source 一致）----

    private const val DISCOURSE_FEED_PAGE_SIZE = 30
    private const val DISCOURSE_COMMENT_PAGE_SIZE = 20

    /**
     * 应用广场的页大小。
     *
     * `mini-app-api/apps.json` 的 `per_page` 默认就是 40（参考客户端
     * `MiniAppDirectory.perPage` 缺省 40，CFluxDo `lib/models/mini_app.dart:150-160`），
     * 端点没有页大小参数，所以请求的页大小必须等于服务端自己的值。
     */
    private const val DISCOURSE_MINI_APP_PAGE_SIZE = 40

    /**
     * 商城的页大小。`pageSize` 是自由参数（参考客户端订单列表把它钳在 1..50），
     * 20 与其它列表一致，也不超过服务端愿意接受的上限。
     */
    private const val STORE_PAGE_SIZE = 20

    /** `discourse-boosts` 的 boosts-given 服务端固定每页 20 条（`before_boost_id` 游标）。 */
    private const val DISCOURSE_BOOST_PAGE_SIZE = 20

    /**
     * `discourse-reactions` 的 reactions-given 每页条数。
     *
     * The plugin has no page-size parameter; CFluxDo's load-more helper uses
     * `expectedPageSize: 20` for this endpoint (`lib/pages/user_profile_page.dart:1017`), which is
     * what the server returns for a `before_reaction_user_id` walk.
     */
    private const val DISCOURSE_REACTION_PAGE_SIZE = 20
    private const val TIEBA_PAGE_SIZE = 30
    private const val NMB_PAGE_SIZE = 19

    /**
     * Tieba search page size (`rn`).
     *
     * The hybrid endpoint accepts an explicit `rn`; 20 is the size the connector has always
     * sent (`TiebaSearchConnector.PAGE_SIZE`) and what the adapter now declares, so a token
     * minted here asks the server for exactly the rows the profile promises.
     */
    private const val TIEBA_SEARCH_PAGE_SIZE = 20

    /**
     * NMB search page size.
     *
     * NMB has no remote search endpoint: its hits come from the on-device cache, paged with
     * `LIMIT/OFFSET`. 20 matches the `threadPagingConfig()` default the cached
     * `searchTopics`/`searchComments` queries already use.
     */
    private const val NMB_SEARCH_PAGE_SIZE = 20
    private const val SOCIAL_PAGE_SIZE = 40
    private const val LOCAL_PAGE_SIZE = 30

    // 连接器表面：Discourse `/topics/created-by`、`/user_actions`（offset 步长）与
    // 站内信 `/topics/private-messages*.json` 的服务端页大小都是 30。
    private const val CONNECTOR_PAGE_SIZE = 30

    // 与本地表面的页大小常量保持一致（`InboxPageSize` / `ReaderPageSize` 与
    // Library/History/ReadLater 依赖里的 `PageSize`）。
    private const val LOCAL_LIBRARY_PAGE_SIZE = 30
    private const val LOCAL_INBOX_PAGE_SIZE = 50
    private const val LOCAL_READER_PAGE_SIZE = 40
    private const val LOCAL_HISTORY_PAGE_SIZE = 30
    private const val LOCAL_READ_LATER_PAGE_SIZE = 30

    /** 未知 source 的保守回退页大小。 */
    private const val FALLBACK_PAGE_SIZE = 30

    private fun pageJump(requiresTotal: Boolean = false): JumpCapability =
        JumpCapability(JumpTarget.PAGE, JumpAccuracy.EXACT, requiresTotal = requiresTotal)

    private fun postNumberJump(accuracy: JumpAccuracy): JumpCapability =
        JumpCapability(JumpTarget.POST_NUMBER, accuracy)

    private fun numbered(
        pageSize: Int,
        pageBase: Int,
        supportsTotalItems: Boolean = false,
        supportsTotalPages: Boolean = false,
        supportsBackward: Boolean = true,
        jump: JumpCapability? = null,
    ): PagingProfile = PagingProfile(
        kind = PagingKind.NUMBERED,
        pageSize = pageSize,
        pageBase = pageBase,
        supportsTotalItems = supportsTotalItems,
        supportsTotalPages = supportsTotalPages,
        supportsBackward = supportsBackward,
        jump = jump,
    )

    /**
     * sourceId -> surface -> profile。
     *
     * sourceId 使用契约中的规范家族标识："discourse"、"tieba"、"nmb"、
     * "social"、"local"。Discourse 实例的运行期 sourceId 由用户配置决定，
     * 在 Wave 2 适配器接入时按家族解析；未注册的标识走确定性回退。
     */
    private val profiles: Map<String, Map<String, PagingProfile>> = buildMap {
        put(
            "discourse",
            buildMap {
                put("feed", numbered(DISCOURSE_FEED_PAGE_SIZE, pageBase = 0, jump = pageJump()))
                put("channel", numbered(DISCOURSE_FEED_PAGE_SIZE, pageBase = 0, jump = pageJump()))
                put("search", numbered(DISCOURSE_FEED_PAGE_SIZE, pageBase = 1, jump = pageJump()))
                put(
                    "topic",
                    PagingProfile(
                        kind = PagingKind.WINDOW,
                        pageSize = DISCOURSE_COMMENT_PAGE_SIZE,
                        supportsBackward = true,
                        jump = postNumberJump(JumpAccuracy.EXACT),
                    ),
                )
                put(
                    "comments",
                    numbered(
                        DISCOURSE_COMMENT_PAGE_SIZE,
                        pageBase = 1,
                        // 服务端给 `posts_count`（条数），页数由适配器按自己的页大小算。
                        supportsTotalItems = true,
                    ),
                )
                // 嵌套视图 `/n/topic/{id}.json` 与 `/children` 的 `page` 都是零基。
                put(
                    "nested",
                    numbered(DISCOURSE_COMMENT_PAGE_SIZE, pageBase = 0, jump = pageJump()),
                )
                // 应用广场 `mini-app-api/apps.json` 的 `page` 是零基（网页端 `/apps` 的
                // 无限滚动从 0 开始），页大小是服务端 `per_page` 的默认值 40。
                put(
                    PagingSurfaces.MINI_APPS,
                    numbered(DISCOURSE_MINI_APP_PAGE_SIZE, pageBase = 0),
                )
                // 商城的 `page=1` 是第一页。
                put(PagingSurfaces.STORE, numbered(STORE_PAGE_SIZE, pageBase = 1))
                // `discourse-boosts` 的 boosts-given 是 `before_boost_id` 游标，服务端
                // 每页 20，只有向前（更旧）一个方向，没有跳页也没有总数。
                put(
                    PagingSurfaces.BOOSTS,
                    PagingProfile(
                        kind = PagingKind.CURSOR,
                        pageSize = DISCOURSE_BOOST_PAGE_SIZE,
                        supportsBackward = false,
                    ),
                )
                // `boosts-given` 用同一个游标字段，但表面名不同：楼层内 Boost 列表的
                // 令牌不能被重放到用户发出的 Boost 上（反之亦然）。
                put(
                    PagingSurfaces.PROFILE_BOOSTS_GIVEN,
                    PagingProfile(
                        kind = PagingKind.CURSOR,
                        pageSize = DISCOURSE_BOOST_PAGE_SIZE,
                        supportsBackward = false,
                    ),
                )
                // `topics/voted-by` 是标准话题列表：零基 page，`more_topics_url` 是
                // 唯一的“还有”信号。
                put(
                    PagingSurfaces.PROFILE_VOTES,
                    numbered(CONNECTOR_PAGE_SIZE, pageBase = 0),
                )
                // `solution/by_user.json` 用 offset 取页且没有 more 标记；连接器只报告
                // 单页，令牌仍按同一套零基页码契约校验（不会凭空多出一页）。
                put(
                    PagingSurfaces.PROFILE_SOLVED,
                    numbered(CONNECTOR_PAGE_SIZE, pageBase = 0),
                )
                // `discourse-reactions` 按 `before_reaction_user_id` 游标分页，服务端
                // 每页 20（CFluxDo `user_profile_page.dart:1017` 的 expectedPageSize）。
                put(
                    PagingSurfaces.PROFILE_REACTIONS,
                    PagingProfile(
                        kind = PagingKind.CURSOR,
                        pageSize = DISCOURSE_REACTION_PAGE_SIZE,
                        supportsBackward = false,
                    ),
                )
            },
        )
        put(
            "tieba",
            buildMap {
                put("feed", numbered(TIEBA_PAGE_SIZE, pageBase = 1, jump = pageJump()))
                put("channel", numbered(TIEBA_PAGE_SIZE, pageBase = 1, jump = pageJump()))
                put(
                    "topic",
                    numbered(
                        TIEBA_PAGE_SIZE,
                        // Same official pbPage `pn` as comments: zero-based.
                        pageBase = 0,
                        // `pbPage.page.total_page` 是页数，不是条数。
                        supportsTotalPages = true,
                        jump = postNumberJump(JumpAccuracy.NEAREST_PAGE),
                    ),
                )
                put(
                    "comments",
                    numbered(
                        TIEBA_PAGE_SIZE,
                        // Official pbPage `pn` is zero-based: the first request is
                        // `pn=0` (TiebaLite `LoadFirstPage`), the next is `pn=1`.
                        // A one-based token here silently skipped page 1.
                        pageBase = 0,
                        supportsTotalPages = true,
                        jump = postNumberJump(JumpAccuracy.NEAREST_PAGE),
                    ),
                )
                // 混合搜索 `mo/q/search/thread` 的 `pn` 是一基，`rn` 显式给出页大小；
                // `data.has_more` 是唯一可靠的"还有"信号（满页不是证据）。
                put(
                    PagingSurfaces.SEARCH,
                    numbered(
                        TIEBA_SEARCH_PAGE_SIZE,
                        pageBase = 1,
                        jump = pageJump(),
                    ),
                )
            },
        )
        put(
            "nmb",
            buildMap {
                put("feed", numbered(NMB_PAGE_SIZE, pageBase = 1, jump = pageJump()))
                put("channel", numbered(NMB_PAGE_SIZE, pageBase = 1, jump = pageJump()))
                put("topic", numbered(NMB_PAGE_SIZE, pageBase = 1, jump = pageJump()))
                put(
                    "comments",
                    numbered(
                        NMB_PAGE_SIZE,
                        pageBase = 1,
                        // 串载荷里的 `ReplyCount` 是服务端声明的条数；固定 19 条/页，
                        // 所以总页数 `ceil(ReplyCount/19)` 也是服务端事实。
                        supportsTotalItems = true,
                        supportsTotalPages = true,
                        jump = pageJump(requiresTotal = false),
                    ),
                )
                // NMB 没有远端搜索：命中来自本机缓存（SQLite `LIKE`），按
                // `LIMIT/OFFSET` 翻页。页大小与 `threadPagingConfig()` 默认值一致。
                put(
                    PagingSurfaces.SEARCH,
                    numbered(
                        NMB_SEARCH_PAGE_SIZE,
                        pageBase = 1,
                        jump = pageJump(),
                    ),
                )
            },
        )
        put(
            "social",
            buildMap {
                put(
                    "timeline",
                    PagingProfile(
                        kind = PagingKind.CURSOR,
                        pageSize = SOCIAL_PAGE_SIZE,
                        // 缓存令牌流仅向前（更旧行）；连接器的 newer/older 两个方向
                        // 只存在于 refresh 内部，不产生 previous 令牌。
                        supportsBackward = false,
                    ),
                )
            },
        )
        put(
            "local",
            buildMap {
                put("library", localProfile(LOCAL_LIBRARY_PAGE_SIZE))
                put("inbox", localProfile(LOCAL_INBOX_PAGE_SIZE))
                put("reader", localProfile(LOCAL_READER_PAGE_SIZE))
                put(PagingSurfaces.HISTORY, localProfile(LOCAL_HISTORY_PAGE_SIZE))
                put(PagingSurfaces.READ_LATER, localProfile(LOCAL_READ_LATER_PAGE_SIZE))
                put(PagingSurfaces.MY_REPLIES, localProfile(LOCAL_HISTORY_PAGE_SIZE))
            },
        )
        // 连接器表面。页码基准为 0（连接器直接接受 native 页码），仅向前、无跳页、
        // 不声明 total：连接器没有给出条数/页数，适配器不得从满页推断“还有”。
        put(
            PROFILE_CONNECTOR_FAMILY,
            buildMap {
                put(PagingSurfaces.PROFILE_TOPICS, connectorNumbered())
                // `/user_actions.json` 的 offset 以页大小递增，等价于零基页码。
                put(PagingSurfaces.PROFILE_ACTIONS, connectorNumbered())
                // Discourse follow 插件在 page 0 返回整表（more=false）；令牌仍按
                // 档案换算，但适配器只在真实 more 信号出现时才给出 next。
                put(PagingSurfaces.PROFILE_FOLLOWERS, connectorNumbered())
            },
        )
        put(
            CHAT_CONNECTOR_FAMILY,
            buildMap {
                put(PagingSurfaces.CHAT_PM, connectorNumbered())
            },
        )
    }

    /**
     * 已知家族但未声明的 surface 的保守档案：保留家族的页大小与页码
     * 基准，但不支持跳页。
     */
    private val familyDefaults: Map<String, PagingProfile> = mapOf(
        "discourse" to numbered(DISCOURSE_FEED_PAGE_SIZE, pageBase = 0),
        "tieba" to numbered(TIEBA_PAGE_SIZE, pageBase = 1),
        "nmb" to numbered(NMB_PAGE_SIZE, pageBase = 1),
        "social" to PagingProfile(kind = PagingKind.CURSOR, pageSize = SOCIAL_PAGE_SIZE),
        "local" to localProfile(LOCAL_PAGE_SIZE),
        PROFILE_CONNECTOR_FAMILY to connectorNumbered(),
        CHAT_CONNECTOR_FAMILY to connectorNumbered(),
    )

    /** 连接器表面的保守档案：零基页码、仅向前、无跳页、不声明 total。 */
    private fun connectorNumbered(): PagingProfile = numbered(
        pageSize = CONNECTOR_PAGE_SIZE,
        pageBase = 0,
        supportsBackward = false,
    )

    /** 完全未知 source 的确定性回退：一基 30 页码，无跳页。 */
    private val fallbackProfile: PagingProfile = numbered(FALLBACK_PAGE_SIZE, pageBase = 1)

    /** 无跳页能力时的确定性回退。 */
    private val fallbackJump: JumpCapability =
        JumpCapability(JumpTarget.PAGE, JumpAccuracy.UNSUPPORTED)

    private fun localProfile(pageSize: Int = LOCAL_PAGE_SIZE): PagingProfile = PagingProfile(
        // keyset：令牌是 (排序键, id) 位置，不是 offset；行变化不会跳过/重复存活行。
        kind = PagingKind.LOCAL_KEYSET,
        pageSize = pageSize,
        // 本地查询有独立的 count 查询，返回的是条数。
        supportsTotalItems = true,
        // 仅向前：本地表面没有跳页，也没有反向游标。
        supportsBackward = false,
    )

    /**
     * 返回某 source + surface 的分页档案。
     *
     * 查找顺序：已声明的 (source, surface) 档案 → 已知家族的保守默认 →
     * 完全未知 source 的确定性回退。结果对同一输入是确定的。
     */
    fun pagingProfile(sourceId: String, surface: String): PagingProfile =
        profiles[sourceId]?.get(surface)
            ?: familyDefaults[sourceId]
            ?: fallbackProfile

    /**
     * 返回某 source + surface 声明的跳页能力。
     *
     * 档案未声明跳页或 source/surface 未知时，返回确定性的
     * `PAGE + UNSUPPORTED` 回退。
     */
    fun jumpCapability(sourceId: String, surface: String): JumpCapability =
        pagingProfile(sourceId, surface).jump ?: fallbackJump
}
