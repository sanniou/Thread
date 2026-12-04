package ai.saniou.thread.v2.social

import ai.saniou.coreui.v2.primitives.ThreadEmptyReasonV2
import ai.saniou.coreui.v2.theme.ThreadSourceV2
import ai.saniou.thread.domain.model.social.SocialInteraction
import ai.saniou.thread.domain.model.social.SocialMedia
import ai.saniou.thread.domain.model.social.SocialMediaKind
import ai.saniou.thread.domain.model.social.SocialPost
import ai.saniou.thread.domain.paging.PageAnchor
import ai.saniou.thread.domain.paging.PageToken
import androidx.compose.runtime.Immutable

/**
 * One social post as the v2 surface renders it.
 *
 * [post] is the real domain row (interactions, counts, media, canonical link);
 * everything else is pre-formatted presentation. The page and the reducer never
 * parse markup or read a clock.
 */
@Immutable
data class SocialPostV2(
    val post: SocialPost,
    val sourceName: String,
    val accent: ThreadSourceV2 = ThreadSourceV2.Social,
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
        get() = SocialInteractionOrderV2.filter {
            it in post.permittedInteractions && it in SocialExecutableInteractionsV2
        }

    fun count(interaction: SocialInteraction): Long = post.interactionCounts[interaction] ?: 0L

    fun active(interaction: SocialInteraction): Boolean = interaction in post.activeInteractions

    /** Reply count is a metric, not an action: the repository has no reply write. */
    val replyCount: Long get() = count(SocialInteraction.REPLY)

    /** A canonical post link is the only real "open original" destination. */
    val canOpenOriginal: Boolean get() = canonicalUrl?.let(::isHttpUrl) == true

    /** Optimistic toggle of an interaction the post permits and the adapter can execute. */
    fun toggled(interaction: SocialInteraction, enabled: Boolean): SocialPostV2 {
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
enum class SocialLoadPhaseV2 { Loading, Refreshing, LoadingMore, Ready }

/**
 * The single immutable state of the v2 social timeline.
 *
 * [items] is the loaded window of the local cache (keyset pages merged by id),
 * [nextToken] is the opaque position of the last loaded row, and [hasMore] is
 * exactly `nextToken != null` — a full page alone is never proof. Every network
 * read is the explicit [SocialEventV2.Refresh] / [SocialEventV2.LoadMore].
 *
 * Paging is forward-only: there is no previous token, because the cache walks
 * older rows in one stable order. The connector's `max_id` cursor is internal to
 * the repository sync and is not this token.
 */
@Immutable
data class SocialStateV2(
    val sources: List<SocialSourceV2> = emptyList(),
    /** null = every enabled source; a real source id scopes both reads and syncs. */
    val selectedSourceId: String? = null,
    val items: List<SocialPostV2> = emptyList(),
    val phase: SocialLoadPhaseV2 = SocialLoadPhaseV2.Loading,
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
    val sourceFailures: List<SocialSourceFailureV2> = emptyList(),
    val failuresDismissed: Boolean = false,
    /** Post kinds the last sync fetched, so the header can state a real sync result. */
    val lastSyncLabel: String? = null,
    /** True when the rows are cached content from a failed sync. */
    val offline: Boolean = false,
    /** `<postId>:<interaction>` of the interactions currently in flight. */
    val pendingInteractions: Set<String> = emptySet(),
    /** Backup of every post with an optimistic interaction, for an exact rollback. */
    val interactionBackup: Map<String, SocialPostV2> = emptyMap(),
    val notice: String? = null,
) {
    val selectedSource: SocialSourceV2?
        get() = sources.firstOrNull { it.id == selectedSourceId }

    val isInitialLoading: Boolean
        get() = phase == SocialLoadPhaseV2.Loading && items.isEmpty()

    val showsSourceFailures: Boolean
        get() = sourceFailures.isNotEmpty() && !failuresDismissed

    val failedSourceNames: String
        get() = sourceFailures.joinToString("、") { it.sourceName }

    val hasSources: Boolean get() = sources.isNotEmpty()

    fun item(id: String): SocialPostV2? = items.firstOrNull { it.id == id }

    fun isPending(id: String, interaction: SocialInteraction): Boolean =
        "$id:${interaction.name}" in pendingInteractions

    fun supports(interaction: SocialInteraction): Boolean =
        interaction in SocialExecutableInteractionsV2

    /** C16 reason for the empty pane; null while rows exist or the pane is loading. */
    fun emptyReason(): ThreadEmptyReasonV2? = when {
        items.isNotEmpty() -> null
        isInitialLoading -> null
        errorMessage != null -> ThreadEmptyReasonV2.Error
        sourceFailures.isNotEmpty() -> ThreadEmptyReasonV2.Error
        selectedSourceId != null -> ThreadEmptyReasonV2.FilteredEmpty
        else -> ThreadEmptyReasonV2.NoContent
    }

    fun query(anchor: PageAnchor = PageAnchor.Start): SocialQueryV2 = SocialQueryV2(
        sourceId = selectedSourceId,
        anchor = anchor,
        limit = SocialPageSizeV2,
    )
}

/** Social timeline events; every mutation flows through [SocialReducerV2]. */
sealed interface SocialEventV2 {
    data class SourcesLoaded(
        val sources: List<SocialSourceV2>,
        /** True when the source list changed under the sheet: re-read the scope page. */
        val reloadTimeline: Boolean = false,
    ) : SocialEventV2

    /**
     * Re-read the enabled source list after the management sheet changed a source;
     * the resulting [SourcesLoaded] reloads the visible timeline scope.
     */
    data object ReloadSources : SocialEventV2

    data class SelectSource(val sourceId: String?) : SocialEventV2

    /** Network sync for the active scope, then the first page is replaced. */
    data object Refresh : SocialEventV2

    /** Retry after a visible failure: cache read first, then the sync. */
    data object Retry : SocialEventV2

    /** Older posts: the local cache page first, one older connector page when exhausted. */
    data object LoadMore : SocialEventV2

    data class Loaded(
        val items: List<SocialPostV2>,
        val nextToken: PageToken? = null,
        val totalItems: Long? = null,
        val append: Boolean = false,
    ) : SocialEventV2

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
    ) : SocialEventV2

    /** Result of the connector sync for the scope; failures keep the cached rows. */
    data class Synced(
        val refreshedSourceIds: Set<String> = emptySet(),
        val failures: List<SocialSourceFailureV2> = emptyList(),
    ) : SocialEventV2

    data class SyncFailed(val message: String, val offline: Boolean = false) : SocialEventV2

    /** Toggle a real repository interaction; only [SocialPostV2.actions] qualify. */
    data class ToggleInteraction(
        val id: String,
        val interaction: SocialInteraction,
    ) : SocialEventV2

    data class InteractionSucceeded(val item: SocialPostV2) : SocialEventV2

    data class InteractionFailed(
        val id: String,
        val interaction: SocialInteraction,
        val message: String,
    ) : SocialEventV2

    data class OpenItem(val id: String) : SocialEventV2
    data class OpenOriginal(val id: String) : SocialEventV2
    data class CopyLink(val id: String) : SocialEventV2
    data class ShareItem(val id: String) : SocialEventV2

    data object DismissNotice : SocialEventV2
    data object DismissBanner : SocialEventV2
}

/** One-shot side effects executed by [SocialStoreV2]; the reducer stays pure. */
sealed interface SocialEffectV2 {
    data class LoadSources(val reloadTimeline: Boolean) : SocialEffectV2

    data class Load(val query: SocialQueryV2, val append: Boolean) : SocialEffectV2

    /** Connector sync for the scope, then the cache page at [query]'s anchor. */
    data class Sync(
        val query: SocialQueryV2,
        val older: Boolean,
        val append: Boolean,
    ) : SocialEffectV2

    data class PersistInteraction(
        val item: SocialPostV2,
        val interaction: SocialInteraction,
        val enabled: Boolean,
    ) : SocialEffectV2

    data class OpenItem(val item: SocialPostV2) : SocialEffectV2
    data class OpenExternal(val url: String) : SocialEffectV2
    data class CopyToClipboard(val text: String) : SocialEffectV2
    data class ShareItem(val title: String, val link: String) : SocialEffectV2
}

/** Reducer result; effects run after the state is committed. */
@Immutable
data class SocialReductionV2(
    val state: SocialStateV2,
    val effects: List<SocialEffectV2> = emptyList(),
)

internal fun SocialStateV2.reduction(vararg effects: SocialEffectV2): SocialReductionV2 =
    SocialReductionV2(this, effects.toList())
