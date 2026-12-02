package ai.saniou.thread.feature.social

import ai.saniou.thread.domain.model.content.ContentEdge
import ai.saniou.thread.domain.model.content.ContentReference
import ai.saniou.thread.domain.model.content.RelatedContent
import ai.saniou.thread.domain.model.social.CursorDirection
import ai.saniou.thread.domain.model.social.SocialIdentity
import ai.saniou.thread.domain.model.social.SocialInteraction
import ai.saniou.thread.domain.model.social.SocialPost
import ai.saniou.thread.domain.model.social.SocialRefreshReport
import ai.saniou.thread.domain.model.social.SocialSourceDescriptor
import ai.saniou.thread.domain.repository.ContentGraphRepository
import ai.saniou.thread.domain.repository.SocialRepository
import ai.saniou.thread.domain.usecase.social.GetSocialPostUseCase
import ai.saniou.thread.domain.usecase.social.InteractWithSocialPostUseCase
import androidx.paging.PagingData
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf

internal const val TEST_SOCIAL_SOURCE_ID = "mastodon"
internal const val TEST_SOCIAL_POST_ID = "post-1"

internal fun testSocialPost(
    id: String = TEST_SOCIAL_POST_ID,
    body: String = "hello world",
    activeInteractions: Set<SocialInteraction> = emptySet(),
    interactionCounts: Map<SocialInteraction, Long> = emptyMap(),
): SocialPost = SocialPost(
    id = id,
    sourceId = TEST_SOCIAL_SOURCE_ID,
    author = SocialIdentity(id = "author-1", displayName = "Ada", handle = "@ada"),
    body = body,
    createdAtEpochMillis = 1_000L,
    interactionCounts = interactionCounts,
    permittedInteractions = SocialInteraction.entries.toSet(),
    activeInteractions = activeInteractions,
)

internal data class InteractionCall(
    val postId: String,
    val interaction: SocialInteraction,
    val enabled: Boolean,
)

internal class FakeSocialDetailRepository : SocialRepository {
    var post: SocialPost? = null

    /** Per-id posts, so a test can prove two routes get independent ViewModels. */
    var posts: Map<String, SocialPost> = emptyMap()
    var getPostFailure: Throwable? = null
    private val getPostCallLog = CopyOnWriteArrayList<Pair<String, String>>()
    private val interactionCallLog = CopyOnWriteArrayList<InteractionCall>()

    /** Snapshot-iterating views so `waitUntil`/assertions never race the caller coroutine. */
    val getPostCalls: List<Pair<String, String>> get() = getPostCallLog
    val interactionCalls: List<InteractionCall> get() = interactionCallLog
    var interactionHandler: suspend (SocialPost, SocialInteraction, Boolean) -> Result<SocialPost> =
        { post, _, _ -> Result.success(post) }

    override fun observeSources(): Flow<List<SocialSourceDescriptor>> = flowOf(emptyList())

    override suspend fun getSources(): List<SocialSourceDescriptor> = emptyList()

    override fun getTimeline(
        sourceIds: Set<String>?,
        query: String,
    ): Flow<PagingData<SocialPost>> = flowOf(PagingData.empty())

    override suspend fun getCachedPosts(
        sourceIds: Set<String>?,
        limit: Long,
        offset: Long,
    ): List<SocialPost> = emptyList()

    override suspend fun getPost(sourceId: String, postId: String): SocialPost? {
        getPostCallLog += sourceId to postId
        getPostFailure?.let { throw it }
        return posts[postId] ?: post
    }

    override suspend fun upsertSource(
        descriptor: SocialSourceDescriptor,
        accessToken: String?,
    ) = Unit

    override suspend fun removeSource(sourceId: String) = Unit

    override suspend fun refresh(
        sourceIds: Set<String>?,
        direction: CursorDirection,
    ): SocialRefreshReport = SocialRefreshReport()

    override suspend fun interact(
        sourceId: String,
        postId: String,
        interaction: SocialInteraction,
        enabled: Boolean,
    ): Result<SocialPost> {
        interactionCallLog += InteractionCall(postId, interaction, enabled)
        val current = post ?: return Result.failure(IllegalStateException("missing post"))
        return interactionHandler(current, interaction, enabled)
    }
}

internal class FakeContentGraphRepository : ContentGraphRepository {
    private val rebuiltLog = CopyOnWriteArrayList<ContentReference>()
    private val relatedRequestLog = CopyOnWriteArrayList<ContentReference>()

    /** Snapshot-iterating views so `waitUntil`/assertions never race the caller coroutine. */
    val rebuilt: List<ContentReference> get() = rebuiltLog
    val relatedRequests: List<ContentReference> get() = relatedRequestLog
    var rebuildFailure: Throwable? = null

    override suspend fun upsert(edge: ContentEdge) = Unit

    override suspend fun removeFor(reference: ContentReference) = Unit

    override fun getRelated(reference: ContentReference): Flow<PagingData<RelatedContent>> {
        relatedRequestLog += reference
        return flowOf(PagingData.empty())
    }

    override suspend fun rebuild(reference: ContentReference): Int {
        rebuiltLog += reference
        rebuildFailure?.let { throw it }
        return 0
    }
}

internal val TEST_SOCIAL_TEXTS = SocialDetailTextResolver { text -> "text:$text" }

internal const val POST_UNAVAILABLE_MESSAGE = "text:PostUnavailable"
internal const val LOAD_FAILED_MESSAGE = "text:LoadFailed"
internal const val INTERACTION_FAILED_MESSAGE = "text:InteractionFailed"

internal class SocialDetailHarness(scope: CoroutineScope) {
    val repository = FakeSocialDetailRepository()
    val graph = FakeContentGraphRepository()

    val holder = SocialDetailStateHolder(
        dependencies = SocialDetailDependencies(
            sourceId = TEST_SOCIAL_SOURCE_ID,
            postId = TEST_SOCIAL_POST_ID,
            getSocialPost = GetSocialPostUseCase(repository),
            interactWithSocialPost = InteractWithSocialPostUseCase(repository),
            contentGraphRepository = graph,
            texts = TEST_SOCIAL_TEXTS,
        ),
        scope = scope,
    )

    val state: SocialDetailUiState get() = holder.state.value
}
