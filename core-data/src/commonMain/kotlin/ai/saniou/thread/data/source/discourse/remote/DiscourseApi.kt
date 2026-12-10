package ai.saniou.thread.data.source.discourse.remote

import ai.saniou.thread.data.source.discourse.remote.dto.DiscourseAcceptedAnswerDto
import ai.saniou.thread.data.source.discourse.remote.dto.DiscourseBadgesResponse
import ai.saniou.thread.data.source.discourse.remote.dto.DiscourseBasicResponse
import ai.saniou.thread.data.source.discourse.remote.dto.DiscourseBoostDto
import ai.saniou.thread.data.source.discourse.remote.dto.DiscourseBookmark
import ai.saniou.thread.data.source.discourse.remote.dto.DiscourseBulkBookmarksRequest
import ai.saniou.thread.data.source.discourse.remote.dto.DiscourseCategoriesResponse
import ai.saniou.thread.data.source.discourse.remote.dto.DiscourseChatChannelsListResponse
import ai.saniou.thread.data.source.discourse.remote.dto.DiscourseChatChannelResponse
import ai.saniou.thread.data.source.discourse.remote.dto.DiscourseChatChannelUpdateRequest
import ai.saniou.thread.data.source.discourse.remote.dto.DiscourseCreateDirectMessageChannelRequest
import ai.saniou.thread.data.source.discourse.remote.dto.DiscourseChatChannelsResponse
import ai.saniou.thread.data.source.discourse.remote.dto.DiscourseChatDraftRequest
import ai.saniou.thread.data.source.discourse.remote.dto.DiscourseChatEditMessageRequest
import ai.saniou.thread.data.source.discourse.remote.dto.DiscourseChatFlagRequest
import ai.saniou.thread.data.source.discourse.remote.dto.DiscourseChatMembershipsResponse
import ai.saniou.thread.data.source.discourse.remote.dto.DiscourseChatMessagesResponse
import ai.saniou.thread.data.source.discourse.remote.dto.DiscourseChatNotificationsSettingsRequest
import ai.saniou.thread.data.source.discourse.remote.dto.DiscourseChatPinsResponse
import ai.saniou.thread.data.source.discourse.remote.dto.DiscoursePresenceState
import ai.saniou.thread.data.source.discourse.remote.dto.DiscourseInviteParticipantResponse
import ai.saniou.thread.data.source.discourse.remote.dto.DiscourseChatReactionRequest
import ai.saniou.thread.data.source.discourse.remote.dto.DiscourseChatSearchResponse
import ai.saniou.thread.data.source.discourse.remote.dto.DiscourseChatSendMessageRequest
import ai.saniou.thread.data.source.discourse.remote.dto.DiscourseChatSendMessageResponse
import ai.saniou.thread.data.source.discourse.remote.dto.DiscourseChatThreadsResponse
import ai.saniou.thread.data.source.discourse.remote.dto.DiscourseCreateBookmarkRequest
import ai.saniou.thread.data.source.discourse.remote.dto.DiscourseCreateInviteRequest
import ai.saniou.thread.data.source.discourse.remote.dto.DiscourseCreatePostResponse
import ai.saniou.thread.data.source.discourse.remote.dto.DiscourseCurrentSessionResponse
import ai.saniou.thread.data.source.discourse.remote.dto.DiscoursePostRevisionDto
import ai.saniou.thread.data.source.discourse.remote.dto.DiscoursePostVotingCommentDto
import ai.saniou.thread.data.source.discourse.remote.dto.DiscoursePostVotingCommentsResponse
import ai.saniou.thread.data.source.discourse.remote.dto.DiscoursePostVotingVotersResponse
import ai.saniou.thread.data.source.discourse.remote.dto.DiscourseReactionUsersResponse
import ai.saniou.thread.data.source.discourse.remote.dto.DiscourseTopicVoteResponse
import ai.saniou.thread.data.source.discourse.remote.dto.DiscourseVotedUserDto
import ai.saniou.thread.data.source.discourse.remote.dto.DiscourseDraftResponse
import ai.saniou.thread.data.source.discourse.remote.dto.DiscourseDraftSaveResponse
import ai.saniou.thread.data.source.discourse.remote.dto.DiscourseDraftsResponse
import ai.saniou.thread.data.source.discourse.remote.dto.DiscourseFollowUser
import ai.saniou.thread.data.source.discourse.remote.dto.DiscourseGroupedSearchResponse
import ai.saniou.thread.data.source.discourse.remote.dto.DiscourseInvite
import ai.saniou.thread.data.source.discourse.remote.dto.DiscourseLatestPostsResponse
import ai.saniou.thread.data.source.discourse.remote.dto.DiscourseMentionCheckResponse
import ai.saniou.thread.data.source.discourse.remote.dto.DiscourseMiniAppDirectoryResponse
import ai.saniou.thread.data.source.discourse.remote.dto.DiscourseMiniAppInfoResponse
import ai.saniou.thread.data.source.discourse.remote.dto.DiscourseNestedChildrenResponse
import ai.saniou.thread.data.source.discourse.remote.dto.DiscourseNestedContextResponse
import ai.saniou.thread.data.source.discourse.remote.dto.DiscourseNestedRootsResponse
import ai.saniou.thread.data.source.discourse.remote.dto.DiscourseNotificationsResponse
import ai.saniou.thread.data.source.discourse.remote.dto.DiscoursePendingInvitesResponse
import ai.saniou.thread.data.source.discourse.remote.dto.DiscoursePollVoteResponse
import ai.saniou.thread.data.source.discourse.remote.dto.DiscoursePost
import ai.saniou.thread.data.source.discourse.remote.dto.DiscoursePostActionResult
import ai.saniou.thread.data.source.discourse.remote.dto.DiscoursePostActionTypesResponse
import ai.saniou.thread.data.source.discourse.remote.dto.DiscourseProfileFlagResult
import ai.saniou.thread.data.source.discourse.remote.dto.DiscourseRecentSearchesResponse
import ai.saniou.thread.data.source.discourse.remote.dto.DiscourseTagNotificationResponse
import ai.saniou.thread.data.source.discourse.remote.dto.DiscourseTagSearchResponse
import ai.saniou.thread.data.source.discourse.remote.dto.DiscourseTopicDetailResponse
import ai.saniou.thread.data.source.discourse.remote.dto.DiscourseTopicPostsResponse
import ai.saniou.thread.data.source.discourse.remote.dto.DiscourseUpdateBookmarkRequest
import ai.saniou.thread.data.source.discourse.remote.dto.DiscourseUpdatePostResponse
import ai.saniou.thread.data.source.discourse.remote.dto.DiscourseUploadLookup
import ai.saniou.thread.data.source.discourse.remote.dto.DiscourseUserBoostsResponse
import ai.saniou.thread.data.source.discourse.remote.dto.DiscourseUploadLookupRequest
import ai.saniou.thread.data.source.discourse.remote.dto.DiscourseUploadResponse
import ai.saniou.thread.data.source.discourse.remote.dto.DiscoursePendingPostsResponse
import ai.saniou.thread.data.source.discourse.remote.dto.DiscourseUserBadgesResponse
import ai.saniou.thread.data.source.discourse.remote.dto.DiscourseUserBookmarksResponse
import ai.saniou.thread.data.source.discourse.remote.dto.DiscourseUserProfileResponse
import ai.saniou.thread.data.source.discourse.remote.dto.DiscourseUserSearchResponse
import ai.saniou.thread.data.source.discourse.remote.dto.DiscourseUserSolvedResponse
import ai.saniou.thread.data.source.discourse.remote.dto.DiscourseUserSummaryResponse
import ai.saniou.thread.data.source.discourse.remote.dto.DiscourseUserActionsResponse
import ai.saniou.thread.network.SaniouResult
import de.jensklingenberg.ktorfit.http.Body
import de.jensklingenberg.ktorfit.http.DELETE
import de.jensklingenberg.ktorfit.http.Field
import de.jensklingenberg.ktorfit.http.FormUrlEncoded
import de.jensklingenberg.ktorfit.http.GET
import de.jensklingenberg.ktorfit.http.Multipart
import de.jensklingenberg.ktorfit.http.POST
import de.jensklingenberg.ktorfit.http.PUT
import de.jensklingenberg.ktorfit.http.Part
import de.jensklingenberg.ktorfit.http.Path
import de.jensklingenberg.ktorfit.http.Query
import io.ktor.http.content.PartData
import kotlinx.serialization.json.JsonElement

/**
 * Discourse REST surface used by the Thread connector.
 *
 * Query parameters are nullable so callers can omit them; Discourse treats absent and `false`
 * differently for several verbs, therefore booleans that must be sent explicitly stay non-null.
 */
interface DiscourseApi {

    // ---------------------------------------------------------------------------------------------
    // Feeds
    // ---------------------------------------------------------------------------------------------

    /**
     * Latest feed, also used for batch topic resolution (`topic_ids`).
     * https://docs.discourse.org/#tag/Topics/operation/listLatestTopics
     */
    @GET("latest.json")
    suspend fun getLatestTopics(
        @Query("page") page: Int? = null,
        @Query("order") order: String? = null,
        @Query("ascending") ascending: Boolean? = null,
        @Query("topic_ids") topicIds: String? = null,
    ): SaniouResult<DiscourseLatestPostsResponse>

    @GET("new.json")
    suspend fun getNewTopics(
        @Query("page") page: Int? = null,
        @Query("order") order: String? = null,
        @Query("ascending") ascending: Boolean? = null,
        @Query("subset") subset: String? = null,
    ): SaniouResult<DiscourseLatestPostsResponse>

    @GET("unread.json")
    suspend fun getUnreadTopics(
        @Query("page") page: Int? = null,
        @Query("order") order: String? = null,
        @Query("ascending") ascending: Boolean? = null,
    ): SaniouResult<DiscourseLatestPostsResponse>

    @GET("unseen.json")
    suspend fun getUnseenTopics(
        @Query("page") page: Int? = null,
        @Query("order") order: String? = null,
        @Query("ascending") ascending: Boolean? = null,
    ): SaniouResult<DiscourseLatestPostsResponse>

    @GET("hot.json")
    suspend fun getHotTopics(
        @Query("page") page: Int? = null,
        @Query("order") order: String? = null,
        @Query("ascending") ascending: Boolean? = null,
    ): SaniouResult<DiscourseLatestPostsResponse>

    @GET("top.json")
    suspend fun getTopTopics(
        @Query("page") page: Int? = null,
        @Query("period") period: String? = null,
        @Query("order") order: String? = null,
        @Query("ascending") ascending: Boolean? = null,
    ): SaniouResult<DiscourseLatestPostsResponse>

    /** Generic `/{filter}.json` read filter (`filtered`, `suggested`, ...). */
    @GET("{filter}.json")
    suspend fun getFilteredTopics(
        @Path("filter") filter: String,
        @Query("page") page: Int? = null,
        @Query("order") order: String? = null,
        @Query("ascending") ascending: Boolean? = null,
        @Query("subset") subset: String? = null,
    ): SaniouResult<DiscourseLatestPostsResponse>

    /**
     * Category feed with a read filter (`latest`, `new`, `top`, `hot`, ...).
     * https://docs.discourse.org/#tag/Categories/operation/listCategoryTopics
     */
    @GET("c/{slug}/{id}/l/{filter}.json")
    suspend fun getCategoryFeed(
        @Path("slug") slug: String,
        @Path("id") id: String,
        @Path("filter") filter: String,
        @Query("page") page: Int? = null,
        @Query("period") period: String? = null,
        @Query("order") order: String? = null,
        @Query("ascending") ascending: Boolean? = null,
        @Query("subset") subset: String? = null,
        @Query("tags[]") tags: List<String> = emptyList(),
    ): SaniouResult<DiscourseLatestPostsResponse>

    /** Subcategory feed (`/c/{parent}/{slug}/{id}/l/{filter}.json`). */
    @GET("c/{parent}/{slug}/{id}/l/{filter}.json")
    suspend fun getSubcategoryFeed(
        @Path("parent") parentSlug: String,
        @Path("slug") slug: String,
        @Path("id") id: String,
        @Path("filter") filter: String,
        @Query("page") page: Int? = null,
        @Query("period") period: String? = null,
        @Query("order") order: String? = null,
        @Query("ascending") ascending: Boolean? = null,
        @Query("subset") subset: String? = null,
        @Query("tags[]") tags: List<String> = emptyList(),
    ): SaniouResult<DiscourseLatestPostsResponse>

    /**
     * Tag feed. A single tag is encoded in the path; extra tags are repeated `tags[]` parameters.
     */
    @GET("tag/{tag}/l/{filter}.json")
    suspend fun getTagFeed(
        @Path("tag") tag: String,
        @Path("filter") filter: String,
        @Query("page") page: Int? = null,
        @Query("period") period: String? = null,
        @Query("order") order: String? = null,
        @Query("ascending") ascending: Boolean? = null,
        @Query("tags[]") tags: List<String> = emptyList(),
        @Query("match_all_tags") matchAllTags: Boolean? = null,
    ): SaniouResult<DiscourseLatestPostsResponse>

    /** Category by slug without a read filter (`/c/{slug}.json`). */
    @GET("c/{id}.json")
    suspend fun getCategoryTopics(
        @Path("id") id: String,
        @Query("page") page: Int? = null,
    ): SaniouResult<DiscourseLatestPostsResponse>

    /**
     * Dismiss new topics, optionally scoped to one category.
     *
     * The server only acts when told *what* to dismiss, so both flags are always sent:
     * `dismiss_topics=true&dismiss_posts=false` (CFluxDo `_topics.dart:367-380`). Sending only
     * `category_id` was a no-op.
     */
    @PUT("topics/reset-new.json")
    @FormUrlEncoded
    suspend fun dismissNewTopics(
        @Field("category_id") categoryId: String? = null,
        @Field("dismiss_topics") dismissTopics: Boolean = true,
        @Field("dismiss_posts") dismissPosts: Boolean = false,
    ): SaniouResult<DiscourseBasicResponse>

    /**
     * Bulk dismiss unread topics.
     *
     * `operation` is a **hash** on the server (`params.require(:operation).permit(:type)`), so the
     * wire field is `operation[type]`; a plain string raised. `filter=unread` selects the set when
     * no explicit `topic_ids` are given (CFluxDo `_topics.dart:387-395`).
     */
    @PUT("topics/bulk.json")
    @FormUrlEncoded
    suspend fun dismissUnreadTopics(
        @Field("topic_ids[]") topicIds: List<String> = emptyList(),
        @Field("operation[type]") operationType: String = "dismiss_posts",
        @Field("filter") filter: String? = "unread",
    ): SaniouResult<DiscourseBasicResponse>

    // ---------------------------------------------------------------------------------------------
    // Topic detail and post windows
    // ---------------------------------------------------------------------------------------------

    /**
     * Full topic by id. `post_number` selects the window around a floor; `track_visit` records a
     * read visit; `filter`/`username_filters` narrow the returned posts server side.
     */
    @GET("t/{id}.json")
    suspend fun getTopic(
        @Path("id") id: String,
        @Query("page") page: Int? = null,
        @Query("post_number") postNumber: Int? = null,
        @Query("track_visit") trackVisit: Boolean? = null,
        @Query("filter") filter: String? = null,
        @Query("username_filters") usernameFilters: String? = null,
        @Query("filter_top_level_replies") filterTopLevelReplies: Boolean? = null,
    ): SaniouResult<DiscourseTopicDetailResponse>

    /** Topic resolved by slug (`/t/{slug}.json`). */
    @GET("t/{slug}.json")
    suspend fun getTopicBySlug(
        @Path("slug") slug: String,
        @Query("post_number") postNumber: Int? = null,
        @Query("track_visit") trackVisit: Boolean? = null,
    ): SaniouResult<DiscourseTopicDetailResponse>

    /** Topic at a specific floor (`/t/{id}/{post_number}.json`). */
    @GET("t/{id}/{post_number}.json")
    suspend fun getTopicAtPost(
        @Path("id") id: String,
        @Path("post_number") postNumber: Int,
        @Query("track_visit") trackVisit: Boolean? = null,
        @Query("filter") filter: String? = null,
        @Query("username_filters") usernameFilters: String? = null,
        @Query("filter_top_level_replies") filterTopLevelReplies: Boolean? = null,
    ): SaniouResult<DiscourseTopicDetailResponse>

    /** Post window by ids or by floor (`/t/{id}/posts.json`). */
    @GET("t/{id}/posts.json")
    suspend fun getTopicPosts(
        @Path("id") id: String,
        @Query("post_ids[]") postIds: List<String> = emptyList(),
        @Query("post_number") postNumber: Int? = null,
        @Query("asc") ascending: Boolean? = null,
        @Query("include_suggested") includeSuggested: Boolean? = null,
    ): SaniouResult<DiscourseTopicPostsResponse>

    /** Single post resolved by floor number. */
    @GET("posts/by_number/{topic_id}/{post_number}.json")
    suspend fun getPostByNumber(
        @Path("topic_id") topicId: String,
        @Path("post_number") postNumber: Int,
    ): SaniouResult<DiscoursePost>

    /** Single post by id, with raw source and action summary. */
    @GET("posts/{id}.json")
    suspend fun getPost(
        @Path("id") id: String,
    ): SaniouResult<DiscoursePost>

    /**
     * Latest edit revision of a post (`posts_controller#revisions` with `revision = "latest"`).
     *
     * The response is the `PostRevisionSerializer` payload: the version's neighbours plus the
     * body diff (`body_changes.inline` / `side_by_side`).
     */
    @GET("posts/{id}/revisions/latest.json")
    suspend fun getLatestPostRevision(
        @Path("id") id: String,
    ): SaniouResult<DiscoursePostRevisionDto>

    /** One concrete edit revision; `1` is the post as first published. */
    @GET("posts/{id}/revisions/{revision}.json")
    suspend fun getPostRevision(
        @Path("id") id: String,
        @Path("revision") revision: Int,
    ): SaniouResult<DiscoursePostRevisionDto>

    // ---------------------------------------------------------------------------------------------
    // Polls (plugins/poll), reactions (discourse-reactions), solved answers (discourse-solved)
    // ---------------------------------------------------------------------------------------------

    /**
     * Cast or change a poll vote.
     *
     * Verified route (`plugins/poll/config/routes.rb`): `PUT /polls/vote`, params
     * `post_id`, `poll_name`, `options[]` (option digests). Response is
     * `{ poll: <PollSerializer>, vote: [digest...] }`.
     */
    @PUT("polls/vote")
    @FormUrlEncoded
    suspend fun votePoll(
        @Field("post_id") postId: String,
        @Field("poll_name") pollName: String,
        @Field("options[]") options: List<String>,
    ): SaniouResult<DiscoursePollVoteResponse>

    /**
     * Withdraw the current user's vote.
     *
     * Same route as [votePoll] with `DELETE`. Discourse's own client posts the two params as a
     * form body; Rails `params.require` reads query params identically, and Ktorfit's `@DELETE`
     * carries no body, so they travel as query parameters here.
     */
    @DELETE("polls/vote")
    suspend fun removePollVote(
        @Query("post_id") postId: String,
        @Query("poll_name") pollName: String,
    ): SaniouResult<DiscoursePollVoteResponse>

    /**
     * Toggle one emoji reaction on a post.
     *
     * Verified route (`discourse-reactions` engine): `PUT
     * /discourse-reactions/posts/{post_id}/custom-reactions/{reaction}/toggle.json`. The same
     * call removes an existing reaction (it toggles) and the response is the full
     * `PostSerializer` payload, so `reactions`/`current_user_reaction` are authoritative.
     */
    @PUT("discourse-reactions/posts/{post_id}/custom-reactions/{reaction}/toggle.json")
    suspend fun togglePostReaction(
        @Path("post_id") postId: String,
        @Path("reaction") reaction: String,
    ): SaniouResult<DiscoursePost>

    /**
     * Who gave which reaction (`discourse-reactions`).
     *
     * Verified route from the reference client (`CFluxDo lib/services/discourse/_posts.dart:419`):
     * `GET /discourse-reactions/posts/{post_id}/reactions-users.json`, body
     * `{reaction_users:[{id,count,users:[{id,username,name,avatar_template}]}]}`. The plugin
     * returns at most a page of readers per reaction; `count` is the real total.
     */
    @GET("discourse-reactions/posts/{post_id}/reactions-users.json")
    suspend fun getPostReactionUsers(
        @Path("post_id") postId: String,
    ): SaniouResult<DiscourseReactionUsersResponse>

    // ---------------------------------------------------------------------------------------------
    // discourse-assign — plugin engine mounted at /assign
    // ---------------------------------------------------------------------------------------------

    /**
     * Assign a topic or post (`assign_controller#assign`).
     *
     * Verified contract (`plugins/discourse-assign/config/routes.rb` + `assign_controller.rb`):
     * `PUT /assign/assign`, form params `target_type` (`Topic`/`Post`), `target_id`,
     * `username` *or* `group_name`, optional `note`, `status`, `should_notify`. The controller
     * calls `requires_plugin` and `ensure_assign_allowed` (`current_user.can_assign?`), so a
     * site without the plugin answers 404 and a reader without the right answers 403 — both
     * surface as a failed `Result`, never as a silent success.
     */
    @PUT("assign/assign")
    @FormUrlEncoded
    suspend fun assign(
        @Field("target_type") targetType: String,
        @Field("target_id") targetId: String,
        @Field("username") username: String? = null,
        @Field("group_name") groupName: String? = null,
        @Field("note") note: String? = null,
    ): SaniouResult<Unit>

    /**
     * Claim a topic for the current user (`PUT /assign/claim/{topic_id}`).
     *
     * The plugin's `claim` action assigns to `current_user` itself, so no username has to be
     * picked: this is the honest single-tap affordance for a reader who may assign.
     */
    @PUT("assign/claim/{topic_id}")
    suspend fun claimTopic(
        @Path("topic_id") topicId: String,
    ): SaniouResult<Unit>

    /** Release an assignment (`PUT /assign/unassign`, params `target_type` + `target_id`). */
    @PUT("assign/unassign")
    @FormUrlEncoded
    suspend fun unassign(
        @Field("target_type") targetType: String,
        @Field("target_id") targetId: String,
    ): SaniouResult<Unit>

    // ---------------------------------------------------------------------------------------------
    // discourse-policy — plugin engine mounted at /policy
    // ---------------------------------------------------------------------------------------------

    /**
     * Accept the policy on a floor (`policy_controller#accept`).
     *
     * Verified contract (`plugins/discourse-policy/plugin.rb` engine routes +
     * `policy_controller.rb`): `PUT /policy/accept` with `post_id`; `requires_plugin` plus
     * `SiteSetting.policy_enabled`, and `render_json_error` when the reader's groups are not in
     * the policy. Answers `success_json`.
     */
    @PUT("policy/accept")
    @FormUrlEncoded
    suspend fun acceptPolicy(
        @Field("post_id") postId: String,
    ): SaniouResult<Unit>

    /** Revoke a previously accepted policy (`PUT /policy/unaccept`, param `post_id`). */
    @PUT("policy/unaccept")
    @FormUrlEncoded
    suspend fun revokePolicy(
        @Field("post_id") postId: String,
    ): SaniouResult<Unit>

    /** Mark a post as the accepted answer (`POST /solution/accept`, param `id`). */
    @POST("solution/accept")
    @FormUrlEncoded
    suspend fun acceptAnswer(
        @Field("id") postId: String,
    ): SaniouResult<List<DiscourseAcceptedAnswerDto>?>

    /** Remove the accepted answer (`POST /solution/unaccept`, param `id`). */
    @POST("solution/unaccept")
    @FormUrlEncoded
    suspend fun unacceptAnswer(
        @Field("id") postId: String,
    ): SaniouResult<List<DiscourseAcceptedAnswerDto>?>

    // ---------------------------------------------------------------------------------------------
    // post-voting (问答) — plugin `discourse-post-voting`, engine route namespace `post_voting`
    // ---------------------------------------------------------------------------------------------

    /**
     * Vote on a post of a Q&A topic.
     *
     * Verified route (`plugins/discourse-post-voting/config/routes.rb` → `votes#create`):
     * `POST /post_voting/vote` with a form body `post_id`, `direction` (`up` | `down`). The
     * server flips an existing vote in the other direction itself (it deletes the old row and
     * creates the new one), so "change my vote" is the same call as "vote". The response is
     * only `{"success":"OK"}` — it carries no counts, which is why the connector re-reads the
     * post afterwards.
     */
    @POST("post_voting/vote")
    @FormUrlEncoded
    suspend fun castPostVote(
        @Field("post_id") postId: String,
        @Field("direction") direction: String,
    ): SaniouResult<DiscourseBasicResponse>

    /**
     * Voters of one Q&A answer (`GET /post_voting/voters?post_id=`).
     *
     * The plugin caps the list (about 20) and reports the real total in
     * `total_voters_count`, which is the number the UI must print.
     */
    @GET("post_voting/voters")
    suspend fun getPostVotingVoters(
        @Query("post_id") postId: String,
    ): SaniouResult<DiscoursePostVotingVotersResponse>

    /**
     * Comments under one Q&A answer (`GET /post_voting/comments?post_id=&last_comment_id=`).
     *
     * `last_comment_id = 0` asks for the first batch; a non-zero id asks for rows after it.
     */
    @GET("post_voting/comments")
    suspend fun getPostVotingComments(
        @Query("post_id") postId: String,
        @Query("last_comment_id") lastCommentId: Long,
    ): SaniouResult<DiscoursePostVotingCommentsResponse>

    /** Create a Q&A comment (`POST /post_voting/comments`, form `post_id` + `raw`). */
    @POST("post_voting/comments")
    @FormUrlEncoded
    suspend fun createPostVotingComment(
        @Field("post_id") postId: String,
        @Field("raw") raw: String,
    ): SaniouResult<DiscoursePostVotingCommentDto>

    /** Like a Q&A comment (`POST /post_voting/vote/comment`, form `comment_id`). */
    @POST("post_voting/vote/comment")
    @FormUrlEncoded
    suspend fun votePostVotingComment(
        @Field("comment_id") commentId: String,
    ): SaniouResult<DiscourseBasicResponse>

    /** Remove a Q&A comment like (`DELETE`, query `comment_id`). */
    @DELETE("post_voting/vote/comment")
    suspend fun unvotePostVotingComment(
        @Query("comment_id") commentId: String,
    ): SaniouResult<DiscourseBasicResponse>

    // ---------------------------------------------------------------------------------------------
    // discourse-topic-voting — upvote the topic itself
    // ---------------------------------------------------------------------------------------------

    /**
     * Upvote a topic (`POST /voting/vote`, form `topic_id`).
     *
     * Verified from the reference client (`CFluxDo lib/services/discourse/_voting.dart:64-90`):
     * the route is namespaced `voting`, not `discourse-voting`, and returns the plugin's
     * `VoteResponse` with the authoritative `vote_count`.
     */
    @POST("voting/vote")
    @FormUrlEncoded
    suspend fun voteTopic(
        @Field("topic_id") topicId: String,
    ): SaniouResult<DiscourseTopicVoteResponse>

    /** Withdraw a topic vote (`POST /voting/unvote`, form `topic_id`). */
    @POST("voting/unvote")
    @FormUrlEncoded
    suspend fun unvoteTopic(
        @Field("topic_id") topicId: String,
    ): SaniouResult<DiscourseTopicVoteResponse>

    /** Readers who voted on the topic (`GET /voting/who?topic_id=` returns a bare array). */
    @GET("voting/who")
    suspend fun getTopicVoters(
        @Query("topic_id") topicId: String,
    ): SaniouResult<List<DiscourseVotedUserDto>>

    // Withdrawing a vote is `DELETE /post_voting/vote` **with a form body** `post_id`
    // (Discourse's own client sends `{post_id}` as a form body and `votes#destroy` reads
    // `params[:post_id]`). Ktorfit cannot express that: `@DELETE` emits no body, and
    // `@FormUrlEncoded` is rejected at KSP time ("FormUrlEncoded can only be specified on HTTP
    // methods with request body"). The call therefore lives in
    // `DiscoursePostVotingConnector.removeVote`, on the shared Ktor client — the same
    // workaround `DiscourseStreamingUploader` uses for byte progress.

    // ---------------------------------------------------------------------------------------------
    // Topic tracking and post actions
    // ---------------------------------------------------------------------------------------------

    /** Record a topic visit (header form is what Discourse actually reads). */
    @GET("t/{id}.json")
    suspend fun trackTopicVisit(
        @Path("id") id: String,
        @Query("track_visit") trackVisit: Boolean = true,
        @de.jensklingenberg.ktorfit.http.Header("Discourse-Track-View") trackView: String = "1",
    ): SaniouResult<DiscourseTopicDetailResponse>

    /** `last=1` rolls the read position back one floor; omitting it resets every timing. */
    @DELETE("t/{id}/timings.json")
    suspend fun markTopicUnread(
        @Path("id") id: String,
        @Query("last") last: Int? = null,
    ): SaniouResult<Unit>

    @POST("t/{id}/notifications")
    @FormUrlEncoded
    suspend fun setTopicNotificationLevel(
        @Path("id") id: String,
        @Field("notification_level") notificationLevel: Int,
    ): SaniouResult<Unit>

    /** Like or flag a post (`post_action_type_id=2` is like, `3`/`4`... are flags). */
    @POST("post_actions")
    @FormUrlEncoded
    suspend fun createPostAction(
        @Field("id") id: String,
        @Field("post_action_type_id") postActionTypeId: Int,
        @Field("message") message: String? = null,
        @Field("flag_topic") flagTopic: Boolean? = null,
    ): SaniouResult<DiscoursePostActionResult>

    /** Unlike a post (`post_action_type_id=2`). */
    @DELETE("post_actions/{id}")
    suspend fun deletePostAction(
        @Path("id") id: String,
        @Query("post_action_type_id") postActionTypeId: Int = 2,
    ): SaniouResult<Unit>

    /** Flag reasons offered by the site. */
    @GET("post_action_types.json")
    suspend fun getPostActionTypes(): SaniouResult<DiscoursePostActionTypesResponse>

    @DELETE("posts/{id}.json")
    suspend fun deletePost(@Path("id") id: String): SaniouResult<Unit>

    @PUT("posts/{id}/recover.json")
    suspend fun recoverPost(@Path("id") id: String): SaniouResult<Unit>

    /**
     * Replace a post body.
     *
     * Verified route (`posts_controller#update`): `PUT /posts/{id}.json` with a form body
     * `post[raw]` (and optional `post[edit_reason]`), answering `{"post": <PostSerializer>}`.
     * A plain `raw` field is not read by the controller — the nested `post[...]` key is what
     * Rails `params.require(:post)` expects.
     */
    @PUT("posts/{id}.json")
    @FormUrlEncoded
    suspend fun updatePost(
        @Path("id") id: String,
        @Field("post[raw]") raw: String,
        @Field("post[edit_reason]") editReason: String? = null,
    ): SaniouResult<DiscourseUpdatePostResponse>

    // ---------------------------------------------------------------------------------------------
    // Search
    // ---------------------------------------------------------------------------------------------

    @GET("search.json")
    suspend fun search(
        @Query("q") query: String,
        @Query("page") page: Int = 1,
        @Query("type_filter") typeFilter: String? = null,
    ): SaniouResult<DiscourseGroupedSearchResponse>

    /**
     * `discourse-ai` embedding search.
     *
     * The plugin is optional; a site without it answers 404, which the connector treats as
     * "capability absent" rather than a failure. The response is the same grouped shape as
     * `/search.json` (reference `CFluxDo/lib/services/discourse/_search.dart:27-36`).
     */
    @GET("discourse-ai/embeddings/semantic-search")
    suspend fun semanticSearch(
        @Query("q") query: String,
    ): SaniouResult<DiscourseGroupedSearchResponse>

    @GET("u/recent-searches.json")
    suspend fun getRecentSearches(): SaniouResult<DiscourseRecentSearchesResponse>

    @DELETE("u/recent-searches.json")
    suspend fun clearRecentSearches(): SaniouResult<Unit>

    @GET("tags/filter/search")
    suspend fun searchTags(
        @Query("q") query: String = "",
        @Query("categoryId") categoryId: Long? = null,
        @Query("selected_tags[]") selectedTags: List<String> = emptyList(),
        @Query("limit") limit: Int? = null,
        @Query("filterForInput") filterForInput: Boolean? = null,
    ): SaniouResult<DiscourseTagSearchResponse>

    @GET("u/search/users")
    suspend fun searchUsers(
        @Query("term") term: String,
        @Query("topic_id") topicId: Long? = null,
        @Query("category_id") categoryId: Long? = null,
        @Query("include_groups") includeGroups: Boolean = true,
        @Query("include_messageable_groups") includeMessageableGroups: Boolean = false,
        @Query("limit") limit: Int = 6,
    ): SaniouResult<DiscourseUserSearchResponse>

    @GET("composer/mentions")
    suspend fun checkMentions(
        @Query("names[]") names: List<String>,
    ): SaniouResult<DiscourseMentionCheckResponse>

    // ---------------------------------------------------------------------------------------------
    // Nested (tree) topic view — `/n/topic/...` plugin routes
    // ---------------------------------------------------------------------------------------------

    /**
     * Root posts of the nested view.
     *
     * Verified shape (CFluxDo `lib/services/discourse/_nested.dart:8-25`):
     * `GET /n/topic/{topic_id}.json?sort=old&page=0&track_visit=true`. `page` is
     * **zero-based** here (the adapter converts through `NumberedPageTokens` with the
     * `nested` profile); `track_visit` is only sent when the caller asks for it, because
     * Discourse treats an absent flag differently from `false`.
     */
    @GET("n/topic/{topic_id}.json")
    suspend fun getNestedRoots(
        @Path("topic_id") topicId: String,
        @Query("sort") sort: String,
        @Query("page") page: Int,
        @Query("track_visit") trackVisit: Boolean? = null,
    ): SaniouResult<DiscourseNestedRootsResponse>

    /**
     * Ancestor chain + target subtree, used when entering the reader at one floor.
     * `GET /n/topic/{topic_id}/context/{post_number}.json?sort=old&track_visit=true`
     * (CFluxDo `_nested.dart:30-46`); this route has no `page`.
     */
    @GET("n/topic/{topic_id}/context/{post_number}.json")
    suspend fun getNestedContext(
        @Path("topic_id") topicId: String,
        @Path("post_number") postNumber: Long,
        @Query("sort") sort: String,
        @Query("track_visit") trackVisit: Boolean? = null,
    ): SaniouResult<DiscourseNestedContextResponse>

    /**
     * Direct children of one post.
     * `GET /n/topic/{topic_id}/children/{post_number}.json?sort=old&page=0&depth=1`
     * (CFluxDo `_nested.dart:51-66`); `page` is zero-based and `depth` is always sent.
     */
    @GET("n/topic/{topic_id}/children/{post_number}.json")
    suspend fun getNestedChildren(
        @Path("topic_id") topicId: String,
        @Path("post_number") postNumber: Long,
        @Query("sort") sort: String,
        @Query("page") page: Int,
        @Query("depth") depth: Int,
    ): SaniouResult<DiscourseNestedChildrenResponse>

    // ---------------------------------------------------------------------------------------------
    // Boosts — `discourse-boosts` plugin
    // ---------------------------------------------------------------------------------------------

    /**
     * Create a boost on one post.
     *
     * Verified shape (CFluxDo `lib/services/discourse/_posts.dart:465-475`):
     * `POST /discourse-boosts/posts/{post_id}/boosts` with the form field `raw` (composer
     * syntax, server cap 600 chars). The route is a plugin route, so a site without the
     * plugin answers 404 and a rejected body answers 403/422 with `{"errors":[...]}`.
     *
     * The response is `Boost` **or** `{success:"OK"}`; [DiscourseBoostDto] tolerates both and
     * the connector decides which one it got instead of inventing a row.
     */
    @POST("discourse-boosts/posts/{post_id}/boosts")
    @FormUrlEncoded
    suspend fun createBoost(
        @Path("post_id") postId: String,
        @Field("raw") raw: String,
    ): SaniouResult<DiscourseBoostDto>

    /** Delete one boost (`CFluxDo/lib/services/discourse/_posts.dart:477-480`). */
    @DELETE("discourse-boosts/boosts/{id}")
    suspend fun deleteBoost(@Path("id") boostId: String): SaniouResult<Unit>

    /**
     * One boost with the reader's own permission flags
     * (`CFluxDo/lib/services/discourse/_posts.dart:482-486`).
     *
     * The reference client re-reads this after a flag because the write endpoint returns no
     * body; the reader uses the same route to learn `can_delete`/`can_flag` before offering
     * the actions.
     */
    @GET("discourse-boosts/boosts/{id}")
    suspend fun getBoost(@Path("id") boostId: String): SaniouResult<DiscourseBoostDto>

    /**
     * Flag one boost.
     *
     * Verified shape (CFluxDo `lib/services/discourse/_posts.dart:488-505`): form fields
     * `flag_type_id` and the optional `message`. The reference client only sends `message`
     * when it is non-empty, so a blank message is omitted rather than sent as `""`.
     */
    @POST("discourse-boosts/boosts/{id}/flags")
    @FormUrlEncoded
    suspend fun flagBoost(
        @Path("id") boostId: String,
        @Field("flag_type_id") flagTypeId: Int,
        @Field("message") message: String? = null,
    ): SaniouResult<Unit>

    /**
     * Boosts one user gave, cursor-paged by `before_boost_id`
     * (CFluxDo `lib/services/discourse/_users.dart:206-219`).
     *
     * The cursor is a boost id, not a page number: the adapter passes the last row of a full
     * page and never exposes the parameter to the UI. Omitting it asks for the newest page.
     */
    @GET("discourse-boosts/users/{username}/boosts-given.json")
    suspend fun getUserBoosts(
        @Path("username") username: String,
        @Query("before_boost_id") beforeBoostId: String? = null,
    ): SaniouResult<DiscourseUserBoostsResponse>

    // ---------------------------------------------------------------------------------------------
    // Notifications
    // ---------------------------------------------------------------------------------------------

    /**
     * Notification list. The paged branch of `notifications_controller.rb` reads `offset` and
     * `limit` only — `page` is not a parameter, so paging by page re-served page one forever.
     */
    @GET("notifications")
    suspend fun getNotifications(
        @Query("offset") offset: Int? = null,
        @Query("limit") limit: Int = 60,
        @Query("recent") recent: Boolean? = null,
        @Query("silent") silent: Boolean? = null,
        @Query("bump_last_seen_reviewable") bumpLastSeenReviewable: Boolean? = null,
    ): SaniouResult<DiscourseNotificationsResponse>

    /** Mark one notification read; omit `id` to mark all read. */
    @PUT("notifications/mark-read")
    @FormUrlEncoded
    suspend fun markNotificationsRead(
        @Field("id") id: Long? = null,
    ): SaniouResult<Unit>

    // ---------------------------------------------------------------------------------------------
    // Bookmarks
    // ---------------------------------------------------------------------------------------------

    /**
     * Bookmarks of one user. `limit` is clamped by the connector to the server cap
     * (`users_controller.rb` `BOOKMARKS_LIMIT = 20`).
     */
    @GET("u/{username}/bookmarks.json")
    suspend fun getUserBookmarks(
        @Path("username") username: String,
        @Query("page") page: Int? = null,
        @Query("limit") limit: Int? = null,
    ): SaniouResult<DiscourseUserBookmarksResponse>

    @POST("bookmarks.json")
    suspend fun createBookmark(
        @Body request: DiscourseCreateBookmarkRequest,
    ): SaniouResult<DiscourseBookmark>

    /**
     * Bookmark a chat message.
     *
     * Reference shape (`CFluxDo/lib/services/discourse/_chat.dart:480-495`): form-encoded
     * `bookmarkable_id` + `bookmarkable_type=Chat::Message`, answering `{id: <bookmark id>}`.
     * Kept separate from [createBookmark] because that one sends JSON and a `BookmarkableType`
     * wire name, while this form is the reference client's exact contract.
     */
    @POST("bookmarks.json")
    @FormUrlEncoded
    suspend fun createChatMessageBookmark(
        @Field("bookmarkable_id") bookmarkableId: String,
        @Field("bookmarkable_type") bookmarkableType: String,
    ): SaniouResult<DiscourseBookmark>

    @PUT("bookmarks/{id}.json")
    suspend fun updateBookmark(
        @Path("id") id: String,
        @Body request: DiscourseUpdateBookmarkRequest,
    ): SaniouResult<DiscourseBookmark>

    @PUT("bookmarks/bulk.json")
    suspend fun bulkBookmarks(
        @Body request: DiscourseBulkBookmarksRequest,
    ): SaniouResult<DiscourseBasicResponse>

    @DELETE("bookmarks/{id}.json")
    suspend fun deleteBookmark(@Path("id") id: String): SaniouResult<Unit>

    // ---------------------------------------------------------------------------------------------
    // Users
    // ---------------------------------------------------------------------------------------------

    @GET("u/{username}.json")
    suspend fun getUser(
        @Path("username") username: String,
    ): SaniouResult<DiscourseUserProfileResponse>

    /**
     * Flag a user profile (`user_profile_flags#create`).
     *
     * Verified route: `post "#{root_path}/:username/profile-flags"` where `root_path` is
     * `users` and `u`, so `POST /u/{username}/profile-flags`. Form params `flag_type_id`
     * (required), `message` (max 500, required by flags with `require_message`), and
     * `confirmed` (the literal `"true"`, only for the `illegal` flag). Answers
     * `{"profile_flag":{"id":<score id>}}`.
     */
    @POST("u/{username}/profile-flags")
    @FormUrlEncoded
    suspend fun flagUserProfile(
        @Path("username") username: String,
        @Field("flag_type_id") flagTypeId: Int,
        @Field("message") message: String? = null,
        @Field("confirmed") confirmed: String? = null,
    ): SaniouResult<DiscourseProfileFlagResult>

    @GET("u/{username}/card.json")
    suspend fun getUserCard(
        @Path("username") username: String,
        @Query("include_post_count_for") includePostCountFor: String? = null,
    ): SaniouResult<DiscourseUserProfileResponse>

    @GET("u/{username}/summary.json")
    suspend fun getUserSummary(
        @Path("username") username: String,
    ): SaniouResult<DiscourseUserSummaryResponse>

    @GET("user_actions.json")
    suspend fun getUserActions(
        @Query("username") username: String,
        @Query("filter") filter: String? = null,
        @Query("offset") offset: Int = 0,
    ): SaniouResult<DiscourseUserActionsResponse>

    @GET("topics/created-by/{username}.json")
    suspend fun getCreatedTopics(
        @Path("username") username: String,
        @Query("page") page: Int = 0,
    ): SaniouResult<DiscourseLatestPostsResponse>

    /** Badges earned by one user (`/user-badges/{username}.json`, grouped by badge). */
    @GET("user-badges/{username}.json")
    suspend fun getUserBadges(
        @Path("username") username: String,
        @Query("grouped") grouped: Boolean? = null,
    ): SaniouResult<DiscourseUserBadgesResponse>

    /** Site-wide badge catalog (`/badges.json`). */
    @GET("badges.json")
    suspend fun getBadges(): SaniouResult<DiscourseBadgesResponse>

    /** Followers of a user. Served by the discourse-follow plugin as a plain array. */
    @GET("u/{username}/follow/followers")
    suspend fun getFollowers(
        @Path("username") username: String,
    ): SaniouResult<List<DiscourseFollowUser>>

    /** Users followed by a user. Served by the discourse-follow plugin as a plain array. */
    @GET("u/{username}/follow/following")
    suspend fun getFollowing(
        @Path("username") username: String,
    ): SaniouResult<List<DiscourseFollowUser>>

    /**
     * Follow one user (`discourse-follow`).
     *
     * Verified route (CFluxDo `lib/services/discourse/_users.dart:263-268`): `PUT /follow/{username}`
     * with no body. The audit's earlier guess `/u/{username}/follow.json` does not exist; the
     * plugin mounts the verb on the bare path and answers `{success: "OK"}`-style JSON.
     */
    @PUT("follow/{username}")
    suspend fun followUser(
        @Path("username") username: String,
    ): SaniouResult<DiscourseBasicResponse>

    /** Unfollow one user (`DELETE /follow/{username}`; CFluxDo `_users.dart:270-277`). */
    @DELETE("follow/{username}")
    suspend fun unfollowUser(
        @Path("username") username: String,
    ): SaniouResult<DiscourseBasicResponse>

    /**
     * Reactions one user gave (`discourse-reactions`).
     *
     * Cursor-paged by `before_reaction_user_id` (CFluxDo `_users.dart:189-204`). The response is
     * either a bare array or an object wrapping it under `reactions`/`posts`, so the body is read
     * as a [JsonElement] and decoded by the connector's tolerant reader.
     */
    @GET("discourse-reactions/posts/reactions.json")
    suspend fun getUserReactions(
        @Query("username") username: String,
        @Query("before_reaction_user_id") beforeReactionUserId: String? = null,
    ): SaniouResult<JsonElement>

    /**
     * Topics one user voted on (`discourse-topic-voting`, CFluxDo `_users.dart:222-235`).
     * A standard topic list, so `more_topics_url` is the only continuation signal.
     */
    @GET("topics/voted-by/{username}.json")
    suspend fun getVotedTopics(
        @Path("username") username: String,
        @Query("page") page: Int = 0,
    ): SaniouResult<DiscourseLatestPostsResponse>

    /**
     * Posts one user authored that were accepted as an answer (`discourse-solved`,
     * CFluxDo `_users.dart:237-245`). Offset paging, no end marker.
     */
    @GET("solution/by_user.json")
    suspend fun getUserSolvedPosts(
        @Query("username") username: String,
        @Query("offset") offset: Int = 0,
    ): SaniouResult<DiscourseUserSolvedResponse>

    /**
     * Queued posts of the signed-in user (`PendingPostSerializer`, CFluxDo
     * `lib/services/discourse/_reviewables.dart:17-37`). Permission is self-or-staff; an
     * anonymous caller gets an empty list rather than 403.
     */
    @GET("posts/{username}/pending.json")
    suspend fun getPendingPosts(
        @Path("username") username: String,
    ): SaniouResult<DiscoursePendingPostsResponse>

    /**
     * Withdraw one queued post by reviewable id (`DELETE /review/{id}`, CFluxDo
     * `_reviewables.dart:39-46`). The author may call this without a `version`; a 404 means the
     * row was already reviewed, which the connector treats as success.
     */
    @DELETE("review/{id}")
    suspend fun withdrawPendingPost(
        @Path("id") reviewableId: String,
    ): SaniouResult<DiscourseBasicResponse>

    // ---------------------------------------------------------------------------------------------
    // Invites
    // ---------------------------------------------------------------------------------------------

    /**
     * Pending invites created by [username] (`/u/{username}/invited/pending`).
     * There is no `GET /invites` route in Discourse; this users#invited JSON view is the real
     * listing endpoint (same one CFluxDo uses).
     */
    @GET("u/{username}/invited/pending")
    suspend fun getPendingInvites(
        @Path("username") username: String,
    ): SaniouResult<DiscoursePendingInvitesResponse>

    /** Create an invite link or email invite (`POST /invites.json`). */
    @POST("invites.json")
    suspend fun createInvite(
        @Body request: DiscourseCreateInviteRequest,
    ): SaniouResult<DiscourseInvite>

    /** Revoke (trash) one invite (`DELETE /invites/{id}.json`). */
    @DELETE("invites/{id}.json")
    suspend fun revokeInvite(
        @Path("id") id: String,
    ): SaniouResult<Unit>

    // ---------------------------------------------------------------------------------------------
    // Mini apps (`discourse-mini-app` plugin; absent on sites that did not install it)
    // ---------------------------------------------------------------------------------------------

    /**
     * 应用广场的一页。
     *
     * 页码**零基**（参考客户端 `MiniAppDirectory.page` 从 0 开始，CFluxDo
     * `lib/models/mini_app.dart:150-160`）；`sort`/`q`/`favorite` 只在有值时发送，
     * 因为空串会被服务端当成一个真实的搜索词。
     */
    @GET("mini-app-api/apps.json")
    suspend fun getMiniAppDirectory(
        @Query("sort") sort: String? = null,
        @Query("q") query: String? = null,
        @Query("page") page: Int = 0,
        @Query("favorite") favorite: Boolean? = null,
    ): SaniouResult<DiscourseMiniAppDirectoryResponse>

    /**
     * 应用详情。
     *
     * [channel] 是 `production`（已登录，拿到该应用的正式版本）或 `public`
     * （未登录，拿到公开版本）；选择权在连接器，不在 UI
     * （参考客户端 `lib/services/discourse/_mini_apps.dart:31`）。
     */
    @GET("mini-app-api/{channel}/{appId}/info")
    suspend fun getMiniApp(
        @Path("channel") channel: String,
        @Path("appId") appId: String,
    ): SaniouResult<DiscourseMiniAppInfoResponse>

    // ---------------------------------------------------------------------------------------------
    // Drafts
    // ---------------------------------------------------------------------------------------------

    @GET("drafts.json")
    suspend fun getDrafts(
        @Query("offset") offset: Int = 0,
        @Query("limit") limit: Int = 20,
    ): SaniouResult<DiscourseDraftsResponse>

    @GET("drafts/{key}.json")
    suspend fun getDraft(
        @Path("key") key: String,
    ): SaniouResult<DiscourseDraftResponse>

    @POST("drafts.json")
    @FormUrlEncoded
    suspend fun saveDraft(
        @Field("draft_key") draftKey: String,
        @Field("data") data: String,
        @Field("sequence") sequence: Int = 0,
        @Field("force_save") forceSave: Boolean? = null,
    ): SaniouResult<DiscourseDraftSaveResponse>

    @DELETE("drafts/{key}.json")
    suspend fun deleteDraft(
        @Path("key") key: String,
        @Query("sequence") sequence: Int? = null,
    ): SaniouResult<Unit>

    // ---------------------------------------------------------------------------------------------
    // Writes: topics/posts/uploads
    // ---------------------------------------------------------------------------------------------

    @GET("categories.json")
    suspend fun getCategories(
        @Query("include_subcategories") includeSubcategories: Boolean = true,
    ): SaniouResult<DiscourseCategoriesResponse>

    /**
     * Per-category subscription level (`POST /category/{id}/notifications`).
     *
     * Same route and form field the reference client sends (CFluxDo
     * `lib/services/discourse/_categories.dart:141-148`). The level ids are Discourse's own
     * 0 muted / 1 regular / 2 tracking / 3 watching / 4 watching-first-post.
     */
    @POST("category/{id}/notifications")
    @FormUrlEncoded
    suspend fun setCategoryNotificationLevel(
        @Path("id") categoryId: String,
        @Field("notification_level") notificationLevel: Int,
    ): SaniouResult<Unit>

    /**
     * Current tag notification level (`GET /tag/{tag}/notifications.json`).
     *
     * Verified from the reference client (CFluxDo `lib/services/discourse/_categories.dart:151-158`)
     * and `TagsController#notifications`, which answers `{tag_notification: {notification_level}}`
     * and defaults an unset tag to `regular` (1).
     */
    @GET("tag/{tag}/notifications.json")
    suspend fun getTagNotification(
        @Path("tag") tag: String,
    ): SaniouResult<DiscourseTagNotificationResponse>

    /**
     * Set the tag notification level (`PUT /tag/{tag}/notifications.json`).
     *
     * The reference client sends the level nested under `tag_notification`; the controller
     * reads `params[:tag_notification][:notification_level]` (`TagsController#update_notifications`).
     */
    @PUT("tag/{tag}/notifications.json")
    @FormUrlEncoded
    suspend fun setTagNotificationLevel(
        @Path("tag") tag: String,
        @Field("tag_notification[notification_level]") notificationLevel: Int,
    ): SaniouResult<Unit>

    /**
     * Create a topic or a reply.
     *
     * - `reply_to_post_number` threads a reply under the quoted **floor**; without it every reply
     *   is stored flat and the notification chain is lost.
     * - `draft_key` lets the server advance `DraftSequence` for the composer draft; without it the
     *   saved draft resurrects after publishing and later saves hit 409.
     * - `tags[]` is the new-topic tag list (Discourse `Topic#tags`); replies have no tag field.
     */
    @POST("posts.json")
    @FormUrlEncoded
    suspend fun createPost(
        @Field("raw") raw: String,
        @Field("title") title: String? = null,
        @Field("category") category: String? = null,
        @Field("topic_id") topicId: String? = null,
        @Field("archetype") archetype: String? = null,
        @Field("target_recipients") targetRecipients: String? = null,
        @Field("reply_to_post_number") replyToPostNumber: Int? = null,
        @Field("draft_key") draftKey: String? = null,
        @Field("tags[]") tags: List<String> = emptyList(),
        /**
         * Discourse 悄悄话开关。
         *
         * `PostsController#create_params` 读的是布尔 `whisper`（不是 `post_type`），并且由
         * `guardian.can_create_whisper?` 决定是否接受；首帖不允许带它。
         */
        @Field("whisper") whisper: Boolean? = null,
    ): SaniouResult<DiscourseCreatePostResponse>

    /** Upload a temporary composer asset and return its Markdown-compatible URL. */
    @POST("uploads.json")
    @Multipart
    suspend fun upload(
        @Part("upload_type") uploadType: String = "composer",
        @Part("synchronous") synchronous: Boolean = true,
        @Part("") parts: List<PartData>,
    ): SaniouResult<DiscourseUploadResponse>

    /** Resolve `upload://` short URLs to real asset URLs. */
    @POST("uploads/lookup-urls")
    suspend fun lookupUploadUrls(
        @Body request: DiscourseUploadLookupRequest,
    ): SaniouResult<List<DiscourseUploadLookup>>

    // ---------------------------------------------------------------------------------------------
    // Chat plugin
    // ---------------------------------------------------------------------------------------------

    /** My channels: followed public channels plus all DM conversations (`/chat/api/me/channels`). */
    @GET("chat/api/me/channels")
    suspend fun getChatChannels(): SaniouResult<DiscourseChatChannelsResponse>

    /**
     * Message window. `direction=past|future` pages from `target_message_id`;
     * `fetch_from_last_read=true` anchors the window at the server-side last-read position.
     */
    @GET("chat/api/channels/{id}/messages")
    suspend fun getChatMessages(
        @Path("id") channelId: String,
        @Query("page_size") pageSize: Int = 50,
        @Query("direction") direction: String? = null,
        @Query("target_message_id") targetMessageId: String? = null,
        @Query("fetch_from_last_read") fetchFromLastRead: Boolean? = null,
    ): SaniouResult<DiscourseChatMessagesResponse>

    /** Send a chat message (`POST /chat/{channelId}`), optionally into a thread. */
    @POST("chat/{id}")
    suspend fun sendChatMessage(
        @Path("id") channelId: String,
        @Body request: DiscourseChatSendMessageRequest,
    ): SaniouResult<DiscourseChatSendMessageResponse>

    @PUT("chat/api/channels/{id}/messages/{messageId}")
    suspend fun editChatMessage(
        @Path("id") channelId: String,
        @Path("messageId") messageId: String,
        @Body request: DiscourseChatEditMessageRequest,
    ): SaniouResult<Unit>

    @DELETE("chat/api/channels/{id}/messages/{messageId}")
    suspend fun deleteChatMessage(
        @Path("id") channelId: String,
        @Path("messageId") messageId: String,
    ): SaniouResult<Unit>

    @PUT("chat/api/channels/{id}/messages/{messageId}/restore")
    suspend fun restoreChatMessage(
        @Path("id") channelId: String,
        @Path("messageId") messageId: String,
    ): SaniouResult<Unit>

    /** Toggle an emoji reaction (`PUT /chat/{channelId}/react/{messageId}`). */
    @PUT("chat/{id}/react/{messageId}")
    suspend fun reactToChatMessage(
        @Path("id") channelId: String,
        @Path("messageId") messageId: String,
        @Body request: DiscourseChatReactionRequest,
    ): SaniouResult<Unit>

    @GET("chat/api/channels/{id}/threads")
    suspend fun getChatThreads(
        @Path("id") channelId: String,
    ): SaniouResult<DiscourseChatThreadsResponse>

    /**
     * Messages inside one thread (`CFluxDo/lib/services/discourse/_chat.dart:129-149`).
     * Same query semantics as [getChatMessages], plus a thread path segment.
     */
    @GET("chat/api/channels/{id}/threads/{threadId}/messages")
    suspend fun getChatThreadMessages(
        @Path("id") channelId: String,
        @Path("threadId") threadId: String,
        @Query("page_size") pageSize: Int? = null,
        @Query("direction") direction: String? = null,
        @Query("target_message_id") targetMessageId: String? = null,
        @Query("fetch_from_last_read") fetchFromLastRead: Boolean? = null,
    ): SaniouResult<DiscourseChatMessagesResponse>

    /** Mark one thread read (`CFluxDo/lib/services/discourse/_chat.dart:156-162`). */
    @PUT("chat/api/channels/{id}/threads/{threadId}/read")
    suspend fun markChatThreadRead(
        @Path("id") channelId: String,
        @Path("threadId") threadId: String,
    ): SaniouResult<Unit>

    @GET("chat/api/channels/{id}/pins")
    suspend fun getChatPins(
        @Path("id") channelId: String,
    ): SaniouResult<DiscourseChatPinsResponse>

    @POST("chat/api/channels/{id}/messages/{messageId}/pin")
    suspend fun pinChatMessage(
        @Path("id") channelId: String,
        @Path("messageId") messageId: String,
    ): SaniouResult<Unit>

    @DELETE("chat/api/channels/{id}/messages/{messageId}/pin")
    suspend fun unpinChatMessage(
        @Path("id") channelId: String,
        @Path("messageId") messageId: String,
    ): SaniouResult<Unit>

    @PUT("chat/api/channels/{id}/pins/read")
    suspend fun markChatPinsRead(
        @Path("id") channelId: String,
    ): SaniouResult<Unit>

    @POST("chat/api/channels/{id}/drafts")
    suspend fun saveChatDraft(
        @Path("id") channelId: String,
        @Body request: DiscourseChatDraftRequest,
    ): SaniouResult<Unit>

    @POST("chat/api/channels/{id}/threads/{threadId}/drafts")
    suspend fun saveChatThreadDraft(
        @Path("id") channelId: String,
        @Path("threadId") threadId: String,
        @Body request: DiscourseChatDraftRequest,
    ): SaniouResult<Unit>

    @PUT("chat/api/channels/{id}/notifications-settings/me")
    suspend fun updateChatNotificationsSettings(
        @Path("id") channelId: String,
        @Body request: DiscourseChatNotificationsSettingsRequest,
    ): SaniouResult<Unit>

    /** Browse public channels (`/chat/api/channels?filter=&offset=&limit=&status=open`). */
    @GET("chat/api/channels")
    suspend fun browseChatChannels(
        @Query("filter") filter: String? = null,
        @Query("offset") offset: Int = 0,
        @Query("limit") limit: Int = 25,
        @Query("status") status: String? = null,
    ): SaniouResult<DiscourseChatChannelsListResponse>

    @GET("chat/api/channels/{id}/memberships")
    suspend fun getChatChannelMembers(
        @Path("id") channelId: String,
        @Query("offset") offset: Int = 0,
        @Query("limit") limit: Int = 50,
        @Query("username") username: String? = null,
    ): SaniouResult<DiscourseChatMembershipsResponse>

    @POST("chat/api/channels/{id}/memberships/me")
    suspend fun joinChatChannel(
        @Path("id") channelId: String,
    ): SaniouResult<Unit>

    /**
     * Add users to a channel (`CFluxDo/lib/services/discourse/_chat.dart:559-574`).
     *
     * The reference sends a JSON `usernames` array; Discourse reads `params[:usernames]` from
     * either encoding. This client sends the task's form shape: repeated `usernames` fields,
     * which Rails collects into the same array.
     */
    @POST("chat/api/channels/{id}/memberships")
    @FormUrlEncoded
    suspend fun addChatChannelMembers(
        @Path("id") channelId: String,
        @Field("usernames") usernames: List<String>,
    ): SaniouResult<Unit>

    /**
     * Rename a channel (`CFluxDo/lib/services/discourse/_chat.dart:597-615`).
     *
     * The reference exposes it for group DMs (any member) and for public channels (moderators).
     * Only the fields that are actually sent are serialised: the body carries `name` and omits
     * the rest, exactly like the reference's conditional map.
     */
    @PUT("chat/api/channels/{id}")
    suspend fun updateChatChannel(
        @Path("id") channelId: String,
        @Body request: DiscourseChatChannelUpdateRequest,
    ): SaniouResult<Unit>

    /**
     * Create (or reuse) a direct-message channel, including a group DM when more than two
     * participants or a name is given (`CFluxDo/lib/services/discourse/_chat.dart:36-63`).
     */
    @POST("chat/api/direct-message-channels")
    suspend fun createDirectMessageChannel(
        @Body request: DiscourseCreateDirectMessageChannelRequest,
    ): SaniouResult<DiscourseChatChannelResponse>

    /** Remove one member; the server requires `can_remove_members`. */
    @DELETE("chat/api/channels/{id}/memberships/{userId}")
    suspend fun removeChatChannelMember(
        @Path("id") channelId: String,
        @Path("userId") userId: String,
    ): SaniouResult<Unit>

    @DELETE("chat/api/channels/{id}/memberships/me/follows")
    suspend fun leaveChatChannel(
        @Path("id") channelId: String,
    ): SaniouResult<Unit>

    /** Chat search; the plugin's parameter is `query` (not the site-wide `q`). */
    @GET("chat/api/search")
    suspend fun searchChatMessages(
        @Query("query") query: String,
        @Query("channel_id") channelId: String? = null,
        @Query("offset") offset: Int = 0,
        @Query("limit") limit: Int = 20,
    ): SaniouResult<DiscourseChatSearchResponse>

    @POST("chat/api/channels/{id}/messages/{messageId}/flags")
    suspend fun flagChatMessage(
        @Path("id") channelId: String,
        @Path("messageId") messageId: String,
        @Body request: DiscourseChatFlagRequest,
    ): SaniouResult<Unit>

    /**
     * Presence heartbeat used by chat typing: `/chat-reply/{channelId}` (or the thread
     * variant) is a registered presence channel. A user who is present is typing.
     */
    @POST("presence/update")
    @FormUrlEncoded
    suspend fun updatePresence(
        @Field("client_id") clientId: String,
        @Field("present_channels[]") presentChannels: List<String>? = null,
        @Field("leave_channels[]") leaveChannels: List<String>? = null,
    ): SaniouResult<Map<String, Boolean>>

    /** Presence state for explicit channels; unviewable channels come back as `null`. */
    @GET("presence/get")
    suspend fun getPresence(
        @Query("channels[]") channels: List<String>,
    ): SaniouResult<Map<String, DiscoursePresenceState?>>

    // ---------------------------------------------------------------------------------------------
    // Private messages
    // ---------------------------------------------------------------------------------------------

    @GET("topics/private-messages/{username}.json")
    suspend fun getPrivateMessages(
        @Path("username") username: String,
        @Query("page") page: Int = 0,
    ): SaniouResult<DiscourseLatestPostsResponse>

    @GET("topics/private-messages-sent/{username}.json")
    suspend fun getSentPrivateMessages(
        @Path("username") username: String,
        @Query("page") page: Int = 0,
    ): SaniouResult<DiscourseLatestPostsResponse>

    @GET("topics/private-messages-archive/{username}.json")
    suspend fun getArchivedPrivateMessages(
        @Path("username") username: String,
        @Query("page") page: Int = 0,
    ): SaniouResult<DiscourseLatestPostsResponse>

    @PUT("t/{id}/archive-message.json")
    suspend fun archivePrivateMessage(
        @Path("id") topicId: String,
    ): SaniouResult<Unit>

    @PUT("t/{id}/move-to-inbox.json")
    suspend fun movePrivateMessageToInbox(
        @Path("id") topicId: String,
    ): SaniouResult<Unit>

    /** Add a recipient to an existing PM (`user` accepts a username). */
    @POST("t/{id}/invite.json")
    @FormUrlEncoded
    suspend fun invitePrivateMessageParticipant(
        @Path("id") topicId: String,
        @Field("user") username: String,
    ): SaniouResult<DiscourseInviteParticipantResponse>

    /** Remove a recipient from a PM; the endpoint requires the `username` field. */
    @PUT("t/{id}/remove-allowed-user.json")
    @FormUrlEncoded
    suspend fun removePrivateMessageParticipant(
        @Path("id") topicId: String,
        @Field("username") username: String,
    ): SaniouResult<Unit>

    /** Current session; used for `current_user.username` and `current_user.chat_drafts`. */
    @GET("session/current.json")
    suspend fun getCurrentSession(): SaniouResult<DiscourseCurrentSessionResponse>

    /**
     * Revoke the API key this request is authenticated with (`POST /user-api-key/revoke`).
     *
     * Discourse's `user-api-key` routes are authenticated by the key itself in the
     * `User-Api-Key` header (installed once by `DiscourseSourceFactory.kt`), so the key is never
     * duplicated into the body. Route follows the reference client
     * (`docs/reference/cfluxdo-inventory.md:164`: `POST /user-api-key/revoke`).
     */
    @POST("user-api-key/revoke")
    suspend fun revokeUserApiKey(): SaniouResult<Unit>
}
