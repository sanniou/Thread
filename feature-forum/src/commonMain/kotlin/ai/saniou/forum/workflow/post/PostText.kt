package ai.saniou.forum.workflow.post

import ai.saniou.forum.workflow.post.PostContract.Effect
import org.jetbrains.compose.resources.getString
import thread.feature_forum.generated.resources.Res
import thread.feature_forum.generated.resources.s_38eb42e243

/**
 * Maps holder effects to the screen contract, resolving localized strings on the boundary.
 * Kept outside the holder so it stays free of Compose resources.
 */
internal suspend fun PostEffect.toContractEffect(): Effect = when (this) {
    PostEffect.DraftDiscarded -> Effect.ShowSnackbar(getString(Res.string.s_38eb42e243))
    PostEffect.NavigateBack -> Effect.NavigateBack
}
