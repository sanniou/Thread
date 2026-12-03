package ai.saniou.thread.v2.channels

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow

/**
 * The narrow port the Channels page needs. Wiring adapts `SourceRepository`/`Source`
 * to this interface; tests and previews supply fakes. Nothing here mentions Paging,
 * a connector type or a database.
 */
interface ChannelDependenciesV2 {
    suspend fun sources(): List<ChannelSourceV2>

    fun observeChannels(sourceId: String): Flow<List<ChannelItemV2>>

    suspend fun refreshChannels(sourceId: String): Result<Unit>

    suspend fun loadTopics(
        sourceId: String,
        channelId: String,
        cursor: String?,
    ): Result<ChannelTopicPageV2>

    fun openThread(topic: ChannelTopicV2) = Unit

    /**
     * Reads the public forum profile. Whether the action is offered at all is
     * carried by [ChannelSourceV2.supportsForumDetail] (real connector presence),
     * never re-derived here. A successful `null` means the connector exists but
     * knows no detail for [channelId]; the page reports that honestly instead of
     * fabricating a profile.
     */
    suspend fun forumDetail(sourceId: String, channelId: String): Result<ChannelDetailV2?> =
        Result.success(null)

    /** Honest empty port for previews/tests that do not exercise Channels. */
    object Empty : ChannelDependenciesV2 {
        override suspend fun sources(): List<ChannelSourceV2> = emptyList()

        override fun observeChannels(sourceId: String): Flow<List<ChannelItemV2>> = emptyFlow()

        override suspend fun refreshChannels(sourceId: String): Result<Unit> = Result.success(Unit)

        override suspend fun loadTopics(
            sourceId: String,
            channelId: String,
            cursor: String?,
        ): Result<ChannelTopicPageV2> = Result.success(ChannelTopicPageV2(emptyList()))
    }
}