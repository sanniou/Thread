package ai.saniou.forum.workflow.topicdetail

import ai.saniou.forum.workflow.topicdetail.TopicDetailContract.Effect
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.receiveAsFlow
import org.jetbrains.compose.resources.getString
import thread.feature_forum.generated.resources.Res
import thread.feature_forum.generated.resources.downvote_failed
import thread.feature_forum.generated.resources.downvote_success
import thread.feature_forum.generated.resources.report_failed
import thread.feature_forum.generated.resources.report_page_ready
import thread.feature_forum.generated.resources.report_unsupported
import thread.feature_forum.generated.resources.s_0e055beabc
import thread.feature_forum.generated.resources.s_12a870cbdf
import thread.feature_forum.generated.resources.s_1ec0da44f8
import thread.feature_forum.generated.resources.s_2cb63ed15e
import thread.feature_forum.generated.resources.s_3395596aa5
import thread.feature_forum.generated.resources.s_3eb8dbcc7f
import thread.feature_forum.generated.resources.s_5efbdd9e46
import thread.feature_forum.generated.resources.s_64f538c2fa
import thread.feature_forum.generated.resources.s_b11cc4945e
import thread.feature_forum.generated.resources.s_b8d684d1cb
import thread.feature_forum.generated.resources.s_beda0ebfaf

/**
 * One-shot effects produced by TopicDetail holders. They carry logical messages instead of
 * resolved strings so holders stay free of Compose resources and can be tested on a plain JVM.
 * [TopicDetailViewModel] maps them to the public [Effect] contract.
 */
internal sealed interface TopicDetailEffect {
    data class ShowMessage(val message: TopicDetailMessage) : TopicDetailEffect
    data class CopyToClipboard(val text: String) : TopicDetailEffect
    data class OpenReportUrl(val url: String) : TopicDetailEffect
    data object NavigateBack : TopicDetailEffect
}

internal sealed interface TopicDetailMessage {
    data object SubscriptionKeyMissing : TopicDetailMessage
    data class SubscriptionToggled(val message: String) : TopicDetailMessage
    data class SubscriptionToggleFailed(val detail: String?) : TopicDetailMessage
    data object CopyLinkUnavailable : TopicDetailMessage
    data object CopyLinkSucceeded : TopicDetailMessage
    data object CopyContentSucceeded : TopicDetailMessage
    data object BookmarkTopicUnavailable : TopicDetailMessage
    data object BookmarkTopicSucceeded : TopicDetailMessage
    data object BookmarkReplySucceeded : TopicDetailMessage
    data object BookmarkImageSucceeded : TopicDetailMessage
    data object UpvoteSucceeded : TopicDetailMessage
    data class UpvoteFailed(val message: String?) : TopicDetailMessage
    data object DownvoteSucceeded : TopicDetailMessage
    data class DownvoteFailed(val message: String?) : TopicDetailMessage
    data class LoadMoreSubCommentsFailed(val message: String?) : TopicDetailMessage
    data object ReportUnsupported : TopicDetailMessage
    data object ReportPageReady : TopicDetailMessage
    data class ReportSubmitted(val message: String?) : TopicDetailMessage
    data class ReportSubmitFailed(val message: String?) : TopicDetailMessage
}

/**
 * Maps the holder-facing effect to the screen contract, resolving localized strings on the
 * boundary. Kept outside the holders so they do not depend on Compose resources.
 */
internal suspend fun TopicDetailEffect.toContractEffect(): Effect = when (this) {
    is TopicDetailEffect.ShowMessage -> Effect.ShowSnackbar(message.resolve())
    is TopicDetailEffect.CopyToClipboard -> Effect.CopyToClipboard(text)
    is TopicDetailEffect.OpenReportUrl -> Effect.OpenReportUrl(url)
    TopicDetailEffect.NavigateBack -> Effect.NavigateBack
}

private suspend fun TopicDetailMessage.resolve(): String = when (this) {
    TopicDetailMessage.SubscriptionKeyMissing -> getString(Res.string.s_5efbdd9e46)
    is TopicDetailMessage.SubscriptionToggled -> message
    is TopicDetailMessage.SubscriptionToggleFailed ->
        getString(Res.string.s_0e055beabc, detail.orEmpty())

    TopicDetailMessage.CopyLinkUnavailable -> getString(Res.string.s_beda0ebfaf)
    TopicDetailMessage.CopyLinkSucceeded -> getString(Res.string.s_1ec0da44f8)
    TopicDetailMessage.CopyContentSucceeded -> getString(Res.string.s_b8d684d1cb)
    TopicDetailMessage.BookmarkTopicUnavailable -> getString(Res.string.s_2cb63ed15e)
    TopicDetailMessage.BookmarkTopicSucceeded -> getString(Res.string.s_12a870cbdf)
    TopicDetailMessage.BookmarkReplySucceeded -> getString(Res.string.s_3395596aa5)
    TopicDetailMessage.BookmarkImageSucceeded -> getString(Res.string.s_3eb8dbcc7f)
    TopicDetailMessage.UpvoteSucceeded -> getString(Res.string.s_64f538c2fa)
    is TopicDetailMessage.UpvoteFailed -> message ?: getString(Res.string.s_b11cc4945e)
    TopicDetailMessage.DownvoteSucceeded -> getString(Res.string.downvote_success)
    is TopicDetailMessage.DownvoteFailed -> message ?: getString(Res.string.downvote_failed)
    is TopicDetailMessage.LoadMoreSubCommentsFailed -> message ?: "load more failed"
    TopicDetailMessage.ReportUnsupported -> getString(Res.string.report_unsupported)
    TopicDetailMessage.ReportPageReady -> getString(Res.string.report_page_ready)
    is TopicDetailMessage.ReportSubmitted -> message ?: "已提交举报"
    is TopicDetailMessage.ReportSubmitFailed -> message ?: getString(Res.string.report_failed)
}