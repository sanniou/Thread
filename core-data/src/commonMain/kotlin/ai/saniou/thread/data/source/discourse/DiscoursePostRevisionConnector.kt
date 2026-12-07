package ai.saniou.thread.data.source.discourse

import ai.saniou.thread.data.source.discourse.remote.dto.DiscoursePostRevisionDto
import ai.saniou.thread.data.source.discourse.remote.dto.resolveDiscourseUrl
import ai.saniou.thread.data.source.discourse.remote.dto.toRevisionChange
import ai.saniou.thread.domain.model.forum.PostRevision
import ai.saniou.thread.domain.model.forum.RevisionFieldChange
import ai.saniou.thread.domain.source.PostRevisionConnector

/**
 * Post edit history through the core `posts_controller#revisions` routes.
 *
 * Verified shapes (CFluxDo `lib/services/discourse/_revisions.dart:3-30`, routes from
 * `config/routes.rb`):
 * - `GET /posts/{id}/revisions/latest.json` — the newest revision (no version to guess);
 * - `GET /posts/{id}/revisions/{version}.json` — one concrete version.
 *
 * The serializer already carries the neighbours, so paging the history is one request per
 * step and never an invented `for (v in 1..version)` loop. The server's own
 * `can_view_edit_history` gate is what the reader checks before showing the entry.
 */
class DiscoursePostRevisionConnector internal constructor(
    private val context: DiscourseConnectorContext,
) : PostRevisionConnector {
    override val sourceId: String get() = context.sourceId

    override suspend fun latest(postId: String): Result<PostRevision> =
        discourseCall { context.api.getLatestPostRevision(postId) }.map { it.toDomain(context) }

    override suspend fun revision(postId: String, version: Int): Result<PostRevision> {
        if (version <= 0) {
            return Result.failure(IllegalArgumentException("revision must be positive, was $version"))
        }
        return discourseCall { context.api.getPostRevision(postId, version) }
            .map { it.toDomain(context) }
    }
}

internal fun DiscoursePostRevisionDto.toDomain(
    context: DiscourseConnectorContext,
): PostRevision {
    val titleChange = titleChanges.toRevisionChange()
    val tagsChange = tagsChanges.toRevisionChange()
    val categoryChange = categoryIdChanges.toRevisionChange()
    val replyToChange = replyToPostNumberChanges.toRevisionChange()
    val wikiChange = wikiChanges.toRevisionChange()
    val localeChange = localeChanges.toRevisionChange()
    return PostRevision(
        postId = postId?.toString().orEmpty(),
        firstRevision = firstRevision,
        previousRevision = previousRevision?.takeIf { it > 0 },
        currentRevision = currentRevision,
        nextRevision = nextRevision?.takeIf { it > 0 },
        lastRevision = lastRevision,
        currentVersion = currentVersion,
        versionCount = versionCount.coerceAtLeast(1),
        username = username,
        displayName = displayUsername?.takeIf(String::isNotBlank),
        actingUserName = actingUserName?.takeIf(String::isNotBlank),
        avatarUrl = avatarTemplate
            ?.takeIf(String::isNotBlank)
            ?.replace("{size}", "80")
            ?.resolveDiscourseUrl(context.baseUrl),
        createdAt = createdAt,
        editReason = editReason?.takeIf(String::isNotBlank),
        previousHidden = previousHidden,
        currentHidden = currentHidden,
        canEdit = canEdit,
        diffError = diffError,
        inlineDiff = bodyChanges?.inline?.takeIf(String::isNotBlank),
        sideBySideDiff = bodyChanges?.sideBySide?.takeIf(String::isNotBlank),
        sideBySideMarkdownDiff = bodyChanges?.sideBySideMarkdown?.takeIf(String::isNotBlank),
        titleChange = titleChange?.toFieldChange(),
        tagsChange = tagsChange?.toFieldChange(),
        categoryChange = categoryChange?.toFieldChange(),
        replyToPostNumberChange = replyToChange?.toFieldChange(),
        wikiChange = wikiChange?.toFieldChange(),
        localeChange = localeChange?.toFieldChange(),
    )
}

private fun Pair<String?, String?>.toFieldChange() = RevisionFieldChange(first, second)
