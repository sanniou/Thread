package ai.saniou.thread.data.source.runtime

import ai.saniou.thread.domain.model.source.SourceDescriptor
import ai.saniou.thread.domain.repository.Source
import ai.saniou.thread.domain.source.AssignConnector
import ai.saniou.thread.domain.source.BoostConnector
import ai.saniou.thread.domain.source.BookmarkConnector
import ai.saniou.thread.domain.source.ChannelFollowConnector
import ai.saniou.thread.domain.source.ChannelHistoryConnector
import ai.saniou.thread.domain.source.ChannelNotifyLevelConnector
import ai.saniou.thread.domain.source.ChannelRosterConnector
import ai.saniou.thread.domain.source.ChannelSignConnector
import ai.saniou.thread.domain.source.ChannelTopicsConnector
import ai.saniou.thread.domain.source.ChatConnector
import ai.saniou.thread.domain.source.DraftConnector
import ai.saniou.thread.domain.source.FeedConnector
import ai.saniou.thread.domain.source.ForumDetailConnector
import ai.saniou.thread.domain.source.ForumRuleConnector
import ai.saniou.thread.domain.source.ForumSearchConnector
import ai.saniou.thread.domain.source.InviteConnector
import ai.saniou.thread.domain.source.LoginConnector
import ai.saniou.thread.domain.source.MiniAppConnector
import ai.saniou.thread.domain.source.StoreConnector
import ai.saniou.thread.domain.source.TagConnector
import ai.saniou.thread.domain.source.NestedThreadConnector
import ai.saniou.thread.domain.source.NotificationConnector
import ai.saniou.thread.domain.source.PostActionConnector
import ai.saniou.thread.domain.source.PolicyConnector
import ai.saniou.thread.domain.source.PostRevisionConnector
import ai.saniou.thread.domain.source.TopicLiveConnector
import ai.saniou.thread.domain.source.TopicSummaryConnector
import ai.saniou.thread.domain.source.PollVotingConnector
import ai.saniou.thread.domain.source.PostReactionConnector
import ai.saniou.thread.domain.source.PostVotingConnector
import ai.saniou.thread.domain.source.PostingConnector
import ai.saniou.thread.domain.source.PrivateMessageConnector
import ai.saniou.thread.domain.source.ReactionConnector
import ai.saniou.thread.domain.source.ReportConnector
import ai.saniou.thread.domain.source.SourceConformance
import ai.saniou.thread.domain.source.SolvedConnector
import ai.saniou.thread.domain.source.SubCommentConnector
import ai.saniou.thread.domain.source.TopicHubConnector
import ai.saniou.thread.domain.source.TopicSearchConnector
import ai.saniou.thread.domain.source.TopicStreamConnector
import ai.saniou.thread.domain.source.TopicTrackingConnector
import ai.saniou.thread.domain.source.TopicVoteConnector
import ai.saniou.thread.domain.source.UploadConnector
import ai.saniou.thread.domain.source.UserContentConnector
import ai.saniou.thread.domain.source.UserProfileConnector
import ai.saniou.thread.domain.source.UserRelationConnector

data class RuntimeSourceRegistration(
    val source: Source,
    val search: ForumSearchConnector? = null,
    val userContent: UserContentConnector? = null,
    val posting: PostingConnector? = null,
    val login: LoginConnector? = null,
    val subComments: SubCommentConnector? = null,
    val reactions: ReactionConnector? = null,
    val userRelation: UserRelationConnector? = null,
    val forumDetail: ForumDetailConnector? = null,
    val topicHub: TopicHubConnector? = null,
    val report: ReportConnector? = null,
    val channelFollow: ChannelFollowConnector? = null,
    val forumRules: ForumRuleConnector? = null,
    val channelTopics: ChannelTopicsConnector? = null,
    val channelSign: ChannelSignConnector? = null,
    val channelNotifyLevel: ChannelNotifyLevelConnector? = null,
    val channelRoster: ChannelRosterConnector? = null,
    val channelHistory: ChannelHistoryConnector? = null,
    val feed: FeedConnector? = null,
    val topicStream: TopicStreamConnector? = null,
    val pollVoting: PollVotingConnector? = null,
    val postReactions: PostReactionConnector? = null,
    val solved: SolvedConnector? = null,
    val topicTracking: TopicTrackingConnector? = null,
    val notifications: NotificationConnector? = null,
    val bookmarks: BookmarkConnector? = null,
    /**
     * The composition root wired the local bookmark store for this source.
     *
     * Sources without a server bookmark API (NMB) still keep saves locally, so the
     * reader's 收藏 button is honest without pretending a server call happened.
     */
    val localBookmarks: Boolean = false,
    val userProfile: UserProfileConnector? = null,
    val invites: InviteConnector? = null,
    val drafts: DraftConnector? = null,
    val postActions: PostActionConnector? = null,
    val uploads: UploadConnector? = null,
    val chat: ChatConnector? = null,
    val privateMessages: PrivateMessageConnector? = null,
    val boosts: BoostConnector? = null,
    val postVoting: PostVotingConnector? = null,
    val topicVote: TopicVoteConnector? = null,
    val nestedThread: NestedThreadConnector? = null,
    val topicSearch: TopicSearchConnector? = null,
    /** 帖子编辑历史；能力 [SourceCapabilities.supportsPostRevisions] 为 true 时必须注册。 */
    val postRevisions: PostRevisionConnector? = null,
    /** `discourse-ai` 摘要；能力 [SourceCapabilities.supportsTopicSummary] 为 true 时必须注册。 */
    val topicSummary: TopicSummaryConnector? = null,
    /** MessageBus 实时频道；能力 [SourceCapabilities.supportsTopicLive] 为 true 时必须注册。 */
    val topicLive: TopicLiveConnector? = null,
    /** `discourse-mini-app`；能力 [SourceCapabilities.supportsMiniApps] 为 true 时必须注册。 */
    val miniApps: MiniAppConnector? = null,
    /** 第三方商城；能力 [SourceCapabilities.supportsStore] 为 true 时必须注册。 */
    val store: StoreConnector? = null,
    /** 标签通知级别与员工身份（Discourse `/tag/{tag}/notifications`）。 */
    val tag: TagConnector? = null,
    /** `discourse-assign`；能力 [SourceCapabilities.supportsAssign] 为 true 时必须注册。 */
    val assign: AssignConnector? = null,
    /** `discourse-policy`；能力 [SourceCapabilities.supportsPolicy] 为 true 时必须注册。 */
    val policy: PolicyConnector? = null,
    val dispose: () -> Unit = {},
) {
    init {
        listOfNotNull(
            search,
            userContent,
            posting,
            login,
            subComments,
            reactions,
            userRelation,
            forumDetail,
            topicHub,
            report,
            channelFollow,
            forumRules,
            channelTopics,
            channelSign,
            channelNotifyLevel,
            channelRoster,
            channelHistory,
            feed,
            topicStream,
            pollVoting,
            postReactions,
            solved,
            topicTracking,
            notifications,
            bookmarks,
            userProfile,
            invites,
            drafts,
            postActions,
            uploads,
            chat,
            privateMessages,
            boosts,
            postVoting,
            topicVote,
            nestedThread,
            topicSearch,
            postRevisions,
            topicSummary,
            topicLive,
            miniApps,
            store,
            tag,
            assign,
            policy,
        ).forEach { connector ->
            require(connector.sourceId == source.id) {
                "Connector '${connector::class.simpleName}' does not match source '${source.id}'"
            }
        }
        SourceConformance.inspect(
            source = source,
            search = search,
            userContent = userContent,
            posting = posting,
            login = login,
            subComments = subComments,
            reactions = reactions,
            userRelation = userRelation,
            forumDetail = forumDetail,
            topicHub = topicHub,
            report = report,
            channelFollow = channelFollow,
            forumRules = forumRules,
            channelTopics = channelTopics,
            channelSign = channelSign,
            channelNotifyLevel = channelNotifyLevel,
            channelRoster = channelRoster,
            feed = feed,
            topicStream = topicStream,
            pollVoting = pollVoting,
            postReactions = postReactions,
            solved = solved,
            topicTracking = topicTracking,
            notifications = notifications,
            bookmarks = bookmarks,
            localBookmarks = localBookmarks,
            userProfile = userProfile,
            invites = invites,
            drafts = drafts,
            postActions = postActions,
            uploads = uploads,
            chat = chat,
            privateMessages = privateMessages,
            boosts = boosts,
            postVoting = postVoting,
            topicVote = topicVote,
            nestedThread = nestedThread,
            topicSearch = topicSearch,
            postRevisions = postRevisions,
            topicSummary = topicSummary,
            topicLive = topicLive,
            miniApps = miniApps,
            store = store,
            assign = assign,
            policy = policy,
        ).requireValid()
    }
}

interface RuntimeSourceFactory {
    val type: ai.saniou.thread.domain.model.source.SourceType
    fun create(descriptor: SourceDescriptor): RuntimeSourceRegistration
}
