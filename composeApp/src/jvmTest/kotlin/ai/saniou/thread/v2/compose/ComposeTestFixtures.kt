package ai.saniou.thread.v2.compose

import ai.saniou.coreui.v2.theme.ThreadSourceV2
import ai.saniou.thread.domain.model.forum.PostAttachment
import ai.saniou.thread.domain.model.forum.PostPollDraft
import ai.saniou.thread.domain.model.forum.UploadProgress
import kotlinx.coroutines.CompletableDeferred

/**
 * Test-only compose catalog and fake port. Lives in `jvmTest`: production must
 * never ship preview sources or channels for the composer.
 */
val testComposeSources: List<ComposeSourceV2> = listOf(
    ComposeSourceV2(
        id = "tieba",
        name = "贴吧",
        accent = ThreadSourceV2.Tieba,
        supportsTopicCreation = true,
        requiresTitle = false,
        supportsAttachments = true,
        maxAttachments = 1,
        supportsPollCreation = false,
    ),
    ComposeSourceV2(
        id = "discourse",
        name = "Linux.do",
        accent = ThreadSourceV2.Discourse,
        supportsTopicCreation = true,
        requiresTitle = true,
        supportsAttachments = true,
        maxAttachments = 10,
        supportsPollCreation = true,
    ),
)

val testComposeChannelGroups: List<ComposeChannelGroupV2> = listOf(
    ComposeChannelGroupV2(
        id = "综合",
        name = "综合",
        channels = listOf(
            ComposeChannelV2(id = "1", name = "综合版", groupId = "综合", groupName = "综合"),
        ),
    ),
    ComposeChannelGroupV2(
        id = "技术",
        name = "技术",
        channels = listOf(
            ComposeChannelV2(id = "2", name = "技术版", groupId = "技术", groupName = "技术"),
            // A real per-channel gate: the reducer must hide it from selection.
            ComposeChannelV2(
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
    val draft: ComposeDraftV2,
)

class FakeComposeDependencies(
    private val sourceList: List<ComposeSourceV2> = testComposeSources,
    private val groups: List<ComposeChannelGroupV2> = testComposeChannelGroups,
    var sourcesFailure: Throwable? = null,
    var channelsFailure: Throwable? = null,
    var refreshResult: Result<Unit> = Result.success(Unit),
    var submitResult: Result<ComposeResultV2> = Result.success(
        ComposeResultV2(topicId = "t1", postId = "p1", message = null, sourceId = "tieba"),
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
    var mentionValidation: Result<MentionValidationV2> = Result.success(MentionValidationV2()),
) : ComposeDependenciesV2 {

    val submitCalls: MutableList<ComposeSubmitCall> = mutableListOf()
    val channelRequests: MutableList<String> = mutableListOf()
    val refreshRequests: MutableList<String> = mutableListOf()

    /** In-memory stand-in for `PostDraftRepository`, keyed by `"sourceId:channelId"`. */
    val drafts: MutableMap<String, ComposeDraftV2> = mutableMapOf()
    val draftLoads: MutableList<Pair<String, String>> = mutableListOf()
    val draftSaves: MutableList<ComposeDraftSaveCall> = mutableListOf()
    val draftDiscards: MutableList<Pair<String, String>> = mutableListOf()
    var pickCalls: Int = 0
    val mentionCalls: MutableList<Pair<String, String>> = mutableListOf()

    private fun key(sourceId: String, channelId: String) = "$sourceId:$channelId"

    override suspend fun sources(): List<ComposeSourceV2> {
        sourcesFailure?.let { throw it }
        return sourceList
    }

    override suspend fun channels(sourceId: String): Result<List<ComposeChannelGroupV2>> {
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
    ): Result<MentionValidationV2> {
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
    ): Result<ComposeResultV2> = submitWithProgress(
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
    ): Result<ComposeResultV2> {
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

    override suspend fun loadDraft(sourceId: String, channelId: String): ComposeDraftV2? {
        draftLoads += sourceId to channelId
        loadDraftFailure?.let { throw it }
        return drafts[key(sourceId, channelId)]
    }

    override suspend fun saveDraft(sourceId: String, channelId: String, draft: ComposeDraftV2) {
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

    override suspend fun pickAttachment(): PostAttachment? {
        pickCalls += 1
        pickerFailure?.let { throw it }
        return if (pickerQueue.isNotEmpty()) pickerQueue.removeAt(0) else pickerResult
    }
}

/** A copy of the fake catalog with the capability flags a single test needs. */
internal fun composeSourcesWith(
    sourceId: String,
    configure: ComposeSourceV2.() -> ComposeSourceV2,
): List<ComposeSourceV2> = testComposeSources.map {
    if (it.id == sourceId) it.configure() else it
}

/** Loads the catalog and one channel list, the state every submit test starts from. */
internal fun composeReadyWith(
    sources: List<ComposeSourceV2>,
    sourceId: String = "tieba",
    channelId: String = "1",
): ComposeStateV2 {
    val loaded = ComposeReducerV2.reduce(
        ComposeStateV2(),
        ComposeEventV2.SourcesLoaded(
            sources = sources,
            preferredSourceId = sourceId,
            preferredChannelId = channelId,
        ),
    ).state
    return ComposeReducerV2.reduce(
        loaded,
        ComposeEventV2.ChannelsLoaded(sourceId, testComposeChannelGroups),
    ).state
}

internal fun composeBody(text: String, state: ComposeStateV2): ComposeStateV2 =
    ComposeReducerV2.reduce(state, ComposeEventV2.BodyChanged(text)).state

internal fun composeTitled(title: String, state: ComposeStateV2): ComposeStateV2 =
    ComposeReducerV2.reduce(state, ComposeEventV2.TitleChanged(title)).state

/** The default catalog loaded with one channel list. */
internal fun composeReady(
    sourceId: String = "tieba",
    channelId: String = "1",
): ComposeStateV2 = composeReadyWith(testComposeSources, sourceId, channelId)
