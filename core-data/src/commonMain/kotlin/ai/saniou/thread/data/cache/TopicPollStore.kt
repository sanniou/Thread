package ai.saniou.thread.data.cache

import ai.saniou.thread.db.Database
import ai.saniou.thread.domain.model.forum.Poll
import ai.saniou.thread.domain.model.forum.PollOption
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * 主题投票的本地缓存。
 *
 * `Topic` 行没有投票列（列表和正文用的字段都不包含投票），所以读取到的主题投票在
 * 写缓存时单独存进通用 `KeyValue` 表，键是 `topic-poll:{sourceId}:{topicId}`。没有这
 * 一步，缓存命中的读取会拿到 `hasPoll = true` 但 `Topic.poll = null` 的主题，投票卡
 * 片永远不出现。
 *
 * - 传 `null` 会删除条目：服务端撤掉投票（或主题变成普通帖）后，本地不会留着旧卡片。
 * - 解码失败（旧格式、脏数据）按"没有投票"处理，不抛异常、不影响正文。
 * - 这里只缓存来源给出的真实字段，不做任何补算；百分比由 mapper 按真实票数算好后再存。
 */
class TopicPollStore(private val database: Database) {

    suspend fun save(sourceId: String, topicId: String, poll: Poll?) {
        val key = key(sourceId, topicId)
        if (poll == null) {
            database.keyValueQueries.deleteKeyValue(key)
            return
        }
        database.keyValueQueries.insertKeyValue(key, json.encodeToString(StoredPoll.from(poll)))
    }

    suspend fun get(sourceId: String, topicId: String): Poll? {
        val content = database.keyValueQueries.getKeyValue(key(sourceId, topicId))
            .executeAsOneOrNull()
            ?.content
            ?: return null
        return runCatching { json.decodeFromString<StoredPoll>(content).toDomain() }.getOrNull()
    }

    private fun key(sourceId: String, topicId: String): String = "topic-poll:$sourceId:$topicId"

    private companion object {
        val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    }

    @Serializable
    private data class StoredPoll(
        val id: String,
        val title: String? = null,
        val options: List<StoredOption> = emptyList(),
        val totalVotes: Long = 0,
        val multiSelect: Boolean = false,
        val expired: Boolean = false,
        val votedOptionIds: List<String> = emptyList(),
    ) {
        fun toDomain(): Poll = Poll(
            id = id,
            title = title,
            options = options.map { it.toDomain() },
            totalVotes = totalVotes,
            isMultiSelect = multiSelect,
            isExpired = expired,
            userVotedOptions = votedOptionIds,
        )

        companion object {
            fun from(poll: Poll): StoredPoll = StoredPoll(
                id = poll.id,
                title = poll.title,
                options = poll.options.map { StoredOption.from(it) },
                totalVotes = poll.totalVotes,
                multiSelect = poll.isMultiSelect,
                expired = poll.isExpired,
                votedOptionIds = poll.userVotedOptions,
            )
        }
    }

    @Serializable
    private data class StoredOption(
        val id: String,
        val text: String,
        val votes: Long = 0,
        val percent: Float = 0f,
        val imageUrl: String? = null,
    ) {
        fun toDomain(): PollOption = PollOption(
            id = id,
            text = text,
            votes = votes,
            percent = percent,
            imageUrl = imageUrl,
        )

        companion object {
            fun from(option: PollOption): StoredOption = StoredOption(
                id = option.id,
                text = option.text,
                votes = option.votes,
                percent = option.percent,
                imageUrl = option.imageUrl,
            )
        }
    }
}
