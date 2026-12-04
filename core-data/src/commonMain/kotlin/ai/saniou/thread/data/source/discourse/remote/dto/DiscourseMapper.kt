package ai.saniou.thread.data.source.discourse.remote.dto

import ai.saniou.thread.domain.model.forum.Poll
import ai.saniou.thread.domain.model.forum.PollOption
import ai.saniou.thread.domain.model.forum.PostExtras
import ai.saniou.thread.domain.model.forum.PostReaction
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive

import ai.saniou.thread.domain.model.forum.Author
import kotlin.time.Instant
import ai.saniou.thread.domain.model.forum.Comment as DomainComment


internal fun DiscoursePost.toDomainComment(
    sourceId: String,
    sourceName: String,
    threadId: String,
    sourceBaseUrl: String = "",
    replyTargetId: String? = null,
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
        content = cooked,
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
    )
}

/**
 * Plugin payload -> domain extras.
 *
 * Only fields the server actually sent are filled: `polls` (with the reader's own digests from
 * `polls_votes`), `reactions` + `current_user_reaction`, and the solved answer flags. Empty
 * lists/null flags mean the plugin is not installed, so the reader hides the affordance.
 */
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

internal fun String.resolveDiscourseUrl(baseUrl: String): String = when {
    isBlank() -> this
    startsWith("https://") || startsWith("http://") -> this
    startsWith("//") -> "https:$this"
    else -> baseUrl.trimEnd('/') + "/" + trimStart('/')
}
