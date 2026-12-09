package ai.saniou.thread.feature.social

import ai.saniou.thread.domain.model.social.SocialInteraction
import androidx.compose.runtime.Immutable

/** Detail load phases; [Missing] means the repository has no cached copy of the post. */
enum class SocialDetailPhase { Loading, Ready, Missing }

/**
 * Replies load phases. [Failed] keeps whatever cached replies are shown and adds a
 * retry; it never pretends the conversation is empty.
 */
enum class SocialRepliesPhase { Loading, Ready, Failed }

/**
 * The single immutable state of the social post detail (`social/{source}/{id}`).
 *
 * [link] is the canonical URL a deep link/entry carried, so "打开原帖" is offered
 * even when the post itself is not in the local cache. Every action offered here
 * is a real one: like/repost/bookmark go through the repository, open/copy/share
 * use the post's own canonical URL.
 */
@Immutable
data class SocialDetailState(
    val sourceId: String,
    val postId: String,
    val link: String? = null,
    val phase: SocialDetailPhase = SocialDetailPhase.Loading,
    val post: SocialPostV2? = null,
    /** Cached posts this one answers, nearest parent first. */
    val parents: List<SocialPostV2> = emptyList(),
    /** Replies the server/cache returned for this post, oldest first. */
    val replies: List<SocialPostV2> = emptyList(),
    val repliesPhase: SocialRepliesPhase = SocialRepliesPhase.Loading,
    val repliesError: String? = null,
    val errorMessage: String? = null,
    val pendingInteractions: Set<String> = emptySet(),
    val interactionBackup: SocialPostV2? = null,
    val notice: String? = null,
    /** True when this source can really publish a reply (connector capability). */
    val replySupported: Boolean = false,
    /** True when this source's platform has content warnings (spoiler text). */
    val contentWarningsSupported: Boolean = false,
    val composer: SocialReplyComposer = SocialReplyComposer(),
    val replyToast: SocialReplyToast? = null,
    /** Sequence behind [replyToast.id]; kept so two successes never share an id. */
    val replyToastSequence: Long = 0L,
) {
    val isPending: Boolean get() = pendingInteractions.isNotEmpty()

    val isLoadingReplies: Boolean get() = repliesPhase == SocialRepliesPhase.Loading

    /**
     * True when the settled reply list is shorter than the server's own count.
     *
     * Only meaningful once the read finished: while loading, "not all of them yet"
     * is not the same claim as "the pane cannot show the rest".
     */
    val repliesAreTruncated: Boolean
        get() = repliesPhase == SocialRepliesPhase.Ready &&
            post != null &&
            replies.size.toLong() < post.replyCount

    /** How many server replies are not in this pane; 0 when the list is complete. */
    val missingReplyCount: Long
        get() = post?.let { (it.replyCount - replies.size).coerceAtLeast(0) } ?: 0L

    /** True when the section has no rows and no error to show. */
    val repliesAreEmpty: Boolean
        get() = replies.isEmpty() && repliesPhase == SocialRepliesPhase.Ready && repliesError == null

    fun isPending(interaction: SocialInteraction): Boolean =
        "${postId}:${interaction.name}" in pendingInteractions

    /** The post's own link, or the link the entry carried when nothing is cached. */
    val canonicalUrl: String?
        get() = post?.canonicalUrl ?: link?.takeIf(::isHttpLink)

    val canOpenOriginal: Boolean get() = canonicalUrl != null

    fun supports(interaction: SocialInteraction): Boolean =
        post?.let { interaction in it.actions } == true

    private fun isHttpLink(url: String): Boolean =
        url.startsWith("https://", ignoreCase = true) || url.startsWith("http://", ignoreCase = true)
}

/** Social detail events; every mutation flows through [SocialDetailReducer]. */
sealed interface SocialDetailEvent {
    data object Retry : SocialDetailEvent
    data class Loaded(val detail: SocialDetailData) : SocialDetailEvent
    data object Missing : SocialDetailEvent
    data class LoadFailed(val message: String) : SocialDetailEvent

    /** Server/cache conversation answer for the current post. */
    data class RepliesLoaded(val replies: List<SocialPostV2>) : SocialDetailEvent

    data class RepliesFailed(val message: String) : SocialDetailEvent
    data object RetryReplies : SocialDetailEvent

    data class ToggleInteraction(val interaction: SocialInteraction) : SocialDetailEvent
    data class InteractionSucceeded(val item: SocialPostV2) : SocialDetailEvent
    data class InteractionFailed(
        val interaction: SocialInteraction,
        val message: String,
    ) : SocialDetailEvent

    /** Opens a cached parent post in the same reading pane. */
    data class OpenParent(val id: String) : SocialDetailEvent

    /** Opens one reply row as its own social post route. */
    data class OpenReply(val id: String) : SocialDetailEvent

    data object OpenOriginal : SocialDetailEvent
    data object CopyLink : SocialDetailEvent
    data object Share : SocialDetailEvent
    data object DismissNotice : SocialDetailEvent

    /**
     * What this source can really do, resolved by the store from the repository's
     * connector capabilities. Without it the pane never offers a reply action.
     */
    data class ReplySupportResolved(
        val replySupported: Boolean,
        val contentWarningsSupported: Boolean,
    ) : SocialDetailEvent

    /** Opens the composer for [targetId] (the post itself or one of its replies). */
    data class ComposeReply(
        val targetId: String,
        val targetAuthor: String? = null,
    ) : SocialDetailEvent

    data object CloseReply : SocialDetailEvent
    data class ReplyBodyChanged(val body: String) : SocialDetailEvent
    data class ReplyContentWarningChanged(val text: String) : SocialDetailEvent

    /** Submit the current draft; ignored while empty, over-limit or in flight. */
    data object SubmitReply : SocialDetailEvent

    /** The server returned the published status; it is appended, never faked. */
    data class ReplySucceeded(val item: SocialPostV2) : SocialDetailEvent

    /** Publish failed; the draft and the server's message stay on screen. */
    data class ReplyFailed(val message: String) : SocialDetailEvent
}

/** Effects executed by [SocialDetailStore]. */
sealed interface SocialDetailEffect {
    data class Load(val sourceId: String, val postId: String) : SocialDetailEffect

    /** Real conversation read; the repository persists what the connector returns. */
    data class LoadReplies(val sourceId: String, val postId: String) : SocialDetailEffect

    data class PersistInteraction(
        val item: SocialPostV2,
        val interaction: SocialInteraction,
        val enabled: Boolean,
    ) : SocialDetailEffect

    data class OpenItem(val item: SocialPostV2) : SocialDetailEffect
    data class OpenExternal(val url: String) : SocialDetailEffect
    data class CopyToClipboard(val text: String) : SocialDetailEffect
    data class ShareItem(val title: String, val link: String) : SocialDetailEffect

    /** One real publish: the repository posts it and persists the returned status. */
    data class SendReply(
        val target: SocialPostV2,
        val body: String,
        val contentWarning: String?,
    ) : SocialDetailEffect
}

/** Reducer result; effects run after the state is committed. */
@Immutable
data class SocialDetailReduction(
    val state: SocialDetailState,
    val effects: List<SocialDetailEffect> = emptyList(),
)

/**
 * Pure detail reducer. Interactions are optimistic with an exact rollback: the
 * pre-toggle post is kept in [SocialDetailState.interactionBackup] until the
 * repository answers.
 *
 * Replies have their own phase because the conversation read is a separate, real
 * network call: a detail render never blocks on it, a failure keeps cached rows,
 * and [SocialDetailEvent.RetryReplies] is the only way it is retried.
 */
object SocialDetailReducer {

    fun reduce(state: SocialDetailState, event: SocialDetailEvent): SocialDetailReduction =
        when (event) {
            SocialDetailEvent.Retry -> state.copy(
                phase = SocialDetailPhase.Loading,
                repliesPhase = SocialRepliesPhase.Loading,
                repliesError = null,
                errorMessage = null,
                notice = null,
            ).reduction(SocialDetailEffect.Load(state.sourceId, state.postId))

            is SocialDetailEvent.Loaded -> onLoaded(state, event.detail)

            SocialDetailEvent.Missing -> state.copy(
                phase = SocialDetailPhase.Missing,
                post = null,
                parents = emptyList(),
                replies = emptyList(),
                repliesPhase = SocialRepliesPhase.Ready,
                repliesError = null,
                errorMessage = null,
            ).reduction()

            is SocialDetailEvent.LoadFailed -> state.copy(
                phase = SocialDetailPhase.Missing,
                errorMessage = event.message,
                repliesPhase = SocialRepliesPhase.Ready,
                repliesError = null,
            ).reduction()

            is SocialDetailEvent.RepliesLoaded -> state.copy(
                replies = repliesWithoutDuplicates(
                    replies = event.replies,
                    postId = state.postId,
                    parents = state.parents,
                ),
                repliesPhase = SocialRepliesPhase.Ready,
                repliesError = null,
            ).reduction()

            is SocialDetailEvent.RepliesFailed -> state.copy(
                repliesPhase = SocialRepliesPhase.Failed,
                repliesError = event.message.ifBlank { "回复加载失败" },
            ).reduction()

            SocialDetailEvent.RetryReplies -> state.copy(
                repliesPhase = SocialRepliesPhase.Loading,
                repliesError = null,
            ).reduction(SocialDetailEffect.LoadReplies(state.sourceId, state.postId))

            is SocialDetailEvent.ToggleInteraction -> onToggle(state, event.interaction)
            is SocialDetailEvent.InteractionSucceeded -> state.copy(
                post = event.item,
                pendingInteractions = emptySet(),
                interactionBackup = null,
            ).reduction()

            is SocialDetailEvent.InteractionFailed -> state.copy(
                post = state.interactionBackup ?: state.post,
                pendingInteractions = state.pendingInteractions -
                    "${state.postId}:${event.interaction.name}",
                interactionBackup = null,
                notice = event.message.ifBlank { "操作失败" },
            ).reduction()

            is SocialDetailEvent.OpenParent -> state.parents
                .firstOrNull { it.id == event.id }
                ?.let { state.reduction(SocialDetailEffect.OpenItem(it)) }
                ?: state.reduction()

            is SocialDetailEvent.OpenReply -> state.replies
                .firstOrNull { it.id == event.id }
                ?.let { state.reduction(SocialDetailEffect.OpenItem(it)) }
                ?: state.reduction()

            SocialDetailEvent.OpenOriginal -> {
                val url = state.canonicalUrl
                if (url != null) {
                    state.reduction(SocialDetailEffect.OpenExternal(url))
                } else {
                    state.copy(notice = "该动态没有可打开的原文链接").reduction()
                }
            }

            SocialDetailEvent.CopyLink -> {
                val url = state.canonicalUrl
                if (url != null) {
                    state.reduction(SocialDetailEffect.CopyToClipboard(url))
                } else {
                    state.copy(notice = "该动态没有可复制的链接").reduction()
                }
            }

            SocialDetailEvent.Share -> {
                val url = state.canonicalUrl
                val title = state.post?.authorName.orEmpty()
                if (url != null) {
                    state.reduction(SocialDetailEffect.ShareItem(title, url))
                } else {
                    state.copy(notice = "该动态没有可分享的链接").reduction()
                }
            }

            SocialDetailEvent.DismissNotice -> state.copy(notice = null).reduction()

            is SocialDetailEvent.ReplySupportResolved -> state.copy(
                replySupported = event.replySupported,
                contentWarningsSupported = event.contentWarningsSupported,
            ).reduction()

            is SocialDetailEvent.ComposeReply -> SocialReplyTransitions.compose(state, event)

            SocialDetailEvent.CloseReply -> state.copy(
                composer = SocialReplyComposer(),
            ).reduction()

            is SocialDetailEvent.ReplyBodyChanged -> state.copy(
                composer = state.composer.copy(body = event.body, error = null),
            ).reduction()

            is SocialDetailEvent.ReplyContentWarningChanged -> state.copy(
                composer = state.composer.copy(contentWarning = event.text, error = null),
            ).reduction()

            SocialDetailEvent.SubmitReply -> SocialReplyTransitions.submit(state)

            is SocialDetailEvent.ReplySucceeded -> SocialReplyTransitions.succeeded(state, event.item)

            is SocialDetailEvent.ReplyFailed -> state.copy(
                composer = state.composer.copy(
                    sending = false,
                    error = event.message.ifBlank { "回复发送失败" },
                ),
            ).reduction()
        }

    /**
     * A loaded detail always asks for the real conversation next: the cached replies
     * render immediately and the server's answer replaces them when it arrives. Rows
     * that are the post itself or one of its parents are never listed twice.
     */
    private fun onLoaded(
        state: SocialDetailState,
        detail: SocialDetailData,
    ): SocialDetailReduction = state.copy(
        phase = SocialDetailPhase.Ready,
        post = detail.post,
        parents = detail.parents,
        replies = repliesWithoutDuplicates(detail.replies, detail.post.id, detail.parents),
        repliesPhase = SocialRepliesPhase.Loading,
        repliesError = null,
        errorMessage = null,
        pendingInteractions = emptySet(),
        interactionBackup = null,
    ).reduction(SocialDetailEffect.LoadReplies(state.sourceId, state.postId))

    private fun repliesWithoutDuplicates(
        replies: List<SocialPostV2>,
        postId: String,
        parents: List<SocialPostV2>,
    ): List<SocialPostV2> {
        val excluded = buildSet {
            add(postId)
            parents.forEach { add(it.id) }
        }
        return replies.filterNot { it.id in excluded }.distinctBy { it.id }
    }

    private fun onToggle(
        state: SocialDetailState,
        interaction: SocialInteraction,
    ): SocialDetailReduction {
        val post = state.post ?: return state.reduction()
        if (interaction !in post.actions) return state.reduction()
        if (state.isPending) return state.reduction()
        val enabled = !post.active(interaction)
        val optimistic = post.toggled(interaction, enabled)
        val next = state.copy(
            post = optimistic,
            pendingInteractions = state.pendingInteractions + "${post.id}:${interaction.name}",
            interactionBackup = post,
            notice = null,
        )
        return next.reduction(SocialDetailEffect.PersistInteraction(optimistic, interaction, enabled))
    }
}

internal fun SocialDetailState.reduction(
    vararg effects: SocialDetailEffect,
): SocialDetailReduction = SocialDetailReduction(this, effects.toList())
