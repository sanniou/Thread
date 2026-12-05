package ai.saniou.thread.v2.social

import ai.saniou.coreui.v2.theme.ThreadSourceV2
import ai.saniou.thread.domain.model.social.SocialInteraction
import ai.saniou.thread.domain.paging.PageAnchor
import ai.saniou.thread.domain.paging.PageToken
import androidx.compose.runtime.Immutable

/** Page size of the social timeline; one page is one repository keyset read. */
const val SocialPageSizeV2: Int = 30

/**
 * Interactions the v2 surface may execute through
 * [ai.saniou.thread.domain.repository.SocialRepository.interact].
 *
 * The container's adapter (`SocialConnector.interact`) toggles exactly these
 * three; `REPLY` and `SHARE` are rejected there ("requires a separate
 * system/composer action"), so the UI never offers them as toggles. A post may
 * still *permit* them (`permittedInteractions`): reply becomes a composer action
 * through [supportsReply]/[reply] (a real `POST statuses`), and share opens the
 * canonical post through the host instead of faking a repository write.
 */
val SocialExecutableInteractionsV2: Set<SocialInteraction> = setOf(
    SocialInteraction.LIKE,
    SocialInteraction.REPOST,
    SocialInteraction.BOOKMARK,
)

/** Presentation order of the interaction buttons. */
val SocialInteractionOrderV2: List<SocialInteraction> = listOf(
    SocialInteraction.LIKE,
    SocialInteraction.REPOST,
    SocialInteraction.BOOKMARK,
)

/** One configured social source as the filter bar sees it. */
@Immutable
data class SocialSourceV2(
    val id: String,
    val name: String,
    val accent: ThreadSourceV2 = ThreadSourceV2.Social,
)

/**
 * One configured source as the management sheet sees it: enabled state and the
 * normalized base URL are part of the account, not of the timeline filter.
 */
@Immutable
data class SocialSourceAccountV2(
    val id: String,
    val name: String,
    val baseUrl: String,
    val enabled: Boolean,
)

/**
 * One add/edit submission. A null [id] adds a source; a real id edits it.
 *
 * [accessToken] is required for a new source and optional for an edit, where a
 * blank value means "keep the token already stored on this device".
 */
@Immutable
data class SocialSourceDraftV2(
    val id: String? = null,
    val displayName: String,
    val baseUrl: String,
    val accessToken: String = "",
) {
    val isNew: Boolean get() = id == null
}

/** One source that failed during a refresh, in presentation form. */
@Immutable
data class SocialSourceFailureV2(
    val sourceId: String,
    val sourceName: String,
    val message: String,
)

/**
 * One cache page request. A null [sourceId] means every enabled source.
 *
 * [anchor] is the opaque page position (`Start` for the first page,
 * `After(previous.nextToken)` to append older cached rows); there is no offset
 * to add up. The connector's `max_id`/`min_id` cursor stays inside
 * `SocialRepository.refresh` and never appears here.
 */
@Immutable
data class SocialQueryV2(
    val sourceId: String? = null,
    val anchor: PageAnchor = PageAnchor.Start,
    val limit: Int = SocialPageSizeV2,
)

/**
 * One loaded page of the local social cache.
 *
 * [nextToken] is null when the repository proved there is no further row;
 * [hasMore] is that same proven fact, never a full-page guess. [totalItems] is
 * the separate count query for the same scope.
 */
@Immutable
data class SocialPageDataV2(
    val items: List<SocialPostV2>,
    val nextToken: PageToken? = null,
    val hasMore: Boolean = nextToken != null,
    val totalItems: Long? = null,
)

/** The outcome of one connector refresh for the active scope. */
@Immutable
data class SocialRefreshOutcomeV2(
    val refreshedSourceIds: Set<String> = emptySet(),
    val failures: List<SocialSourceFailureV2> = emptyList(),
) {
    val hasAnySuccess: Boolean get() = refreshedSourceIds.isNotEmpty()
}

/** One connector sync plus the cache page that was read after it. */
@Immutable
data class SocialSyncResultV2(
    val page: SocialPageDataV2,
    val refreshedSourceIds: Set<String> = emptySet(),
    val failures: List<SocialSourceFailureV2> = emptyList(),
)

/** A post with the chain of posts it answers and the replies known for it. */
@Immutable
data class SocialDetailDataV2(
    val post: SocialPostV2,
    /** Oldest-last chain of the post's parents, at most [SocialParentDepthV2] long. */
    val parents: List<SocialPostV2> = emptyList(),
    /**
     * Replies already in the local cache when the detail was read, oldest first.
     *
     * These are real cached rows, never synthesized: an empty list means no cached
     * reply row, and the conversation read refines it with the server's answer.
     */
    val replies: List<SocialPostV2> = emptyList(),
)

/** How many "in reply to" hops the detail view walks. */
const val SocialParentDepthV2: Int = 4

/** How many reply hops the cached conversation walk follows (cycles are guarded by id). */
const val SocialReplyDepthV2: Int = 4

/** Upper bound of reply rows one detail pane reads from the cache. */
const val SocialReplyLimitV2: Int = 60

/**
 * The narrow port the v2 social surface needs. Wiring adapts the real
 * `SocialRepository`; previews and tests supply fakes. Nothing here mentions a
 * connector, a platform, or a Paging source.
 *
 * Reads are bounded keyset pages over the local cache (the repository persists
 * what the connectors return), [refresh] is the only network call, and every
 * interaction goes through the repository so counts come back from the server.
 */
interface SocialDependenciesV2 {
    suspend fun sources(): List<SocialSourceV2>

    /** Every configured source, enabled or not; the management sheet's read. */
    suspend fun sourceAccounts(): List<SocialSourceAccountV2>

    /**
     * Validates, normalizes and persists one add/edit.
     *
     * A blank token on an edit is passed to the repository as `null`, which keeps
     * the stored token; a new source requires a token. Failures are real failures,
     * never an optimistic success.
     */
    suspend fun saveSource(draft: SocialSourceDraftV2): Result<SocialSourceAccountV2>

    /** Enable/disable without touching the stored token. */
    suspend fun setSourceEnabled(id: String, enabled: Boolean): Result<Unit>

    /** Remove the source registration and its stored token. */
    suspend fun removeSource(id: String): Result<Unit>

    /** One cache page; never performs a network request. */
    suspend fun load(query: SocialQueryV2): Result<SocialPageDataV2>

    /**
     * Connector sync for the scope, then the requested cache page.
     *
     * A failing source is reported in [SocialSyncResultV2.failures] and the cached
     * rows still load; only a failing cache read fails the call. For an older
     * sync the caller passes the previous page's `After` anchor, so the re-read
     * continues after the loaded rows instead of restarting at page one.
     */
    suspend fun sync(
        query: SocialQueryV2,
        older: Boolean = false,
    ): Result<SocialSyncResultV2>

    /** Real interaction; the returned post carries the server's counts. */
    suspend fun interact(
        item: SocialPostV2,
        interaction: SocialInteraction,
        enabled: Boolean,
    ): Result<SocialPostV2>

    /** The cached post plus its cached parent chain; null when it is not cached. */
    suspend fun detail(sourceId: String, postId: String): Result<SocialDetailDataV2?>

    /**
     * The post's real conversation: one connector read (`statuses/{id}/context` for
     * ActivityPub), persisted into the social cache by the repository.
     *
     * Returns the descendants the server reported (oldest first, without the post
     * or its ancestors). A source that cannot read conversations fails; it never
     * answers with an empty list that would look like "no replies".
     */
    suspend fun loadConversation(sourceId: String, postId: String): Result<List<SocialPostV2>>

    /**
     * Whether this source's connector can really publish a reply.
     *
     * Only `REPLY`-capable adapters answer true; a read-only source never renders a
     * composer. Resolution is cheap and cached by the wiring (it inspects the
     * connector's declared capabilities, never the network), and a source that is not
     * resolved yet answers false — the pane then simply does not offer the action.
     */
    fun supportsReply(sourceId: String): Boolean = false

    /** Whether this source's platform has content warnings (spoiler text). */
    fun supportsContentWarnings(sourceId: String): Boolean = false

    /**
     * Publishes a real reply to [item] and returns the server's own status.
     *
     * The repository posts through the connector first and persists afterwards, so a
     * failure returns nothing persisted and the caller keeps the draft. The returned
     * post is the server's answer (its id, counts and `replyToId`), never a locally
     * synthesized row.
     */
    suspend fun reply(
        item: SocialPostV2,
        body: String,
        contentWarning: String? = null,
    ): Result<SocialPostV2> = Result.failure(
        UnsupportedOperationException("社交回复未接入"),
    )

    /** Navigation is a host concern; the page only reports the row. */
    fun openItem(item: SocialPostV2) = Unit
    fun openExternal(url: String) = Unit

    fun copyText(text: String) = Unit

    fun share(title: String, link: String) = Unit

    /**
     * Empty graph (previews, hosts that do not wire social): no sources, no rows,
     * and a visible failure instead of a fabricated timeline.
     */
    companion object {
        val Empty: SocialDependenciesV2 = object : SocialDependenciesV2 {
            override suspend fun sources(): List<SocialSourceV2> = emptyList()

            override suspend fun sourceAccounts(): List<SocialSourceAccountV2> = emptyList()

            override suspend fun saveSource(
                draft: SocialSourceDraftV2,
            ): Result<SocialSourceAccountV2> = Result.failure(
                UnsupportedOperationException("社交来源管理未接入"),
            )

            override suspend fun setSourceEnabled(id: String, enabled: Boolean): Result<Unit> =
                Result.failure(UnsupportedOperationException("社交来源管理未接入"))

            override suspend fun removeSource(id: String): Result<Unit> =
                Result.failure(UnsupportedOperationException("社交来源管理未接入"))

            override suspend fun load(query: SocialQueryV2): Result<SocialPageDataV2> =
                Result.success(SocialPageDataV2(items = emptyList()))

            override suspend fun sync(
                query: SocialQueryV2,
                older: Boolean,
            ): Result<SocialSyncResultV2> = Result.failure(
                UnsupportedOperationException("社交时间线未接入"),
            )

            override suspend fun interact(
                item: SocialPostV2,
                interaction: SocialInteraction,
                enabled: Boolean,
            ): Result<SocialPostV2> = Result.failure(
                UnsupportedOperationException("社交互动未接入"),
            )

            override suspend fun detail(
                sourceId: String,
                postId: String,
            ): Result<SocialDetailDataV2?> = Result.failure(
                UnsupportedOperationException("社交动态详情未接入"),
            )

            override suspend fun loadConversation(
                sourceId: String,
                postId: String,
            ): Result<List<SocialPostV2>> = Result.failure(
                UnsupportedOperationException("社交回复未接入"),
            )

            override suspend fun reply(
                item: SocialPostV2,
                body: String,
                contentWarning: String?,
            ): Result<SocialPostV2> = Result.failure(
                UnsupportedOperationException("社交回复未接入"),
            )

            override fun openItem(item: SocialPostV2) = Unit
        }
    }
}

/**
 * Maps a domain post into the row/reading model.
 *
 * Time labels are formatted here so the page renders no clocks and tests are
 * deterministic. Social posts keep the [ThreadSourceV2.Social] identity: the
 * accent table maps forum sources by id, and a social source id (a Mastodon host)
 * has no forum identity of its own.
 */
fun socialPostV2(
    post: ai.saniou.thread.domain.model.social.SocialPost,
    sourceName: String,
    nowMs: Long,
    accent: ThreadSourceV2 = ThreadSourceV2.Social,
): SocialPostV2 = SocialPostV2(
    post = post,
    sourceName = sourceName,
    accent = accent,
    timeLabel = ai.saniou.thread.v2.format.relativeTimeLabelV2(nowMs, post.createdAtEpochMillis),
    absoluteTimeLabel = ai.saniou.thread.v2.format.absoluteDateTimeLabelV2(post.createdAtEpochMillis),
    bodyText = ai.saniou.coreui.v2.content.BodyMarkupV2.toPlainText(post.body),
)
