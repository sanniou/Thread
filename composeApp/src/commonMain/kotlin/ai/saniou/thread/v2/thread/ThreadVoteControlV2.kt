package ai.saniou.thread.v2.thread

import ai.saniou.coreui.v2.primitives.ThreadChip
import ai.saniou.coreui.v2.theme.ThreadThemeV2
import ai.saniou.thread.domain.model.forum.PostVoting
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag

/** Test tag of the whole vote row, so a smoke test can prove it is absent. */
internal const val POST_VOTE_TAG = "post-vote"

/** Test tags of the two directions; a source without the permission renders neither. */
internal const val POST_VOTE_UP_TAG = "post-vote-up"
internal const val POST_VOTE_DOWN_TAG = "post-vote-down"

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
            text = "${voting.voteCount} 票",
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
    }
}
