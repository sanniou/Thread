package ai.saniou.thread.feature.dialect

import ai.saniou.coreui.components.theme.ThreadSource
import ai.saniou.thread.domain.model.ComposerMarkup
import ai.saniou.thread.domain.model.SourceCapabilities
import ai.saniou.thread.domain.model.forum.FeedFilter

/**
 * How a source names a post in the reading stream (spec §8.1 [PostIdentity]).
 *
 * The page renders [ThreadDialect.identity] as a chip and never asks which
 * source it is talking to.
 */
enum class PostIdentity(val label: String) {
    Floor("楼"),
    PostNumber("#"),
    ThreadNo("No."),
}

/** Reply nesting supported by a source (spec §8.1 [ReplyNesting]). */
enum class ReplyNesting {
    None,
    OneLevel,
    Tree,
}

/**
 * Feed filters a source advertises in the T2 filter bar (spec §6.2).
 *
 * Every value maps to a real `FeedFilter`, so a chip can never advertise a read no connector
 * could honour. The reference's “following” feed is not a filter here: Tieba serves it as its
 * own trend tab (关注), which the feed exposes as a scope chip instead.
 */
enum class FeedFilterKind(val label: String) {
    Latest("最新"),
    New("新"),
    Unread("未读"),
    Unseen("未见"),
    Hot("热门"),
    Top("排行"),
}

/** Domain filter a chip maps to; the feed vocabulary and the connector vocabulary are 1:1. */
fun FeedFilterKind.toDomainFeedFilter(): FeedFilter = when (this) {
    FeedFilterKind.Latest -> FeedFilter.LATEST
    FeedFilterKind.New -> FeedFilter.NEW
    FeedFilterKind.Unread -> FeedFilter.UNREAD
    FeedFilterKind.Unseen -> FeedFilter.UNSEEN
    FeedFilterKind.Hot -> FeedFilter.HOT
    FeedFilterKind.Top -> FeedFilter.TOP
}

/** Feed sort options; only advertised values reach the C15 sort control. */
enum class FeedSort(val label: String) {
    LatestActivity("最后回复"),
    Created("发帖时间"),
    Replies("回复数"),
}

/**
 * Capability-derived presentation of one feed source.
 *
 * Built once per source from [SourceCapabilities]; pages render [filters] and
 * [sorts] as-is and never branch on a source id.
 */
data class FeedDialect(
    val filters: List<FeedFilterKind>,
    val sorts: List<FeedSort>,
    val defaultSort: FeedSort = FeedSort.LatestActivity,
    val supportsSourceFilter: Boolean = true,
    val supportsNotInterested: Boolean = false,
) {
    fun supports(filter: FeedFilterKind): Boolean = filter in filters
    fun supports(sort: FeedSort): Boolean = sort in sorts

    companion object {
        val Minimal: FeedDialect = FeedDialect(
            filters = listOf(FeedFilterKind.Latest),
            sorts = listOf(FeedSort.LatestActivity),
        )
    }
}

/**
 * Maps capabilities to the feed filter/sort vocabulary (spec §8.3).
 *
 * The chip list is the product vocabulary intersected with the filters the
 * connector declares in [SourceCapabilities.feed]; a source never gets a chip it
 * cannot serve. Sorts collapse to the default when the connector does not honour
 * `order`.
 */
fun feedDialect(capabilities: SourceCapabilities): FeedDialect {
    val feed = capabilities.feed
    val filters = FeedFilterKind.entries.filter { kind -> feed.supports(kind.toDomainFeedFilter()) }
    val sorts = if (feed.supportsSort) {
        FeedSort.entries
    } else {
        listOf(FeedSort.LatestActivity)
    }
    return FeedDialect(
        filters = filters,
        sorts = sorts,
        supportsNotInterested = capabilities.supportsNotInterested,
    )
}

/**
 * The one dialect every Thread page slot reads (spec §8.1).
 *
 * All values are derived from [SourceCapabilities]; nothing here is keyed on a
 * source id, so a new connector gets the right grammar by declaring capabilities.
 */
data class ThreadDialect(
    val identity: PostIdentity,
    val nesting: ReplyNesting,
    val maxNestingDepth: Int,
    val supportsPoOnly: Boolean,
    val supportsReverse: Boolean,
    val supportsJump: Boolean,
    val supportsQuote: Boolean,
    val supportsLike: Boolean,
    /** The source's 楼中楼 endpoint accepts its own like (`opAgree obj_type=2`). */
    val supportsNestedActions: Boolean = false,
    val likeLabel: String,
    /** Tieba 踩 (`opAgree agree_type=5`); the button renders only when the source has it. */
    val supportsDownvote: Boolean = false,
    val supportsReactions: Boolean,
    val supportsPoll: Boolean,
    val supportsPollVoting: Boolean,
    val supportsReport: Boolean,
    /** Save/unsave a post; the button is hidden when the source keeps no bookmarks. */
    val supportsSave: Boolean,
    val supportsEdit: Boolean,
    val supportsDelete: Boolean,
    val supportsComposer: Boolean,
    val supportsEmoticonTokens: Boolean,
    /** Per-post watermark toggle (Tieba `pic_water_type`, NMB `water`). */
    val supportsWatermark: Boolean = false,
    /** Per-post 原图 upload (Tieba `saveOrigin`); absent elsewhere. */
    val supportsOriginalImage: Boolean = false,
    /** Optional anonymous display name (`name_show` / NMB `name`). */
    val supportsAnonymousAuthor: Boolean = false,
    /**
     * The author line is the source's opaque id/hash (NMB `user_hash`), not a display name.
     *
     * The payload's `name` is only an optional alias whose blank default is 无名氏, so the
     * reader must use the hash and hide the sentinel instead of signing every post alike.
     */
    val authorIdentityIsId: Boolean = false,
    /** The source sends portraits; false keeps the text column without an initials disc. */
    val supportsAuthorAvatars: Boolean = true,
    /** A quote is the source's body reference (`>>No.<id>`), not an `@name` mention. */
    val quotesByReference: Boolean = false,
    /** The payload uses 无名氏/无标题 as blank-field sentinels; the reader hides them. */
    val usesPlaceholderSentinels: Boolean = false,
    /**
     * 悄悄话开关：仅当服务端确认当前账号是员工（管理员/版主）时为 true。
     *
     * 它不在静态能力里，而是按读者解析（Discourse composer 的 `canWhisper = currentUser.staff`）。
     */
    val supportsWhisper: Boolean = false,
    /** `[a,b]` dice grammar the source's own parser understands. */
    val supportsDice: Boolean = false,
    /** Grammar the source's parser accepts; only Markdown gets the formatting toolbar. */
    val composerMarkup: ComposerMarkup = ComposerMarkup.Plain,
    /** `@` autocomplete backed by the search connector's user promise. */
    val supportsMentions: Boolean = false,
    /** `#` autocomplete backed by the search connector's tag promise. */
    val supportsHashtags: Boolean = false,
    /** The picker may return audio/video next to images. */
    val supportsMediaAttachments: Boolean = false,
    /** A one-time third-party-client notice before the first send (Tieba). */
    val requiresPostWarning: Boolean = false,
    /** Source-declared body length bounds; null means the source declares none. */
    val minPostLength: Int? = null,
    /**
     * The source can create/delete/flag Boosts (`discourse-boosts`).
     *
     * This is only the source-level gate. The per-floor gate is the server's own `can_boost`
     * on the post, so a plugin-enabled site still hides the entry point where the server says
     * the reader may not boost (already boosted, own post, permissions).
     */
    val supportsBoost: Boolean,
    /**
     * Q&A post voting (`discourse-post-voting`): 赞成/反对 on an answer.
     *
     * Only the source-level gate. The per-post gate is `Comment.voting.canVote`, derived from
     * the payload, so a source that advertises voting still shows no control where the server
     * would refuse one.
     */
    val supportsPostVoting: Boolean,
    /** `discourse-topic-voting`: the topic itself can be upvoted. */
    val supportsTopicVote: Boolean = false,
    /**
     * The reader may switch a Q&A topic between 票数 and 最新 order.
     *
     * True only when the source both does Q&A voting and reads through a topic-window
     * connector, because the switch is expressed as the connector's own `filter=activity`
     * argument (`TopicWindowRequest.filter`). A source that cannot carry that argument gets no
     * switch: a control that changes nothing would be worse than no control.
     */
    val supportsVoteOrder: Boolean,
    /**
     * 平铺/树形 阅读模式：站点装的是嵌套话题插件（`/n/topic/...`）。
     *
     * 只由 [SourceCapabilities.supportsNestedTree] 决定，不按 source id 猜测：插件缺失的站点
     * 连切换控件都不显示，而不是让读者点进一个每次都会 404 的空树。
     */
    val supportsNestedTree: Boolean = false,
    /**
     * 话题内搜索：在本主题的楼层里按关键词查找。
     *
     * 只由 [SourceCapabilities.supportsTopicSearch] 决定；没有该连接器的来源不渲染搜索框，
     * 因为站内搜索（另一条连接器）返回的是跨主题结果，不能拿来冒充本主题的命中。
     */
    val supportsTopicSearch: Boolean = false,
    /**
     * 服务端话题视图过滤（热门回复 / 只看顶层 / 只看某人）。
     *
     * 只由 [SourceCapabilities.supportsTopicViewFilters] 决定：这是 Discourse `TopicView`
     * 自己的参数，Tieba/NMB 没有对应请求，所以那边不渲染这些 chip。
     */
    val supportsTopicViewFilters: Boolean = false,
    /**
     * AI 摘要 (`discourse-ai`): the source ships the summary connector.
     *
     * Only this capability makes the ⋯ entry and Ctrl/Cmd+L appear. The port can still fail
     * (connector not registered in this build); the sheet then shows the port's own message
     * instead of an entry point that promises a summary it cannot produce.
     */
    val supportsTopicSummary: Boolean = false,
    /**
     * 话题关注级别与标记未读（`TopicTrackingConnector`）。
     *
     * Only a source that exposes the tracking connector advertises it: Tieba/NMB have no
     * server subscription level, so a 关注 entry there would be a control that changes
     * nothing.
     */
    val supportsTracking: Boolean = false,
    val maxAttachments: Int,
    val commentPageSize: Int,
    val maxPostLength: Int?,
) {
    val showsNestedReplies: Boolean get() = nesting != ReplyNesting.None

    companion object {
        /** Conservative baseline: a read-only, unpaginated stream with no actions. */
        val Default: ThreadDialect = threadDialect(
            SourceCapabilities(supportsReplies = false, supportsPagination = false),
        )

        fun from(capabilities: SourceCapabilities): ThreadDialect =
            threadDialect(capabilities)
    }
}

/**
 * Derives the reading grammar from capabilities.
 *
 * Identity: an explicit post window means post numbers (Discourse); otherwise a
 * paginated floor thread is a floor (`楼`); the rest fall back to a thread-local
 * `No.` reference. Nesting, quote, like, poll and composer affordances all
 * collapse to the conservative value when the capability is absent.
 */
fun threadDialect(capabilities: SourceCapabilities): ThreadDialect {
    val identity = when {
        capabilities.supportsTopicWindow -> PostIdentity.PostNumber
        capabilities.hasJumpPage -> PostIdentity.Floor
        else -> PostIdentity.ThreadNo
    }
    val nesting = when {
        capabilities.hasSubComments && capabilities.supportsTopicWindow -> ReplyNesting.Tree
        capabilities.hasSubComments -> ReplyNesting.OneLevel
        else -> ReplyNesting.None
    }
    return ThreadDialect(
        identity = identity,
        nesting = nesting,
        maxNestingDepth = if (nesting == ReplyNesting.Tree) 3 else 1,
        supportsPoOnly = capabilities.hasPoOnly,
        supportsReverse = capabilities.supportsPagination,
        supportsJump = capabilities.hasJumpPage ||
            capabilities.hasPageJump ||
            capabilities.supportsTopicWindow,
        supportsQuote = capabilities.supportsReplies,
        supportsLike = capabilities.hasUpvote,
        supportsNestedActions = capabilities.supportsNestedReplyActions,
        likeLabel = "赞",
        supportsDownvote = capabilities.hasDownvote,
        supportsReactions = capabilities.supportsPostReactions,
        supportsPoll = capabilities.hasPoll,
        supportsPollVoting = capabilities.hasPoll && capabilities.supportsPollVoting,
        supportsReport = capabilities.supportsReport,
        supportsSave = capabilities.supportsBookmarks,
        supportsEdit = capabilities.supportsPostEditing,
        supportsDelete = capabilities.supportsPostDeletion,
        supportsComposer = capabilities.supportsReplies,
        // Tieba's own inline-emoticon grammar (`#(name)`); every other source posts
        // Markdown/HTML and would store the token as literal text.
        supportsEmoticonTokens = capabilities.supportsEmoticonTokens,
        supportsWatermark = capabilities.supportsWatermark,
        supportsOriginalImage = capabilities.supportsOriginalImage,
        supportsAnonymousAuthor = capabilities.supportsAnonymousAuthor,
        authorIdentityIsId = capabilities.authorIdentityIsId,
        supportsAuthorAvatars = capabilities.supportsAuthorAvatars,
        quotesByReference = capabilities.quotesByReference,
        usesPlaceholderSentinels = capabilities.usesPlaceholderSentinels,
        supportsDice = capabilities.supportsDice,
        composerMarkup = capabilities.composerMarkup,
        supportsMentions = capabilities.search.remote &&
            (capabilities.search.mentionValidation || capabilities.search.userResults),
        supportsHashtags = capabilities.search.tagAutocomplete,
        supportsMediaAttachments = capabilities.supportsMediaAttachments,
        requiresPostWarning = capabilities.requiresPostWarning,
        minPostLength = capabilities.minPostLength,
        supportsBoost = capabilities.supportsBoost,
        supportsPostVoting = capabilities.supportsPostVoting,
        supportsTopicVote = capabilities.supportsTopicVote,
        supportsVoteOrder = capabilities.supportsPostVoting && capabilities.supportsTopicWindow,
        supportsNestedTree = capabilities.supportsNestedTree,
        supportsTopicSearch = capabilities.supportsTopicSearch,
        supportsTopicViewFilters = capabilities.supportsTopicViewFilters,
        supportsTopicSummary = capabilities.supportsTopicSummary,
        supportsTracking = capabilities.supportsTopicTracking,
        // Single-file sources cannot be given a longer list: the dock must refuse the second
        // pick locally instead of letting the connector drop or reject files later.
        maxAttachments = when {
            !capabilities.supportsAttachments -> 0
            capabilities.supportsMultipleAttachments ->
                capabilities.maxAttachmentsPerPost.coerceIn(2, MAX_MULTI_ATTACHMENTS)
            else -> 1
        },
        commentPageSize = capabilities.commentPageSize ?: 20,
        // No source in the connector set publishes a body-length contract; the previous
        // 2000 was a page constant applied to every source. The composer counts characters
        // and lets the server's own refusal (surfaced verbatim) enforce an unknown limit.
        maxPostLength = capabilities.maxPostLength,
    )
}

/** Client ceiling for one post, matching the connector's own multi-file guard. */
private const val MAX_MULTI_ATTACHMENTS = 10

/**
 * Source identity table: accent for dots and chips (spec §2.5).
 *
 * Deliberately a data map, not a behavior branch: pages never read it, they
 * receive the resolved [ThreadSource] inside their state models. Wiring may
 * override [entries] before constructing dependencies.
 */
object SourceIdentityTable {
    val entries: Map<String, ThreadSource> = mapOf(
        "tieba" to ThreadSource.Tieba,
        "baidu" to ThreadSource.Tieba,
        "nmb" to ThreadSource.Nmbxd,
        "nmbxd" to ThreadSource.Nmbxd,
        "adnmb" to ThreadSource.Nmbxd,
        "discourse" to ThreadSource.Discourse,
        "linuxdo" to ThreadSource.Discourse,
        "reader" to ThreadSource.Feed,
        "rss" to ThreadSource.Feed,
        "social" to ThreadSource.Social,
    )

    fun accentFor(sourceId: String): ThreadSource =
        entries[sourceId.lowercase()] ?: ThreadSource.Feed
}
