package ai.saniou.thread.domain.model

import ai.saniou.thread.domain.model.forum.FeedCapabilities

/**
 * The markup grammar a source's own parser accepts in a post body.
 *
 * The composer's formatting toolbar and block inserters emit syntax, so they must know which
 * grammar is understood: Discourse parses Markdown, A岛 (NMB) parses its BBCode-ish board
 * grammar, and Tieba stores plain text plus `#(name)`/image markup. A tool that emits syntax
 * the server does not parse would publish literal brackets, so the toolbar is derived from
 * this declaration instead of a source id.
 */
enum class ComposerMarkup { Plain, Bbcode, Markdown }

/**
 * 定义数据源的功能能力，用于 UI 层进行功能降级。
 */
data class SourceCapabilities(
    val supportsChannelCatalog: Boolean = true,
    val supportsFeedAggregation: Boolean = true,
    val supportsSearch: Boolean = false,
    val supportsTopicCreation: Boolean = false,
    val supportsReplies: Boolean = false,
    val supportsAttachments: Boolean = false,
    /**
     * The posting connector uploads several files for one post (Discourse uploads each and
     * embeds one reference per file). Single-image sources (Tieba, NMB) keep this false and
     * reject a longer list instead of silently dropping files.
     */
    val supportsMultipleAttachments: Boolean = false,
    /**
     * Upper bound on files one post may carry. Only meaningful together with
     * [supportsMultipleAttachments]; a single-file source is always 1.
     *
     * This is a client-side ceiling: no connector can read a server-side per-post limit from
     * its public API, so a stricter server still rejects the post and its message is surfaced.
     */
    val maxAttachmentsPerPost: Int = 1,
    val supportsUserContent: Boolean = false,
    val supportsLogin: Boolean = false,
    val supportsPagination: Boolean = true,
    val commentPageSize: Int? = null,
    val hasSubComments: Boolean = false, // 是否支持楼中楼
    /**
     * A 楼中楼 row carries its own like/report endpoint (`opAgree obj_type=2`).
     *
     * Kept separate from [hasUpvote]: a source can like floors and still have no sub-post
     * endpoint, and the reader must not paint a 赞 on a row that endpoint would refuse.
     */
    val supportsNestedReplyActions: Boolean = false,
    val hasUpvote: Boolean = false,      // 是否支持点赞
    val hasDownvote: Boolean = false,    // 是否支持点踩
    val hasPoOnly: Boolean = false,      // 是否支持只看PO
    /**
     * Floor jump: the source can address a reply by its floor number (Tieba `pn`, Discourse
     * `post_number`). Also what makes the reader print a floor identity (`#12`).
     */
    val hasJumpPage: Boolean = false,
    /**
     * Page jump only: the source can be asked for a page, but a reply has no floor (NMB).
     *
     * Kept apart from [hasJumpPage] because the two decide different things: this one only
     * enables the jump entry, while [hasJumpPage] also picks the post identity. NMB labels a
     * reply `No.<id>`, so folding both into one flag would have printed `#<id>` instead.
     */
    val hasPageJump: Boolean = false,
    /**
     * The source names an author by its opaque id/hash instead of the display-name field.
     *
     * A岛 (NMB) sends `user_hash` plus an optional self-chosen `name` whose blank default is
     * the literal 无名氏, so printing `name` signs every post with the same placeholder. Tieba
     * and Discourse carry real display names and keep this false.
     */
    val authorIdentityIsId: Boolean = false,
    /**
     * The source sends per-author portraits.
     *
     * A岛 has no avatar field at all: its reader must not paint an initials disc, because the
     * disc stands in for an image the source could have sent. Defaults to true for sources
     * whose profile payload really carries a portrait URL.
     */
    val supportsAuthorAvatars: Boolean = true,
    /**
     * A post is quoted with the source's own body reference (`>>No.<id>`) instead of an
     * `@name` mention, because the source has no per-post reply field or mention syntax.
     */
    val quotesByReference: Boolean = false,
    /**
     * The payload writes the literal 无名氏 / 无标题 when an optional field was left blank.
     *
     * The reader hides those sentinels rather than printing them as content; a source that
     * leaves blank fields empty (Discourse, Tieba) keeps this false.
     */
    val usesPlaceholderSentinels: Boolean = false,
    val hasPoll: Boolean = false,        // 是否支持投票
    val hasHotReplies: Boolean = false,  // 是否支持热评
    /** Channel-level sign-in (e.g. Tieba forum sign / mSign). */
    val supportsChannelSign: Boolean = false,
    /** Read-only forum rules / 吧规. */
    val supportsForumRules: Boolean = false,
    /** The forum's topic list accepts its own ordering (`ChannelTopicsConnector`). */
    val supportsChannelSort: Boolean = false,
    /** The forum has a real per-forum subscription level (Discourse category notifications). */
    val supportsChannelNotifyLevel: Boolean = false,
    /** The forum exposes a real staff/moderator roster (Tieba bawu list). */
    val supportsChannelRoster: Boolean = false,
    /** Follow / unfollow other users (e.g. Tieba concern). */
    val supportsUserFollow: Boolean = false,
    /** Edit own profile (e.g. Tieba profileModify). */
    val supportsProfileEdit: Boolean = false,
    /** Remote search keyword suggestions (e.g. Tieba searchSug). */
    val supportsSearchSuggestions: Boolean = false,
    /** Read-only forum detail (intro, member/thread counts, level, member preview). */
    val supportsForumDetail: Boolean = false,
    /** Topic aggregation hub (e.g. Tieba topicDetail: topic intro + related threads). */
    val supportsTopicHub: Boolean = false,
    /** Follow / unfollow a forum itself (e.g. Tieba likeForum / unlikeForum). */
    val supportsChannelFollow: Boolean = false,
    /** Non-admin content reporting (e.g. Tieba checkjubao). */
    val supportsReport: Boolean = false,
    /**
     * Feed filter set: latest/new/unread/unseen/hot/top plus order/period/tag/subset axes.
     *
     * UI degrades from this declaration instead of guessing from a source id, and a
     * request is only forwarded for an axis the source declares.
     */
    val feed: FeedCapabilities = FeedCapabilities.LatestOnly,
    /** Topic read windows: post stream, floor windows and single floors by post number. */
    val supportsTopicWindow: Boolean = false,
    /** Topic read-state and subscription actions (track visit, mark unread, notification level). */
    val supportsTopicTracking: Boolean = false,
    /** Server notification list, read state and unread count. */
    val supportsNotifications: Boolean = false,
    /** Server-side bookmarks (topic/post targets, names and reminders). */
    val supportsServerBookmarks: Boolean = false,
    /**
     * The reader can save a post and see that saved state again.
     *
     * This is the product promise the 收藏 button is gated on. It is satisfied either by a
     * [supportsServerBookmarks] connector or by the local bookmark store (which for Tieba also
     * mirrors the save to the official `addstore`/`rmstore` endpoints). A source that declares
     * neither keeps the button hidden instead of failing on tap.
     */
    val supportsBookmarks: Boolean = false,
    /** Server-side composer drafts with optimistic-lock sequences. */
    val supportsServerDrafts: Boolean = false,
    /** Post actions: like/unlike, flag/report reasons, delete and recover. */
    val supportsPostActions: Boolean = false,
    /**
     * Deleting/restoring one's own post (Discourse `DELETE /posts/{id}` and recover).
     *
     * Split from [supportsPostActions] because a source can expose like and report while
     * having no delete route at all. Tieba has one only for the author's own post (the
     * `bawu` endpoint with `delete_my_*`), so it declares this true but offers no
     * moderator delete. The reader hides 删除 instead of calling a method that can only fail.
     */
    val supportsPostDeletion: Boolean = false,
    /**
     * Editing one's own post in place (Discourse `PUT /posts/{id}`).
     *
     * Tieba has no author edit endpoint at all, so the reader must not offer 编辑 there
     * even though it has a post-action connector for likes, reports and deletes.
     */
    val supportsPostEditing: Boolean = false,
    /**
     * The composer can insert a source-specific emoticon token (Tieba `#(name)`) into a post.
     *
     * Tieba renders `#(name)` as an inline image and only Tieba parses it; a source that
     * posts Markdown/HTML must not offer that tab, because the token would reach the
     * server as literal text the reader never sees as an emoticon. Independent of
     * [supportsAttachments]: the two are different insertions with different grammars.
     */
    val supportsEmoticonTokens: Boolean = false,
    /**
     * The source stamps a watermark on uploaded images and the reader may turn it off per post.
     *
     * Tieba sends `pic_water_type` (`2` = forum name, the official client default, `0` = off);
     * NMB sends the boolean `water`. A source without this flag has no watermark field on the
     * wire, so the composer must not render a toggle that changes nothing.
     */
    val supportsWatermark: Boolean = false,
    /**
     * The source can be told to upload the original image instead of a re-compressed copy.
     *
     * Tieba's upload form carries `saveOrigin` (TiebaLite `ImageUploader.kt:152`, the official
     * client sends it), and it is a per-post choice. Discourse's `uploads.json` has no such
     * field and NMB's image upload re-encodes server-side with no knob, so only Tieba declares
     * it. A composer that rendered 原图 for a source without the field would be a switch that
     * changes nothing.
     */
    val supportsOriginalImage: Boolean = false,
    /**
     * One post may carry an anonymous display name.
     *
     * Tieba's `name_show` and NMB's `name` are real multipart fields; Discourse has no such
     * concept. The composer offers the field only where the connector actually sends it.
     */
    val supportsAnonymousAuthor: Boolean = false,
    /**
     * The source's own markup renders `[a,b]` dice syntax (A岛 / lightdao).
     *
     * This is a parser grammar, not a client feature: a source that does not parse the token
     * would publish literal brackets, so the dice tool is gated on this declaration.
     */
    val supportsDice: Boolean = false,
    /** Grammar the source's parser accepts; drives the formatting toolbar and block inserts. */
    val composerMarkup: ComposerMarkup = ComposerMarkup.Plain,
    /**
     * The source accepts audio/video files next to images.
     *
     * Tieba's uploader only accepts images and enforces image dimensions; Discourse uploads a
     * file and embeds it with its own media marker. A source without this flag keeps the
     * picker image-only and never offers a control that its connector would reject.
     */
    val supportsMediaAttachments: Boolean = false,
    /**
     * Composing through a third-party client shows a one-time risk notice before the first send.
     *
     * Tieba's official client owns the account and its `postOrReplyWarning` (default on) is what
     * TiebaLite mirrors. Informational only: the gate never blocks a confirmed send.
     */
    val requiresPostWarning: Boolean = false,
    /**
     * Server-declared floor for one post body, when the source publishes one.
     *
     * `null` means the source does not declare a minimum; the composer then validates only the
     * declared maximum (or nothing) instead of inventing a rule.
     */
    val minPostLength: Int? = null,
    /**
     * Server-declared ceiling for one post body, when the source publishes one.
     *
     * The reply composer previously hard-coded 2000 for every source; this declaration replaces
     * that constant so a source with a different limit is neither truncated nor over-promised.
     */
    val maxPostLength: Int? = null,
    /** Resolve upload short URLs back to real asset URLs. */
    val supportsUploadLookup: Boolean = false,
    /** Profile, card, summary, activity stream and created topics of a user. */
    val supportsUserProfile: Boolean = false,
    /**
     * The activity stream accepts named `getActions(filter = ...)` slices, not just the
     * connector's default window. The filter string stays connector-owned; a source that
     * declares this promises that the ids the UI sends are documented by that connector
     * (Discourse: user-action types). A source that does not declare it keeps one
     * unfiltered activity list.
     */
    val supportsUserActionFilters: Boolean = false,
    /** Badges earned by a user and the site-wide badge catalog. */
    val supportsUserBadges: Boolean = false,
    /** Site-wide badge catalog (`GET /badges.json`), independent of earned badges. */
    val supportsBadgeCatalog: Boolean = false,
    /** Follower / following user lists. */
    val supportsFollowLists: Boolean = false,
    /**
     * The activity stream can serve slices beyond the plain `getActions` filter.
     *
     * Each flag below is a *separate* promise: the connector that serves it exists and the
     * site plugin is installed. A false flag hides that chip rather than showing an always-empty
     * list, and a true flag without its connector is rejected by [SourceConformance].
     * Reactions/boosts/votes/solved all come from plugins, so a site may have some and not
     * others; the profile page renders exactly the chips the source declares.
     */
    /** `discourse-reactions`: emoji responses the user gave (`getUserReactions`). */
    val supportsUserReactionHistory: Boolean = false,
    /** `discourse-boosts`: boosts the user gave (`BoostConnector.getUserBoosts`). */
    val supportsUserBoostHistory: Boolean = false,
    /** `discourse-topic-voting`: topics the user voted on (`getVotedTopics`). */
    val supportsUserVoteHistory: Boolean = false,
    /** `discourse-solved`: posts the user authored that were accepted (`getSolvedPosts`). */
    val supportsUserSolvedHistory: Boolean = false,
    /** The owner can list their queued posts and withdraw one (`getPendingPosts`). */
    val supportsPendingPosts: Boolean = false,
    /** Invite link list/create/revoke for the authenticated user. */
    val supportsInvites: Boolean = false,
    /** Chat channels, message windows, threads, pins, drafts and channel administration. */
    val supportsChat: Boolean = false,
    /** Private-message mailboxes (inbox/sent/archive), compose and archive. */
    val supportsPrivateMessages: Boolean = false,
    /** Composer poll creation (Discourse `[poll]` block); not every poll-reading source can create one. */
    val supportsPollCreation: Boolean = false,
    /**
     * A **new topic** may carry server tags the connector really sends (`tags[]` on Discourse).
     *
     * This is a publish-side capability, not the read-side [FeedCapabilities.supportsTags]: a
     * source can filter by tags without letting the composer choose them. A false value hides the
     * composer's 添加标签 row instead of offering a field the connector would drop.
     */
    val supportsTags: Boolean = false,
    /** Voting on a server-side poll (`PUT /polls/vote`), independent of poll creation. */
    val supportsPollVoting: Boolean = false,
    /** Emoji reaction palette on posts; the site may still have the plugin switched off. */
    val supportsPostReactions: Boolean = false,
    /** Accepted-answer marking on Q&A topics (`discourse-solved`). */
    val supportsAcceptedAnswer: Boolean = false,
    /**
     * Per-topic "not interested" feedback on a feed row (Tieba `submitDislike`).
     *
     * Separate from [supportsFeedFilters]: filtering the feed and hiding one row are
     * different server operations, and a source can offer the first without the second.
     */
    val supportsNotInterested: Boolean = false,
    /**
     * `discourse-boosts` 插件：读者可以给楼层追加一段推荐。
     *
     * 插件可选，站点没装时 `POST /discourse-boosts/...` 会 404，所以入口由本能力
     * **和**楼层负载的 `can_boost` 共同决定，任何一方为 false 都不显示按钮。
     */
    val supportsBoost: Boolean = false,
    /**
     * post-voting（问答）插件：楼层有赞成/反对票。
     *
     * 读侧（票数/方向）随楼层负载回来，即使本能力为 false 也可以展示票数；
     * 本能力只控制**写**（投票控件与 `POST /post_voting/vote`）。
     */
    val supportsPostVoting: Boolean = false,
    /**
     * `discourse-topic-voting` 插件：读者可以给**话题本身**投赞成票。
     *
     * 这是一个独立插件：站点可以只装问答（[supportsPostVoting]）而不装话题投票。
     * 入口由本能力 **和** 话题负载的 `can_vote` 共同决定；为 true 时必须注册
     * [ai.saniou.thread.domain.source.TopicVoteConnector]。
     */
    val supportsTopicVote: Boolean = false,
    /**
     * `discourse-assign` 插件：话题/楼层可以指派给某个人或某个组。
     *
     * 站点没装插件时 `PUT /assign/assign` 会 404，所以入口由本能力 **和** 负载里的
     * `can_assign` 共同决定；只有真的能指派的人才会看到按钮。
     */
    val supportsAssign: Boolean = false,
    /**
     * `discourse-policy` 插件：楼层可以带一份"接受即表示已阅"的约定。
     *
     * 站点没装插件时 `PUT /policy/accept` 会 404；入口由本能力 **和** 楼层负载里的
     * `policy_can_accept`/`policy_can_revoke` 共同决定。
     */
    val supportsPolicy: Boolean = false,
    /**
     * 嵌套（树形）话题视图（Discourse `/n/topic/...` 插件路由）。
     *
     * 插件路由 404 时必须报"该站点未启用嵌套视图"，不能渲染空树。
     */
    val supportsNestedTree: Boolean = false,
    /**
     * 话题内搜索：在一个话题里按关键词找楼层（Discourse `/search.json?q=term+topic:N`）。
     *
     * Tieba / NMB 的参考客户端都没有话题内搜索，所以两者保持 false；为 true 时必须
     * 注册 [ai.saniou.thread.domain.source.TopicSearchConnector]。
     */
    val supportsTopicSearch: Boolean = false,
    /**
     * 帖子编辑历史（Discourse `GET /posts/{id}/revisions/{version}.json`）。
     *
     * 为 true 时必须注册 [ai.saniou.thread.domain.source.PostRevisionConnector]；
     * 入口还要求楼层负载的 `can_view_edit_history`（Discourse 自己也是这么判定的）。
     */
    val supportsPostRevisions: Boolean = false,
    /**
     * AI 摘要（`discourse-ai` 的 `/discourse-ai/summarization/t/{id}`）。
     *
     * 插件可选：站点没装时路由 404，连接器如实失败，入口仍由本能力决定；为 true 时
     * 必须注册 [ai.saniou.thread.domain.source.TopicSummaryConnector]。
     */
    val supportsTopicSummary: Boolean = false,
    /**
     * MessageBus 实时频道（新回复 / 话题状态 / 正在输入）。
     *
     * 为 true 时必须注册 [ai.saniou.thread.domain.source.TopicLiveConnector]。桌面端用的
     * 是同一套 HTTP 长轮询，不是平台推送，所以没有"桌面不可用"的降级。
     */
    val supportsTopicLive: Boolean = false,
    /**
     * 服务端话题视图过滤（热门回复 `filter=summary`、只看某人 `username_filters`、
     * 只看顶层 `filter_top_level_replies`）。
     *
     * 这些是 Discourse `TopicView` 的参数；Tieba/NMB 只有"只看楼主"，保持 false，
     * 页面就不渲染这些 chip。
     */
    val supportsTopicViewFilters: Boolean = false,
    /**
     * 应用广场（`discourse-mini-app` 插件的 `/mini-app-api` 路由族）。
     *
     * 插件可选：站点没装时广场端点不存在，所以入口只由本能力决定；为 true 时必须注册
     * [ai.saniou.thread.domain.source.MiniAppConnector]，缺连接器时 conformance 直接失败。
     */
    val supportsMiniApps: Boolean = false,
    /**
     * 第三方商城（LD士多，`api2.ldspro.qzz.io` 的 `/api/shop` 路由族）。
     *
     * 商城不属于论坛 API，也不属于 Discourse/Tieba 的插件，所以默认 false；为 true 时
     * 必须注册 [ai.saniou.thread.domain.source.StoreConnector]，且入口还要通过连接器
     * 自己的运行时探测（站点真的开了商城）才显示。
     */
    val supportsStore: Boolean = false,
    /**
     * What the source's search really serves: modes, sortings, filter axes and result kinds.
     *
     * The search surface derives its sort control, mode switch and advanced panel from this
     * declaration, so a control never appears for an axis no request could honour. Its
     * defaults describe "no search at all"; a searchable source must declare at least
     * [SearchCapabilities.remote] or [SearchCapabilities.local].
     */
    val search: SearchCapabilities = SearchCapabilities.None,
) {
    /** True when the feed offers anything beyond the plain latest read. */
    val supportsFeedFilters: Boolean
        get() = feed.isExtended

    /**
     * Real number of files a composer may attach for this source: 0 when attachments are not
     * supported at all, 1 for single-file sources, the declared ceiling otherwise.
     */
    val attachmentLimit: Int
        get() = when {
            !supportsAttachments -> 0
            supportsMultipleAttachments -> maxAttachmentsPerPost.coerceAtLeast(2)
            else -> 1
        }

    companion object {
        val Default = SourceCapabilities()
    }
}
