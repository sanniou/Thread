package ai.saniou.thread.domain.repository

import ai.saniou.thread.domain.model.forum.ChannelUnreadCount
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

/**
 * Real unread totals per cached forum.
 *
 * The read is one grouped aggregate over the local `Topic` cache, not a per-channel
 * fan-out: a channel the device never cached simply has no row and therefore no count,
 * which is how "no data" stays distinguishable from "zero unread".
 */
interface ChannelUnreadRepository {

    /** Channels that currently hold at least one unread topic; empty means none. */
    fun observeUnreadCounts(): Flow<List<ChannelUnreadCount>>
}

/** A graph without forum read-state storage reports no counts instead of inventing them. */
object NoChannelUnreadRepository : ChannelUnreadRepository {
    override fun observeUnreadCounts(): Flow<List<ChannelUnreadCount>> = flowOf(emptyList())
}
