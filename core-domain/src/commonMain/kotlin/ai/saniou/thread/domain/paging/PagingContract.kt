package ai.saniou.thread.domain.paging

import kotlinx.serialization.Serializable
import kotlin.jvm.JvmInline

/**
 * 分页 / 跳页契约（Wave 1）。
 *
 * 核心原则：
 * 1. 分页令牌（[PageToken]）是不透明的，UI 与状态层原样保存、传递，
 *    不得解析、递增或比较其内部含义。
 * 2. 分页语义由 source 拥有，页码基准（零基/一基）只存在于适配器内部，
 *    绝不离开 source 适配器。
 * 3. 令牌绑定查询（query fingerprint），来自不同查询的令牌是过期的，
 *    必须重新开始，而不是复用。
 * 4. `hasMore` 是显式声明的，默认由 `next != null` 推导，但当原生 API
 *    给出总数或明确结尾时，source 可以单独返回 `hasMore`。
 * 5. 一次分页请求产生一页有界结果，任何 surface 都不得加载"全部"。
 *
 * Wave 1 只交付纯契约类型与校验，不改变任何 UI、v2 状态、feed/thread/
 * search/channel reducer、store 或现有 source/connector 的方法行为。
 */

/**
 * 不透明的分页令牌，由 source 编码并负责其含义。
 *
 * UI 与状态层按原样保存和传递（`nextToken` / `previousToken`），
 * 不得解析其内部的页码、游标或偏移，也不得对其做算术或比较。
 */
@JvmInline
value class PageToken(
    val value: String,
)

/**
 * 分页策略种类。
 */
@Serializable
enum class PagingKind {
    /** 页码分页（`page` / `pn` 查询参数，如 Discourse feed、Tieba 一基页）。 */
    NUMBERED,
    /** 游标分页（`max_id` / `min_id` 等游标，如 ActivityPub 社交时间线）。 */
    CURSOR,
    /** 窗口分页（帖子流窗口，按 post id / post number 定位，如 Discourse topic）。 */
    WINDOW,
    /**
     * 本地 keyset 分页：令牌是最后一行的 `(sortKeys, id)` 位置，
     * SQL 用同一稳定顺序的严格“之后”谓词继续（Library / Inbox / Reader）。
     * 行在两次翻页之间被插入或删除也不会跳过/重复存活行。
     */
    LOCAL_KEYSET,
    /**
     * 本地 offset 分页（`LIMIT/OFFSET`）。仅保留给无法提供稳定排序快照的
     * 本地缓存读取；Library / Inbox / Reader 已改用 [LOCAL_KEYSET]，
     * 因为它们的行会在读取之间变化。
     */
    LOCAL_OFFSET,
}

/**
 * 一次分页请求的起点锚点。
 *
 * 用户或状态层只能表达"从哪里开始"，页码基准的换算由 source 适配器完成。
 */
sealed interface PageAnchor {
    /** 从头开始（第一页）。 */
    data object Start : PageAnchor

    /** 在给定令牌之后继续（向前翻页）。 */
    data class After(val token: PageToken) : PageAnchor

    /** 在给定令牌之前继续（向后翻页）。 */
    data class Before(val token: PageToken) : PageAnchor

    /**
     * 用户可见的 1-based 页码或楼层/位置锚点。
     * 适配器必须校验该 surface 是否声明了跳页能力（supportsJump），
     * 但锚点本身携带的是用户意图，而不是 source 内部页码。
     */
    data class Index(val page: Int) : PageAnchor
}

/**
 * 一次分页请求。
 *
 * @param anchor 从哪里开始
 * @param limit 请求的条数，必须为正
 * @param queryFingerprint 查询指纹（filter/sort/search/po/reverse 等），
 *    令牌与请求都绑定该指纹；指纹空白的请求是无效的
 */
data class PageRequest(
    val anchor: PageAnchor = PageAnchor.Start,
    val limit: Int,
    val queryFingerprint: String,
) {
    init {
        require(limit > 0) { "limit must be positive" }
        require(queryFingerprint.isNotBlank()) {
            "queryFingerprint must not be blank"
        }
        if (anchor is PageAnchor.Index) {
            require(anchor.page >= 1) { "Index page must be >= 1" }
        }
    }
}

/**
 * 一页分页结果。
 *
 * @param T 数据类型
 * @param items 当前页数据
 * @param next 下一页令牌（null 表示没有下一页）
 * @param previous 上一页令牌（null 表示没有上一页）
 * @param hasMore 是否还有更多数据。默认由 `next != null` 推导；
 *    当原生 API 给出总数或明确结尾时，source 可显式返回。
 *    "满页"本身不是证据，只有 source 才能给出明确判断。
 * @param totalItems 总**条数**（仅当 source 能给出条数时才非 null）。
 *    分页对话框不得用它除以页大小来推算页数：页大小属于 source。
 * @param totalPages 总**页数**（仅当 source 能给出页数时才非 null）。
 *    适配器可以由服务端声明的条数 + 自己的页大小推导（它是唯一知道页大小的地方），
 *    但不得用“已经看到多少页”反推。
 *    这两个字段必须分开：Discourse 给的是 `posts_count`（条数），Tieba 给的是
 *    `total_page`（页数），把它们塞进同一个 `total` 会让调用方按错的单位计算。
 * @param pageIndex 当前页的 1-based 页码（仅当 source 支持时）
 */
data class Page<T>(
    val items: List<T>,
    val next: PageToken? = null,
    val previous: PageToken? = null,
    val hasMore: Boolean = next != null,
    val totalItems: Long? = null,
    val totalPages: Long? = null,
    val pageIndex: Int? = null,
)

/**
 * 源家族 × surface 声明的跳页目标。
 */
enum class JumpTarget {
    /** 跳页目标：页码（1-based 页码或地板）。 */
    PAGE,
    /** 跳楼层目标：楼层号（`post_number`）。 */
    POST_NUMBER,
    /** 跳楼层目标：帖子 id（`post_id`）。 */
    POST_ID,
}

/**
 * 跳页精度，由 source 声明其真实可达性。
 */
enum class JumpAccuracy {
    /** 精确落在请求的行或页。 */
    EXACT,
    /** 落在包含目标的最近页（落地后仍需在页内定位）。 */
    NEAREST_PAGE,
    /** 不支持跳页。 */
    UNSUPPORTED,
}

/**
 * 一个 surface 声明的跳页能力。
 *
 * @param target 跳页目标类型
 * @param accuracy 跳页精度（真实可达性）
 * @param requiresTotal 精确跳页是否依赖总数。无 total 的源无法校验范围，
 *    跳页对话框不得声称 `第 1–N 楼`，只能提供开放式输入
 */
data class JumpCapability(
    val target: JumpTarget,
    val accuracy: JumpAccuracy,
    val requiresTotal: Boolean = false,
)

/**
 * 一个请求跳页的目标 + 值。
 *
 * @param target 跳页目标类型
 * @param value 页码（1-based 页码）或楼层号
 * @param postId [JumpTarget.POST_ID] 目标时携带的帖子 id
 */
data class JumpRequest(
    val target: JumpTarget,
    val value: Long,
    val postId: String? = null,
) {
    init {
        require(value >= 1) { "jump value must be >= 1" }
        if (target == JumpTarget.POST_ID) {
            require(!postId.isNullOrBlank()) {
                "POST_ID jump requires a non-blank postId"
            }
        }
    }
}

/**
 * 一个 surface（surface 即 source 上的某个分页表面：feed、channel、
 * topic、comments、search 等）声明的分页能力档案。
 *
 * 用于在 source 适配器与 surface 之间声明其分页策略、页大小、页码基准、
 * 总数支持、跳页能力等。UI 层不再需要了解每个 source 的页码基准——
 * 这是本契约要消除的缺陷。
 *
 * @param kind 分页策略种类
 * @param pageSize 每页的条数，必须为正
 * @param pageBase 页码基准：NUMBERED 策略时为 0（零基页码，如 Discourse
 *    feed）或 1（一基页码，如 Tieba/NMB 页码）；其他策略为 null，
 *    页码基准只用于 NUMBERED 策略
 * @param supportsTotalItems 是否声明总条数（`Page.totalItems`）
 * @param supportsTotalPages 是否声明总页数（`Page.totalPages`）
 * @param supportsBackward 是否支持向后翻页（previous）
 * @param stableOrder 是否保证稳定排序（跨页稳定的顺序）
 * @param jump 该 surface 声明的跳页能力，null 表示不支持跳页
 */
data class PagingProfile(
    val kind: PagingKind,
    val pageSize: Int,
    val pageBase: Int? = null,
    val supportsTotalItems: Boolean = false,
    val supportsTotalPages: Boolean = false,
    val supportsBackward: Boolean = false,
    val stableOrder: Boolean = true,
    val jump: JumpCapability? = null,
) {
    /**
     * 是否声明了跳页能力。派生自 [jump]，避免两个字段表达同一信息而互相矛盾。
     */
    val supportsJump: Boolean
        get() = jump != null

    init {
        require(pageSize > 0) { "pageSize must be positive" }
        require(kind != PagingKind.NUMBERED || pageBase == 0 || pageBase == 1) {
            "NUMBERED profiles require pageBase 0 (zero-based) or 1 (one-based)"
        }
        require(kind == PagingKind.NUMBERED || pageBase == null) {
            "pageBase is only meaningful for NUMBERED profiles"
        }
    }
}
