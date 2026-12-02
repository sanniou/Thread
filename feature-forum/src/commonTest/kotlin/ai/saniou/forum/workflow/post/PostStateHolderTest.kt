package ai.saniou.forum.workflow.post

import ai.saniou.forum.workflow.post.PostContract.Event
import ai.saniou.thread.domain.model.forum.PostDraft
import ai.saniou.thread.domain.model.forum.PostDraftKey
import ai.saniou.thread.domain.model.forum.PostDraftTargetKind
import ai.saniou.thread.domain.model.forum.SavedPostDraft
import ai.saniou.thread.domain.repository.PostResult
import androidx.compose.ui.text.input.TextFieldValue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class PostStateHolderTest {

    private val topicKey =
        PostDraftKey(POST_SOURCE_ID, PostDraftTargetKind.TOPIC, POST_TOPIC_ID)
    private val channelKey =
        PostDraftKey(POST_SOURCE_ID, PostDraftTargetKind.CHANNEL, POST_CHANNEL_ID)

    @Test
    fun initRestoresSavedDraftTogetherWithQuoteContext() = runTest {
        val draftRepository = FakePostDraftRepository()
        draftRepository.stored[topicKey] = SavedPostDraft(
            key = topicKey,
            draft = PostDraft(content = "saved body", quotePostId = "floor-9"),
            updatedAtEpochMillis = 7L,
        )
        val holder = PostStateHolder(
            postDependencies(
                params = PostViewModelParams(
                    sourceId = POST_SOURCE_ID,
                    topicId = POST_TOPIC_ID,
                    replyPreview = "#9 bob",
                ),
                draftRepository = draftRepository,
            ),
            backgroundScope,
        )

        runCurrent()

        val state = holder.state.value
        assertEquals("#9 bob", state.forumName)
        assertEquals("saved body", state.content.text)
        assertEquals("floor-9", state.postBody.quotePostId)
        assertTrue(state.hasRestoredDraft)
        assertFalse(state.isDraftLoading)
        assertEquals(7L, state.draftUpdatedAtEpochMillis)
    }

    @Test
    fun initWithoutDraftUsesInjectedReplyLabelAndContext() = runTest {
        val draftRepository = FakePostDraftRepository()
        val holder = PostStateHolder(
            postDependencies(
                params = PostViewModelParams(
                    sourceId = POST_SOURCE_ID,
                    channelId = POST_CHANNEL_ID,
                    quotePostId = "floor-1",
                    replyUserId = "user-1",
                ),
                draftRepository = draftRepository,
            ),
            backgroundScope,
        )

        runCurrent()

        val state = holder.state.value
        assertEquals("回复", state.forumName)
        assertEquals("floor-1", state.postBody.quotePostId)
        assertEquals("user-1", state.postBody.replyUserId)
        assertFalse(state.hasRestoredDraft)
        assertFalse(state.isDraftLoading)
    }

    @Test
    fun initPrefersForumNameWhenProvided() = runTest {
        val holder = PostStateHolder(
            postDependencies(
                PostViewModelParams(
                    sourceId = POST_SOURCE_ID,
                    channelId = POST_CHANNEL_ID,
                    forumName = "A岛",
                ),
            ),
            backgroundScope,
        )

        runCurrent()

        assertEquals("A岛", holder.state.value.forumName)
    }

    @Test
    fun draftSaveWaitsForDebounce() = runTest {
        val draftRepository = FakePostDraftRepository()
        val holder = createChannelHolder(draftRepository)
        runCurrent()

        holder.onEvent(Event.UpdateContent(TextFieldValue("hi")))
        runCurrent()
        assertTrue(draftRepository.saves.isEmpty())

        advanceTimeBy(PostStateHolder.DRAFT_SAVE_DEBOUNCE_MILLIS - 1)
        runCurrent()
        assertTrue(draftRepository.saves.isEmpty())

        advanceTimeBy(1)
        runCurrent()
        assertEquals(1, draftRepository.saves.size)
        assertEquals("hi", draftRepository.saves.single().draft.content)
        assertEquals(channelKey, draftRepository.saves.single().key)
    }

    @Test
    fun rapidEditsCoalesceIntoSingleSave() = runTest {
        val draftRepository = FakePostDraftRepository()
        val holder = createChannelHolder(draftRepository)
        runCurrent()

        holder.onEvent(Event.UpdateContent(TextFieldValue("a")))
        runCurrent()
        advanceTimeBy(100)
        holder.onEvent(Event.UpdateContent(TextFieldValue("ab")))
        runCurrent()
        advanceTimeBy(PostStateHolder.DRAFT_SAVE_DEBOUNCE_MILLIS)
        runCurrent()

        assertEquals(1, draftRepository.saves.size)
        assertEquals("ab", draftRepository.saves.single().draft.content)
    }

    @Test
    fun draftSaveFailureWithoutMessageUsesLocalizedFallbackMarker() = runTest {
        val draftRepository = FakePostDraftRepository()
        draftRepository.saveFailure = IllegalStateException()
        val holder = createChannelHolder(draftRepository)
        runCurrent()

        holder.onEvent(Event.UpdateContent(TextFieldValue("hi")))
        runCurrent()
        advanceTimeBy(PostStateHolder.DRAFT_SAVE_DEBOUNCE_MILLIS)
        runCurrent()

        assertEquals(PostError.DraftSaveFailed, holder.state.value.error)
        assertFalse(holder.state.value.isDraftSaving)
    }

    @Test
    fun draftSaveFailureWithMessageKeepsMessage() = runTest {
        val draftRepository = FakePostDraftRepository()
        draftRepository.saveFailure = IllegalStateException("disk full")
        val holder = createChannelHolder(draftRepository)
        runCurrent()

        holder.onEvent(Event.UpdateContent(TextFieldValue("hi")))
        runCurrent()
        advanceTimeBy(PostStateHolder.DRAFT_SAVE_DEBOUNCE_MILLIS)
        runCurrent()

        assertEquals(PostError.Text("disk full"), holder.state.value.error)
    }

    @Test
    fun closeSavesDraftImmediatelyThenNavigatesBack() = runTest {
        val draftRepository = FakePostDraftRepository()
        val holder = createChannelHolder(draftRepository)
        val effects = backgroundScope.collectPostEffects(holder)
        runCurrent()

        holder.onEvent(Event.UpdateContent(TextFieldValue("bye")))
        runCurrent()
        holder.onEvent(Event.Close)
        runCurrent()

        assertEquals(1, draftRepository.saves.size)
        assertEquals("bye", draftRepository.saves.single().draft.content)
        assertEquals(listOf<PostEffect>(PostEffect.NavigateBack), effects)
    }

    @Test
    fun closeStaysOnScreenWhenSavingFails() = runTest {
        val draftRepository = FakePostDraftRepository()
        draftRepository.saveFailure = IllegalStateException("disk full")
        val holder = createChannelHolder(draftRepository)
        val effects = backgroundScope.collectPostEffects(holder)
        runCurrent()

        holder.onEvent(Event.Close)
        runCurrent()

        assertTrue(effects.isEmpty())
        assertEquals(PostError.Text("disk full"), holder.state.value.error)
    }

    @Test
    fun discardCancelsPendingSaveAndEmitsSnackbar() = runTest {
        val draftRepository = FakePostDraftRepository()
        val holder = createChannelHolder(draftRepository)
        val effects = backgroundScope.collectPostEffects(holder)
        runCurrent()

        holder.onEvent(Event.UpdateContent(TextFieldValue("draft")))
        runCurrent()
        holder.onEvent(Event.DiscardDraft)
        runCurrent()

        assertEquals(listOf(channelKey), draftRepository.discards)
        assertEquals("", holder.state.value.content.text)
        assertEquals(listOf<PostEffect>(PostEffect.DraftDiscarded), effects)

        advanceTimeBy(PostStateHolder.DRAFT_SAVE_DEBOUNCE_MILLIS * 2)
        runCurrent()
        assertTrue(draftRepository.saves.isEmpty())
    }

    @Test
    fun submittingAReplyUsesTopicIdAndDiscardsDraftOnSuccess() = runTest {
        val draftRepository = FakePostDraftRepository()
        val postRepository = FakePostRepository()
        val holder = PostStateHolder(
            postDependencies(
                params = PostViewModelParams(
                    sourceId = POST_SOURCE_ID,
                    topicId = POST_TOPIC_ID,
                    quotePostId = "floor-3",
                    replyUserId = "user-3",
                ),
                draftRepository = draftRepository,
                postRepository = postRepository,
            ),
            backgroundScope,
        )
        val effects = backgroundScope.collectPostEffects(holder)
        runCurrent()

        holder.onEvent(Event.UpdateContent(TextFieldValue("hey")))
        runCurrent()
        holder.onEvent(Event.Submit)
        runCurrent()

        assertEquals(1, postRepository.replyCalls.size)
        val call = postRepository.replyCalls.single()
        assertEquals(POST_SOURCE_ID, call.sourceId)
        assertEquals(POST_TOPIC_ID, call.topicId)
        assertEquals("hey", call.draft.content)
        assertEquals("floor-3", call.draft.quotePostId)
        assertEquals("user-3", call.draft.replyUserId)
        assertTrue(postRepository.threadCalls.isEmpty())
        assertEquals(
            listOf(
                PostDraftKey(
                    POST_SOURCE_ID,
                    PostDraftTargetKind.TOPIC,
                    "$POST_TOPIC_ID#quote:floor-3",
                ),
            ),
            draftRepository.discards,
        )
        assertTrue(holder.state.value.isSuccess)
        assertFalse(holder.state.value.isLoading)

        advanceTimeBy(PostStateHolder.SUCCESS_NAVIGATION_DELAY_MILLIS)
        runCurrent()
        assertEquals(listOf<PostEffect>(PostEffect.NavigateBack), effects)
    }

    @Test
    fun submittingAThreadUsesChannelId() = runTest {
        val postRepository = FakePostRepository()
        val holder = PostStateHolder(
            postDependencies(
                params = PostViewModelParams(
                    sourceId = POST_SOURCE_ID,
                    channelId = POST_CHANNEL_ID,
                ),
                postRepository = postRepository,
            ),
            backgroundScope,
        )
        runCurrent()

        holder.onEvent(Event.Submit)
        runCurrent()

        assertEquals(1, postRepository.threadCalls.size)
        assertEquals(POST_CHANNEL_ID, postRepository.threadCalls.single().channelId)
        assertTrue(postRepository.replyCalls.isEmpty())
    }

    @Test
    fun serverMessageKeepsComposerOpenAndDraftSaved() = runTest {
        val draftRepository = FakePostDraftRepository()
        val postRepository = FakePostRepository()
        postRepository.replyResult = PostResult(sourceId = POST_SOURCE_ID, message = "banned")
        val holder = PostStateHolder(
            postDependencies(
                params = PostViewModelParams(sourceId = POST_SOURCE_ID, topicId = POST_TOPIC_ID),
                draftRepository = draftRepository,
                postRepository = postRepository,
            ),
            backgroundScope,
        )
        val effects = backgroundScope.collectPostEffects(holder)
        runCurrent()

        holder.onEvent(Event.Submit)
        runCurrent()

        assertFalse(holder.state.value.isSuccess)
        assertEquals(PostError.Text("banned"), holder.state.value.error)
        assertTrue(draftRepository.discards.isEmpty())
        assertTrue(effects.isEmpty())
    }

    @Test
    fun submitExceptionWithoutMessageClearsErrorSurface() = runTest {
        val postRepository = FakePostRepository()
        postRepository.failure = IllegalStateException()
        val holder = PostStateHolder(
            postDependencies(
                params = PostViewModelParams(sourceId = POST_SOURCE_ID, topicId = POST_TOPIC_ID),
                postRepository = postRepository,
            ),
            backgroundScope,
        )
        runCurrent()

        holder.onEvent(Event.Submit)
        runCurrent()

        assertFalse(holder.state.value.isLoading)
        assertNull(holder.state.value.error)
        assertFalse(holder.state.value.isSuccess)
    }

    @Test
    fun supportsAttachmentsComesFromTheInjectedCapability() = runTest {
        val supported = PostStateHolder(
            postDependencies(
                params = PostViewModelParams(sourceId = POST_SOURCE_ID, topicId = POST_TOPIC_ID),
                capabilities = PostCapabilities { sourceId -> sourceId == POST_SOURCE_ID },
            ),
            backgroundScope,
        )
        runCurrent()
        assertTrue(supported.state.value.supportsAttachments)

        val unsupported = PostStateHolder(
            postDependencies(
                params = PostViewModelParams(sourceId = POST_SOURCE_ID, topicId = POST_TOPIC_ID),
                capabilities = PostCapabilities { false },
            ),
            backgroundScope,
        )
        runCurrent()
        assertFalse(unsupported.state.value.supportsAttachments)
    }

    private fun kotlinx.coroutines.test.TestScope.createChannelHolder(
        draftRepository: FakePostDraftRepository,
    ): PostStateHolder = PostStateHolder(
        postDependencies(
            params = PostViewModelParams(
                sourceId = POST_SOURCE_ID,
                channelId = POST_CHANNEL_ID,
            ),
            draftRepository = draftRepository,
        ),
        backgroundScope,
    )
}
