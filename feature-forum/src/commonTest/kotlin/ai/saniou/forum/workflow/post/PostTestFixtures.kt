package ai.saniou.forum.workflow.post

import ai.saniou.thread.domain.model.forum.PostDraft
import ai.saniou.thread.domain.model.forum.PostDraftKey
import ai.saniou.thread.domain.model.forum.SavedPostDraft
import ai.saniou.thread.domain.repository.PostDraftRepository
import ai.saniou.thread.domain.repository.PostRepository
import ai.saniou.thread.domain.repository.PostResult
import ai.saniou.thread.domain.usecase.post.CreateReplyUseCase
import ai.saniou.thread.domain.usecase.post.CreateThreadUseCase
import ai.saniou.thread.domain.usecase.post.DiscardPostDraftUseCase
import ai.saniou.thread.domain.usecase.post.GetPostDraftUseCase
import ai.saniou.thread.domain.usecase.post.SavePostDraftUseCase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch

internal const val POST_SOURCE_ID = "tieba"
internal const val POST_CHANNEL_ID = "channel-1"
internal const val POST_TOPIC_ID = "topic-1"
internal const val POST_NOW = 1_700_000_000_000L

internal class FakePostRepository : PostRepository {
    data class ThreadCall(val sourceId: String, val channelId: String, val draft: PostDraft)
    data class ReplyCall(val sourceId: String, val topicId: String, val draft: PostDraft)

    val threadCalls = mutableListOf<ThreadCall>()
    val replyCalls = mutableListOf<ReplyCall>()

    var threadResult = PostResult(sourceId = POST_SOURCE_ID, postId = "new-post")
    var replyResult = PostResult(sourceId = POST_SOURCE_ID, postId = "new-reply")
    var failure: Throwable? = null

    override suspend fun createThread(
        sourceId: String,
        channelId: String,
        draft: PostDraft,
    ): PostResult {
        failure?.let { throw it }
        threadCalls += ThreadCall(sourceId, channelId, draft)
        return threadResult
    }

    override suspend fun createReply(
        sourceId: String,
        topicId: String,
        draft: PostDraft,
    ): PostResult {
        failure?.let { throw it }
        replyCalls += ReplyCall(sourceId, topicId, draft)
        return replyResult
    }
}

internal class FakePostDraftRepository : PostDraftRepository {
    val stored = mutableMapOf<PostDraftKey, SavedPostDraft>()
    val saves = mutableListOf<SavedPostDraft>()
    val discards = mutableListOf<PostDraftKey>()

    var getFailure: Throwable? = null
    var saveFailure: Throwable? = null

    override fun observeAll(): Flow<List<SavedPostDraft>> = flowOf(stored.values.toList())

    override suspend fun get(key: PostDraftKey): SavedPostDraft? {
        getFailure?.let { throw it }
        return stored[key]
    }

    override suspend fun save(draft: SavedPostDraft) {
        saveFailure?.let { throw it }
        stored[draft.key] = draft
        saves += draft
    }

    override suspend fun discard(key: PostDraftKey) {
        stored.remove(key)
        discards += key
    }
}

internal fun postDependencies(
    params: PostViewModelParams,
    draftRepository: FakePostDraftRepository = FakePostDraftRepository(),
    postRepository: FakePostRepository = FakePostRepository(),
    clock: () -> Long = { POST_NOW },
    capabilities: PostCapabilities = PostCapabilities { false },
): PostDependencies = PostDependencies(
    params = params,
    createThread = CreateThreadUseCase(postRepository),
    createReply = CreateReplyUseCase(postRepository),
    getDraft = GetPostDraftUseCase(draftRepository),
    saveDraft = SavePostDraftUseCase(draftRepository),
    discardDraft = DiscardPostDraftUseCase(draftRepository),
    replyLabel = { "回复" },
    capabilities = capabilities,
    clock = clock,
)

/** Collects holder effects on the test scope so tests can assert them. */
internal fun CoroutineScope.collectPostEffects(
    holder: PostStateHolder,
): MutableList<PostEffect> {
    val effects = mutableListOf<PostEffect>()
    launch { holder.effects.collect { effects += it } }
    return effects
}
