package ai.saniou.thread.domain.repository

import ai.saniou.thread.domain.model.forum.ForumDetail
import ai.saniou.thread.domain.model.forum.TopicHub
import ai.saniou.thread.domain.source.ReportHandle
import ai.saniou.thread.domain.source.ReportTarget

/**
 * Source-aware read-only forum extras. Implementations route through the
 * connector registry so callers never branch on a concrete source id.
 */
interface ForumDetailRepository {
    suspend fun getForumDetail(sourceId: String, channelId: String): Result<ForumDetail>
}

interface TopicHubRepository {
    suspend fun getTopicHub(
        sourceId: String,
        topicId: String,
        topicName: String = "",
    ): Result<TopicHub>
}

interface ReportRepository {
    suspend fun prepareReport(sourceId: String, target: ReportTarget): Result<ReportHandle>
}
