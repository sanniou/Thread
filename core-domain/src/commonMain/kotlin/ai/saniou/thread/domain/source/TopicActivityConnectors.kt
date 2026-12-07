package ai.saniou.thread.domain.source

import ai.saniou.thread.domain.model.forum.LivePoll
import ai.saniou.thread.domain.model.forum.PostRevision
import ai.saniou.thread.domain.model.forum.TopicSummary
import ai.saniou.thread.domain.model.forum.TypingPresence

/**
 * Post edit history (`discourse` `GET /posts/{id}/revisions/{version}.json`).
 *
 * The list is not paged by the server: one revision response carries its neighbours
 * (`first_revision`/`previous_revision`/`next_revision`/`last_revision`) plus
 * `current_version`/`version_count`, so the sheet can walk the history one request at a time
 * without inventing a version range.
 */
interface PostRevisionConnector : SourceConnector {
    /** Newest revision of [postId] (`revisions/latest.json`). */
    suspend fun latest(postId: String): Result<PostRevision>

    /** One concrete version; [version] is the server's edition number (1 = first post). */
    suspend fun revision(postId: String, version: Int): Result<PostRevision>
}

/**
 * `discourse-ai` topic summarisation (`/discourse-ai/summarization/t/{id}`).
 *
 * The plugin is optional and rate-limited, so the connector exposes the cached read and the
 * generation call separately: opening the sheet must not spend an LLM request when a summary
 * already exists.
 */
interface TopicSummaryConnector : SourceConnector {
    /**
     * The cached summary, or `null` when the site has none yet.
     *
     * A site without the plugin fails (403/404), which the caller reports as
     * "该站点未启用 AI 摘要" rather than as an empty success.
     */
    suspend fun cached(topicId: String): Result<TopicSummary?>

    /**
     * Generate (or regenerate) a summary.
     *
     * [skipAgeCheck] is the plugin's own `skip_age_check=true`, sent only for an explicit
     * 重新生成 so a stale-but-valid cache is not regenerated on every open.
     */
    suspend fun generate(topicId: String, skipAgeCheck: Boolean = false): Result<TopicSummary>
}

/**
 * Discourse MessageBus live channel (`POST /message-bus/{clientId}/poll`).
 *
 * MessageBus is a plain HTTP long-poll, so a desktop client can use it exactly like the web
 * client: there is no platform push service involved. [poll] blocks on the server until a
 * message arrives or the server's own backoff elapses, therefore the caller must run it in a
 * cancellable coroutine (the v2 reader cancels it when the thread page leaves).
 */
interface TopicLiveConnector : SourceConnector {
    /**
     * One long-poll over [channels] (`channel` → last seen message id, `-1` = from now).
     *
     * The returned messages carry their own ids so the caller can advance the cursors. A 429
     * comes back as a successful [LivePoll] with [LivePoll.retryAfterSeconds] set, because a
     * rate limit is a scheduling fact, not a failed read.
     */
    suspend fun poll(channels: Map<String, Long>): Result<LivePoll>

    /** Current typing roster of [topicId] (`GET /presence/get?channels[]=…`). */
    suspend fun presence(topicId: String): Result<TypingPresence>

    /** Tell the presence channel this reader is typing (`POST /presence/update`). */
    suspend fun reportTyping(topicId: String): Result<Unit>
}
