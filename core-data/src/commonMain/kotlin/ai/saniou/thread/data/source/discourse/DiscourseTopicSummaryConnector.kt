package ai.saniou.thread.data.source.discourse

import ai.saniou.thread.data.source.discourse.remote.dto.DiscourseTopicSummaryDto
import ai.saniou.thread.domain.model.forum.TopicSummary
import ai.saniou.thread.domain.source.TopicSummaryConnector
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * `discourse-ai` topic summaries.
 *
 * The flow is the plugin's own (`CFluxDo/lib/services/discourse/_topics.dart:535-650`):
 *
 * 1. `GET /discourse-ai/summarization/t/{id}` returns the cache when one exists. 404/405 mean
 *    "no cache yet" (older plugin versions expose no GET at all) and become `null`.
 * 2. `POST` with `stream=true` generates. The response may already carry the finished
 *    summary; otherwise the plugin streams the answer on the MessageBus channel
 *    `/discourse-ai/summaries/topic/{id}`, which [live] polls.
 *
 * A site without the plugin fails on the POST with 403/404, which the reader reports as
 * "该站点未启用 AI 摘要" instead of an empty summary. The plugin rate-limits generation, so
 * [cached] never generates and the sheet only calls [generate] on the reader's explicit tap
 * (or on 重新生成).
 */
class DiscourseTopicSummaryConnector internal constructor(
    private val context: DiscourseConnectorContext,
    private val live: DiscourseTopicLiveConnector? = null,
) : TopicSummaryConnector {
    override val sourceId: String get() = context.sourceId

    override suspend fun cached(topicId: String): Result<TopicSummary?> {
        val api = context.chatAi ?: return Result.failure(noAiPlugin())
        return discourseCall { api.getTopicSummary(topicId) }
            .map { envelope -> envelope.summary?.toDomain() }
            .recoverCatching { error ->
                // No cached summary: the reader may still generate one.
                if (error.isNotFound() || error.statusCodeOrNull() == 405) null else throw error
            }
    }

    override suspend fun generate(topicId: String, skipAgeCheck: Boolean): Result<TopicSummary> {
        val api = context.chatAi ?: return Result.failure(noAiPlugin())
        val direct = discourseCall {
            api.createTopicSummary(
                topicId = topicId,
                skipAgeCheck = skipAgeCheck.takeIf { it }?.let { "true" },
            )
        }.mapCatching { envelope ->
            requireNotNull(envelope.summary?.toDomain()) { "服务器没有返回摘要" }
        }
        direct.getOrNull()?.let { return Result.success(it) }
        // A failed POST with 403/404 means the plugin is absent; a stream would never arrive.
        val posted = direct.exceptionOrNull() ?: return Result.failure(
            IllegalStateException("服务器没有返回摘要"),
        )
        if (posted.isPluginUnavailable()) return direct
        return streamSummary(topicId) ?: direct
    }

    /**
     * Reads the plugin's streaming frames for up to [STREAM_TIMEOUT_MILLIS].
     *
     * The channel carries `{ai_topic_summary: {...}, done: bool}` frames; `error=true` is the
     * plugin's own failure frame and becomes a failed result with its message. `null` means no
     * frame arrived and the caller keeps the POST's failure.
     */
    private suspend fun streamSummary(topicId: String): Result<TopicSummary>? {
        val bus = live ?: return null
        val channel = "/discourse-ai/summaries/topic/$topicId"
        var lastId = -1L
        return withTimeoutOrNull<Result<TopicSummary>?>(STREAM_TIMEOUT_MILLIS) {
            while (true) {
                val poll = bus.poll(mapOf(channel to lastId))
                    .getOrElse { return@withTimeoutOrNull null }
                for (message in poll.messages) {
                    if (message.channel != channel) continue
                    lastId = message.messageId
                    val frame = message.raw
                        ?.let { raw -> runCatching { JSON.parseToJsonElement(raw).jsonObject }.getOrNull() }
                        ?: continue
                    if (frame["error"]?.jsonPrimitive?.booleanOrNull == true) {
                        return@withTimeoutOrNull Result.failure(
                            IllegalStateException(
                                frame["message"]?.jsonPrimitive?.contentOrNull ?: "AI 摘要生成失败",
                            ),
                        )
                    }
                    val done = frame["done"]?.jsonPrimitive?.booleanOrNull == true
                    val summary = frame["ai_topic_summary"]?.let { element ->
                        runCatching {
                            JSON.decodeFromJsonElement(DiscourseTopicSummaryDto.serializer(), element)
                                .toDomain(doneOverride = done)
                        }.getOrNull()
                    }
                    if (summary != null && done) return@withTimeoutOrNull Result.success(summary)
                }
            }
            @Suppress("UNREACHABLE_CODE")
            null
        }
    }

    private fun noAiPlugin() = UnsupportedOperationException("该站点未启用 AI 摘要")

    private companion object {
        /** The reference client allows 120 s for one generation. */
        const val STREAM_TIMEOUT_MILLIS = 120_000L
        val JSON = Json { ignoreUnknownKeys = true }
    }
}

internal fun DiscourseTopicSummaryDto.toDomain(doneOverride: Boolean? = null): TopicSummary =
    TopicSummary(
        text = text.orEmpty(),
        algorithm = algorithm?.takeIf(String::isNotBlank),
        outdated = outdated,
        canRegenerate = canRegenerate,
        newPostsSinceSummary = newPostsSinceSummary,
        updatedAt = updatedAt,
        done = (doneOverride ?: done) && !error,
    )

internal fun Throwable.statusCodeOrNull(): Int? =
    (this as? ai.saniou.thread.network.HttpStatusException)?.statusCode
