package ai.saniou.thread.feature.compose

import ai.saniou.coreui.components.theme.ThreadSource
import ai.saniou.thread.domain.model.forum.PostAttachment
import ai.saniou.thread.domain.model.forum.PostPollDraft
import ai.saniou.thread.domain.model.forum.UploadProgress
import kotlinx.coroutines.CompletableDeferred

/**
 * Test-only compose catalog and fake port. Lives in `jvmTest`: production must
 * never ship preview sources or channels for the composer.
 */
val testComposeSources: List<ComposeSource> = listOf(
    ComposeSource(
        id = "tieba",
        name = "贴吧",
        accent = ThreadSource.Tieba,
        supportsTopicCreation = true,
        requiresTitle = false,
        supportsAttachments = true,
        maxAttachments = 1,
        supportsPollCreation = false,
    ),
    ComposeSource(
        id = "discourse",
        name = "Linux.do",
        accent = ThreadSource.Discourse,
        supportsTopicCreation = true,
        requiresTitle = true,
        supportsAttachments = true,
        maxAttachments = 10,
        supportsPollCreation = true,
    ),
)

val testComposeChannelGroups: List<ComposeChannelGroup> = listOf(
    ComposeChannelGroup(
        id = "综合",
        name = "综合",
        channels = listOf(
            ComposeChannel(id = "1", name = "综合版", groupId = "综合", groupName = "综合"),
        ),
    ),
    ComposeChannelGroup(
        id = "技术",
        name = "技术",
        channels = listOf(
            ComposeChannel(id = "2", name = "技术版", groupId = "技术", groupName = "技术"),
            // A real per-channel gate: the reducer must hide it from selection.
            ComposeChannel(
                id = "2-1",
                name = "只读子版",
                groupId = "技术",
                groupName = "技术",
                canCreateTopic = false,
            ),
        ),
    ),
)

data class ComposeSubmitCall(
    val sourceId: String,
    val channelId: String,
    val title: String,
    val body: String,
    val attachments: List<PostAttachment> = emptyList(),
    val poll: PostPollDraft? = null,
    val water: Boolean = false,
    val authorName: String = "",
)

data class ComposeDraftSaveCall(
    val sourceId: String,
    val channelId: String,
    val draft: ComposeDraft,
)

data class ComposeStoredSaveCall(
    val sourceId: String,
    val channelId: String,
    val draft: ComposeDraft,
    val remoteSequence: Int?,
    val baseDraft: ComposeDraft?,
    val force: Boolean,
)

data class ComposeStoredDiscardCall(
    val sourceId: String,
    val channelId: String,
    val remoteSequence: Int?,
)

class FakeComposeDependencies(
    private val sourceList: List<ComposeSource> = testComposeSources,
    private val groups: List<ComposeChannelGroup> = testComposeChannelGroups,
    var sourcesFailure: Throwable? = null,
    var channelsFailure: Throwable? = null,
    var refreshResult: Result<Unit> = Result.success(Unit),
    var submitResult: Result<ComposeResult> = Result.success(
        ComposeResult(topicId = "t1", postId = "p1", message = null, sourceId = "tieba"),
    ),
    var pickerResult: PostAttachment? = null,
    /** Files returned by successive picks; when empty, [pickerResult] is returned. */
    val pickerQueue: MutableList<PostAttachment> = mutableListOf(),
    var pickerFailure: Throwable? = null,
    var loadDraftFailure: Throwable? = null,
    var saveDraftFailure: Throwable? = null,
    /** Real progress values the fake transport reports before it settles. */
    var uploadProgress: List<UploadProgress> = emptyList(),
    /** When set, submit suspends until the test completes it (asserts the uploading state). */
    var submitGate: CompletableDeferred<Unit>? = null,
    /** What the mention endpoint answers; `supported = false` means "source has no endpoint". */
    var mentionValidation: Result<MentionValidation> = Result.success(MentionValidation()),
) : ComposeDependencies {

    val submitCalls: MutableList<ComposeSubmitCall> = mutableListOf()
    val channelRequests: MutableList<String> = mutableListOf()
    val refreshRequests: MutableList<String> = mutableListOf()

    /** In-memory stand-in for `PostDraftRepository`, keyed by `"sourceId:channelId"`. */
    val drafts: MutableMap<String, ComposeDraft> = mutableMapOf()
    val draftLoads: MutableList<Pair<String, String>> = mutableListOf()
    val draftSaves: MutableList<ComposeDraftSaveCall> = mutableListOf()
    val draftDiscards: MutableList<Pair<String, String>> = mutableListOf()
    /** When set, [loadStoredDraft] returns this instead of wrapping the local draft. */
    var storedDraft: ComposeStoredDraft? = null
    /** When set, [saveStoredDraft] reports this after persisting the local copy. */
    var storedSaveOutcome: ComposeDraftSaveOutcome? = null
    val storedSaves: MutableList<ComposeStoredSaveCall> = mutableListOf()
    val storedDiscards: MutableList<ComposeStoredDiscardCall> = mutableListOf()
    var pickCalls: Int = 0
    val mentionCalls: MutableList<Pair<String, String>> = mutableListOf()

    private fun key(sourceId: String, channelId: String) = "$sourceId:$channelId"

    override suspend fun sources(): List<ComposeSource> {
        sourcesFailure?.let { throw it }
        return sourceList
    }

    override suspend fun channels(sourceId: String): Result<List<ComposeChannelGroup>> {
        channelRequests += sourceId
        channelsFailure?.let { return Result.failure(it) }
        return Result.success(groups)
    }

    override suspend fun refreshChannels(sourceId: String): Result<Unit> {
        refreshRequests += sourceId
        return refreshResult
    }

    override suspend fun validateMentions(
        sourceId: String,
        body: String,
    ): Result<MentionValidation> {
        mentionCalls += sourceId to body
        return mentionValidation
    }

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
    ): Result<ComposeResult> = submitWithProgress(
        sourceId = sourceId,
        channelId = channelId,
        title = title,
        body = body,
        attachments = attachments,
        poll = poll,
        water = water,
        authorName = authorName,
        onUploadProgress = {},
    )

    override suspend fun submitWithProgress(
        sourceId: String,
        channelId: String,
        title: String,
        body: String,
        attachments: List<PostAttachment>,
        poll: PostPollDraft?,
        water: Boolean,
        original: Boolean,
        authorName: String,
        onUploadProgress: (UploadProgress) -> Unit,
    ): Result<ComposeResult> {
        submitCalls += ComposeSubmitCall(
            sourceId = sourceId,
            channelId = channelId,
            title = title,
            body = body,
            attachments = attachments,
            poll = poll,
            water = water,
            authorName = authorName,
        )
        uploadProgress.forEach(onUploadProgress)
        submitGate?.await()
        return submitResult
    }

    override suspend fun loadDraft(sourceId: String, channelId: String): ComposeDraft? {
        draftLoads += sourceId to channelId
        loadDraftFailure?.let { throw it }
        return drafts[key(sourceId, channelId)]
    }

    override suspend fun saveDraft(sourceId: String, channelId: String, draft: ComposeDraft) {
        saveDraftFailure?.let { throw it }
        draftSaves += ComposeDraftSaveCall(sourceId, channelId, draft)
        if (draft.isEmpty) {
            drafts.remove(key(sourceId, channelId))
        } else {
            drafts[key(sourceId, channelId)] = draft
        }
    }

    override suspend fun discardDraft(sourceId: String, channelId: String) {
        draftDiscards += sourceId to channelId
        drafts.remove(key(sourceId, channelId))
    }

    override suspend fun loadStoredDraft(
        sourceId: String,
        channelId: String,
    ): ComposeStoredDraft? {
        storedDraft?.let { return it }
        return loadDraft(sourceId, channelId)?.let { ComposeStoredDraft(draft = it) }
    }

    override suspend fun saveStoredDraft(
        sourceId: String,
        channelId: String,
        draft: ComposeDraft,
        remoteSequence: Int?,
        baseDraft: ComposeDraft?,
        force: Boolean,
    ): ComposeDraftSaveOutcome {
        saveDraft(sourceId, channelId, draft)
        storedSaves += ComposeStoredSaveCall(
            sourceId = sourceId,
            channelId = channelId,
            draft = draft,
            remoteSequence = remoteSequence,
            baseDraft = baseDraft,
            force = force,
        )
        return storedSaveOutcome ?: ComposeDraftSaveOutcome.Saved()
    }

    override suspend fun discardStoredDraft(
        sourceId: String,
        channelId: String,
        remoteSequence: Int?,
    ) {
        discardDraft(sourceId, channelId)
        storedDiscards += ComposeStoredDiscardCall(sourceId, channelId, remoteSequence)
    }

    override suspend fun pickAttachment(): PostAttachment? {
        pickCalls += 1
        pickerFailure?.let { throw it }
        return if (pickerQueue.isNotEmpty()) pickerQueue.removeAt(0) else pickerResult
    }
}

/** A copy of the fake catalog with the capability flags a single test needs. */
internal fun composeSourcesWith(
    sourceId: String,
    configure: ComposeSource.() -> ComposeSource,
): List<ComposeSource> = testComposeSources.map {
    if (it.id == sourceId) it.configure() else it
}

/** Loads the catalog and one channel list, the state every submit test starts from. */
internal fun composeReadyWith(
    sources: List<ComposeSource>,
    sourceId: String = "tieba",
    channelId: String = "1",
): ComposeState {
    val loaded = ComposeReducer.reduce(
        ComposeState(),
        ComposeEvent.SourcesLoaded(
            sources = sources,
            preferredSourceId = sourceId,
            preferredChannelId = channelId,
        ),
    ).state
    return ComposeReducer.reduce(
        loaded,
        ComposeEvent.ChannelsLoaded(sourceId, testComposeChannelGroups),
    ).state
}

internal fun composeBody(text: String, state: ComposeState): ComposeState =
    ComposeReducer.reduce(state, ComposeEvent.BodyChanged(text)).state

internal fun composeTitled(title: String, state: ComposeState): ComposeState =
    ComposeReducer.reduce(state, ComposeEvent.TitleChanged(title)).state

/** The default catalog loaded with one channel list. */
internal fun composeReady(
    sourceId: String = "tieba",
    channelId: String = "1",
): ComposeState = composeReadyWith(testComposeSources, sourceId, channelId)
