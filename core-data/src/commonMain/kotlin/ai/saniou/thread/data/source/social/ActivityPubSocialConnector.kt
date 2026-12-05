package ai.saniou.thread.data.source.social

import ai.saniou.thread.domain.model.social.CursorDirection
import ai.saniou.thread.domain.model.social.SocialCapabilities
import ai.saniou.thread.domain.model.social.SocialConversation
import ai.saniou.thread.domain.model.social.SocialCursor
import ai.saniou.thread.domain.model.social.SocialIdentity
import ai.saniou.thread.domain.model.social.SocialInteraction
import ai.saniou.thread.domain.model.social.SocialMedia
import ai.saniou.thread.domain.model.social.SocialMediaKind
import ai.saniou.thread.domain.model.social.SocialPost
import ai.saniou.thread.domain.model.social.SocialReplyDraft
import ai.saniou.thread.domain.model.social.SocialTimelinePage
import ai.saniou.thread.domain.source.SocialConnector
import io.ktor.client.HttpClient
import io.ktor.client.request.forms.FormDataContent
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import io.ktor.http.Parameters
import io.ktor.http.isSuccess
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlin.time.Instant

/** Mastodon-compatible ActivityPub REST adapter; the UI only sees the open Social contract. */
class ActivityPubSocialConnector(
    override val sourceId: String,
    baseUrl: String,
    private val accessToken: String,
    private val client: HttpClient,
) : SocialConnector {
    private val baseUrl = baseUrl.trim().trimEnd('/')
    private val json = Json { ignoreUnknownKeys = true; explicitNulls = false }

    /**
     * The account's default visibility, resolved once per connector instance.
     *
     * `POST /api/v1/statuses` without `visibility` uses the server-side default,
     * which on most instances is what the account set in its preferences, but the
     * API contract only guarantees it when `source[privacy]` says so. One guarded
     * read means N replies cost one extra request, not N. A failed read caches
     * "unknown" and the post omits the field so the server decides.
     */
    private val visibilityMutex = Mutex()
    private var defaultVisibility: String? = null
    private var visibilityResolved: Boolean = false

    override val capabilities = SocialCapabilities(
        interactions = setOf(
            SocialInteraction.LIKE,
            SocialInteraction.REPOST,
            SocialInteraction.BOOKMARK,
            SocialInteraction.REPLY,
        ),
        supportsThreads = true,
        supportsContentWarnings = true,
        maxMediaItems = 4,
    )

    init {
        require(sourceId.isNotBlank())
        require(this.baseUrl.startsWith("https://") || this.baseUrl.startsWith("http://"))
        require(accessToken.isNotBlank()) { "ActivityPub home timeline requires an access token" }
    }

    override suspend fun timeline(cursor: SocialCursor?): Result<SocialTimelinePage> = runCatching {
        val response = client.get("$baseUrl/api/v1/timelines/home") {
            authenticated()
            parameter("limit", PAGE_SIZE)
            cursor?.let {
                parameter(if (it.direction == CursorDirection.OLDER) "max_id" else "min_id", it.value)
            }
        }
        check(response.status.isSuccess()) {
            "ActivityPub timeline failed: HTTP ${response.status.value} ${response.bodyAsText().take(240)}"
        }
        val statuses = json.decodeFromString<List<ActivityPubStatusDto>>(response.bodyAsText())
        SocialTimelinePage(
            items = statuses.map { it.toDomain(sourceId) },
            newerCursor = statuses.firstOrNull()?.id?.let { SocialCursor(it, CursorDirection.NEWER) },
            olderCursor = statuses.lastOrNull()?.id?.let { SocialCursor(it, CursorDirection.OLDER) },
        )
    }

    override suspend fun interact(
        postId: String,
        interaction: SocialInteraction,
        enabled: Boolean,
    ): Result<SocialPost> = runCatching {
        require(interaction in capabilities.interactions) {
            "$interaction is not supported by ActivityPub adapter"
        }
        val action = when (interaction) {
            SocialInteraction.LIKE -> if (enabled) "favourite" else "unfavourite"
            SocialInteraction.REPOST -> if (enabled) "reblog" else "unreblog"
            SocialInteraction.BOOKMARK -> if (enabled) "bookmark" else "unbookmark"
            // Reply is a composer action (see [reply]); share has no toggle either.
            SocialInteraction.REPLY, SocialInteraction.SHARE ->
                error("$interaction requires a separate system/composer action")
        }
        val response = client.post("$baseUrl/api/v1/statuses/$postId/$action") { authenticated() }
        check(response.status.isSuccess()) {
            "ActivityPub interaction failed: HTTP ${response.status.value} ${response.bodyAsText().take(240)}"
        }
        json.decodeFromString<ActivityPubStatusDto>(response.bodyAsText()).toDomain(sourceId)
    }

    /**
     * `GET /api/v1/statuses/{id}/context` is the Mastodon-compatible conversation
     * read: the ancestors the post answers plus every descendant the server knows.
     * A non-2xx answer is a real failure, never an empty conversation.
     */
    override suspend fun conversation(postId: String): Result<SocialConversation> = runCatching {
        require(postId.isNotBlank()) { "ActivityPub context requires a post id" }
        val response = client.get("$baseUrl/api/v1/statuses/$postId/context") { authenticated() }
        check(response.status.isSuccess()) {
            "ActivityPub context failed: HTTP ${response.status.value} ${response.bodyAsText().take(240)}"
        }
        val context = json.decodeFromString<ActivityPubContextDto>(response.bodyAsText())
        SocialConversation(
            postId = postId,
            ancestors = context.ancestors.map { it.toDomain(sourceId) },
            descendants = context.descendants.map { it.toDomain(sourceId) },
        )
    }

    /**
     * `POST /api/v1/statuses` is the Mastodon-compatible publish call.
     *
     * The body is form-encoded (`status`, `in_reply_to_id`, `spoiler_text`,
     * `visibility`) because that is what every ActivityPub server accepts; the
     * answer is a full status, parsed with the same DTO as the timeline so the
     * returned post carries real ids, counts and the `in_reply_to_id` edge.
     *
     * A non-2xx answer is a failure that carries the server's own `error` text
     * (Mastodon answers `{"error": "Validation failed: Text can't be blank"}`), so
     * the composer can show the real reason and keep the draft.
     */
    override suspend fun reply(
        postId: String,
        body: String,
        contentWarning: String?,
    ): Result<SocialPost> = runCatching {
        // The same shape every layer agrees on, so "what counts as sendable" cannot
        // drift between the composer, the repository and the adapter.
        val draft = SocialReplyDraft(
            postId = postId,
            body = body,
            contentWarning = contentWarning,
        )
        require(draft.isSendable) { "ActivityPub reply needs a post id and a non-empty body" }
        val visibility = defaultVisibility()
        val form = buildList {
            add("status" to draft.body)
            add("in_reply_to_id" to draft.postId)
            draft.contentWarning?.takeIf(String::isNotBlank)?.let { add("spoiler_text" to it) }
            if (visibility != null) add("visibility" to visibility)
        }
        val response = client.post("$baseUrl/api/v1/statuses") {
            authenticated()
            setBody(FormDataContent(Parameters.build { form.forEach { (key, value) -> append(key, value) } }))
        }
        val text = response.bodyAsText()
        if (!response.status.isSuccess()) {
            error(
                "ActivityPub reply failed: HTTP ${response.status.value} " +
                    (serverErrorText(text) ?: text.take(240)),
            )
        }
        json.decodeFromString<ActivityPubStatusDto>(text).toDomain(sourceId)
    }

    /**
     * `GET /api/v1/accounts/verify_credentials` → `source[privacy]`, read at most
     * once per connector instance. A failed or empty read is cached as "no default"
     * so a broken preferences endpoint never blocks publishing.
     */
    private suspend fun defaultVisibility(): String? {
        if (visibilityResolved) return defaultVisibility
        return visibilityMutex.withLock {
            if (!visibilityResolved) {
                defaultVisibility = runCatching {
                    val response = client.get("$baseUrl/api/v1/accounts/verify_credentials") {
                        authenticated()
                    }
                    if (!response.status.isSuccess()) return@runCatching null
                    json.decodeFromString<ActivityPubCredentialsDto>(response.bodyAsText())
                        .source?.privacy
                        ?.trim()
                        ?.takeIf { it.isNotEmpty() }
                }.getOrNull()
                visibilityResolved = true
            }
            defaultVisibility
        }
    }

    private fun serverErrorText(raw: String): String? = runCatching {
        json.decodeFromString<ActivityPubErrorDto>(raw).error?.takeIf(String::isNotBlank)
    }.getOrNull()

    private fun io.ktor.client.request.HttpRequestBuilder.authenticated() {
        header(HttpHeaders.Authorization, "Bearer $accessToken")
    }

    private companion object {
        const val PAGE_SIZE = 40
    }
}

/** `verify_credentials` answer; only the account's default visibility is read. */
@Serializable
private data class ActivityPubCredentialsDto(
    val source: ActivityPubSourceDto? = null,
)

@Serializable
private data class ActivityPubSourceDto(
    val privacy: String? = null,
)

/** Mastodon error envelope: `{"error": "..."}`. */
@Serializable
private data class ActivityPubErrorDto(
    val error: String? = null,
)

@Serializable
private data class ActivityPubContextDto(
    val ancestors: List<ActivityPubStatusDto> = emptyList(),
    val descendants: List<ActivityPubStatusDto> = emptyList(),
)

@Serializable
private data class ActivityPubStatusDto(
    val id: String,
    @SerialName("created_at") val createdAt: String,
    @SerialName("in_reply_to_id") val inReplyToId: String? = null,
    val uri: String? = null,
    val url: String? = null,
    val content: String = "",
    @SerialName("spoiler_text") val spoilerText: String = "",
    val account: ActivityPubAccountDto,
    @SerialName("media_attachments") val mediaAttachments: List<ActivityPubMediaDto> = emptyList(),
    @SerialName("replies_count") val repliesCount: Long = 0,
    @SerialName("reblogs_count") val reblogsCount: Long = 0,
    @SerialName("favourites_count") val favouritesCount: Long = 0,
    val favourited: Boolean? = null,
    val reblogged: Boolean? = null,
    val bookmarked: Boolean? = null,
    val reblog: ActivityPubStatusDto? = null,
) {
    fun toDomain(sourceId: String): SocialPost {
        val target = reblog ?: this
        val active = buildSet {
            if (target.favourited == true) add(SocialInteraction.LIKE)
            if (target.reblogged == true) add(SocialInteraction.REPOST)
            if (target.bookmarked == true) add(SocialInteraction.BOOKMARK)
        }
        return SocialPost(
            id = id,
            sourceId = sourceId,
            author = SocialIdentity(
                id = target.account.id,
                displayName = target.account.displayName.ifBlank { target.account.username },
                handle = target.account.acct,
                avatarUrl = target.account.avatar,
                verified = target.account.fields.any { it.verifiedAt != null },
            ),
            body = target.content,
            createdAtEpochMillis = Instant.parse(createdAt).toEpochMilliseconds(),
            contentWarning = target.spoilerText.takeIf(String::isNotBlank),
            media = target.mediaAttachments.take(4).map(ActivityPubMediaDto::toDomain),
            interactionCounts = mapOf(
                SocialInteraction.REPLY to target.repliesCount,
                SocialInteraction.REPOST to target.reblogsCount,
                SocialInteraction.LIKE to target.favouritesCount,
            ),
            permittedInteractions = setOf(
                SocialInteraction.REPLY,
                SocialInteraction.REPOST,
                SocialInteraction.LIKE,
                SocialInteraction.BOOKMARK,
                SocialInteraction.SHARE,
            ),
            activeInteractions = active,
            canonicalUrl = url ?: uri ?: target.url ?: target.uri,
            replyToId = target.inReplyToId,
            repostOfId = reblog?.id,
        )
    }
}

@Serializable
private data class ActivityPubAccountDto(
    val id: String,
    val username: String,
    val acct: String? = null,
    @SerialName("display_name") val displayName: String = "",
    val avatar: String? = null,
    val fields: List<ActivityPubFieldDto> = emptyList(),
)

@Serializable
private data class ActivityPubFieldDto(
    @SerialName("verified_at") val verifiedAt: String? = null,
)

@Serializable
private data class ActivityPubMediaDto(
    val id: String,
    val type: String,
    val url: String,
    @SerialName("preview_url") val previewUrl: String? = null,
    val description: String? = null,
) {
    fun toDomain() = SocialMedia(
        id = id,
        kind = when (type.lowercase()) {
            "image" -> SocialMediaKind.IMAGE
            "video", "gifv" -> SocialMediaKind.VIDEO
            "audio" -> SocialMediaKind.AUDIO
            else -> SocialMediaKind.LINK
        },
        url = url,
        previewUrl = previewUrl,
        altText = description,
    )
}
