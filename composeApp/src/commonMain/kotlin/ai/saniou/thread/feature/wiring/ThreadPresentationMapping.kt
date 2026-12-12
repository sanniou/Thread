package ai.saniou.thread.feature.wiring

import ai.saniou.thread.domain.model.SourceCapabilities
import ai.saniou.thread.domain.model.forum.Author
import ai.saniou.thread.domain.model.forum.Comment
import ai.saniou.thread.domain.model.forum.Poll
import ai.saniou.thread.domain.model.forum.PostBoost
import ai.saniou.thread.domain.model.forum.PostExtras
import ai.saniou.thread.domain.model.forum.PostVoting
import ai.saniou.thread.domain.model.forum.Topic
import ai.saniou.thread.domain.model.forum.TopicAssignment
import ai.saniou.thread.domain.model.forum.TopicMetadata
import ai.saniou.thread.domain.repository.SourceRepository
import ai.saniou.thread.feature.dialect.SourceIdentityTable
import ai.saniou.thread.feature.format.relativeTimeLabel
import ai.saniou.thread.feature.thread.PostBadgeTone
import ai.saniou.thread.feature.thread.PostIdentityBadge
import ai.saniou.thread.feature.thread.PostKind
import ai.saniou.thread.feature.thread.PostQuote
import ai.saniou.thread.feature.thread.ThreadBoost
import ai.saniou.thread.feature.thread.ThreadPollOption
import ai.saniou.thread.feature.thread.ThreadPoll
import ai.saniou.thread.feature.thread.ThreadReaction
import ai.saniou.thread.feature.thread.ThreadHeader
import ai.saniou.thread.feature.thread.ThreadNestedReply
import ai.saniou.thread.feature.thread.ThreadAssignment
import ai.saniou.thread.feature.thread.ThreadPolicy
import ai.saniou.thread.feature.thread.ThreadPost
import ai.saniou.thread.feature.thread.ThreadRequest
import ai.saniou.thread.feature.thread.ThreadTopicVote
import ai.saniou.thread.feature.thread.ThreadVariant
import ai.saniou.thread.feature.thread.ThreadWatchLevel
import kotlin.time.ExperimentalTime

/** The payload's blank-field sentinels; they are not content the reader may print. */
private const val AnonymousNameSentinel = "无名氏"
private const val UntitledSentinel = "无标题"

/**
 * The author line a source's own client prints.
 *
 * A source that identifies authors by the opaque hash ([SourceCapabilities.authorIdentityIsId])
 * uses the id; its `name` is only the optional alias whose blank default is 无名氏, so the
 * name is only a fallback for a payload that carried no hash at all.
 */
internal fun Author.displayAuthorName(capabilities: SourceCapabilities): String {
    val rawName = name.trim()
    return if (capabilities.authorIdentityIsId) {
        id.trim().ifBlank { rawName.takeUnless { it == AnonymousNameSentinel }.orEmpty() }
    } else {
        rawName
    }
}

/**
 * A cached row's author text (a raw string, not an [Author]); 无名氏 is absence, not a name.
 */
internal fun String?.displayAuthorText(capabilities: SourceCapabilities): String {
    val raw = orEmpty().trim()
    return if (capabilities.usesPlaceholderSentinels && raw == AnonymousNameSentinel) "" else raw
}

/** The topic title, with a source's 无标题 sentinel treated as "no title". */
internal fun String?.displayTitle(capabilities: SourceCapabilities): String {
    val raw = orEmpty().trim()
    return if (capabilities.usesPlaceholderSentinels && raw == UntitledSentinel) "" else raw
}

/**
 * The source addresses posts by an ordinal floor (`#12`), not by their own post id.
 *
 * A source with neither a floor jump nor a post window (NMB) keeps `floor` at the "no
 * ordinal" sentinel and carries its own `No.<id>` reference instead.
 */
internal val SourceCapabilities.hasOrdinalFloors: Boolean
    get() = hasJumpPage || supportsTopicWindow

/**
 * Capability source of one thread: the metadata the connector returned wins, then
 * the registry descriptor, then the conservative default.
 */
internal fun resolveThreadCapabilities(
    sourceId: String,
    metadata: TopicMetadata?,
    sourceRepository: SourceRepository,
): SourceCapabilities {
    val fromMetadata = metadata?.capabilities
    if (fromMetadata != null && fromMetadata != SourceCapabilities.Default) return fromMetadata
    return sourceRepository.getSource(sourceId)?.capabilities ?: SourceCapabilities.Default
}

@OptIn(ExperimentalTime::class)
internal fun buildThreadHeader(
    request: ThreadRequest,
    metadata: TopicMetadata?,
    topic: Topic?,
    comments: List<Comment>,
    now: Long,
    variant: ThreadVariant,
    /** `discourse-assign` state from the window payload; `null` on sources without it. */
    assignment: TopicAssignment? = null,
    /** Server subscription level (`notification_level`); null when the payload omits it. */
    watchLevel: ThreadWatchLevel? = null,
    /** Source capabilities of this thread; decides the author/title dialect. */
    capabilities: SourceCapabilities = SourceCapabilities.Default,
): ThreadHeader {
    val sourceName = topic?.sourceName ?: metadata?.sourceName ?: request.sourceId
    val createdAt = topic?.createdAt
    val author = topic?.author ?: metadata?.author
    // The board's cover band is only ever the topic's own first image; a cached metadata
    // payload carries no images at all, so its absence stays blank instead of fabricated.
    val coverUrl = topic?.images?.firstOrNull()?.originalUrl?.takeIf { it.isNotBlank() }.orEmpty()
    return ThreadHeader(
        topicId = request.topicId,
        sourceId = request.sourceId,
        sourceName = sourceName,
        accent = SourceIdentityTable.accentFor(request.sourceId),
        channelId = topic?.channelId ?: metadata?.channelId.orEmpty(),
        channelName = topic?.channelName ?: metadata?.channelName.orEmpty(),
        title = (metadata?.title ?: topic?.title).displayTitle(capabilities),
        authorName = author?.displayAuthorName(capabilities).orEmpty(),
        authorId = author?.id.orEmpty(),
        authorAvatarUrl = author?.avatar.orEmpty(),
        coverUrl = coverUrl,
        replyCount = metadata?.commentCount ?: topic?.commentCount ?: comments.size.toLong(),
        lastReplyLabel = comments.maxByOrNull { it.floor }
            ?.let { relativeTimeLabel(now, it.createdAt.toEpochMilliseconds()) }
            ?: createdAt?.let { relativeTimeLabel(now, it.toEpochMilliseconds()) },
        tags = (metadata?.tags ?: topic?.tags).orEmpty().map { it.name },
        subscribed = metadata?.isCollected == true,
        variant = variant,
        link = topic?.sourceUrl ?: metadata?.sourceUrl.orEmpty(),
        privateMessage = request.privateMessage,
        watchLevel = watchLevel,
        topicVote = topic?.voting?.takeIf { it.voteCount != null || it.canVote || it.userVoted }
            ?.let { voting ->
                ThreadTopicVote(
                    voteCount = voting.voteCount ?: 0,
                    canVote = voting.canVote,
                    // `user_voted` is the plugin's own flag; the post-voting direction is a
                    // different plugin and must not be read as a topic vote.
                    voted = voting.userVoted,
                )
            },
        assignment = assignment?.let {
            ThreadAssignment(
                canAssign = it.canAssign,
                assignedTo = it.assignedToUser,
                assignedToGroup = it.assignedToGroup,
                note = it.note,
            )
        },
    )
}

@OptIn(ExperimentalTime::class)
internal fun Topic.toOriginalPost(
    metadata: TopicMetadata?,
    capabilities: SourceCapabilities,
    now: Long,
    currentUserId: String?,
    /** Plugin payload carried by post #1 (window reads); empty on the page-slice path. */
    extras: PostExtras = PostExtras(),
    /**
     * Boost rows and the per-floor `can_boost` gate, both carried by the post payload.
     *
     * They are separate parameters because [Topic] itself has no boost payload: the window
     * path reads them from post #1, and the page-slice path leaves them empty.
     */
    boosts: List<PostBoost> = emptyList(),
    canBoost: Boolean = false,
    /** Server post id of post #1 (the page id is `op-<topic>`, which no route accepts). */
    originalPostId: String? = null,
): ThreadPost {
    val badges = buildList {
        add(PostIdentityBadge("楼主", PostBadgeTone.Accent))
        tags.firstOrNull { it.name.isNotBlank() }?.let {
            add(PostIdentityBadge(it.name, PostBadgeTone.Neutral))
        }
    }
    // The topic payload can carry the poll directly (Tieba `thread.poll_info`); metadata
    // repeats it on the cache-backed path, so either one is a real server value.
    val poll = metadata?.poll?.toThreadPoll() ?: this.poll?.toThreadPoll()
    val mediaSplit = postMediaSplit(images = images, body = content, idPrefix = "op-$id")
    return ThreadPost(
        id = "op-${id}",
        topicId = id,
        kind = PostKind.Original,
        // A source whose replies are addressed by post id (NMB) has no ordinal floor: the OP
        // is its own `No.<id>` reference, so `#1` is never invented for it.
        floor = if (capabilities.hasOrdinalFloors) 1 else 0,
        serverPostId = originalPostId ?: id,
        version = extras.version,
        canViewEditHistory = capabilities.supportsPostRevisions && extras.canViewEditHistory,
        authorId = author.id,
        authorName = author.displayAuthorName(capabilities),
        authorAvatarUrl = author.avatar.orEmpty(),
        identityBadges = badges,
        timeLabel = relativeTimeLabel(now, createdAt.toEpochMilliseconds()),
        body = content,
        images = mediaSplit.images,
        media = mediaSplit.clips,
        poll = if (capabilities.hasPoll) {
            poll ?: extras.polls.firstOrNull().toThreadPollOrNull()
        } else {
            null
        },
        // The question is not an answer: `discourse-post-voting` only votes on posts where
        // `reply_to_post_number` is null and `post_number != 1`.
        reactions = extras.reactions.map { ThreadReaction(it.id, it.count) },
        myReaction = extras.currentReaction,
        acceptedAnswer = extras.acceptedAnswer,
        canAcceptAnswer = capabilities.supportsAcceptedAnswer && extras.canAcceptAnswer,
        policy = extras.policy?.takeIf { capabilities.supportsPolicy }?.let {
            ThreadPolicy(
                canAccept = it.canAccept,
                canRevoke = it.canRevoke,
                accepted = it.accepted,
                revoked = it.revoked,
            )
        },
        likeCount = agreeCount ?: 0,
        downvoteCount = disagreeCount ?: 0,
        saved = isCollected == true,
        boosts = boosts.toThreadBoosts(),
        // The per-floor gate is the server's own `can_boost`; `supportsBoost` is only the
        // source-level promise, so both are required before an entry point appears.
        canBoost = capabilities.supportsBoost && canBoost,
        isOwn = currentUserId != null && currentUserId == author.id,
        canReport = capabilities.supportsReport,
        canEdit = currentUserId != null && currentUserId == author.id &&
            capabilities.supportsPostEditing,
        canDelete = currentUserId != null && currentUserId == author.id &&
            capabilities.supportsPostDeletion,
        link = sourceUrl,
        // The reference is the source's own (`No.<topic id>`); floor sources carry no label
        // and keep their ordinal `#1`.
        postLabel = if (capabilities.hasOrdinalFloors) null else "No.$id",
    )
}

internal fun Comment.toReplyPost(
    topic: Topic?,
    capabilities: SourceCapabilities,
    now: Long,
    byId: Map<String, Comment>,
    currentUserId: String?,
    /**
     * Rule hiding this floor, when the reader's own block rules matched it.
     *
     * Threaded through the mapper instead of being patched onto the post afterwards: the body,
     * the quote and the nested rows all have to stop at the same place, so the decision is made
     * once while the post is built.
     */
    blockedReason: String? = null,
    /** Rule hiding a 楼中楼 row, keyed by sub-comment id. */
    nestedBlockedReasons: Map<String, String> = emptyMap(),
): ThreadPost {
    val badges = buildList {
        if (isPo) add(PostIdentityBadge("楼主", PostBadgeTone.Accent))
        if (isAdmin) add(PostIdentityBadge("吧务", PostBadgeTone.Warn))
        // Discourse whisper: only staff see this floor at all, so the badge says what it is
        // rather than implying the reply is public.
        if (isWhisper) add(PostIdentityBadge("悄悄话", PostBadgeTone.Warn))
        authorLevel?.let { add(PostIdentityBadge("LV$it", PostBadgeTone.Neutral)) }
    }
    val quote = replyToId?.let { targetId -> byId[targetId] }?.let { target ->
        PostQuote(
            postId = target.id,
            authorName = target.author.displayAuthorName(capabilities),
            excerpt = target.content.take(160),
            // A source that names posts without floors (NMB) supplies its own `No.<id>`;
            // printing `#0` for it would be a fabricated floor.
            refLabel = target.postLabel ?: "#${target.floor}",
            // A no-floor source has no ordinal to carry; 0 is the sentinel, not a floor.
            floor = target.floor.takeIf { it > 0 },
        )
    }
    // The preview payload is a flat list: Tieba's `sub_post_list` carries no parent link, so
    // deriving a depth from row order would draw a hierarchy the server never claimed. Every
    // preview row is a direct reply to this post (depth 0 inside this post's own block).
    val nested = subCommentsPreview.map { reply ->
        ThreadNestedReply(
            id = reply.id,
            authorName = reply.author.displayAuthorName(capabilities),
            // Tieba's `sub_post_list[].author.portrait` is on every preview row; dropping it
            // here was why 楼中楼 rows had no avatar at all even though the payload carried one.
            authorAvatarUrl = reply.author.avatar.orEmpty(),
            body = reply.content,
            floor = reply.floor,
            timeLabel = relativeTimeLabel(now, reply.createdAt.toEpochMilliseconds()),
            depth = 0,
            // `replyToId` here is the parent post itself; printing ">>#<its floor>" on every
            // row would be noise, so only a target outside this block earns a reference.
            // `>>` marks a reference to another floor; a source that names posts
            // without floors (NMB) supplies its own `No.<id>` instead.
            refLabel = reply.replyToId
                ?.takeIf { it != id }
                ?.let { byId[it] }
                ?.let { target -> target.postLabel ?: ">>#${target.floor}" },
            blockedReason = nestedBlockedReasons[reply.id],
        )
    }
    val mediaSplit = postMediaSplit(images = images, body = content, idPrefix = id)
    return ThreadPost(
        id = id,
        topicId = topicId,
        kind = PostKind.Reply,
        floor = floor,
        serverPostId = id,
        version = extras.version,
        canViewEditHistory = capabilities.supportsPostRevisions && extras.canViewEditHistory,
        authorId = author.id,
        authorName = author.displayAuthorName(capabilities),
        authorAvatarUrl = author.avatar.orEmpty(),
        identityBadges = badges,
        timeLabel = relativeTimeLabel(now, createdAt.toEpochMilliseconds()),
        body = content,
        images = mediaSplit.images,
        media = mediaSplit.clips,
        quote = quote,
        poll = if (capabilities.hasPoll) extras.polls.firstOrNull().toThreadPollOrNull() else null,
        voting = voting.takeIf { capabilities.supportsPostVoting },
        reactions = extras.reactions.map { ThreadReaction(it.id, it.count) },
        myReaction = extras.currentReaction,
        acceptedAnswer = extras.acceptedAnswer,
        canAcceptAnswer = capabilities.supportsAcceptedAnswer &&
            (extras.canAcceptAnswer || extras.canUnacceptAnswer),
        policy = extras.policy?.takeIf { capabilities.supportsPolicy }?.let {
            ThreadPolicy(
                canAccept = it.canAccept,
                canRevoke = it.canRevoke,
                accepted = it.accepted,
                revoked = it.revoked,
            )
        },
        likeCount = agreeCount ?: 0,
        downvoteCount = disagreeCount ?: 0,
        boosts = boosts.toThreadBoosts(),
        canBoost = capabilities.supportsBoost && canBoost,
        nestedReplies = nested,
        // `subCommentCount == 0` is "the server did not say"; the preview length is not a total.
        nestedTotal = subCommentCount,
        nestedTotalKnown = subCommentCount > 0,
        isOwn = currentUserId != null && currentUserId == author.id,
        canReport = capabilities.supportsReport,
        canEdit = currentUserId != null && currentUserId == author.id &&
            capabilities.supportsPostEditing,
        canDelete = currentUserId != null && currentUserId == author.id &&
            capabilities.supportsPostDeletion,
        isDeleted = isDeleted,
        // Recovery is a moderator/author action the server itself gates: a floor the payload
        // did not mark recoverable must not offer 恢复, because the call would be refused.
        canRecover = isDeleted && canRecover && capabilities.supportsPostDeletion,
        link = when {
            // A no-floor source addresses a post by its own id, not `#floor-0`.
            floor <= 0 && postLabel != null -> topic?.sourceUrl?.let { "$it#${id}" }.orEmpty()
            floor > 0 -> topic?.sourceUrl?.let { "$it#floor-$floor" }.orEmpty()
            else -> topic?.sourceUrl.orEmpty()
        },
        blockedReason = blockedReason,
        postLabel = postLabel,
    )
}

/**
 * One 楼中楼 row from a server page.
 *
 * [replyToName] is resolved through [authorById] when the page happens to contain the target;
 * the page itself only carries an id, so an unresolved target leaves the name null instead of
 * printing a raw id to the reader.
 */
internal fun Comment.toNestedReply(
    now: Long,
    authorById: Map<String, String> = emptyMap(),
    blockedReason: String? = null,
    /** Source capabilities of this thread; decides the author-name dialect. */
    capabilities: SourceCapabilities = SourceCapabilities.Default,
): ThreadNestedReply = ThreadNestedReply(
    id = id,
    authorName = author.displayAuthorName(capabilities),
    authorAvatarUrl = author.avatar.orEmpty(),
    body = content,
    floor = floor,
    timeLabel = relativeTimeLabel(now, createdAt.toEpochMilliseconds()),
    // Server pages are flat: the page payload carries no tree shape, and deriving an indent
    // from row order would draw a hierarchy the server never claimed.
    depth = 0,
    replyToName = replyToId?.let { authorById[it] },
    blockedReason = blockedReason,
)

/**
 * Domain [Poll] -> presentation poll.
 *
 * The server owns the percentages (the poll connector recomputes them from real vote counts);
 * `resultsVisible` is false when the server withheld counts, so the page draws no bars instead
 * of a fake 0 %.
 */
internal fun Poll.toThreadPoll(): ThreadPoll = ThreadPoll(
    name = id,
    question = title ?: "投票",
    options = options.map { option ->
        ThreadPollOption(
            id = option.id,
            label = option.text,
            percent = option.percent / 100f,
            votes = option.votes,
        )
    },
    totalVotes = totalVotes,
    closed = isExpired,
    multiSelect = isMultiSelect,
    voted = userVotedOptions.isNotEmpty(),
    votedOptionIds = userVotedOptions.toSet(),
    resultsVisible = totalVotes > 0 || options.any { it.votes > 0 },
)

internal fun Poll?.toThreadPollOrNull(): ThreadPoll? = this?.toThreadPoll()

/**
 * Domain boosts -> presentation boosts, one for one.
 *
 * Nothing is synthesised: an id-less row cannot be addressed and never reaches this list
 * (the mapper already dropped it), and the permission flags stay exactly as the server sent
 * them. `cooked` is the server's own HTML, which the page renders through the shared
 * `BodyMarkup` grammar rather than a second parser.
 */
internal fun List<PostBoost>.toThreadBoosts(): List<ThreadBoost> = map { it.toThreadBoost() }

/** One boost row; shared by the list mapping and the single-row answers of create/re-read. */
internal fun PostBoost.toThreadBoost(): ThreadBoost = ThreadBoost(
    id = id,
    authorId = authorId,
    authorName = authorName,
    avatarUrl = authorAvatarUrl,
    body = cooked,
    canDelete = canDelete,
    canFlag = canFlag,
    userFlagStatus = userFlagStatus,
)
