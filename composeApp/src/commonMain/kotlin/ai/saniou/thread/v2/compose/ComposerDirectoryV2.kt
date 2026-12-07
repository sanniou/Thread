package ai.saniou.thread.v2.compose

import androidx.compose.runtime.Immutable

/**
 * One `@` autocomplete hit.
 *
 * [username] is the grammar token the source's mention parser accepts (Discourse handle),
 * so [insertText] is what the composer writes; [displayName] is only the second line.
 */
@Immutable
data class ComposerPersonV2(
    val username: String,
    val displayName: String? = null,
) {
    val label: String get() = displayName?.takeIf { it.isNotBlank() } ?: username

    val insertText: String get() = "@$username"
}

/**
 * The composer's autocomplete directory.
 *
 * Both calls are backed by the source's real search connector: people by
 * `search(type_filter=user)`, tags by `/tags/filter/search`. A source without the endpoint
 * never opens the picker (the availability flags are the capability promises), and a failure
 * is surfaced instead of rendering an empty "no results" that looks like a successful search.
 */
interface ComposerDirectoryV2 {
    suspend fun people(
        sourceId: String,
        query: String,
        limit: Int = SUGGESTION_LIMIT,
    ): Result<List<ComposerPersonV2>>

    suspend fun tags(
        sourceId: String,
        query: String,
        limit: Int = SUGGESTION_LIMIT,
    ): Result<List<String>>

    companion object {
        const val SUGGESTION_LIMIT: Int = 6

        /** A source without a search connector answers honestly with no suggestions. */
        val Empty: ComposerDirectoryV2 = object : ComposerDirectoryV2 {
            override suspend fun people(
                sourceId: String,
                query: String,
                limit: Int,
            ): Result<List<ComposerPersonV2>> = Result.success(emptyList())

            override suspend fun tags(
                sourceId: String,
                query: String,
                limit: Int,
            ): Result<List<String>> = Result.success(emptyList())
        }
    }
}

/**
 * One stored channel draft as the manager renders it.
 *
 * [key] is the repository's own identity (`sourceId`, `channelId`), so resume and delete go
 * back through the same key the autosave wrote. [updatedAtLabel] is preformatted by the
 * adapter (the page holds no clock).
 */
@Immutable
data class ComposeDraftRecordV2(
    val sourceId: String,
    val sourceName: String,
    val channelId: String,
    val channelName: String,
    /** The stored payload, including attachments and poll, so resume needs no second read. */
    val draft: ComposeDraftV2 = ComposeDraftV2(),
    val updatedAtLabel: String = "",
) {
    val key: String get() = "$sourceId|$channelId"

    val title: String get() = draft.title

    /** One-line body preview for the manager row. */
    val bodyPreview: String
        get() = draft.body.lineSequence()
            .map(String::trim)
            .firstOrNull(String::isNotBlank)
            .orEmpty()
            .take(BODY_PREVIEW_LENGTH)

    /** `2 个附件 · 投票 · 12 分钟前`; empty when the draft is plain text. */
    val metaLabel: String
        get() = buildList {
            if (draft.attachments.isNotEmpty()) add("${draft.attachments.size} 个附件")
            if (draft.poll != null) add("投票")
            if (updatedAtLabel.isNotBlank()) add(updatedAtLabel)
        }.joinToString(" · ")

    private companion object {
        const val BODY_PREVIEW_LENGTH = 80
    }
}
