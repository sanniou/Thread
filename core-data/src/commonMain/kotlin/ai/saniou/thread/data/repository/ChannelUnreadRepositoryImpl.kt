package ai.saniou.thread.data.repository

import ai.saniou.corecommon.coroutines.ioDispatcher
import ai.saniou.thread.db.Database
import ai.saniou.thread.domain.model.forum.ChannelUnreadCount
import ai.saniou.thread.domain.repository.ChannelUnreadRepository
import app.cash.sqldelight.coroutines.asFlow
import app.cash.sqldelight.coroutines.mapToList
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/**
 * Per-channel unread totals from the local topic cache.
 *
 * Cost: one `GROUP BY (sourceId, channelId)` scan of `Topic` per cache change — no
 * per-channel topic-list reads and no network. The bound is the cache itself: topics the
 * device never paged in cannot be counted, and a channel without a group row stays absent
 * (no badge) instead of reporting a fabricated zero. Topics whose `channelId` is blank are
 * not a forum, so they contribute to no channel total.
 */
class ChannelUnreadRepositoryImpl(private val db: Database) : ChannelUnreadRepository {

    override fun observeUnreadCounts(): Flow<List<ChannelUnreadCount>> =
        db.topicQueries.countUnreadTopicsByChannel()
            .asFlow()
            .mapToList(ioDispatcher)
            .map { rows ->
                rows.mapNotNull { row ->
                    val channelId = row.channelId.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                    ChannelUnreadCount(
                        sourceId = row.sourceId,
                        channelId = channelId,
                        unread = row.unreadCount.toInt(),
                    )
                }
            }
}
