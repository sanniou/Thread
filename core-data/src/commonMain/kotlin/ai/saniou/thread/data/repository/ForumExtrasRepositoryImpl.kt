package ai.saniou.thread.data.repository

import ai.saniou.thread.domain.model.forum.ForumDetail
import ai.saniou.thread.domain.model.forum.TopicHub
import ai.saniou.thread.domain.repository.ForumDetailRepository
import ai.saniou.thread.domain.repository.ReportRepository
import ai.saniou.thread.domain.repository.TopicHubRepository
import ai.saniou.thread.domain.source.ConnectorRegistry
import ai.saniou.thread.domain.source.ReportHandle
import ai.saniou.thread.domain.source.ReportTarget

class ForumDetailRepositoryImpl(
    private val registry: ConnectorRegistry,
) : ForumDetailRepository {
    override suspend fun getForumDetail(sourceId: String, channelId: String): Result<ForumDetail> =
        registry.forumDetail(sourceId)?.getForumDetail(channelId)
            ?: Result.failure(UnsupportedOperationException("Source '$sourceId' does not support forum detail"))
}

class TopicHubRepositoryImpl(
    private val registry: ConnectorRegistry,
) : TopicHubRepository {
    override suspend fun getTopicHub(
        sourceId: String,
        topicId: String,
        topicName: String,
    ): Result<TopicHub> =
        registry.topicHub(sourceId)?.getTopicHub(topicId, topicName)
            ?: Result.failure(UnsupportedOperationException("Source '$sourceId' does not support topic hub"))
}

class ReportRepositoryImpl(
    private val registry: ConnectorRegistry,
) : ReportRepository {
    override suspend fun prepareReport(
        sourceId: String,
        target: ReportTarget,
    ): Result<ReportHandle> =
        registry.report(sourceId)?.prepareReport(target)
            ?: Result.failure(UnsupportedOperationException("Source '$sourceId' does not support report"))
}
