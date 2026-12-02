package ai.saniou.thread.feature.post

import ai.saniou.forum.workflow.post.PostPage
import ai.saniou.thread.domain.model.forum.PostDraft
import ai.saniou.thread.domain.model.forum.PostDraftKey
import ai.saniou.thread.domain.model.forum.PostDraftTargetKind
import ai.saniou.thread.domain.model.forum.SavedPostDraft
import ai.saniou.thread.domain.repository.PostDraftRepository
import ai.saniou.thread.domain.repository.PostRepository
import ai.saniou.thread.domain.repository.PostResult
import ai.saniou.thread.feature.PageTestHost
import ai.saniou.thread.feature.testAppDi
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.v2.runComposeUiTest
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import org.kodein.di.bindProvider

// Mirrors POST_CONTENT_FIELD_TAG (feature-forum internal seam).
private const val CONTENT_FIELD_TAG = "post-content-field"
private const val POST_SOURCE_ID = "tieba"

private class FakePostDraftRepository : PostDraftRepository {
    private val readLog = CopyOnWriteArrayList<PostDraftKey>()
    private val savedLog = CopyOnWriteArrayList<SavedPostDraft>()

    /** Snapshot-iterating views so `waitUntil`/assertions never race the caller coroutine. */
    val reads: List<PostDraftKey> get() = readLog
    val saved: List<SavedPostDraft> get() = savedLog
    private val drafts = MutableStateFlow<SavedPostDraft?>(null)

    override fun observeAll(): Flow<List<SavedPostDraft>> = flowOf(savedLog)

    override suspend fun get(key: PostDraftKey): SavedPostDraft? {
        readLog += key
        return drafts.value?.takeIf { it.key == key }
    }

    override suspend fun save(draft: SavedPostDraft) {
        drafts.value = draft
        savedLog += draft
    }

    override suspend fun discard(key: PostDraftKey) {
        drafts.value = null
    }
}

private class FakePostRepository : PostRepository {
    override suspend fun createThread(
        sourceId: String,
        channelId: String,
        draft: PostDraft,
    ): PostResult = PostResult(sourceId = sourceId, topicId = "thread-1")

    override suspend fun createReply(
        sourceId: String,
        topicId: String,
        draft: PostDraft,
    ): PostResult = PostResult(sourceId = sourceId, topicId = topicId, postId = "reply-1")
}

/** Rendered smoke coverage for the composer page. */
@OptIn(ExperimentalTestApi::class)
class PostPageSmokeTest {

    private fun postDi(drafts: FakePostDraftRepository) = testAppDi {
        bindProvider<PostDraftRepository>(overrides = true) { drafts }
        bindProvider<PostRepository>(overrides = true) { FakePostRepository() }
    }

    @Test
    fun rendersTheComposerAndPersistsTypedContentAsADraft() = runComposeUiTest {
        val drafts = FakePostDraftRepository()
        val di = postDi(drafts)
        setContent {
            PageTestHost(
                di = di,
                page = PostPage(sourceId = POST_SOURCE_ID, topicId = "topic-1"),
            )
        }
        waitForIdle()

        onNodeWithTag(CONTENT_FIELD_TAG).assertIsDisplayed()
        onNodeWithTag(CONTENT_FIELD_TAG).performTextReplacement("hello post")

        waitUntil(timeoutMillis = 10_000) {
            drafts.saved.any { it.draft.content == "hello post" }
        }
        val persisted = drafts.saved.last()
        assertEquals("hello post", persisted.draft.content)
        assertEquals(PostDraftTargetKind.TOPIC, persisted.key.targetKind)
        assertEquals("topic-1", persisted.key.targetId)
    }

    @Test
    fun differentTopicRoutesReadIndependentDrafts() = runComposeUiTest {
        val drafts = FakePostDraftRepository()
        val di = postDi(drafts)
        setContent {
            ai.saniou.coreui.theme.ThreadTheme(darkTheme = false, reducedMotion = true) {
                org.kodein.di.compose.withDI(di) {
                    cafe.adriel.voyager.navigator.Navigator(
                        PostPage(sourceId = POST_SOURCE_ID, topicId = "topic-1"),
                    ) {
                        androidx.compose.foundation.layout.Column {
                            PostPage(sourceId = POST_SOURCE_ID, topicId = "topic-1").Content()
                            PostPage(sourceId = POST_SOURCE_ID, topicId = "topic-2").Content()
                        }
                    }
                }
            }
        }
        waitForIdle()

        waitUntil(timeoutMillis = 10_000) {
            drafts.reads.map { it.targetId }.toSet() == setOf("topic-1", "topic-2")
        }
        assertEquals(setOf("topic-1", "topic-2"), drafts.reads.map { it.targetId }.toSet())
        assertEquals(
            setOf(PostDraftTargetKind.TOPIC),
            drafts.reads.map { it.targetKind }.toSet(),
        )
    }

    /**
     * Two composers on the same topic and quote but for different reply targets must not share a
     * ScreenModel. The tag used to omit `replyUserId`/`replyPreview`, so both pages reused one
     * model: one draft read, one composer state, and typing in one page mirrored into the other.
     */
    @Test
    fun differentReplyTargetsOnTheSameQuoteGetIndependentComposers() = runComposeUiTest {
        val drafts = FakePostDraftRepository()
        val di = postDi(drafts)
        setContent {
            ai.saniou.coreui.theme.ThreadTheme(darkTheme = false, reducedMotion = true) {
                org.kodein.di.compose.withDI(di) {
                    cafe.adriel.voyager.navigator.Navigator(
                        PostPage(sourceId = POST_SOURCE_ID, topicId = "topic-1"),
                    ) {
                        androidx.compose.foundation.layout.Column {
                            PostPage(
                                sourceId = POST_SOURCE_ID,
                                topicId = "topic-1",
                                quotePostId = "floor-1",
                                replyUserId = "user-1",
                                replyPreview = "#1 alice",
                            ).Content()
                            PostPage(
                                sourceId = POST_SOURCE_ID,
                                topicId = "topic-1",
                                quotePostId = "floor-1",
                                replyUserId = "user-2",
                                replyPreview = "#2 bob",
                            ).Content()
                        }
                    }
                }
            }
        }
        waitForIdle()

        // One holder per composer: both restore the same quote draft, so two reads prove that
        // two models exist. A shared model would read once and never reach two.
        waitUntil(timeoutMillis = 10_000) { drafts.reads.size == 2 }
        assertEquals(
            listOf("topic-1#quote:floor-1", "topic-1#quote:floor-1"),
            drafts.reads.map { it.targetId },
        )

        // Typing into the first composer must not leak into the second one.
        onAllNodesWithTag(CONTENT_FIELD_TAG)[0].performTextReplacement("alpha")
        waitForIdle()
        assertEquals("alpha", onAllNodesWithTag(CONTENT_FIELD_TAG)[0].editableText())
        assertEquals("", onAllNodesWithTag(CONTENT_FIELD_TAG)[1].editableText())
    }

    /** Editable text only: the field's `Text` semantics also carries the placeholder. */
    private fun SemanticsNodeInteraction.editableText(): String =
        fetchSemanticsNode().config[SemanticsProperties.EditableText].text
}
