package ai.saniou.thread.ui.pages.channels

import ai.saniou.coreui.design.primitives.ThreadButton
import ai.saniou.coreui.design.primitives.ThreadButtonSize
import ai.saniou.coreui.design.primitives.ThreadButtonVariant
import ai.saniou.coreui.design.primitives.ThreadChip
import ai.saniou.coreui.design.primitives.ThreadChipVariant
import ai.saniou.coreui.design.primitives.ThreadField
import ai.saniou.coreui.design.primitives.ThreadFieldType
import ai.saniou.coreui.design.primitives.ThreadHairline
import ai.saniou.coreui.design.primitives.ThreadIcon
import ai.saniou.coreui.design.primitives.ThreadIconButton
import ai.saniou.coreui.design.primitives.ThreadIconButtonSize
import ai.saniou.coreui.design.primitives.ThreadIconButtonVariant
import ai.saniou.coreui.design.primitives.ThreadIconName
import ai.saniou.coreui.design.primitives.ThreadSpinner
import ai.saniou.coreui.design.primitives.ThreadSurface
import ai.saniou.coreui.design.tokens.ThreadLayout
import ai.saniou.coreui.design.tokens.ThreadSurfaceLevel
import ai.saniou.coreui.design.tokens.ThreadTheme
import ai.saniou.thread.domain.model.forum.PostVoting
import ai.saniou.thread.feature.thread.PostKind
import ai.saniou.thread.feature.thread.ThreadEvent
import ai.saniou.thread.feature.thread.ThreadOrder
import ai.saniou.thread.feature.thread.ThreadPolicy
import ai.saniou.thread.feature.thread.ThreadPost
import ai.saniou.thread.feature.thread.ThreadReactionUsersState
import ai.saniou.thread.feature.thread.ThreadState
import ai.saniou.thread.feature.thread.ThreadTopicVote
import ai.saniou.thread.feature.thread.ThreadVariant
import ai.saniou.thread.feature.thread.compactPostCount
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import kotlinx.coroutines.delay

internal const val POST_POLICY_ROW_TAG = "thread-post-policy"
internal const val POST_POLICY_ACTION_TAG = "thread-post-policy-action"
internal const val POST_VOTE_TAG = "post-vote"
internal const val POST_VOTE_UP_TAG = "post-vote-up"
internal const val POST_VOTE_DOWN_TAG = "post-vote-down"
internal const val TOPIC_VOTE_TAG = "topic-vote"
internal const val TOPIC_VOTE_ACTION_TAG = "topic-vote-action"
internal const val TOPIC_VOTERS_ACTION_TAG = "topic-voters-action"
internal const val QA_COMMENTS_TOGGLE_TAG = "qa-comments-toggle"
internal const val QA_COMMENTS_BLOCK_TAG = "qa-comments-block"

private const val VOTE_UP = 1
private const val VOTE_DOWN = -1

/** `discourse-policy`: the floor's own agreement row, above the action bar. */
@Composable
internal fun PostPolicyRow(post: ThreadPost, onEvent: (ThreadEvent) -> Unit) {
    val policy: ThreadPolicy = post.policy?.takeIf { it.isVisible } ?: return
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val spacing = ThreadTheme.spacing
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = spacing.s4)
            .testTag(POST_POLICY_ROW_TAG),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.s8),
    ) {
        BasicText(
            text = when {
                policy.accepted -> "已接受本楼约定"
                policy.revoked -> "已撤销接受本楼约定"
                else -> "本楼包含需要接受的约定"
            },
            style = typography.meta.copy(
                color = if (policy.accepted) colors.success else colors.inkSecondary,
            ),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (policy.canAccept) {
            ThreadButton(
                text = "接受约定",
                onClick = { onEvent(ThreadEvent.TogglePolicy(post.id)) },
                variant = ThreadButtonVariant.Secondary,
                size = ThreadButtonSize.Small,
                modifier = Modifier.testTag(POST_POLICY_ACTION_TAG),
            )
        } else if (policy.canRevoke) {
            ThreadButton(
                text = "撤销接受",
                onClick = { onEvent(ThreadEvent.TogglePolicy(post.id)) },
                variant = ThreadButtonVariant.Ghost,
                size = ThreadButtonSize.Small,
                modifier = Modifier.testTag(POST_POLICY_ACTION_TAG),
            )
        }
    }
}

/** Topic upvote row (`discourse-topic-voting`), rendered on the OP. */
@Composable
internal fun TopicVoteControl(
    vote: ThreadTopicVote,
    onVote: () -> Unit,
    onShowVoters: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = ThreadTheme.colors
    val spacing = ThreadTheme.spacing
    val typography = ThreadTheme.typography
    Row(
        modifier = modifier.testTag(TOPIC_VOTE_TAG),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.s8),
    ) {
        if (vote.canVote) {
            ThreadChip(
                label = "${if (vote.voted) "✓" else "▲"} ${compactPostCount(vote.voteCount)}",
                selected = vote.voted,
                modifier = Modifier.testTag(TOPIC_VOTE_ACTION_TAG),
                onClick = onVote,
            )
        } else {
            BasicText(
                text = "▲ ${compactPostCount(vote.voteCount)}",
                style = typography.label.copy(color = colors.inkMuted),
            )
        }
        if (vote.voteCount > 0) {
            ThreadButton(
                text = "${compactPostCount(vote.voteCount)} 人",
                onClick = onShowVoters,
                variant = ThreadButtonVariant.Ghost,
                size = ThreadButtonSize.Small,
                modifier = Modifier.testTag(TOPIC_VOTERS_ACTION_TAG),
            )
        }
    }
}

/** Q&A vote row (`discourse-post-voting`): count always, controls only when allowed. */
@Composable
internal fun PostVoteControl(
    voting: PostVoting,
    onVote: (Int) -> Unit,
    modifier: Modifier = Modifier,
    onShowVoters: (() -> Unit)? = null,
) {
    val colors = ThreadTheme.colors
    val spacing = ThreadTheme.spacing
    val typography = ThreadTheme.typography
    Row(
        modifier = modifier
            .fillMaxWidth()
            .testTag(POST_VOTE_TAG)
            .padding(vertical = spacing.s4),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.s12),
    ) {
        BasicText(
            text = "${compactPostCount(voting.voteCount)} 票",
            style = typography.label.copy(
                color = if (voting.voteCount > 0) colors.ink else colors.inkMuted,
            ),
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
                text = "投票人",
                onClick = onShowVoters,
                variant = ThreadButtonVariant.Ghost,
                size = ThreadButtonSize.Small,
            )
        }
    }
}

/** Audience of one Q&A answer. */
@Composable
internal fun QaVotersPanel(state: ThreadState, postId: String, onEvent: (ThreadEvent) -> Unit) {
    val panel = state.qaVoters
    if (!panel.open || panel.targetPostId != postId) return
    VoterPanel(
        title = "投票人 · ${compactPostCount(panel.total)}",
        loading = panel.loading,
        error = panel.error,
        onDismiss = { onEvent(ThreadEvent.DismissQaVoters) },
    ) {
        if (panel.voters.isEmpty()) {
            VoterEmpty()
        } else {
            panel.voters.forEach { voter ->
                val direction = if (voter.direction == "down") "反对" else "赞成"
                VoterRow(
                    text = "${voter.name?.takeIf(String::isNotBlank) ?: voter.username} · $direction",
                )
            }
        }
    }
}

@Composable
internal fun TopicVotersPanel(state: ThreadState, onEvent: (ThreadEvent) -> Unit) {
    val panel = state.topicVoters
    if (!panel.open) return
    VoterPanel(
        title = "投票人 · ${compactPostCount(panel.total)}",
        loading = panel.loading,
        error = panel.error,
        onDismiss = { onEvent(ThreadEvent.DismissTopicVoters) },
    ) {
        if (panel.voters.isEmpty()) {
            VoterEmpty()
        } else {
            panel.voters.forEach { voter ->
                VoterRow(text = voter.name?.takeIf(String::isNotBlank) ?: voter.username)
            }
        }
    }
}

@Composable
private fun VoterPanel(
    title: String,
    loading: Boolean,
    error: String?,
    onDismiss: () -> Unit,
    rows: @Composable () -> Unit,
) {
    val colors = ThreadTheme.colors
    val spacing = ThreadTheme.spacing
    val typography = ThreadTheme.typography
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = spacing.s4),
        verticalArrangement = Arrangement.spacedBy(spacing.s4),
    ) {
        ThreadHairline()
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.s8),
        ) {
            BasicText(
                text = title,
                style = typography.label.copy(color = colors.ink),
                modifier = Modifier.weight(1f),
            )
            if (loading) ThreadSpinner(size = 14.dp)
            if (error != null) {
                BasicText(
                    text = error,
                    style = typography.meta.copy(color = colors.danger),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            ThreadButton(
                text = "收起",
                onClick = onDismiss,
                variant = ThreadButtonVariant.Ghost,
                size = ThreadButtonSize.Small,
            )
        }
        if (!loading && error == null) rows()
    }
}

@Composable
private fun VoterEmpty() {
    BasicText(
        text = "名单为空",
        style = ThreadTheme.typography.meta.copy(color = ThreadTheme.colors.inkMuted),
    )
}

@Composable
private fun VoterRow(text: String) {
    BasicText(
        text = text,
        style = ThreadTheme.typography.meta.copy(color = ThreadTheme.colors.inkSecondary),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

/** Entry point of the comments under one Q&A answer. */
@Composable
internal fun QaCommentsToggle(post: ThreadPost, state: ThreadState, onEvent: (ThreadEvent) -> Unit) {
    if (!state.dialect.supportsPostVoting || post.voting == null) return
    val loaded = state.qaComments.byPost[post.id]
    val label = if (loaded == null || loaded.comments.isEmpty()) {
        "评论"
    } else {
        "评论 ${compactPostCount(loaded.comments.size.toLong())}"
    }
    ThreadButton(
        onClick = { onEvent(ThreadEvent.ToggleQaComments(post.id)) },
        text = label,
        variant = ThreadButtonVariant.Ghost,
        size = ThreadButtonSize.Small,
        modifier = Modifier.testTag(QA_COMMENTS_TOGGLE_TAG),
    )
}

/** Inline comments panel of one Q&A answer. */
@Composable
internal fun QaCommentsBlock(post: ThreadPost, state: ThreadState, onEvent: (ThreadEvent) -> Unit) {
    if (state.qaComments.targetPostId != post.id) return
    val panel = state.qaComments
    val page = panel.commentsOf(post.id)
    val colors = ThreadTheme.colors
    val spacing = ThreadTheme.spacing
    val typography = ThreadTheme.typography
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = spacing.s4)
            .testTag(QA_COMMENTS_BLOCK_TAG),
        verticalArrangement = Arrangement.spacedBy(spacing.s8),
    ) {
        ThreadHairline()
        when {
            page.loading && page.comments.isEmpty() -> Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.s8),
            ) {
                ThreadSpinner(size = 16.dp)
                BasicText(
                    text = "正在加载评论…",
                    style = typography.meta.copy(color = colors.inkMuted),
                )
            }

            page.error != null && page.comments.isEmpty() -> Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.s8),
            ) {
                BasicText(
                    text = page.error,
                    style = typography.meta.copy(color = colors.danger),
                )
                ThreadButton(
                    text = "重试",
                    onClick = { onEvent(ThreadEvent.LoadMoreQaComments(post.id)) },
                    variant = ThreadButtonVariant.Ghost,
                    size = ThreadButtonSize.Small,
                )
            }

            page.comments.isEmpty() -> BasicText(
                text = "还没有评论",
                style = typography.meta.copy(color = colors.inkMuted),
            )

            else -> page.comments.forEach { comment ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(spacing.s8),
                    verticalAlignment = Alignment.Top,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(spacing.s8)) {
                            BasicText(
                                text = comment.name?.takeIf(String::isNotBlank)
                                    ?: comment.username,
                                style = typography.label.copy(color = colors.inkSecondary),
                            )
                            if (comment.timeLabel.isNotBlank()) {
                                BasicText(
                                    text = comment.timeLabel,
                                    style = typography.label.copy(color = colors.inkMuted),
                                )
                            }
                        }
                        BasicText(
                            text = comment.body,
                            style = typography.meta.copy(color = colors.ink),
                        )
                    }
                    ThreadChip(
                        label = "♥ ${compactPostCount(comment.voteCount)}",
                        selected = comment.userVoted,
                        onClick = {
                            onEvent(
                                ThreadEvent.VoteQaComment(
                                    postId = post.id,
                                    commentId = comment.id,
                                    vote = !comment.userVoted,
                                ),
                            )
                        },
                    )
                }
            }
        }
        LaunchedEffect(page.nextCursor, page.loading, page.comments.size, page.error) {
            if (page.nextCursor != null && !page.loading && page.error == null) {
                delay(160)
                onEvent(ThreadEvent.LoadMoreQaComments(post.id))
            }
        }
        if (page.error != null && page.comments.isNotEmpty()) {
            BasicText(
                text = page.error,
                style = typography.label.copy(color = colors.danger),
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.s8),
        ) {
            ThreadField(
                value = panel.draftOf(post.id),
                onValueChange = { onEvent(ThreadEvent.QaCommentDraftChanged(it)) },
                modifier = Modifier.weight(1f),
                type = ThreadFieldType.Multiline,
                placeholder = "写评论…",
                errorMessage = panel.error,
                fieldContentDescription = "写评论",
            )
            ThreadButton(
                text = "发送",
                onClick = { onEvent(ThreadEvent.SubmitQaComment(post.id)) },
                variant = ThreadButtonVariant.Secondary,
                size = ThreadButtonSize.Small,
                enabled = panel.draftOf(post.id).isNotBlank(),
                loading = panel.isSending(post.id),
            )
        }
    }
}

/**
 * C27 reaction bar: existing reactions as count chips plus one palette entry.
 *
 * The palette comes from the topic payload's `valid_reactions`; empty means the site has no
 * reaction plugin and the whole row is absent. Tap toggles; long-press opens who-reacted.
 */
@Composable
internal fun ReactionBar(
    post: ThreadPost,
    availableReactions: List<String>,
    paletteOpen: Boolean,
    usersState: ThreadReactionUsersState,
    onEvent: (ThreadEvent) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (availableReactions.isEmpty()) return
    val spacing = ThreadTheme.spacing
    val typography = ThreadTheme.typography
    val colors = ThreadTheme.colors
    val missing = availableReactions.filter { id -> post.reactions.none { it.id == id } }
    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = ThreadLayout.minTouchTarget)
                .horizontalScroll(rememberScrollState()),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.s8),
        ) {
            post.reactions.forEach { reaction ->
                val mine = post.myReaction == reaction.id
                ThreadChip(
                    label = "${reactionGlyph(reaction.id)} ${compactPostCount(reaction.count)}",
                    selected = mine,
                    onClick = { onEvent(ThreadEvent.ToggleReaction(post.id, reaction.id)) },
                    onLongClick = { onEvent(ThreadEvent.OpenReactionUsers(post.id)) },
                )
            }
            if (missing.isNotEmpty()) {
                Box {
                    ThreadIconButton(
                        contentDescription = "添加回应",
                        onClick = { onEvent(ThreadEvent.OpenReactionPalette(post.id)) },
                        variant = ThreadIconButtonVariant.Plain,
                        size = ThreadIconButtonSize.Small,
                        modifier = Modifier.testTag("reaction-palette-${post.id}"),
                    ) {
                        BasicText(
                            text = "＋",
                            style = typography.label.copy(color = colors.inkSecondary),
                        )
                    }
                    if (paletteOpen) {
                        Popup(
                            onDismissRequest = { onEvent(ThreadEvent.DismissReactionPalette) },
                            properties = PopupProperties(focusable = true),
                        ) {
                            ThreadSurface(
                                modifier = Modifier.width(184.dp),
                                level = ThreadSurfaceLevel.Raised,
                                contentPadding = spacing.s6,
                            ) {
                                missing.forEach { id ->
                                    SimpleMenuRow("${reactionGlyph(id)}  ${reactionLabel(id)}") {
                                        onEvent(ThreadEvent.DismissReactionPalette)
                                        onEvent(ThreadEvent.ToggleReaction(post.id, id))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        if (usersState.targetPostId == post.id) {
            ReactionUsersPanel(post = post, state = usersState, onEvent = onEvent)
        }
    }
}

@Composable
private fun ReactionUsersPanel(
    post: ThreadPost,
    state: ThreadReactionUsersState,
    onEvent: (ThreadEvent) -> Unit,
) {
    val colors = ThreadTheme.colors
    val spacing = ThreadTheme.spacing
    val typography = ThreadTheme.typography
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = spacing.s4)
            .testTag("reaction-users-${post.id}"),
        verticalArrangement = Arrangement.spacedBy(spacing.s4),
    ) {
        ThreadHairline()
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BasicText(
                text = "回应人",
                style = typography.label.copy(color = colors.inkSecondary),
                modifier = Modifier.weight(1f),
            )
            ThreadButton(
                text = "收起",
                onClick = { onEvent(ThreadEvent.DismissReactionUsers) },
                variant = ThreadButtonVariant.Ghost,
                size = ThreadButtonSize.Small,
            )
        }
        when {
            state.loading -> Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.s8),
            ) {
                ThreadSpinner(size = 16.dp)
                BasicText(
                    text = "正在加载回应人…",
                    style = typography.meta.copy(color = colors.inkMuted),
                )
            }

            state.error != null -> Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.s8),
            ) {
                BasicText(
                    text = state.error,
                    style = typography.meta.copy(color = colors.danger),
                )
                ThreadButton(
                    text = "重试",
                    onClick = { onEvent(ThreadEvent.OpenReactionUsers(post.id)) },
                    variant = ThreadButtonVariant.Ghost,
                    size = ThreadButtonSize.Small,
                )
            }

            state.groups.isEmpty() -> BasicText(
                text = "还没有人回应",
                style = typography.meta.copy(color = colors.inkMuted),
            )

            else -> state.groups.forEach { group ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(spacing.s8),
                ) {
                    BasicText(
                        text = "${reactionGlyph(group.id)} ${compactPostCount(group.count)}",
                        style = typography.label.copy(color = colors.inkSecondary),
                    )
                    BasicText(
                        text = group.users.joinToString("、") { it.name ?: it.username }
                            .ifBlank { "服务端未返回名单" },
                        style = typography.meta.copy(color = colors.inkMuted),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

/** The floor's action row: reply, quote, votes, like, downvote, save, boost, share. */
@Composable
internal fun PostActionBar(
    post: ThreadPost,
    state: ThreadState,
    onEvent: (ThreadEvent) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val spacing = ThreadTheme.spacing
    val dialect = state.dialect
    Column(modifier = modifier.fillMaxWidth()) {
        PostPolicyRow(post = post, onEvent = onEvent)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 44.dp)
                .horizontalScroll(rememberScrollState()),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.s4),
        ) {
            if (state.canCompose) {
                ThreadButton(
                    text = "回复",
                    onClick = { onEvent(ThreadEvent.ReplyTo(post.id)) },
                    variant = ThreadButtonVariant.Ghost,
                    size = ThreadButtonSize.Small,
                )
            }
            if (dialect.supportsQuote && state.canCompose) {
                ThreadButton(
                    text = "引用",
                    onClick = { onEvent(ThreadEvent.Quote(post.id)) },
                    variant = ThreadButtonVariant.Ghost,
                    size = ThreadButtonSize.Small,
                )
            }
            if (post.kind == PostKind.Original && dialect.supportsTopicVote) {
                state.header?.topicVote?.let { vote ->
                    TopicVoteControl(
                        vote = vote,
                        onVote = { onEvent(ThreadEvent.VoteTopic) },
                        onShowVoters = { onEvent(ThreadEvent.OpenTopicVoters) },
                    )
                }
            }
            if (dialect.supportsLike) {
                ThreadButton(
                    text = "${if (post.liked) "♥" else "♡"} ${dialect.likeLabel} " +
                        compactPostCount(post.likeCount),
                    onClick = { onEvent(ThreadEvent.ToggleLike(post.id)) },
                    onLongClick = { onEvent(ThreadEvent.OpenReactionPalette(post.id)) },
                    variant = if (post.liked) {
                        ThreadButtonVariant.Secondary
                    } else {
                        ThreadButtonVariant.Ghost
                    },
                    size = ThreadButtonSize.Small,
                    contentDescription = if (post.liked) {
                        "${dialect.likeLabel}，已赞，${compactPostCount(post.likeCount)}"
                    } else {
                        "${dialect.likeLabel}，${compactPostCount(post.likeCount)}"
                    },
                    modifier = Modifier.testTag("post-like-${post.id}"),
                )
            }
            if (dialect.supportsDownvote) {
                ThreadButton(
                    text = buildString {
                        append(if (post.downvoted) "✓ 已踩" else "踩")
                        if (post.downvoteCount > 0) append(" ${compactPostCount(post.downvoteCount)}")
                    },
                    onClick = { onEvent(ThreadEvent.DownvotePost(post.id)) },
                    variant = ThreadButtonVariant.Ghost,
                    size = ThreadButtonSize.Small,
                    enabled = !post.downvoted,
                    contentDescription = "点踩 ${post.authorName} 的这条回复",
                )
            }
            if (dialect.supportsSave) {
                ThreadButton(
                    text = if (post.saved) "★ 已收藏" else "☆ 收藏",
                    onClick = { onEvent(ThreadEvent.ToggleSaved(post.id)) },
                    variant = ThreadButtonVariant.Ghost,
                    size = ThreadButtonSize.Small,
                )
            }
            if (state.canAddBoost(post)) {
                ThreadButton(
                    text = "Boost",
                    onClick = { onEvent(ThreadEvent.OpenBoostComposer(post.id)) },
                    variant = ThreadButtonVariant.Ghost,
                    size = ThreadButtonSize.Small,
                    contentDescription = "为 ${post.authorName} 的这条回复发送 Boost",
                    modifier = Modifier.testTag(BOOST_ADD_TAG),
                )
            }
            ThreadButton(
                text = "分享",
                onClick = { onEvent(ThreadEvent.SharePost(post.id)) },
                variant = ThreadButtonVariant.Ghost,
                size = ThreadButtonSize.Small,
            )
        }
    }
}

private fun reactionGlyph(id: String): String = REACTION_GLYPHS[id] ?: ":$id:"

private fun reactionLabel(id: String): String = REACTION_LABELS[id] ?: id

private val REACTION_GLYPHS: Map<String, String> = mapOf(
    "heart" to "♥",
    "+1" to "👍",
    "-1" to "👎",
    "laughing" to "😄",
    "open_mouth" to "😮",
    "clap" to "👏",
    "confetti_ball" to "🎊",
    "hugs" to "🤗",
    "tada" to "🎉",
    "eyes" to "👀",
    "rocket" to "🚀",
    "thinking" to "🤔",
    "sob" to "😭",
    "fire" to "🔥",
    "100" to "💯",
)

private val REACTION_LABELS: Map<String, String> = mapOf(
    "heart" to "喜欢",
    "+1" to "赞",
    "-1" to "踩",
    "laughing" to "好笑",
    "open_mouth" to "惊讶",
    "clap" to "鼓掌",
    "confetti_ball" to "撒花",
    "hugs" to "拥抱",
    "eyes" to "围观",
    "rocket" to "火箭",
    "thinking" to "思考",
    "sob" to "大哭",
    "fire" to "火",
)
