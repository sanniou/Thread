package ai.saniou.forum.workflow.user

import ai.saniou.forum.workflow.user.UserContract.Effect
import org.jetbrains.compose.resources.getString
import thread.feature_forum.generated.resources.Res
import thread.feature_forum.generated.resources.s_40aae6f9bf
import thread.feature_forum.generated.resources.s_e1064538ca

/**
 * Maps holder effects to the screen contract, resolving localized strings on the boundary.
 * Kept outside the holder so it stays free of Compose resources.
 */
internal suspend fun UserEffect.toContractEffect(): Effect = when (this) {
    is UserEffect.ShowMessage -> Effect.ShowError(message.resolve())
}

private suspend fun UserMessage.resolve(): String = when (this) {
    is UserMessage.AddAccountFailed -> getString(Res.string.s_40aae6f9bf, detail)
    is UserMessage.DeleteAccountFailed -> getString(Res.string.s_e1064538ca, detail)
}
