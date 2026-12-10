package ai.saniou.thread.domain.source

import ai.saniou.thread.domain.repository.Source

/**
 * Runtime contract shared by built-in and dynamically created sources.
 *
 * A capability is a product promise. It may only be advertised when the matching connector is
 * registered, and registered connectors must be reachable through a capability. This turns UI
 * degradation from convention into a hard composition-root gate.
 */
data class SourceConformanceReport(
    val sourceId: String,
    val violations: List<String>,
) {
    val isValid: Boolean get() = violations.isEmpty()

    fun requireValid() {
        require(isValid) {
            "Source '$sourceId' violates its runtime contract: ${violations.joinToString("; ")}"
        }
    }
}

object SourceConformance {
    fun inspect(
        source: Source,
        search: ForumSearchConnector? = null,
        userContent: UserContentConnector? = null,
        posting: PostingConnector? = null,
        login: LoginConnector? = null,
        subComments: SubCommentConnector? = null,
        reactions: ReactionConnector? = null,
        userRelation: UserRelationConnector? = null,
        forumDetail: ForumDetailConnector? = null,
        topicHub: TopicHubConnector? = null,
        report: ReportConnector? = null,
        channelFollow: ChannelFollowConnector? = null,
        forumRules: ForumRuleConnector? = null,
        channelTopics: ChannelTopicsConnector? = null,
        channelSign: ChannelSignConnector? = null,
        channelNotifyLevel: ChannelNotifyLevelConnector? = null,
        channelRoster: ChannelRosterConnector? = null,
        feed: FeedConnector? = null,
        topicStream: TopicStreamConnector? = null,
        pollVoting: PollVotingConnector? = null,
        postReactions: PostReactionConnector? = null,
        solved: SolvedConnector? = null,
        assign: AssignConnector? = null,
        policy: PolicyConnector? = null,
        topicTracking: TopicTrackingConnector? = null,
        notifications: NotificationConnector? = null,
        bookmarks: BookmarkConnector? = null,
        /** The composition root wired the local bookmark store for this source. */
        localBookmarks: Boolean = false,
        userProfile: UserProfileConnector? = null,
        invites: InviteConnector? = null,
        drafts: DraftConnector? = null,
        postActions: PostActionConnector? = null,
        uploads: UploadConnector? = null,
        chat: ChatConnector? = null,
        privateMessages: PrivateMessageConnector? = null,
        boosts: BoostConnector? = null,
        postVoting: PostVotingConnector? = null,
        topicVote: TopicVoteConnector? = null,
        nestedThread: NestedThreadConnector? = null,
        topicSearch: TopicSearchConnector? = null,
        postRevisions: PostRevisionConnector? = null,
        topicSummary: TopicSummaryConnector? = null,
        topicLive: TopicLiveConnector? = null,
        miniApps: MiniAppConnector? = null,
        store: StoreConnector? = null,
    ): SourceConformanceReport {
        val capabilities = source.capabilities
        val violations = buildList {
            checkExact("search", capabilities.supportsSearch, search != null)
            checkExact("user content", capabilities.supportsUserContent, userContent != null)
            checkExact("login", capabilities.supportsLogin, login != null)
            checkExact("sub-comments", capabilities.hasSubComments, subComments != null)

            val promisesPosting = capabilities.supportsTopicCreation || capabilities.supportsReplies ||
                capabilities.supportsAttachments
            checkExact("posting", promisesPosting, posting != null)

            val promisesReactions = capabilities.hasUpvote || capabilities.hasDownvote
            checkExact("reactions", promisesReactions, reactions != null)
            // The reader likes a *post*, which is the post-action connector. A reactions
            // connector alone satisfies topic-level voting but leaves every floor's like
            // button failing on tap, so the vote promise is only kept by post actions.
            if (promisesReactions && postActions == null) {
                add("upvote/downvote is advertised without post actions")
            }
            val promisesUserRelation =
                capabilities.supportsUserFollow || capabilities.supportsProfileEdit
            checkExact("user relation", promisesUserRelation, userRelation != null)

            // Capabilities that imply an existing connector rather than owning one.
            if (capabilities.supportsSearchSuggestions && search == null) {
                add("search suggestions are advertised without a search connector")
            }
            checkExact("forum detail", capabilities.supportsForumDetail, forumDetail != null)
            checkExact("topic hub", capabilities.supportsTopicHub, topicHub != null)
            checkExact("report", capabilities.supportsReport, report != null)
            checkExact("channel follow", capabilities.supportsChannelFollow, channelFollow != null)
            checkExact("forum rules", capabilities.supportsForumRules, forumRules != null)
            checkExact("channel sort", capabilities.supportsChannelSort, channelTopics != null)
            checkExact("channel sign", capabilities.supportsChannelSign, channelSign != null)
            checkExact(
                "channel notify level",
                capabilities.supportsChannelNotifyLevel,
                channelNotifyLevel != null,
            )
            checkExact(
                "channel roster",
                capabilities.supportsChannelRoster,
                channelRoster != null,
            )
            checkExact("feed filters", capabilities.supportsFeedFilters, feed != null)
            checkExact("topic window", capabilities.supportsTopicWindow, topicStream != null)
            checkExact("poll voting", capabilities.supportsPollVoting, pollVoting != null)
            checkExact("post reactions", capabilities.supportsPostReactions, postReactions != null)
            checkExact(
                "accepted answer",
                capabilities.supportsAcceptedAnswer,
                solved != null,
            )
            checkExact("topic tracking", capabilities.supportsTopicTracking, topicTracking != null)
            checkExact("notifications", capabilities.supportsNotifications, notifications != null)
            checkExact("server bookmarks", capabilities.supportsServerBookmarks, bookmarks != null)
            if (capabilities.supportsBookmarks && bookmarks == null && !localBookmarks) {
                add("bookmarks are advertised without a bookmark store")
            }
            if (!capabilities.supportsBookmarks && bookmarks != null) {
                add("bookmark connector is registered but not advertised")
            }
            checkExact("user profile", capabilities.supportsUserProfile, userProfile != null)
            if (capabilities.supportsUserBadges && userProfile == null) {
                add("user badges are advertised without a user profile connector")
            }
            if (capabilities.supportsBadgeCatalog && userProfile == null) {
                add("badge catalog is advertised without a user profile connector")
            }
            if (capabilities.supportsFollowLists && userProfile == null) {
                add("follow lists are advertised without a user profile connector")
            }
            if (capabilities.supportsUserActionFilters && userProfile == null) {
                add("user action filters are advertised without a user profile connector")
            }
            // The extra activity slices are methods on the profile connector, so the
            // connector is the only thing conformance can check; the plugin itself is
            // runtime-discovered and a missing plugin must fail the read honestly.
            if (capabilities.supportsUserReactionHistory && userProfile == null) {
                add("given reactions are advertised without a user profile connector")
            }
            if (capabilities.supportsUserVoteHistory && userProfile == null) {
                add("voted topics are advertised without a user profile connector")
            }
            if (capabilities.supportsUserSolvedHistory && userProfile == null) {
                add("accepted answers are advertised without a user profile connector")
            }
            if (capabilities.supportsPendingPosts && userProfile == null) {
                add("pending posts are advertised without a user profile connector")
            }
            // Boost history is the boost plugin's own connector, not the profile one.
            if (capabilities.supportsUserBoostHistory && boosts == null) {
                add("given boosts are advertised without a boost connector")
            }
            checkExact("invites", capabilities.supportsInvites, invites != null)
            checkExact("server drafts", capabilities.supportsServerDrafts, drafts != null)
            checkExact("post actions", capabilities.supportsPostActions, postActions != null)
            checkExact("upload lookup", capabilities.supportsUploadLookup, uploads != null)
            checkExact("chat", capabilities.supportsChat, chat != null)
            checkExact(
                "private messages",
                capabilities.supportsPrivateMessages,
                privateMessages != null,
            )
            checkExact("boost", capabilities.supportsBoost, boosts != null)
            checkExact("post voting", capabilities.supportsPostVoting, postVoting != null)
            checkExact("topic vote", capabilities.supportsTopicVote, topicVote != null)
            checkExact("nested tree", capabilities.supportsNestedTree, nestedThread != null)
            checkExact("topic search", capabilities.supportsTopicSearch, topicSearch != null)
            checkExact(
                "post revisions",
                capabilities.supportsPostRevisions,
                postRevisions != null,
            )
            checkExact(
                "topic summary",
                capabilities.supportsTopicSummary,
                topicSummary != null,
            )
            checkExact("topic live", capabilities.supportsTopicLive, topicLive != null)
            if (capabilities.supportsTopicViewFilters && topicStream == null) {
                add("topic view filters are advertised without a topic stream connector")
            }
            checkExact("mini apps", capabilities.supportsMiniApps, miniApps != null)
            checkExact("store", capabilities.supportsStore, store != null)
            checkExact("assign", capabilities.supportsAssign, assign != null)
            checkExact("policy", capabilities.supportsPolicy, policy != null)

            if (capabilities.commentPageSize != null && capabilities.commentPageSize <= 0) {
                add("commentPageSize must be positive")
            }
            if (!capabilities.supportsPagination && capabilities.commentPageSize != null) {
                add("commentPageSize requires pagination")
            }
            if (capabilities.supportsAttachments && !capabilities.supportsReplies &&
                !capabilities.supportsTopicCreation
            ) {
                add("attachments require topic creation or replies")
            }
            if (capabilities.maxAttachmentsPerPost < 1) {
                add("maxAttachmentsPerPost must be positive")
            }
            if (!capabilities.supportsAttachments && capabilities.maxAttachmentsPerPost != 1) {
                add("maxAttachmentsPerPost requires attachment support")
            }
            if (capabilities.supportsMultipleAttachments && !capabilities.supportsAttachments) {
                add("multiple attachments require attachment support")
            }
            if (capabilities.supportsMultipleAttachments && capabilities.maxAttachmentsPerPost < 2) {
                add("multiple attachments need maxAttachmentsPerPost >= 2")
            }
            if (capabilities.supportsPollCreation && posting == null) {
                add("poll creation is advertised without a posting connector")
            }
            if (capabilities.supportsTags && posting == null) {
                add("topic tags are advertised without a posting connector")
            }
            if (capabilities.supportsTags && !capabilities.supportsTopicCreation) {
                add("topic tags require topic creation")
            }
        }
        return SourceConformanceReport(source.id, violations)
    }

    private fun MutableList<String>.checkExact(
        capability: String,
        advertised: Boolean,
        registered: Boolean,
    ) {
        when {
            advertised && !registered -> add("$capability is advertised without a connector")
            !advertised && registered -> add("$capability connector is registered but not advertised")
        }
    }
}
