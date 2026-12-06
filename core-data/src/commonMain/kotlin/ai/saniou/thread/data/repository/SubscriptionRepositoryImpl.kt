package ai.saniou.thread.data.repository

import ai.saniou.corecommon.coroutines.ioDispatcher
import ai.saniou.thread.data.paging.DataPolicy
import ai.saniou.thread.data.source.nmb.SubscriptionRemoteMediator
import ai.saniou.thread.data.source.nmb.remote.NmbXdApi
import ai.saniou.thread.data.source.nmb.remote.dto.nowToEpochMilliseconds
import ai.saniou.thread.data.source.nmb.remote.dto.toDomain
import ai.saniou.thread.db.Database
import ai.saniou.thread.domain.model.forum.Topic
import ai.saniou.thread.domain.paging.threadPagingConfig
import ai.saniou.thread.domain.repository.SubscriptionRepository
import androidx.paging.*
import app.cash.sqldelight.paging3.QueryPagingSource
import app.cash.sqldelight.coroutines.asFlow
import app.cash.sqldelight.coroutines.mapToList
import app.cash.sqldelight.coroutines.mapToOne
import app.cash.sqldelight.coroutines.mapToOneOrNull
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlin.time.Clock
import kotlin.time.ExperimentalTime
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

@OptIn(ExperimentalUuidApi::class)
class SubscriptionRepositoryImpl(
    private val nmbXdApi: NmbXdApi,
    private val db: Database,
) : SubscriptionRepository {

    override suspend fun getActiveSubscriptionKey(): String? {
        return withContext(ioDispatcher) {
            db.keyValueQueries.getKeyValue("active_subscription_key").executeAsOneOrNull()?.content
        }
    }

    override fun observeActiveSubscriptionKey(): Flow<String?> {
        return db.keyValueQueries.getKeyValue("active_subscription_key")
            .asFlow()
            .mapToOneOrNull(ioDispatcher)
            .map { it?.content }
    }

    @OptIn(ExperimentalPagingApi::class)
    override fun getSubscriptionFeed(subscriptionKey: String): Flow<PagingData<Topic>> {
        return Pager(
            config = threadPagingConfig(),
            remoteMediator = SubscriptionRemoteMediator(
                subscriptionKey,
                nmbXdApi,
                db,
                DataPolicy.CACHE_ELSE_NETWORK
            ),
            pagingSourceFactory = {
                QueryPagingSource(
                    countQuery = db.subscriptionQueries.countSubscriptionsBySubscriptionKey(subscriptionKey),
                    transacter = db.subscriptionQueries,
                    context = ioDispatcher,
                    queryProvider = { limit, offset ->
                        db.subscriptionQueries.selectSubscriptionTopic(
                            subscriptionKey = subscriptionKey,
                            limit = limit,
                            offset = offset,
                        )
                    }
                )
            }
        ).flow.map { pagingData ->
            pagingData.map { it.toDomain() }
        }
    }

    @OptIn(ExperimentalTime::class)
    override suspend fun toggleSubscription(
        subscriptionKey: String,
        subscriptionId: String,
        isSubscribed: Boolean,
    ): Result<String> {
        return try {
            val message: String
            if (!isSubscribed) {
                message = nmbXdApi.addFeed(subscriptionKey, subscriptionId.toLong())
                requireFeedAccepted(message, ADD_FEED_SUCCESS)
                db.subscriptionQueries.insertSubscription(
                    subscriptionKey = subscriptionKey,
                    sourceId = "nmb",
                    topicId = subscriptionId,
                    page = 1L,
                    subscriptionTime = Clock.System.now().toEpochMilliseconds(),
                    isLocal = 1L
                )
            } else {
                message = nmbXdApi.delFeed(subscriptionKey, subscriptionId.toLong())
                requireFeedAccepted(message, DEL_FEED_SUCCESS)
                db.subscriptionQueries.deleteSubscription(subscriptionKey, "nmb", subscriptionId)
            }
            Result.success(message)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override fun isSubscribed(subscriptionKey: String, postId: String): Flow<Boolean> {
        return db.subscriptionQueries.isSubscribed(subscriptionKey, "nmb", postId)
            .asFlow()
            .mapToOne(Dispatchers.Default)
    }

    override suspend fun syncLocalSubscriptions(subscriptionKey: String) {
        withContext(ioDispatcher) {
            val localSubscriptions =
                db.subscriptionQueries.getLocalSubscriptions(subscriptionKey).executeAsList()
            localSubscriptions.forEach {
                val body = nmbXdApi.addFeed(subscriptionKey, it.topicId.toLong())
                // 服务端拒绝时（例如 200 + "该串不存在"）不能把本地行标成已同步：
                // 那会让下一次同步跳过它，订阅永远不会被上传。
                if (responseSaysSuccess(body, ADD_FEED_SUCCESS)) {
                    db.subscriptionQueries.updateLocalFlag(subscriptionKey, "nmb", it.topicId)
                }
            }
        }
    }

    /**
     * Pulls the server's subscription list into the local table.
     *
     * NMB's `feed` endpoint is the cloud set; `addFeed`/`delFeed` write it. Pulling
     * only adds rows that are not local yet and never deletes a local-only row: the
     * user's conflict direction here is "union", and a silent delete would be a
     * destructive sync nobody asked for.
     *
     * The loop stops on an empty page, on [maxPages] (a bounded read, not an
     * unbounded crawl) and on a repeated page, because a misbehaving gateway can
     * answer page N+1 with page N forever.
     */
    override suspend fun pullRemoteSubscriptions(
        subscriptionKey: String,
        maxPages: Int,
    ): Result<Int> = withContext(ioDispatcher) {
        runCatching {
            require(subscriptionKey.isNotBlank()) { "订阅 ID 不能为空" }
            var added = 0
            var page = 1L
            var seen = 0
            while (page <= maxPages) {
                val feeds = when (val response = nmbXdApi.feed(subscriptionKey, page)) {
                    is ai.saniou.thread.network.SaniouResult.Success -> response.data
                    is ai.saniou.thread.network.SaniouResult.Error -> throw response.ex
                }
                if (feeds.isEmpty()) break
                var newInPage = 0
                feeds.forEach { feed ->
                    val topicId = feed.id.toString()
                    val existing = db.subscriptionQueries
                        .getSubscription(subscriptionKey, "nmb", topicId)
                        .executeAsOneOrNull()
                    if (existing == null) {
                        db.subscriptionQueries.insertSubscription(
                            subscriptionKey = subscriptionKey,
                            sourceId = "nmb",
                            topicId = topicId,
                            page = 1,
                            subscriptionTime = feed.now.nowToEpochMilliseconds(),
                            isLocal = 0L,
                        )
                        newInPage += 1
                    }
                }
                added += newInPage
                seen += feeds.size
                // A page that is entirely known is the end of the useful range for a
                // newest-first list; keep walking only while it still adds rows.
                if (newInPage == 0 && page > 1) break
                page += 1
            }
            added
        }
    }

    override suspend fun localSubscriptionCount(subscriptionKey: String): Int =
        withContext(ioDispatcher) {
            db.subscriptionQueries.countLocalSubscriptions(subscriptionKey).executeAsOne().toInt()
        }

    override suspend fun hasLocalSubscriptions(subscriptionKey: String): Boolean {
        return withContext(ioDispatcher) {
            db.subscriptionQueries.countLocalSubscriptions(subscriptionKey).executeAsOne() > 0
        }
    }

    @OptIn(ExperimentalTime::class)
    override suspend fun addSubscriptionKey(key: String) {
        withContext(ioDispatcher) {
            db.subscriptionKeyQueries.insertSubscriptionKey(key, Clock.System.now().toEpochMilliseconds())
            setActiveSubscriptionKey(key)
        }
    }

    override fun getSubscriptionKeys(): Flow<List<String>> {
        return db.subscriptionKeyQueries.getAllSubscriptionKeys()
            .asFlow()
            .mapToList(ioDispatcher)
            .map { list -> list.map { it.key } }
    }

    override suspend fun setActiveSubscriptionKey(key: String) {
        withContext(ioDispatcher) {
            db.keyValueQueries.insertKeyValue("active_subscription_key", key)
        }
    }

    override fun generateRandomSubscriptionId(): String {
        return Uuid.random().toString()
    }

    private fun requireFeedAccepted(body: String, expected: String) {
        if (!responseSaysSuccess(body, expected)) {
            throw IllegalStateException(body.trim())
        }
    }

    private companion object {
        const val ADD_FEED_SUCCESS = "订阅大成功→_→"
        const val DEL_FEED_SUCCESS = "取消订阅成功!"
    }
}

/**
 * 订阅接口的返回值可能是 JSON 字符串字面量（带引号），也可能是不带引号的裸文本，
 * 还可能是代理/网关返回的 HTML。只有真正等于预期文案才算成功。
 *
 * 引号只在 body 确实是一个 JSON 字符串字面量时才剥掉：`String` 转换器对
 * 非 JSON 的正文（HTML、裸文本）原样返回，这里也不应该改写它。
 */
internal fun responseSaysSuccess(body: String, expected: String): Boolean {
    val trimmed = body.trim()
    if (trimmed == expected) return true
    if (!trimmed.startsWith('"') || !trimmed.endsWith('"') || trimmed.length < 2) return false
    return runCatching {
        Json.parseToJsonElement(trimmed).jsonPrimitive.contentOrNull
    }.getOrNull() == expected
}
