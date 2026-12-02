package ai.saniou.forum.workflow.topicdetail

import ai.saniou.coreui.state.UiStateWrapper
import ai.saniou.forum.workflow.topicdetail.TopicDetailContract.Event
import ai.saniou.thread.domain.model.bookmark.Bookmark
import ai.saniou.thread.domain.model.forum.Image
import ai.saniou.thread.domain.usecase.bookmark.AddBookmarkUseCase
import ai.saniou.thread.domain.usecase.subscription.GetActiveSubscriptionKeyUseCase
import ai.saniou.thread.domain.usecase.subscription.IsSubscribedUseCase
import ai.saniou.thread.domain.usecase.subscription.ToggleSubscriptionUseCase
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Instant

private const val TOPIC_ENGAGEMENT_NOW = 1_700_000_777_888L

@OptIn(ExperimentalCoroutinesApi::class)
class TopicEngagementStateHolderTest {

    @Test
    fun subscriptionStatusIsObserved() = runTest {
        val subscriptions = FakeSubscriptionRepository().apply {
            isSubscribedFlow.value = true
        }
        val holder = createHolder(subscriptions, store = seededStore())
        runCurrent()

        assertTrue(holder.state.value.isSubscribed)
    }

    @Test
    fun toggleSubscriptionUsesActiveKeyAndCurrentFlag() = runTest {
        val subscriptions = FakeSubscriptionRepository().apply {
            isSubscribedFlow.value = false
        }
        val store = seededStore()
        val effects = collectEffects(store)
        val holder = createHolder(subscriptions, store = store)
        runCurrent()

        holder.onEvent(Event.ToggleSubscription)
        runCurrent()

        assertEquals(
            listOf(Triple("subscription-key", TEST_TOPIC_ID, false)),
            subscriptions.toggleCalls,
        )
        assertFalse(store.state.value.isTogglingSubscription)
        assertEquals(
            listOf(
                TopicDetailEffect.ShowMessage(
                    TopicDetailMessage.SubscriptionToggled("已订阅"),
                ),
            ),
            effects,
        )
    }

    @Test
    fun toggleSubscriptionFailureResetsFlagAndReportsError() = runTest {
        val subscriptions = FakeSubscriptionRepository().apply {
            toggleHandler = { _, _, _ -> Result.failure(IllegalStateException("boom")) }
        }
        val store = seededStore()
        val effects = collectEffects(store)
        val holder = createHolder(subscriptions, store = store)
        runCurrent()

        holder.onEvent(Event.ToggleSubscription)
        runCurrent()

        assertFalse(store.state.value.isTogglingSubscription)
        assertEquals(
            listOf(
                TopicDetailEffect.ShowMessage(
                    TopicDetailMessage.SubscriptionToggleFailed("boom"),
                ),
            ),
            effects,
        )
    }

    @Test
    fun toggleSubscriptionIsGatedWhileInFlight() = runTest {
        val response = CompletableDeferred<Result<String>>()
        val subscriptions = FakeSubscriptionRepository().apply {
            toggleHandler = { _, _, _ -> response.await() }
        }
        val holder = createHolder(subscriptions, store = seededStore())
        runCurrent()

        holder.onEvent(Event.ToggleSubscription)
        runCurrent()
        holder.onEvent(Event.ToggleSubscription)
        runCurrent()

        assertEquals(1, subscriptions.toggleCalls.size)
        assertTrue(holder.state.value.isTogglingSubscription)

        response.complete(Result.success("ok"))
        runCurrent()

        assertFalse(holder.state.value.isTogglingSubscription)
        assertEquals(1, subscriptions.toggleCalls.size)
    }

    @Test
    fun missingActiveKeyReportsMessageWithoutToggling() = runTest {
        val subscriptions = FakeSubscriptionRepository().apply { activeKey = null }
        val store = seededStore()
        val effects = collectEffects(store)
        val holder = createHolder(subscriptions, store = store)
        runCurrent()

        holder.onEvent(Event.ToggleSubscription)
        runCurrent()

        assertTrue(subscriptions.toggleCalls.isEmpty())
        assertFalse(store.state.value.isTogglingSubscription)
        assertEquals(
            listOf(
                TopicDetailEffect.ShowMessage(TopicDetailMessage.SubscriptionKeyMissing),
            ),
            effects,
        )
    }

    @Test
    fun toggleSubscriptionWithoutMetadataIsIgnored() = runTest {
        val subscriptions = FakeSubscriptionRepository()
        val holder = createHolder(subscriptions, store = TopicDetailStore())
        runCurrent()

        holder.onEvent(Event.ToggleSubscription)
        runCurrent()

        assertTrue(subscriptions.toggleCalls.isEmpty())
        assertFalse(holder.state.value.isTogglingSubscription)
    }

    @Test
    fun bookmarkTopicUsesMetadataIdentityAndTitle() = runTest {
        val bookmarks = FakeBookmarkRepository()
        val holder = createHolder(bookmarks = bookmarks, store = seededStore())
        runCurrent()

        holder.onEvent(Event.BookmarkTopic)
        runCurrent()

        val bookmark = bookmarks.added.single() as Bookmark.Quote
        assertEquals("$TEST_SOURCE_ID.Topic.$TEST_TOPIC_ID", bookmark.id)
        assertEquals(TEST_TOPIC_ID, bookmark.sourceId)
        assertEquals("$TEST_SOURCE_ID.Topic", bookmark.sourceType)
        assertEquals("Topic title", bookmark.content)
        assertTrue(bookmark.tags.isEmpty())
        assertEquals(Instant.fromEpochMilliseconds(TOPIC_ENGAGEMENT_NOW), bookmark.createdAt)
    }

    @Test
    fun bookmarkTopicWithoutMetadataShowsMessage() = runTest {
        val bookmarks = FakeBookmarkRepository()
        val store = TopicDetailStore()
        val effects = collectEffects(store)
        val holder = createHolder(bookmarks = bookmarks, store = store)

        holder.onEvent(Event.BookmarkTopic)
        runCurrent()

        assertTrue(bookmarks.added.isEmpty())
        assertEquals(
            listOf(
                TopicDetailEffect.ShowMessage(TopicDetailMessage.BookmarkTopicUnavailable),
            ),
            effects,
        )
    }

    @Test
    fun bookmarkReplyUsesCommentIdentityAndContent() = runTest {
        val bookmarks = FakeBookmarkRepository()
        val holder = createHolder(bookmarks = bookmarks, store = seededStore())

        holder.onEvent(Event.BookmarkReply(testComment("reply-1", content = "hello")))
        runCurrent()

        val bookmark = bookmarks.added.single() as Bookmark.Quote
        assertEquals("$TEST_SOURCE_ID.Comment.reply-1", bookmark.id)
        assertEquals("reply-1", bookmark.sourceId)
        assertEquals("$TEST_SOURCE_ID.Comment", bookmark.sourceType)
        assertEquals("hello", bookmark.content)
        assertTrue(bookmark.tags.isEmpty())
        assertEquals(Instant.fromEpochMilliseconds(TOPIC_ENGAGEMENT_NOW), bookmark.createdAt)
    }

    @Test
    fun bookmarkImageUsesResolvedOriginalUrl() = runTest {
        val bookmarks = FakeBookmarkRepository()
        val resolver = FakeImageUrlResolver()
        val image = Image(
            originalUrl = "https://img.example/1.jpg",
            thumbnailUrl = "https://img.example/1-thumb.jpg",
        )
        val holder = createHolder(
            bookmarks = bookmarks,
            imageResolver = resolver,
            store = seededStore(),
        )

        holder.onEvent(Event.BookmarkImage(image))
        runCurrent()

        assertEquals(listOf(image), resolver.resolved)
        val bookmark = bookmarks.added.single() as Bookmark.Image
        assertEquals("orig:https://img.example/1.jpg", bookmark.url)
        assertEquals(Instant.fromEpochMilliseconds(TOPIC_ENGAGEMENT_NOW), bookmark.createdAt)
        assertEquals(
            "$TEST_SOURCE_ID.Image.${"orig:https://img.example/1.jpg".hashCode()}",
            bookmark.id,
        )
    }

    @Test
    fun copyLinkEmitsClipboardAndConfirmation() = runTest {
        val store = seededStore()
        val effects = collectEffects(store)
        val holder = createHolder(store = store)

        holder.onEvent(Event.CopyLink)
        runCurrent()

        assertEquals(
            listOf(
                TopicDetailEffect.CopyToClipboard("https://tieba.baidu.com/p/$TEST_TOPIC_ID"),
                TopicDetailEffect.ShowMessage(TopicDetailMessage.CopyLinkSucceeded),
            ),
            effects,
        )
    }

    @Test
    fun copyLinkWithoutUrlShowsMessage() = runTest {
        val store = TopicDetailStore(
            TopicDetailUiState(
                topicWrapper = UiStateWrapper.Success(testTopicMetadata(sourceUrl = "")),
            ),
        )
        val effects = collectEffects(store)
        val holder = createHolder(store = store)

        holder.onEvent(Event.CopyLink)
        runCurrent()

        assertEquals(
            listOf(
                TopicDetailEffect.ShowMessage(TopicDetailMessage.CopyLinkUnavailable),
            ),
            effects,
        )
    }

    @Test
    fun copyContentEmitsClipboardAndConfirmation() = runTest {
        val store = seededStore()
        val effects = collectEffects(store)
        val holder = createHolder(store = store)

        holder.onEvent(Event.CopyContent("copied text"))
        runCurrent()

        assertEquals(
            listOf(
                TopicDetailEffect.CopyToClipboard("copied text"),
                TopicDetailEffect.ShowMessage(TopicDetailMessage.CopyContentSucceeded),
            ),
            effects,
        )
    }

    private fun seededStore(
        isSubscribed: Boolean = false,
    ): TopicDetailStore = TopicDetailStore(
        TopicDetailUiState(
            topicWrapper = UiStateWrapper.Success(testTopicMetadata()),
            isSubscribed = isSubscribed,
        ),
    )

    private fun TestScope.createHolder(
        subscriptions: FakeSubscriptionRepository = FakeSubscriptionRepository(),
        bookmarks: FakeBookmarkRepository = FakeBookmarkRepository(),
        imageResolver: FakeImageUrlResolver = FakeImageUrlResolver(),
        store: TopicDetailStore,
    ): TopicEngagementStateHolder {
        val dependencies = TopicEngagementDependencies(
            sourceId = TEST_SOURCE_ID,
            topicId = TEST_TOPIC_ID,
            toggleSubscription = ToggleSubscriptionUseCase(subscriptions),
            addBookmark = AddBookmarkUseCase(bookmarks),
            getActiveSubscriptionKey = GetActiveSubscriptionKeyUseCase(subscriptions),
            isSubscribed = IsSubscribedUseCase(subscriptions),
            imageUrlResolver = imageResolver,
            now = { TOPIC_ENGAGEMENT_NOW },
        )
        return TopicEngagementStateHolder(dependencies, store, backgroundScope)
    }
}