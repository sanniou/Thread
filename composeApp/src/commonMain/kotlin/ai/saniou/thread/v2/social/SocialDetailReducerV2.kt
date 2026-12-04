package ai.saniou.thread.v2.social

import ai.saniou.thread.domain.model.social.SocialInteraction
import androidx.compose.runtime.Immutable

/** Detail load phases; [Missing] means the repository has no cached copy of the post. */
enum class SocialDetailPhaseV2 { Loading, Ready, Missing }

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
    val errorMessage: String? = null,
    val pendingInteractions: Set<String> = emptySet(),
    val interactionBackup: SocialPostV2? = null,
    val notice: String? = null,
) {
    val isPending: Boolean get() = pendingInteractions.isNotEmpty()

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

    data class ToggleInteraction(val interaction: SocialInteraction) : SocialDetailEventV2
    data class InteractionSucceeded(val item: SocialPostV2) : SocialDetailEventV2
    data class InteractionFailed(
        val interaction: SocialInteraction,
        val message: String,
    ) : SocialDetailEventV2

    /** Opens a cached parent post in the same reading pane. */
    data class OpenParent(val id: String) : SocialDetailEventV2

    data object OpenOriginal : SocialDetailEventV2
    data object CopyLink : SocialDetailEventV2
    data object Share : SocialDetailEventV2
    data object DismissNotice : SocialDetailEventV2
}

/** Effects executed by [SocialDetailStoreV2]. */
sealed interface SocialDetailEffectV2 {
    data class Load(val sourceId: String, val postId: String) : SocialDetailEffectV2
    data class PersistInteraction(
        val item: SocialPostV2,
        val interaction: SocialInteraction,
        val enabled: Boolean,
    ) : SocialDetailEffectV2

    data class OpenItem(val item: SocialPostV2) : SocialDetailEffectV2
    data class OpenExternal(val url: String) : SocialDetailEffectV2
    data class CopyToClipboard(val text: String) : SocialDetailEffectV2
    data class ShareItem(val title: String, val link: String) : SocialDetailEffectV2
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
 */
object SocialDetailReducerV2 {

    fun reduce(state: SocialDetailStateV2, event: SocialDetailEventV2): SocialDetailReductionV2 =
        when (event) {
            SocialDetailEventV2.Retry -> state.copy(
                phase = SocialDetailPhaseV2.Loading,
                errorMessage = null,
                notice = null,
            ).reduction(SocialDetailEffectV2.Load(state.sourceId, state.postId))

            is SocialDetailEventV2.Loaded -> state.copy(
                phase = SocialDetailPhaseV2.Ready,
                post = event.detail.post,
                parents = event.detail.parents,
                errorMessage = null,
                pendingInteractions = emptySet(),
                interactionBackup = null,
            ).reduction()

            SocialDetailEventV2.Missing -> state.copy(
                phase = SocialDetailPhaseV2.Missing,
                post = null,
                parents = emptyList(),
                errorMessage = null,
            ).reduction()

            is SocialDetailEventV2.LoadFailed -> state.copy(
                phase = SocialDetailPhaseV2.Missing,
                errorMessage = event.message,
            ).reduction()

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
