package ai.saniou.thread.v2.social

import ai.saniou.thread.domain.model.social.SocialInteraction
import androidx.compose.runtime.Immutable

/** Detail load phases; [Missing] means the repository has no cached copy of the post. */
enum class SocialDetailPhaseV2 { Loading, Ready, Missing }

/**
 * Replies load phases. [Failed] keeps whatever cached replies are shown and adds a
 * retry; it never pretends the conversation is empty.
 */
enum class SocialRepliesPhaseV2 { Loading, Ready, Failed }

/**
 * The single immutable state of the v2 social post detail (`social/{source}/{id}`).
 *
 * [link] is the canonical URL a deep link/entry carried, so "打开原帖" is offered
 * even when the post itself is not in the local cache. Every action offered here
 * is a real one: like/repost/bookmark go through the repository, open/copy/share
 * use the post's own canonical URL.
 */
@Immutable
data class SocialDetailStateV2(
    val sourceId: String,
    val postId: String,
    val link: String? = null,
    val phase: SocialDetailPhaseV2 = SocialDetailPhaseV2.Loading,
    val post: SocialPostV2? = null,
    /** Cached posts this one answers, nearest parent first. */
    val parents: List<SocialPostV2> = emptyList(),
    /** Replies the server/cache returned for this post, oldest first. */
    val replies: List<SocialPostV2> = emptyList(),
    val repliesPhase: SocialRepliesPhaseV2 = SocialRepliesPhaseV2.Loading,
    val repliesError: String? = null,
    val errorMessage: String? = null,
    val pendingInteractions: Set<String> = emptySet(),
    val interactionBackup: SocialPostV2? = null,
    val notice: String? = null,
    /** True when this source can really publish a reply (connector capability). */
    val replySupported: Boolean = false,
    /** True when this source's platform has content warnings (spoiler text). */
    val contentWarningsSupported: Boolean = false,
    val composer: SocialReplyComposerV2 = SocialReplyComposerV2(),
    val replyToast: SocialReplyToastV2? = null,
    /** Sequence behind [replyToast.id]; kept so two successes never share an id. */
    val replyToastSequence: Long = 0L,
) {
    val isPending: Boolean get() = pendingInteractions.isNotEmpty()

    val isLoadingReplies: Boolean get() = repliesPhase == SocialRepliesPhaseV2.Loading

    /**
     * True when the settled reply list is shorter than the server's own count.
     *
     * Only meaningful once the read finished: while loading, "not all of them yet"
     * is not the same claim as "the pane cannot show the rest".
     */
    val repliesAreTruncated: Boolean
        get() = repliesPhase == SocialRepliesPhaseV2.Ready &&
            post != null &&
            replies.size.toLong() < post.replyCount

    /** How many server replies are not in this pane; 0 when the list is complete. */
    val missingReplyCount: Long
        get() = post?.let { (it.replyCount - replies.size).coerceAtLeast(0) } ?: 0L

    /** True when the section has no rows and no error to show. */
    val repliesAreEmpty: Boolean
        get() = replies.isEmpty() && repliesPhase == SocialRepliesPhaseV2.Ready && repliesError == null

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

/** Social detail events; every mutation flows through [SocialDetailReducerV2]. */
sealed interface SocialDetailEventV2 {
    data object Retry : SocialDetailEventV2
    data class Loaded(val detail: SocialDetailDataV2) : SocialDetailEventV2
    data object Missing : SocialDetailEventV2
    data class LoadFailed(val message: String) : SocialDetailEventV2

    /** Server/cache conversation answer for the current post. */
    data class RepliesLoaded(val replies: List<SocialPostV2>) : SocialDetailEventV2

    data class RepliesFailed(val message: String) : SocialDetailEventV2
    data object RetryReplies : SocialDetailEventV2

    data class ToggleInteraction(val interaction: SocialInteraction) : SocialDetailEventV2
    data class InteractionSucceeded(val item: SocialPostV2) : SocialDetailEventV2
    data class InteractionFailed(
        val interaction: SocialInteraction,
        val message: String,
    ) : SocialDetailEventV2

    /** Opens a cached parent post in the same reading pane. */
    data class OpenParent(val id: String) : SocialDetailEventV2

    /** Opens one reply row as its own social post route. */
    data class OpenReply(val id: String) : SocialDetailEventV2

    data object OpenOriginal : SocialDetailEventV2
    data object CopyLink : SocialDetailEventV2
    data object Share : SocialDetailEventV2
    data object DismissNotice : SocialDetailEventV2

    /**
     * What this source can really do, resolved by the store from the repository's
     * connector capabilities. Without it the pane never offers a reply action.
     */
    data class ReplySupportResolved(
        val replySupported: Boolean,
        val contentWarningsSupported: Boolean,
    ) : SocialDetailEventV2

    /** Opens the composer for [targetId] (the post itself or one of its replies). */
    data class ComposeReply(
        val targetId: String,
        val targetAuthor: String? = null,
    ) : SocialDetailEventV2

    data object CloseReply : SocialDetailEventV2
    data class ReplyBodyChanged(val body: String) : SocialDetailEventV2
    data class ReplyContentWarningChanged(val text: String) : SocialDetailEventV2

    /** Submit the current draft; ignored while empty, over-limit or in flight. */
    data object SubmitReply : SocialDetailEventV2

    /** The server returned the published status; it is appended, never faked. */
    data class ReplySucceeded(val item: SocialPostV2) : SocialDetailEventV2

    /** Publish failed; the draft and the server's message stay on screen. */
    data class ReplyFailed(val message: String) : SocialDetailEventV2
}

/** Effects executed by [SocialDetailStoreV2]. */
sealed interface SocialDetailEffectV2 {
    data class Load(val sourceId: String, val postId: String) : SocialDetailEffectV2

    /** Real conversation read; the repository persists what the connector returns. */
    data class LoadReplies(val sourceId: String, val postId: String) : SocialDetailEffectV2

    data class PersistInteraction(
        val item: SocialPostV2,
        val interaction: SocialInteraction,
        val enabled: Boolean,
    ) : SocialDetailEffectV2

    data class OpenItem(val item: SocialPostV2) : SocialDetailEffectV2
    data class OpenExternal(val url: String) : SocialDetailEffectV2
    data class CopyToClipboard(val text: String) : SocialDetailEffectV2
    data class ShareItem(val title: String, val link: String) : SocialDetailEffectV2

    /** One real publish: the repository posts it and persists the returned status. */
    data class SendReply(
        val target: SocialPostV2,
        val body: String,
        val contentWarning: String?,
    ) : SocialDetailEffectV2
}

/** Reducer result; effects run after the state is committed. */
@Immutable
data class SocialDetailReductionV2(
    val state: SocialDetailStateV2,
    val effects: List<SocialDetailEffectV2> = emptyList(),
)

/**
 * Pure detail reducer. Interactions are optimistic with an exact rollback: the
 * pre-toggle post is kept in [SocialDetailStateV2.interactionBackup] until the
 * repository answers.
 *
 * Replies have their own phase because the conversation read is a separate, real
 * network call: a detail render never blocks on it, a failure keeps cached rows,
 * and [SocialDetailEventV2.RetryReplies] is the only way it is retried.
 */
object SocialDetailReducerV2 {

    fun reduce(state: SocialDetailStateV2, event: SocialDetailEventV2): SocialDetailReductionV2 =
        when (event) {
            SocialDetailEventV2.Retry -> state.copy(
                phase = SocialDetailPhaseV2.Loading,
                repliesPhase = SocialRepliesPhaseV2.Loading,
                repliesError = null,
                errorMessage = null,
                notice = null,
            ).reduction(SocialDetailEffectV2.Load(state.sourceId, state.postId))

            is SocialDetailEventV2.Loaded -> onLoaded(state, event.detail)

            SocialDetailEventV2.Missing -> state.copy(
                phase = SocialDetailPhaseV2.Missing,
                post = null,
                parents = emptyList(),
                replies = emptyList(),
                repliesPhase = SocialRepliesPhaseV2.Ready,
                repliesError = null,
                errorMessage = null,
            ).reduction()

            is SocialDetailEventV2.LoadFailed -> state.copy(
                phase = SocialDetailPhaseV2.Missing,
                errorMessage = event.message,
                repliesPhase = SocialRepliesPhaseV2.Ready,
                repliesError = null,
            ).reduction()

            is SocialDetailEventV2.RepliesLoaded -> state.copy(
                replies = repliesWithoutDuplicates(
                    replies = event.replies,
                    postId = state.postId,
                    parents = state.parents,
                ),
                repliesPhase = SocialRepliesPhaseV2.Ready,
                repliesError = null,
            ).reduction()

            is SocialDetailEventV2.RepliesFailed -> state.copy(
                repliesPhase = SocialRepliesPhaseV2.Failed,
                repliesError = event.message.ifBlank { "回复加载失败" },
            ).reduction()

            SocialDetailEventV2.RetryReplies -> state.copy(
                repliesPhase = SocialRepliesPhaseV2.Loading,
                repliesError = null,
            ).reduction(SocialDetailEffectV2.LoadReplies(state.sourceId, state.postId))

            is SocialDetailEventV2.ToggleInteraction -> onToggle(state, event.interaction)
            is SocialDetailEventV2.InteractionSucceeded -> state.copy(
                post = event.item,
                pendingInteractions = emptySet(),
                interactionBackup = null,
            ).reduction()

            is SocialDetailEventV2.InteractionFailed -> state.copy(
                post = state.interactionBackup ?: state.post,
                pendingInteractions = state.pendingInteractions -
                    "${state.postId}:${event.interaction.name}",
                interactionBackup = null,
                notice = event.message.ifBlank { "操作失败" },
            ).reduction()

            is SocialDetailEventV2.OpenParent -> state.parents
                .firstOrNull { it.id == event.id }
                ?.let { state.reduction(SocialDetailEffectV2.OpenItem(it)) }
                ?: state.reduction()

            is SocialDetailEventV2.OpenReply -> state.replies
                .firstOrNull { it.id == event.id }
                ?.let { state.reduction(SocialDetailEffectV2.OpenItem(it)) }
                ?: state.reduction()

            SocialDetailEventV2.OpenOriginal -> {
                val url = state.canonicalUrl
                if (url != null) {
                    state.reduction(SocialDetailEffectV2.OpenExternal(url))
                } else {
                    state.copy(notice = "该动态没有可打开的原文链接").reduction()
                }
            }

            SocialDetailEventV2.CopyLink -> {
                val url = state.canonicalUrl
                if (url != null) {
                    state.reduction(SocialDetailEffectV2.CopyToClipboard(url))
                } else {
                    state.copy(notice = "该动态没有可复制的链接").reduction()
                }
            }

            SocialDetailEventV2.Share -> {
                val url = state.canonicalUrl
                val title = state.post?.authorName.orEmpty()
                if (url != null) {
                    state.reduction(SocialDetailEffectV2.ShareItem(title, url))
                } else {
                    state.copy(notice = "该动态没有可分享的链接").reduction()
                }
            }

            SocialDetailEventV2.DismissNotice -> state.copy(notice = null).reduction()

            is SocialDetailEventV2.ReplySupportResolved -> state.copy(
                replySupported = event.replySupported,
                contentWarningsSupported = event.contentWarningsSupported,
            ).reduction()

            is SocialDetailEventV2.ComposeReply -> SocialReplyTransitionsV2.compose(state, event)

            SocialDetailEventV2.CloseReply -> state.copy(
                composer = SocialReplyComposerV2(),
            ).reduction()

            is SocialDetailEventV2.ReplyBodyChanged -> state.copy(
                composer = state.composer.copy(body = event.body, error = null),
            ).reduction()

            is SocialDetailEventV2.ReplyContentWarningChanged -> state.copy(
                composer = state.composer.copy(contentWarning = event.text, error = null),
            ).reduction()

            SocialDetailEventV2.SubmitReply -> SocialReplyTransitionsV2.submit(state)

            is SocialDetailEventV2.ReplySucceeded -> SocialReplyTransitionsV2.succeeded(state, event.item)

            is SocialDetailEventV2.ReplyFailed -> state.copy(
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
        state: SocialDetailStateV2,
        detail: SocialDetailDataV2,
    ): SocialDetailReductionV2 = state.copy(
        phase = SocialDetailPhaseV2.Ready,
        post = detail.post,
        parents = detail.parents,
        replies = repliesWithoutDuplicates(detail.replies, detail.post.id, detail.parents),
        repliesPhase = SocialRepliesPhaseV2.Loading,
        repliesError = null,
        errorMessage = null,
        pendingInteractions = emptySet(),
        interactionBackup = null,
    ).reduction(SocialDetailEffectV2.LoadReplies(state.sourceId, state.postId))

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
        state: SocialDetailStateV2,
        interaction: SocialInteraction,
    ): SocialDetailReductionV2 {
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
        return next.reduction(SocialDetailEffectV2.PersistInteraction(optimistic, interaction, enabled))
    }
}

internal fun SocialDetailStateV2.reduction(
    vararg effects: SocialDetailEffectV2,
): SocialDetailReductionV2 = SocialDetailReductionV2(this, effects.toList())
