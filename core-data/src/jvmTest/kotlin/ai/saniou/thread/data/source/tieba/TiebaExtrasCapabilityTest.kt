package ai.saniou.thread.data.source.tieba

import ai.saniou.thread.data.repository.ForumDetailRepositoryImpl
import ai.saniou.thread.data.repository.ReportRepositoryImpl
import ai.saniou.thread.data.repository.TopicHubRepositoryImpl
import ai.saniou.thread.domain.model.SourceCapabilities
import ai.saniou.thread.domain.model.forum.Channel
import ai.saniou.thread.domain.model.forum.ForumDetail
import ai.saniou.thread.domain.model.forum.Topic
import ai.saniou.thread.domain.model.forum.TopicHub
import ai.saniou.thread.domain.model.user.LoginStrategy
import ai.saniou.thread.domain.repository.Source
import ai.saniou.thread.domain.source.DefaultConnectorRegistry
import ai.saniou.thread.domain.source.ForumDetailConnector
import ai.saniou.thread.domain.source.ReportConnector
import ai.saniou.thread.domain.source.ReportHandle
import ai.saniou.thread.domain.source.ReportTarget
import ai.saniou.thread.domain.source.SourceConformance
import ai.saniou.thread.domain.source.TopicHubConnector
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Capability gating for the new non-admin extras: a source may only advertise
 * forum detail / topic hub / report when the connector is registered, and
 * repositories must fail (not silently succeed) for sources without it.
 */
class TiebaExtrasCapabilityTest {

    private val extrasSource = FakeExtrasSource(
        SourceCapabilities(
            supportsForumDetail = true,
            supportsTopicHub = true,
            supportsReport = true,
        ),
    )

    @Test
    fun conformanceRejectsAdvertisedCapabilitiesWithoutConnectors() {
        val report = SourceConformance.inspect(extrasSource)

        assertFalse(report.isValid)
        assertTrue(report.violations.any { it.contains("forum detail") })
        assertTrue(report.violations.any { it.contains("topic hub") })
        assertTrue(report.violations.any { it.contains("report") })
    }

    @Test
    fun conformanceAcceptsRegisteredConnectors() {
        val report = SourceConformance.inspect(
            source = extrasSource,
            forumDetail = FakeForumDetailConnector,
            topicHub = FakeTopicHubConnector,
            report = FakeReportConnector,
        )

        assertTrue(report.isValid, report.violations.joinToString("; "))
    }

    @Test
    fun conformanceRejectsConnectorWithoutCapability() {
        val quiet = FakeExtrasSource(SourceCapabilities())
        val report = SourceConformance.inspect(quiet, forumDetail = FakeForumDetailConnector)

        assertFalse(report.isValid)
        assertTrue(report.violations.any { it.contains("forum detail connector is registered but not advertised") })
    }

    @Test
    fun repositoriesFailWithoutConnectorAndRouteWhenRegistered() = runBlocking {
        val empty = DefaultConnectorRegistry(sources = emptySet())
        assertFailsWith<UnsupportedOperationException> {
            ForumDetailRepositoryImpl(empty).getForumDetail("tieba", "42").getOrThrow()
        }
        assertFailsWith<UnsupportedOperationException> {
            TopicHubRepositoryImpl(empty).getTopicHub("tieba", "500").getOrThrow()
        }
        assertFailsWith<UnsupportedOperationException> {
            ReportRepositoryImpl(empty).prepareReport(
                "tieba",
                ReportTarget(topicId = "100", postId = "101"),
            ).getOrThrow()
        }

        val registry = DefaultConnectorRegistry(
            sources = setOf(extrasSource),
            forumDetailConnectors = setOf(FakeForumDetailConnector),
            topicHubConnectors = setOf(FakeTopicHubConnector),
            reportConnectors = setOf(FakeReportConnector),
        )
        assertEquals(
            "42",
            ForumDetailRepositoryImpl(registry).getForumDetail("extras", "42").getOrThrow().channelId,
        )
        assertEquals(
            "topic-500",
            TopicHubRepositoryImpl(registry).getTopicHub("extras", "500").getOrThrow().id,
        )
        assertEquals(
            "https://tieba.baidu.com/mo/q/report",
            ReportRepositoryImpl(registry).prepareReport(
                "extras",
                ReportTarget(topicId = "100", postId = "101"),
            ).getOrThrow().url,
        )
    }
}

private class FakeExtrasSource(
    override val capabilities: SourceCapabilities,
) : Source {
    override val id: String = "extras"
    override val name: String = "Extras"
    override val isInitialized: Flow<Boolean> = flowOf(true)
    override val loginStrategy: LoginStrategy = LoginStrategy.Api("Login")
    override fun observeChannels(): Flow<List<Channel>> = flowOf(emptyList())
    override suspend fun fetchChannels(): Result<Unit> = Result.success(Unit)
    override suspend fun getTopicDetail(threadId: String, page: Int): Result<Topic> =
        Result.failure(UnsupportedOperationException())
    override fun getChannel(channelId: String): Flow<Channel?> = flowOf(null)
}

private object FakeForumDetailConnector : ForumDetailConnector {
    override val sourceId: String = "extras"
    override suspend fun getForumDetail(channelId: String): Result<ForumDetail> =
        Result.success(ForumDetail(channelId = channelId, forumName = "测试吧"))
}

private object FakeTopicHubConnector : TopicHubConnector {
    override val sourceId: String = "extras"
    override suspend fun getTopicHub(topicId: String, topicName: String): Result<TopicHub> =
        Result.success(TopicHub(id = "topic-$topicId", name = topicName))
}

private object FakeReportConnector : ReportConnector {
    override val sourceId: String = "extras"
    override suspend fun prepareReport(target: ReportTarget): Result<ReportHandle> =
        Result.success(ReportHandle(url = "https://tieba.baidu.com/mo/q/report"))
}
