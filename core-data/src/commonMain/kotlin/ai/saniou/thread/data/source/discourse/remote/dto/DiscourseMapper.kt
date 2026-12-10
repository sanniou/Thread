package ai.saniou.thread.data.source.discourse.remote.dto

import ai.saniou.thread.domain.model.forum.Poll
import ai.saniou.thread.domain.model.forum.PollOption
import ai.saniou.thread.domain.model.forum.PostExtras
import ai.saniou.thread.domain.model.forum.PostPolicyState
import ai.saniou.thread.domain.model.forum.PostReaction
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive

import ai.saniou.thread.domain.model.forum.Author
import ai.saniou.thread.domain.model.forum.PostVoting
import kotlin.time.Instant
import ai.saniou.thread.domain.model.forum.Comment as DomainComment

/**
 * The topic-level facts a post needs before it can say whether this reader may vote on it.
 *
 * `discourse-post-voting` serializes no per-post `can_vote` flag (that field belongs to the
 * unrelated `discourse-topic-voting` plugin, which only emits it for post #1), so the vote
 * affordance is derived from the facts the payload really carries plus these three topic facts.
 * `null` at the call site means "no topic context available" — then no vote affordance is
 * claimed at all rather than guessed.
 */
internal data class PostVotingContext(
    /**
     * Topic-level Q&A flag from `is_post_voting`.
     *
     * `null` means this payload does not carry the flag (`/t/{id}/posts.json` serializes
     * `TopicViewPostsSerializer`, which has no such attribute); the post's own
     * `post_voting_vote_count` is then the only proof that the plugin is live here.
     */
    val isQa: Boolean? = null,
    /**
     * `true` only when the same payload also proved the topic is open for votes (not closed and
     * not archived). A payload that cannot prove it leaves this `false`, so the reader shows the
     * count but no control instead of a button that would 403.
     */
    val topicOpenForVoting: Boolean = false,
    /**
     * `true` only when the payload proved a signed-in reader.
     *
     * `Guardian#can_vote_on_post?` starts with `return false if !user`, and the plugin serializes
     * no login flag of its own. `details.can_create_post` is the one field on the topic payload
     * that is false for an anonymous reader (`Guardian#can_create?` returns false unless
     * authenticated), so it is used as that proof — a topic where the reader may not post is a
     * topic where the reader may not vote either. Absent details means no proof, so no control.
     */
    val readerSignedIn: Boolean = false,
)

internal fun DiscoursePost.toDomainComment(
    sourceId: String,
    sourceName: String,
    threadId: String,
    sourceBaseUrl: String = "",
    replyTargetId: String? = null,
    voting: PostVotingContext? = null,
): DomainComment {
    val replyCreatedAt = try {
        Instant.parse(createdAt)
    } catch (e: Exception) {
        Instant.fromEpochMilliseconds(0)
    }

    return DomainComment(
        id = id.toString(),
        sourceId = sourceId,
        topicId = threadId,
        author = Author(
            id = username,
            name = name ?: username,
            avatar = avatarTemplate.replace("{size}", "80").resolveDiscourseUrl(sourceBaseUrl),
            sourceName = sourceName,
        ),
        createdAt = Instant.fromEpochMilliseconds(replyCreatedAt.toEpochMilliseconds()),
        content = cooked.absolutizeDiscourseEmoji(sourceBaseUrl),
        floor = postNumber.toLong(),
        replyToId = replyTargetId,
        agreeCount = null,
        disagreeCount = 0,
        subCommentCount = 0,
        authorLevel = trustLevel,
        isPo = postNumber == 1,
        images = cooked.extractDiscourseImages(sourceBaseUrl),
        isAdmin = admin || moderator,
        title = null,
        subCommentsPreview = emptyList(),
        extras = toPostExtras(),
        // The plugin's own rows, mapped one-for-one. A row the server sent without an id or an
        // author cannot be addressed (no delete/flag target) and is dropped rather than
        // invented; `null` (plugin absent) and `[]` (nobody boosted) both become an empty list,
        // which is what the reader renders.
        boosts = boosts.orEmpty().mapNotNull { it.toDomainBoostOrNull(sourceBaseUrl) },
        // Absent means the plugin is not installed on this site: the reader must not offer the
        // action, so the fallback is `false`, never a guess from the boost list.
        canBoost = canBoost == true,
        // `null` when the topic is not Q&A (or the payload carried no count): the reader then
        // renders no vote metric and no control, which is the only honest answer.
        voting = voting?.let { context ->
            toDomainVoting(context, votedDirection = postVotingUserVotedDirection)
        },
        isDeleted = deleted,
        canRecover = canRecover,
        isWhisper = postType == DISCOURSE_WHISPER_POST_TYPE,
    )
}

/** `Post.types[:whisper]` in Discourse (`post_type == 4`). */
internal const val DISCOURSE_WHISPER_POST_TYPE: Int = 4

/**
 * Post payload -> [PostVoting], or `null` when there is nothing truthful to show.
 *
 * [PostVoting.voteCount] is the server's `qa_vote_count` (`post_voting_vote_count`); a payload
 * that does not carry it is treated as "no voting here" instead of `0`, because a fabricated
 * zero is worse than a hidden metric.
 *
 * `canVote` mirrors upstream `PostVoting::GuardianExtension#can_vote_on_post?` field for field,
 * using only facts this payload has: the reader is signed in, the topic is Q&A, the post is a
 * top-level answer (the plugin's own read scope is `reply_to_post_number: nil`), it is not the
 * reader's own post, and the topic is neither closed nor archived.
 */
internal fun DiscoursePost.toDomainVoting(
    context: PostVotingContext,
    votedDirection: String?,
): PostVoting? {
    val isQa = context.isQa ?: (postVotingVoteCount != null)
    if (!isQa) return null
    val count = postVotingVoteCount ?: return null
    return PostVoting(
        voteCount = count,
        voteDirection = votedDirection.toVoteDirection(),
        canVote = isVotableAnswer() && context.topicOpenForVoting && context.readerSignedIn,
    )
}

/**
 * The state after a vote the server already accepted.
 *
 * `GET /posts/{id}.json` builds a bare `PostSerializer` with no `@topic_view`, so the re-read
 * carries `post_voting_vote_count` but never `post_voting_user_voted_direction`: the direction is
 * the mutation that just succeeded, not a guess. Topic-level gates (closed/archived) are not in
 * this payload either, so they are not re-derived here — the reader keeps the affordance it
 * already had.
 */
internal fun DiscoursePost.toVotingAfterMutation(votedDirection: Int?): PostVoting? {
    // 重读没有 `post_voting_vote_count` 说明这次请求拿不到插件的真实聚合（插件被停用、
    // 或站点返回了别的序列化器）。此时返回 `null` 让调用方失败，而不是把 0 当成
    // "服务端说 0 票"——后者会让阅读端把一个真实的票数刷成 0。
    val count = postVotingVoteCount ?: return null
    return PostVoting(
        voteCount = count,
        voteDirection = votedDirection,
        canVote = isVotableAnswer(),
    )
}

/**
 * `true` for a top-level answer this reader could vote on (not their own post).
 *
 * `PostVoting::TopicExtension#answers` is `posts.where(reply_to_post_number: nil).where.not(
 * post_number: 1)` — the question itself is not an answer, so post #1 is never votable.
 */
private fun DiscoursePost.isVotableAnswer(): Boolean =
    postNumber != 1 && replyToPostNumber == null && !yours

/** `"up"`/`"down"` -> `1`/`-1`; anything else is "no vote from this reader". */
private fun String?.toVoteDirection(): Int? = when (this) {
    "up" -> 1
    "down" -> -1
    else -> null
}

/**
 * Plugin payload -> domain extras.
 *
 * Only fields the server actually sent are filled: `polls` (with the reader's own digests from
 * `polls_votes`), `reactions` + `current_user_reaction`, and the solved answer flags. Empty
 * lists/null flags mean the plugin is not installed, so the reader hides the affordance.
 */
/**
 * `discourse-policy` state, or `null` when the plugin serialized none of its attributes.
 *
 * A payload without any `policy_*` key belongs to a floor with no policy (or a site without the
 * plugin); both mean "no affordance", so they map to `null` instead of a state of all-false.
 */
internal fun DiscoursePost.toPostPolicyState(): PostPolicyState? {
    if (policyCanAccept == null && policyCanRevoke == null &&
        policyAccepted == null && policyRevoked == null
    ) {
        return null
    }
    return PostPolicyState(
        canAccept = policyCanAccept == true,
        canRevoke = policyCanRevoke == true,
        accepted = policyAccepted == true,
        revoked = policyRevoked == true,
    )
}

internal fun DiscoursePost.toPostExtras(): PostExtras {
    val polls = polls.map { poll -> poll.toDomain(votesFor(poll.name)) }
    val reactions = reactions.map { PostReaction(id = it.id, count = it.count) }
    val solvedEnabled = canAcceptAnswer != null || acceptedAnswer != null || canUnacceptAnswer != null
    return PostExtras(
        polls = polls,
        pollVotes = polls.associate { poll -> poll.id to poll.userVotedOptions },
        reactions = reactions,
        currentReaction = currentUserReaction?.id?.takeIf(String::isNotBlank),
        acceptedAnswer = acceptedAnswer == true,
        canAcceptAnswer = canAcceptAnswer == true,
        canUnacceptAnswer = canUnacceptAnswer == true ||
            (solvedEnabled && acceptedAnswer == true),
        policy = toPostPolicyState(),
        version = version ?: 1,
        canViewEditHistory = canViewEditHistory == true,
    )
}

/** Option digests the current reader voted for in [pollName], either payload shape. */
private fun DiscoursePost.votesFor(pollName: String): List<String> {
    val value = pollsVotes?.get(pollName) ?: return emptyList()
    val array = value as? JsonArray ?: return emptyList()
    return array.mapNotNull { element ->
        when (element) {
            is JsonPrimitive -> element.contentOrNull
            is JsonObject -> element["digest"]?.jsonPrimitive?.contentOrNull
            else -> null
        }
    }
}

/** `PollSerializer` -> domain [Poll]. Percent is derived because the server sends raw counts. */
internal fun DiscoursePollDto.toDomain(userVotedOptions: List<String> = emptyList()): Poll {
    val total = options.sumOf { it.votes ?: 0L }.takeIf { it > 0 } ?: voters
    return Poll(
        id = name,
        title = title,
        options = options.map { option ->
            val votes = option.votes ?: 0
            PollOption(
                id = option.id,
                text = option.html.htmlToPlainText().ifBlank { option.id },
                votes = votes,
                percent = if (total > 0) (votes * 100f) / total else 0f,
            )
        },
        totalVotes = total,
        isMultiSelect = isMultiSelect,
        isExpired = isClosed,
        userVotedOptions = userVotedOptions,
    )
}

/** Minimal HTML unwrap for poll option labels (`<p>`/`<strong>` wrapped by the cook pipeline). */
internal fun String.htmlToPlainText(): String = replace(Regex("<[^>]+>"), "").trim()

internal fun String.extractDiscourseImages(baseUrl: String): List<ai.saniou.thread.domain.model.forum.Image> =
    Regex("""<img[^>]+(?:data-src|src)=[\"']([^\"']+)[\"'][^>]*>""", RegexOption.IGNORE_CASE)
        .findAll(this)
        // An inline emoticon is body punctuation, not a post image: listing it here would
        // put every `:smile:` into the image gallery/viewer.
        .filterNot { tag ->
            IMG_CLASS.find(tag.value)?.groupValues?.get(1)
                ?.split(' ', '\t')
                ?.any { it.equals("emoji", ignoreCase = true) } == true
        }
        .map { it.groupValues[1].resolveDiscourseUrl(baseUrl) }
        .filter { it.isNotBlank() && !it.startsWith("data:") }
        .distinct()
        .map { url ->
            ai.saniou.thread.domain.model.forum.Image(
                originalUrl = url,
                thumbnailUrl = url,
                extension = url.substringBefore('?').substringAfterLast('.', "").takeIf(String::isNotBlank),
            )
        }
        .toList()

/**
 * Makes an inline emoji `src` absolute so the reading surface can load it without knowing
 * the forum's base URL.
 *
 * Discourse cooks an emoji as `<img src="/images/emoji/…" class="emoji" alt=":smile:">`.
 * The renderer has no base URL of its own (core-ui must not depend on core-data), so the
 * relative source would otherwise degrade to the alt text. Only `emoji` images are
 * rewritten; ordinary post images keep their markup and are absolutized by
 * [extractDiscourseImages] instead.
 */
private val DISCOURSE_EMOJI_IMG = Regex(
    """<img\b[^>]*\bclass\s*=\s*["'][^"']*\bemoji\b[^"']*["'][^>]*>""",
    RegexOption.IGNORE_CASE,
)
private val IMG_SRC = Regex("""(src\s*=\s*["'])([^"']+)(["'])""", RegexOption.IGNORE_CASE)
private val IMG_CLASS = Regex("""class\s*=\s*["']([^"']*)["']""", RegexOption.IGNORE_CASE)

internal fun String.absolutizeDiscourseEmoji(baseUrl: String): String {
    if (baseUrl.isBlank() || "emoji" !in this) return this
    return DISCOURSE_EMOJI_IMG.replace(this) { image ->
        IMG_SRC.replace(image.value) { src ->
            src.groupValues[1] + src.groupValues[2].resolveDiscourseUrl(baseUrl) + src.groupValues[3]
        }
    }
}

internal fun String.resolveDiscourseUrl(baseUrl: String): String = when {
    isBlank() -> this
    startsWith("https://") || startsWith("http://") -> this
    startsWith("//") -> "https:$this"
    else -> baseUrl.trimEnd('/') + "/" + trimStart('/')
}
