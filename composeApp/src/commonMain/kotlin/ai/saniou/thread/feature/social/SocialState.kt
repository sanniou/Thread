package ai.saniou.thread.feature.social

import ai.saniou.coreui.components.primitives.ThreadEmptyReason
import ai.saniou.coreui.components.theme.ThreadSource
import ai.saniou.thread.domain.model.social.SocialInteraction
import ai.saniou.thread.domain.model.social.SocialMedia
import ai.saniou.thread.domain.model.social.SocialMediaKind
import ai.saniou.thread.domain.model.social.SocialPost as DomainSocialPost
import ai.saniou.thread.domain.paging.PageAnchor
import ai.saniou.thread.domain.paging.PageToken
import androidx.compose.runtime.Immutable

/**
 * One social post as the surface renders it.
 *
 * [post] is the real domain row (interactions, counts, media, canonical link);
 * everything else is pre-formatted presentation. The page and the reducer never
 * parse markup or read a clock.
 */
@Immutable
data class SocialPost(
    val post: DomainSocialPost,
    val sourceName: String,
    val accent: ThreadSource = ThreadSource.Social,
    val timeLabel: String = "",
    val absoluteTimeLabel: String = "",
    /** Plain-text body for the row excerpt; the detail renders the markup. */
    val bodyText: String = "",
) {
    val id: String get() = post.id
    val sourceId: String get() = post.sourceId
    val authorName: String get() = post.author.displayName
    val authorHandle: String? get() = post.author.handle?.takeIf { it.isNotBlank() }
    val avatarUrl: String? get() = post.author.avatarUrl?.takeIf { it.isNotBlank() }
    val verified: Boolean get() = post.author.verified
    val body: String get() = post.body
    val contentWarning: String? get() = post.contentWarning?.takeIf { it.isNotBlank() }
    val canonicalUrl: String? get() = post.canonicalUrl?.takeIf { it.isNotBlank() }
    val replyToId: String? get() = post.replyToId?.takeIf { it.isNotBlank() }
    val repostOfId: String? get() = post.repostOfId?.takeIf { it.isNotBlank() }
    val media: List<SocialMedia> get() = post.media

    /** One list thumbnail: the first image, or a video's preview still. */
    val thumbnailUrl: String?
        get() = media
            .firstOrNull {
                it.kind == SocialMediaKind.IMAGE || it.kind == SocialMediaKind.VIDEO
            }
            ?.let { it.previewUrl?.takeIf(String::isNotBlank) ?: it.url }

    /** Toggles this app can actually execute, in a stable order. */
    val actions: List<SocialInteraction>
        get() = SocialInteractionOrder.filter {
            it in post.permittedInteractions && it in SocialExecutableInteractions
        }

    fun count(interaction: SocialInteraction): Long = post.interactionCounts[interaction] ?: 0L

    fun active(interaction: SocialInteraction): Boolean = interaction in post.activeInteractions

    /** Reply count is a metric, not an action: the repository has no reply write. */
    val replyCount: Long get() = count(SocialInteraction.REPLY)

    /** A canonical post link is the only real "open original" destination. */
    val canOpenOriginal: Boolean get() = canonicalUrl?.let(::isHttpUrl) == true

    /** Optimistic toggle of an interaction the post permits and the adapter can execute. */
    fun toggled(interaction: SocialInteraction, enabled: Boolean): SocialPost {
        if (active(interaction) == enabled) return this
        val active = if (enabled) {
            post.activeInteractions + interaction
        } else {
            post.activeInteractions - interaction
        }
        val previous = count(interaction)
        val adjusted = if (enabled) previous + 1 else (previous - 1).coerceAtLeast(0)
        return copy(
            post = post.copy(
                activeInteractions = active,
                interactionCounts = post.interactionCounts + (interaction to adjusted),
            ),
        )
    }
}

private fun isHttpUrl(url: String): Boolean =
    url.startsWith("https://", ignoreCase = true) || url.startsWith("http://", ignoreCase = true)

/** Load phases; [Refreshing] with rows renders the rows plus a header spinner. */
enum class SocialLoadPhase { Loading, Refreshing, LoadingMore, Ready }

/**
 * The single immutable state of the social timeline.
 *
 * [items] is the loaded window of the local cache (keyset pages merged by id),
 * [nextToken] is the opaque position of the last loaded row, and [hasMore] is
 * exactly `nextToken != null` — a full page alone is never proof. Every network
 * read is the explicit [SocialEvent.Refresh] / [SocialEvent.LoadMore].
 *
 * Paging is forward-only: there is no previous token, because the cache walks
 * older rows in one stable order. The connector's `max_id` cursor is internal to
 * the repository sync and is not this token.
 */
@Immutable
data class SocialState(
    val sources: List<SocialSource> = emptyList(),
    /** null = every enabled source; a real source id scopes both reads and syncs. */
    val selectedSourceId: String? = null,
    val items: List<SocialPost> = emptyList(),
    val phase: SocialLoadPhase = SocialLoadPhase.Loading,
    /** Opaque keyset position of the next page; null means the walk ended. */
    val nextToken: PageToken? = null,
    /** True only when the repository proved another cached row exists. */
    val hasMore: Boolean = false,
    /** Row count for the current scope, from the separate count query. */
    val totalItems: Long? = null,
    val errorMessage: String? = null,
    /** Refresh failure while cached rows stay visible. */
    val bannerMessage: String? = null,
    val loadMoreError: String? = null,
    val sourceFailures: List<SocialSourceFailure> = emptyList(),
    val failuresDismissed: Boolean = false,
    /** Post kinds the last sync fetched, so the header can state a real sync result. */
    val lastSyncLabel: String? = null,
    /** True when the rows are cached content from a failed sync. */
    val offline: Boolean = false,
    /** `<postId>:<interaction>` of the interactions currently in flight. */
    val pendingInteractions: Set<String> = emptySet(),
    /** Backup of every post with an optimistic interaction, for an exact rollback. */
    val interactionBackup: Map<String, SocialPost> = emptyMap(),
    val notice: String? = null,
) {
    val selectedSource: SocialSource?
        get() = sources.firstOrNull { it.id == selectedSourceId }

    val isInitialLoading: Boolean
        get() = phase == SocialLoadPhase.Loading && items.isEmpty()

    val showsSourceFailures: Boolean
        get() = sourceFailures.isNotEmpty() && !failuresDismissed

    val failedSourceNames: String
        get() = sourceFailures.joinToString("、") { it.sourceName }

    val hasSources: Boolean get() = sources.isNotEmpty()

    fun item(id: String): SocialPost? = items.firstOrNull { it.id == id }

    fun isPending(id: String, interaction: SocialInteraction): Boolean =
        "$id:${interaction.name}" in pendingInteractions

    fun supports(interaction: SocialInteraction): Boolean =
        interaction in SocialExecutableInteractions

    /** C16 reason for the empty pane; null while rows exist or the pane is loading. */
    fun emptyReason(): ThreadEmptyReason? = when {
        items.isNotEmpty() -> null
        isInitialLoading -> null
        errorMessage != null -> ThreadEmptyReason.Error
        sourceFailures.isNotEmpty() -> ThreadEmptyReason.Error
        selectedSourceId != null -> ThreadEmptyReason.FilteredEmpty
        else -> ThreadEmptyReason.NoContent
    }

    fun query(anchor: PageAnchor = PageAnchor.Start): SocialQuery = SocialQuery(
        sourceId = selectedSourceId,
        anchor = anchor,
        limit = SocialPageSize,
    )
}

/** Social timeline events; every mutation flows through [SocialReducer]. */
sealed interface SocialEvent {
    data class SourcesLoaded(
        val sources: List<SocialSource>,
        /** True when the source list changed under the sheet: re-read the scope page. */
        val reloadTimeline: Boolean = false,
    ) : SocialEvent

    /**
     * Re-read the enabled source list after the management sheet changed a source;
     * the resulting [SourcesLoaded] reloads the visible timeline scope.
     */
    data object ReloadSources : SocialEvent

    data class SelectSource(val sourceId: String?) : SocialEvent

    /** Network sync for the active scope, then the first page is replaced. */
    data object Refresh : SocialEvent

    /** Retry after a visible failure: cache read first, then the sync. */
    data object Retry : SocialEvent

    /** Older posts: the local cache page first, one older connector page when exhausted. */
    data object LoadMore : SocialEvent

    data class Loaded(
        val items: List<SocialPost>,
        val nextToken: PageToken? = null,
        val totalItems: Long? = null,
        val append: Boolean = false,
    ) : SocialEvent

    /**
     * A failed page. [staleToken] means the anchor no longer describes the query
     * (the repository rejected it); an append failure then restarts the first
     * page once instead of reusing the token.
     */
    data class LoadFailed(
        val message: String,
        val append: Boolean = false,
        val offline: Boolean = false,
        val staleToken: Boolean = false,
    ) : SocialEvent

    /** Result of the connector sync for the scope; failures keep the cached rows. */
    data class Synced(
        val refreshedSourceIds: Set<String> = emptySet(),
        val failures: List<SocialSourceFailure> = emptyList(),
    ) : SocialEvent

    data class SyncFailed(val message: String, val offline: Boolean = false) : SocialEvent

    /** Toggle a real repository interaction; only [SocialPost.actions] qualify. */
    data class ToggleInteraction(
        val id: String,
        val interaction: SocialInteraction,
    ) : SocialEvent

    data class InteractionSucceeded(val item: SocialPost) : SocialEvent

    data class InteractionFailed(
        val id: String,
        val interaction: SocialInteraction,
        val message: String,
    ) : SocialEvent

    data class OpenItem(val id: String) : SocialEvent
    data class OpenOriginal(val id: String) : SocialEvent
    data class CopyLink(val id: String) : SocialEvent
    data class ShareItem(val id: String) : SocialEvent

    data object DismissNotice : SocialEvent
    data object DismissBanner : SocialEvent
}

/** One-shot side effects executed by [SocialStore]; the reducer stays pure. */
sealed interface SocialEffect {
    data class LoadSources(val reloadTimeline: Boolean) : SocialEffect

    data class Load(val query: SocialQuery, val append: Boolean) : SocialEffect

    /** Connector sync for the scope, then the cache page at [query]'s anchor. */
    data class Sync(
        val query: SocialQuery,
        val older: Boolean,
        val append: Boolean,
    ) : SocialEffect

    data class PersistInteraction(
        val item: SocialPost,
        val interaction: SocialInteraction,
        val enabled: Boolean,
    ) : SocialEffect

    data class OpenItem(val item: SocialPost) : SocialEffect
    data class OpenExternal(val url: String) : SocialEffect
    data class CopyToClipboard(val text: String) : SocialEffect
    data class ShareItem(val title: String, val link: String) : SocialEffect
}

/** Reducer result; effects run after the state is committed. */
@Immutable
data class SocialReduction(
    val state: SocialState,
    val effects: List<SocialEffect> = emptyList(),
)

internal fun SocialState.reduction(vararg effects: SocialEffect): SocialReduction =
    SocialReduction(this, effects.toList())
