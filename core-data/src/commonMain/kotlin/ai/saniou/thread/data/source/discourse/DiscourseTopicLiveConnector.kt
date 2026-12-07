package ai.saniou.thread.data.source.discourse

import ai.saniou.thread.data.source.discourse.remote.dto.resolveDiscourseUrl
import ai.saniou.thread.domain.model.forum.LivePoll
import ai.saniou.thread.domain.model.forum.TopicLiveKind
import ai.saniou.thread.domain.model.forum.TopicLiveMessage
import ai.saniou.thread.domain.model.forum.TypingPresence
import ai.saniou.thread.domain.model.forum.TypingUser
import ai.saniou.thread.domain.source.TopicLiveConnector
import io.ktor.client.HttpClient
import io.ktor.client.request.forms.FormDataContent
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.Parameters
import io.ktor.http.isSuccess
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull

/**
 * Discourse MessageBus over plain HTTP long-polling.
 *
 * The protocol is what the official JS client speaks and what CFluxDo runs on desktop
 * (`lib/services/message_bus_service.dart:330-400`):
 *
 * - `POST /message-bus/{clientId}/poll`, form-encoded, one field per subscribed channel whose
 *   value is the last seen message id (`-1` = only new messages), plus `__seq`;
 * - the body is a JSON **array** of `{channel, message_id, data}` frames;
 * - a 200 with an empty array is the normal "nothing happened" answer, and a 429 carries
 *   `Retry-After`.
 *
 * [clientId] is generated once per connector and shared with `presence/update`: the presence
 * plugin keys the typing roster by the same id, so using a second id would make the reader
 * appear twice.
 */
class DiscourseTopicLiveConnector internal constructor(
    private val context: DiscourseConnectorContext,
    val clientId: String = newMessageBusClientId(),
) : TopicLiveConnector {
    override val sourceId: String get() = context.sourceId

    private var sequence: Long = 0

    override suspend fun poll(channels: Map<String, Long>): Result<LivePoll> {
        require(channels.isNotEmpty()) { "MessageBus poll needs at least one channel" }
        val client = context.httpClient ?: return Result.failure(
            UnsupportedOperationException("该站点没有可用的 HTTP 客户端，无法建立实时频道"),
        )
        return try {
            sequence += 1
            val response = client.post(endpoint()) {
                setBody(FormDataContent(parameters(channels)))
                header("X-SILENCE-LOGGER", "true")
                // Long-poll framing: the server then answers with one complete JSON array
                // instead of the chunked stream the browser uses.
                header("Dont-Chunk", "true")
            }
            if (response.status == HttpStatusCode.TooManyRequests) {
                val retryAfter = response.headers[HttpHeaders.RetryAfter]?.toIntOrNull()
                return Result.success(LivePoll(retryAfterSeconds = retryAfter))
            }
            if (!response.status.isSuccess()) {
                val body = runCatching { response.bodyAsText() }.getOrDefault("")
                return Result.failure(
                    ai.saniou.thread.network.HttpStatusException(
                        statusCode = response.status.value,
                        responseBody = body,
                    ),
                )
            }
            val text = response.bodyAsText()
            Result.success(parsePoll(text))
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Result.failure(error)
        }
    }

    override suspend fun presence(topicId: String): Result<TypingPresence> =
        discourseCall { context.api.getPresence(listOf(presenceChannel(topicId))) }.map { states ->
            val state = states[presenceChannel(topicId)]
            TypingPresence(
                users = state?.users.orEmpty().map { user ->
                    TypingUser(
                        id = user.id.toString(),
                        username = user.username,
                        name = user.name?.takeIf(String::isNotBlank),
                        avatarUrl = user.avatarTemplate
                            .takeIf(String::isNotBlank)
                            ?.replace("{size}", "48")
                            ?.resolveDiscourseUrl(context.baseUrl),
                    )
                },
                messageId = state?.messageId ?: state?.lastMessageId ?: -1,
            )
        }

    override suspend fun reportTyping(topicId: String): Result<Unit> =
        discourseCall {
            context.api.updatePresence(
                clientId = clientId,
                presentChannels = listOf(presenceChannel(topicId)),
            )
        }.map { }

    private fun endpoint(): String = "${context.baseUrl.trimEnd('/')}/message-bus/$clientId/poll"

    private fun parameters(channels: Map<String, Long>): Parameters = Parameters.build {
        channels.forEach { (channel, lastId) -> append(channel, lastId.toString()) }
        append("__seq", sequence.toString())
    }

    internal fun parsePoll(text: String): LivePoll {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return LivePoll()
        val root = runCatching { JSON.parseToJsonElement(trimmed) }.getOrNull()
            ?: return LivePoll()
        val array = runCatching { root.jsonArray }.getOrNull() ?: return LivePoll()
        val messages = array.mapNotNull { element ->
            val frame = runCatching { element.jsonObject }.getOrNull() ?: return@mapNotNull null
            val channel = frame["channel"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
            val id = frame["message_id"]?.jsonPrimitive?.longOrNull ?: return@mapNotNull null
            val data = frame["data"] as? JsonObject
            toMessage(channel = channel, messageId = id, data = data)
        }
        return LivePoll(messages = messages)
    }

    private fun toMessage(
        channel: String,
        messageId: Long,
        data: JsonObject?,
    ): TopicLiveMessage {
        if (data == null) return TopicLiveMessage(channel, messageId, TopicLiveKind.Other)
        if (channel.startsWith(PRESENCE_PREFIX)) {
            return TopicLiveMessage(
                channel = channel,
                messageId = messageId,
                kind = TopicLiveKind.Typing,
                entering = data["entering_users"]?.asUsers().orEmpty(),
                leavingUserIds = data["leaving_user_ids"]?.asIds().orEmpty(),
                raw = data.toString(),
            )
        }
        if (channel.endsWith(REACTIONS_SUFFIX)) {
            return TopicLiveMessage(
                channel = channel,
                messageId = messageId,
                kind = TopicLiveKind.Reaction,
                postId = data["post_id"]?.jsonPrimitive?.contentOrNull,
                raw = data.toString(),
            )
        }
        val reloadTopic = data["reload_topic"]?.jsonPrimitive?.booleanOrNull == true
        if (reloadTopic) {
            return TopicLiveMessage(
                channel = channel,
                messageId = messageId,
                kind = TopicLiveKind.ReloadTopic,
                refreshStream = data["refresh_stream"]?.jsonPrimitive?.booleanOrNull == true,
                raw = data.toString(),
            )
        }
        data["notification_level_change"]?.jsonPrimitive?.intOrNull?.let { level ->
            return TopicLiveMessage(
                channel = channel,
                messageId = messageId,
                kind = TopicLiveKind.NotificationLevel,
                notificationLevel = level,
                raw = data.toString(),
            )
        }
        val type = data["type"]?.jsonPrimitive?.contentOrNull
        val postId = data["id"]?.jsonPrimitive?.contentOrNull
        return TopicLiveMessage(
            channel = channel,
            messageId = messageId,
            kind = when (type) {
                "created" -> TopicLiveKind.PostCreated
                null -> TopicLiveKind.Other
                else -> TopicLiveKind.PostChanged
            },
            postId = postId,
            postNumber = data["post_number"]?.jsonPrimitive?.longOrNull,
            raw = data.toString(),
        )
    }

    private fun kotlinx.serialization.json.JsonElement.asUsers(): List<TypingUser> =
        runCatching { jsonArray }.getOrNull().orEmpty().mapNotNull { element ->
            val user = runCatching { element.jsonObject }.getOrNull() ?: return@mapNotNull null
            val id = user["id"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
            val username = user["username"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
            TypingUser(
                id = id,
                username = username,
                name = user["name"]?.jsonPrimitive?.contentOrNull?.takeIf(String::isNotBlank),
                avatarUrl = user["avatar_template"]?.jsonPrimitive?.contentOrNull
                    ?.takeIf(String::isNotBlank)
                    ?.replace("{size}", "48")
                    ?.resolveDiscourseUrl(context.baseUrl),
            )
        }

    private fun kotlinx.serialization.json.JsonElement.asIds(): List<String> =
        runCatching { jsonArray }.getOrNull().orEmpty()
            .mapNotNull { it.jsonPrimitive.contentOrNull }

    companion object {
        /** The presence plugin's reply channel, without the bus' `/presence` prefix. */
        fun presenceChannel(topicId: String): String = "/discourse-presence/reply/$topicId"

        /** The bus channel the presence plugin publishes on. */
        fun presenceBusChannel(topicId: String): String =
            "/presence${presenceChannel(topicId)}"

        /** The topic's own channel (`created`, `revised`, `reload_topic` …). */
        fun topicChannel(topicId: String): String = "/topic/$topicId"

        /** `discourse-reactions` publishes on the topic reactions channel. */
        fun reactionsChannel(topicId: String): String = "/topic/$topicId/reactions"

        private const val PRESENCE_PREFIX = "/presence/"
        private const val REACTIONS_SUFFIX = "/reactions"
        private val JSON = Json { ignoreUnknownKeys = true }

        /** 32 lowercase alphanumerics, exactly what the official client sends. */
        fun newMessageBusClientId(): String {
            val alphabet = "abcdefghijklmnopqrstuvwxyz0123456789"
            return buildString(32) {
                repeat(32) { append(alphabet[kotlin.random.Random.nextInt(alphabet.length)]) }
            }
        }
    }
}
