package ai.saniou.thread.v2.compose

import ai.saniou.thread.domain.model.forum.PostAttachment
import ai.saniou.thread.domain.model.forum.PostPollDraft
import ai.saniou.thread.domain.model.forum.UploadProgress

/**
 * The narrow port the Compose surface needs.
 *
 * Wiring adapts `SourceRepository`/`PostRepository`/`PostDraftRepository` to this
 * interface; tests and previews supply fakes. Nothing here mentions Paging, a
 * connector type or a database.
 *
 * [channels] is a snapshot read of the source catalog (`observeChannels().first()`),
 * not a live collection: the composer keeps a stable channel choice while the user
 * types, and [refreshChannels] re-reads on demand. A live flow here would silently
 * reselect a channel mid-compose.
 *
 * Draft methods are keyed by `(sourceId, channelId)` and are honest no-ops without a
 * store: previews keep working, and a host that did not wire `PostDraftRepository`
 * never sees a "saved" claim. [pickAttachment] returns the platform picker's result,
 * or null when the host has no picker (nothing is fabricated); repeated picks append
 * until the source's declared limit.
 */
interface ComposeDependenciesV2 {
    suspend fun sources(): List<ComposeSourceV2>

    suspend fun channels(sourceId: String): Result<List<ComposeChannelGroupV2>>

    suspend fun refreshChannels(sourceId: String): Result<Unit>

    suspend fun submit(
        sourceId: String,
        channelId: String,
        title: String,
        body: String,
        attachments: List<PostAttachment> = emptyList(),
        poll: PostPollDraft? = null,
        water: Boolean = false,
        /** 原图 for sources whose upload form carries it; ignored elsewhere. */
        original: Boolean = false,
        authorName: String = "",
    ): Result<ComposeResultV2>

    /**
     * Same submit with real aggregate byte progress over the whole attachment list (the
     * connector uploads sequentially and reports post-wide bytes). The default ignores the
     * callback, so a host/connector that cannot measure bytes never fabricates a percentage
     * and the composer keeps the honest indeterminate "上传中" state.
     */
    suspend fun submitWithProgress(
        sourceId: String,
        channelId: String,
        title: String,
        body: String,
        attachments: List<PostAttachment> = emptyList(),
        poll: PostPollDraft? = null,
        water: Boolean = false,
        original: Boolean = false,
        authorName: String = "",
        onUploadProgress: (UploadProgress) -> Unit,
    ): Result<ComposeResultV2> = submit(
        sourceId = sourceId,
        channelId = channelId,
        title = title,
        body = body,
        attachments = attachments,
        poll = poll,
        water = water,
        original = original,
        authorName = authorName,
    )

    /**
     * Validates the `@mentions` in [body] against the source's own endpoint.
     *
     * Default is `supported = false`: a source without `composer/mentions` must not look
     * validated, and the composer's submit path treats "unsupported" as "no gate".
     */
    suspend fun validateMentions(sourceId: String, body: String): Result<MentionValidationV2> =
        Result.success(MentionValidationV2())

    /** The stored draft for this source/channel, or null when none exists. */
    suspend fun loadDraft(sourceId: String, channelId: String): ComposeDraftV2? = null

    /** Persists the draft; an empty payload must delete the stored copy instead. */
    suspend fun saveDraft(sourceId: String, channelId: String, draft: ComposeDraftV2) = Unit

    suspend fun discardDraft(sourceId: String, channelId: String) = Unit

    /** Platform file picker; null when unavailable or cancelled. */
    suspend fun pickAttachment(): PostAttachment? = null

    /** Audio/video picker used by the media tool; defaults to the image picker. */
    suspend fun pickMedia(): PostAttachment? = pickAttachment()

    /** Local phrase library; an empty result keeps the built-ins only. */
    suspend fun loadPhrases(): ComposerPhraseLibraryV2 = ComposerPhraseLibraryV2.Default

    suspend fun savePhrases(library: ComposerPhraseLibraryV2) = Unit

    /** `@`/`#` autocomplete; the default has no directory and opens no picker. */
    val directory: ComposerDirectoryV2 get() = ComposerDirectoryV2.Empty

    /** Stored channel drafts for the manager; empty when no repository is wired. */
    suspend fun drafts(): List<ComposeDraftRecordV2> = emptyList()

    suspend fun deleteDraftRecord(sourceId: String, channelId: String) = Unit

    /** Honest empty port for previews/tests that do not exercise Compose. */
    object Empty : ComposeDependenciesV2 {
        override suspend fun sources(): List<ComposeSourceV2> = emptyList()

        override suspend fun channels(sourceId: String): Result<List<ComposeChannelGroupV2>> =
            Result.success(emptyList())

        override suspend fun refreshChannels(sourceId: String): Result<Unit> =
            Result.success(Unit)

        override suspend fun submit(
            sourceId: String,
            channelId: String,
            title: String,
            body: String,
            attachments: List<PostAttachment>,
            poll: PostPollDraft?,
            water: Boolean,
            original: Boolean,
            authorName: String,
        ): Result<ComposeResultV2> = Result.failure(
            UnsupportedOperationException("Compose is not wired for source '$sourceId'"),
        )
    }
}
