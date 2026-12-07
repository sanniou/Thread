package ai.saniou.thread.v2.thread

import ai.saniou.coreui.v2.primitives.ThreadButton
import ai.saniou.coreui.v2.primitives.ThreadButtonSize
import ai.saniou.coreui.v2.primitives.ThreadButtonVariant
import ai.saniou.coreui.v2.primitives.ThreadChip
import ai.saniou.coreui.v2.primitives.ThreadDivider
import ai.saniou.coreui.v2.primitives.ThreadSpinner
import ai.saniou.coreui.v2.theme.ThreadThemeV2
import ai.saniou.thread.domain.model.forum.PostVoting
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp

/** Test tag of the whole vote row, so a smoke test can prove it is absent. */
internal const val POST_VOTE_TAG = "post-vote"

/** Test tags of the two directions; a source without the permission renders neither. */
internal const val POST_VOTE_UP_TAG = "post-vote-up"
internal const val POST_VOTE_DOWN_TAG = "post-vote-down"

/** Topic upvote (`discourse-topic-voting`) tags. */
internal const val TOPIC_VOTE_TAG = "topic-vote"
internal const val TOPIC_VOTE_ACTION_TAG = "topic-vote-action"
internal const val TOPIC_VOTERS_ACTION_TAG = "topic-voters-action"

/**
 * 排序 chips of a Q&A topic (票数 / 最新).
 *
 * Rendered only when the topic payload reported `is_post_voting` **and** the source can carry
 * the order through its topic-window connector: the switch is the connector's own
 * `filter=activity` argument, so a source without it gets no chip instead of a control that
 * changes nothing.
 */
@Composable
internal fun VoteOrderChipsV2(
    state: ThreadStateV2,
    onEvent: (ThreadEventV2) -> Unit,
) {
    if (!state.dialect.supportsVoteOrder || !state.isQa) return
    ThreadOrderV2.entries.forEach { order ->
        ThreadChip(
            label = order.label,
            selected = state.voteOrder == order,
            onClick = { onEvent(ThreadEventV2.SetVoteOrder(order)) },
        )
    }
}

/**
 * Q&A vote row (`discourse-post-voting`).
 *
 * Two independent facts, drawn separately:
 *
 * - **the count** is the server's `qa_vote_count` and is shown whenever the payload carried
 *   one, even when the reader may not vote (own post, closed topic, signed out);
 * - **the controls** appear only when [PostVoting.canVote] is true, because the plugin's
 *   guardian refuses a vote on an own post, a closed/archived topic or a post that is not a
 *   top-level answer — a button there would 403.
 *
 * The active direction stays selected; pressing it again withdraws the vote, which is the
 * plugin's own behaviour (`post-voting-button.gjs`).
 */
@Composable
internal fun PostVoteControlV2(
    voting: PostVoting,
    onVote: (Int) -> Unit,
    modifier: Modifier = Modifier,
    /** Opens the real voter list; null when the source cannot list voters. */
    onShowVoters: (() -> Unit)? = null,
) {
    val colors = ThreadThemeV2.colors
    val spacing = ThreadThemeV2.spacing
    val typography = ThreadThemeV2.typography
    Row(
        modifier = modifier
            .fillMaxWidth()
            .testTag(POST_VOTE_TAG)
            .padding(vertical = spacing.s2),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.s3),
    ) {
        Text(
            text = "${compactPostCountV2(voting.voteCount)} 票",
            style = typography.label,
            color = if (voting.voteCount > 0) colors.ink else colors.inkMuted,
            maxLines = 1,
        )
        if (voting.canVote) {
            ThreadChip(
                label = "赞成",
                selected = voting.voteDirection == VOTE_UP,
                modifier = Modifier.testTag(POST_VOTE_UP_TAG),
                onClick = { onVote(VOTE_UP) },
            )
            ThreadChip(
                label = "反对",
                selected = voting.voteDirection == VOTE_DOWN,
                modifier = Modifier.testTag(POST_VOTE_DOWN_TAG),
                onClick = { onVote(VOTE_DOWN) },
            )
        }
        if (onShowVoters != null && voting.voteCount > 0) {
            ThreadButton(
                onClick = onShowVoters,
                text = "投票人",
                variant = ThreadButtonVariant.Quiet,
                size = ThreadButtonSize.Compact,
            )
        }
    }
}

/**
 * Topic upvote row (`discourse-topic-voting`), rendered on the OP.
 *
 * The count is the plugin's `vote_count`; the arrow is only offered when the payload's
 * `can_vote` is true. The voters entry exists only when the server counted somebody, because a
 * "0 人" list is not worth a request.
 */
@Composable
internal fun TopicVoteControlV2(
    vote: ThreadTopicVoteV2,
    onVote: () -> Unit,
    onShowVoters: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = ThreadThemeV2.colors
    val spacing = ThreadThemeV2.spacing
    val typography = ThreadThemeV2.typography
    Row(
        modifier = modifier.testTag(TOPIC_VOTE_TAG),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.s2),
    ) {
        if (vote.canVote) {
            ThreadChip(
                label = "${if (vote.voted) "✓" else "▲"} ${compactPostCountV2(vote.voteCount)}",
                selected = vote.voted,
                modifier = Modifier.testTag(TOPIC_VOTE_ACTION_TAG),
                onClick = onVote,
            )
        } else {
            Text(
                text = "▲ ${compactPostCountV2(vote.voteCount)}",
                style = typography.label,
                color = colors.inkMuted,
            )
        }
        if (vote.voteCount > 0) {
            ThreadButton(
                onClick = onShowVoters,
                text = "${compactPostCountV2(vote.voteCount)} 人",
                variant = ThreadButtonVariant.Quiet,
                size = ThreadButtonSize.Compact,
                modifier = Modifier.testTag(TOPIC_VOTERS_ACTION_TAG),
            )
        }
    }
}

/** Readers who upvoted the topic (`GET /voting/who`). */
@Composable
internal fun TopicVotersPanelV2(
    state: ThreadTopicVotersStateV2,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (!state.open) return
    val colors = ThreadThemeV2.colors
    val spacing = ThreadThemeV2.spacing
    val typography = ThreadThemeV2.typography
    Column(
        modifier = modifier.fillMaxWidth().padding(vertical = spacing.s2),
        verticalArrangement = Arrangement.spacedBy(spacing.s1),
    ) {
        ThreadDivider()
        VoterPanelHeader(
            title = "投票人 · ${compactPostCountV2(state.total)}",
            loading = state.loading,
            error = state.error,
            onDismiss = onDismiss,
        )
        if (!state.loading && state.error == null) {
            if (state.voters.isEmpty()) {
                Text("名单为空", style = typography.meta, color = colors.inkMuted)
            } else {
                state.voters.forEach { voter ->
                    Text(
                        voter.name?.takeIf(String::isNotBlank) ?: voter.username,
                        style = typography.meta,
                        color = colors.inkSecondary,
                    )
                }
            }
        }
    }
}

/** Voters of one Q&A answer (`GET /post_voting/voters`), with their direction. */
@Composable
internal fun QaVotersPanelV2(
    state: ThreadQaVotersStateV2,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (!state.open) return
    val colors = ThreadThemeV2.colors
    val spacing = ThreadThemeV2.spacing
    val typography = ThreadThemeV2.typography
    Column(
        modifier = modifier.fillMaxWidth().padding(vertical = spacing.s2),
        verticalArrangement = Arrangement.spacedBy(spacing.s1),
    ) {
        ThreadDivider()
        VoterPanelHeader(
            title = "投票人 · ${compactPostCountV2(state.total)}",
            loading = state.loading,
            error = state.error,
            onDismiss = onDismiss,
        )
        if (!state.loading && state.error == null) {
            if (state.voters.isEmpty()) {
                Text("名单为空", style = typography.meta, color = colors.inkMuted)
            } else {
                state.voters.forEach { voter ->
                    val direction = if (voter.direction == "down") "反对" else "赞成"
                    Text(
                        "${voter.name?.takeIf(String::isNotBlank) ?: voter.username} · $direction",
                        style = typography.meta,
                        color = colors.inkSecondary,
                    )
                }
            }
        }
    }
}

@Composable
private fun VoterPanelHeader(
    title: String,
    loading: Boolean,
    error: String?,
    onDismiss: () -> Unit,
) {
    val colors = ThreadThemeV2.colors
    val spacing = ThreadThemeV2.spacing
    val typography = ThreadThemeV2.typography
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.s2),
    ) {
        Text(title, style = typography.label, color = colors.ink)
        if (loading) ThreadSpinner(size = 14.dp)
        if (error != null) {
            Text(error, style = typography.meta, color = colors.danger)
        }
        androidx.compose.foundation.layout.Spacer(Modifier.weight(1f))
        ThreadButton(
            onClick = onDismiss,
            text = "收起",
            variant = ThreadButtonVariant.Quiet,
            size = ThreadButtonSize.Compact,
        )
    }
}
