package ai.saniou.forum.workflow.home

import org.jetbrains.compose.resources.getString
import thread.feature_forum.generated.resources.Res
import thread.feature_forum.generated.resources.action_bookmark
import thread.feature_forum.generated.resources.s_0e055beabc
import thread.feature_forum.generated.resources.s_249b0d1cc6
import thread.feature_forum.generated.resources.s_5fafcc2093
import thread.feature_forum.generated.resources.s_980abb36c0

/** Compose-resources implementation of [ChannelText]; the only file that touches localization. */
internal object DefaultChannelText : ChannelText {
    override suspend fun groupLabels(): ChannelGroupLabels = ChannelGroupLabels(
        favorites = getString(Res.string.action_bookmark),
        recent = getString(Res.string.s_249b0d1cc6),
    )

    override suspend fun favoriteAdded(channelName: String): String =
        getString(Res.string.s_980abb36c0, channelName)

    override suspend fun favoriteRemoved(channelName: String): String =
        getString(Res.string.s_5fafcc2093, channelName)

    override suspend fun signFailed(error: String): String =
        getString(Res.string.s_0e055beabc, error)
}