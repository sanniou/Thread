package ai.saniou.forum.workflow.topichub

import ai.saniou.thread.domain.model.forum.Channel
import ai.saniou.thread.domain.model.forum.TopicHub
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class TopicHubReducerTest {

    private val hub = TopicHub(id = "500", name = "Kotlin 话题", discussCount = 12)

    @Test
    fun loadStartedClearsPreviousError() {
        val next = TopicHubReducer.reduce(
            TopicHubUiState(isLoading = false, errorMessage = "旧错误"),
            TopicHubAction.LoadStarted,
        )

        assertEquals(true, next.isLoading)
        assertNull(next.errorMessage)
    }

    @Test
    fun loadedStoresHubAndName() {
        val next = TopicHubReducer.reduce(
            TopicHubUiState(topicName = "route", isLoading = true),
            TopicHubAction.Loaded(hub),
        )

        assertEquals(hub, next.hub)
        assertEquals("Kotlin 话题", next.topicName)
        assertEquals(false, next.isLoading)
        assertNull(next.errorMessage)
    }

    @Test
    fun blankHubNameKeepsRouteProvidedTopicName() {
        val blank = hub.copy(name = "  ")

        val next = TopicHubReducer.reduce(
            TopicHubUiState(topicName = "route-name"),
            TopicHubAction.Loaded(blank),
        )

        assertEquals("route-name", next.topicName)
    }

    @Test
    fun loadFailedKeepsOldHubAndRaisesMessage() {
        val next = TopicHubReducer.reduce(
            TopicHubUiState(isLoading = true, hub = hub),
            TopicHubAction.LoadFailed("加载失败"),
        )

        assertEquals(hub, next.hub)
        assertEquals("加载失败", next.errorMessage)
        assertEquals(false, next.isLoading)
    }

    @Test
    fun unsupportedLoadFinishesWithoutError() {
        val next = TopicHubReducer.reduce(
            TopicHubUiState(isLoading = true, errorMessage = "旧错误", isSupported = false),
            TopicHubAction.LoadSkippedUnsupported,
        )

        assertEquals(false, next.isLoading)
        assertNull(next.errorMessage)
    }

    @Test
    fun relatedThreadsArePartOfTheLoadedHub() {
        val hubWithThreads = hub.copy(relatedThreads = emptyList())
        val next = TopicHubReducer.reduce(
            TopicHubUiState(),
            TopicHubAction.Loaded(hubWithThreads),
        )

        assertEquals(hubWithThreads.relatedThreads, next.hub?.relatedThreads)
    }
}

internal fun testHubChannel(id: String = "channel-1"): Channel = Channel(
    id = id,
    name = "Channel $id",
    displayName = "Channel $id",
    description = "",
    descriptionText = null,
    groupId = "group-1",
    groupName = "Group",
    sourceName = "tieba",
    sort = null,
    topicCount = null,
    postCount = null,
    autoDelete = null,
    sourceId = "tieba",
)
