package ai.saniou.thread.v2.thread

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.clickable
import kotlinx.coroutines.delay
import androidx.compose.ui.semantics.Role
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ai.saniou.coreui.v2.content.ThreadRichBodyV2
import ai.saniou.coreui.v2.patterns.ThreadPopoverEntryV2
import ai.saniou.coreui.v2.patterns.ThreadPopoverMenu
import ai.saniou.coreui.v2.patterns.threadPointerActionsV2
import ai.saniou.coreui.v2.primitives.ThreadAvatar
import ai.saniou.coreui.v2.primitives.ThreadAvatarSizeV2
import ai.saniou.coreui.v2.primitives.ThreadBadge
import ai.saniou.coreui.v2.primitives.ThreadBadgeTone
import ai.saniou.coreui.v2.primitives.ThreadButton
import ai.saniou.coreui.v2.primitives.ThreadButtonSize
import ai.saniou.coreui.v2.primitives.ThreadButtonVariant
import ai.saniou.coreui.v2.primitives.ThreadDivider
import ai.saniou.coreui.v2.primitives.ThreadDividerInset
import ai.saniou.coreui.v2.primitives.ThreadIconButton
import ai.saniou.coreui.v2.primitives.ThreadIconButtonSizeV2
import ai.saniou.coreui.v2.primitives.ThreadTag
import ai.saniou.coreui.v2.theme.ThreadThemeV2
import ai.saniou.thread.domain.model.block.BlockHideMode
import ai.saniou.thread.v2.block.BlockedRowPlaceholderV2
import ai.saniou.thread.v2.block.LocalBlockHideModeV2
import ai.saniou.thread.v2.block.rowBlockRevealV2

/**
 * C25 PostItem: the reading atom.
 *
 * One header (dialect identity), one selectable body, media/quote/poll slots,
 * nested replies and exactly one [PostActionBarV2]. The header never repeats the
 * post actions, and the action bar is never duplicated at the bottom of the page.
 */
@Composable
internal fun ThreadPostItemV2(
    post: ThreadPostV2,
    state: ThreadStateV2,
    onEvent: (ThreadEventV2) -> Unit,
    onAuthorClick: ((String) -> Unit)? = null,
) {
    val colors = ThreadThemeV2.colors
    val spacing = ThreadThemeV2.spacing
    val typography = ThreadThemeV2.typography
    val dialect = state.dialect
    val longBody = post.body.length > ThreadStateV2.LONG_POST_CHAR_LIMIT
    val expanded = state.isBodyExpanded(post.id)

    // A jump target is highlighted for a moment; the flag is cleared by the page's scroll
    // effect, so the highlight never sticks to a post the reader scrolled past.
    var highlighted by remember(post.id, state.highlightPostId) {
        mutableStateOf(post.id == state.highlightPostId)
    }
    LaunchedEffect(highlighted) {
        if (highlighted) {
            delay(HIGHLIGHT_MS)
            highlighted = false
        }
    }

    // A floor the reader's own rules hide keeps its place and prints a placeholder. The body,
    // the media, the quote and the nested rows are not composed at all until the reader
    // reveals it, so nothing can leak through a sub-slot.
    val reveal = rowBlockRevealV2()
    val hideMode = LocalBlockHideModeV2.current
    val blockedReason = post.blockedReason
    if (blockedReason != null && !reveal.isRevealed(post.id)) {
        // 完全隐藏: the row is not laid out at all. The page's banner still counts it, so the
        // reader is told how many rows their rules removed instead of seeing a silent gap.
        if (hideMode == BlockHideMode.HIDDEN) return
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = spacing.s4),
        ) {
            BlockedRowPlaceholderV2(
                reason = blockedReason,
                onReveal = { reveal.reveal(post.id) },
            )
        }
        ThreadDivider(inset = ThreadDividerInset.Start16)
        return
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (highlighted) Modifier.background(colors.accentSoft) else Modifier)
            .testTag("thread-post-${post.id}")
            // Right-click anywhere on the floor opens the same menu the `⋯` button
            // opens; the reducer's `menuPostId` keeps one menu open at a time.
            .threadPointerActionsV2(
                onSecondaryClick = { onEvent(ThreadEventV2.OpenMenu(post.id)) },
            )
            .padding(vertical = if (state.variant == ThreadVariantV2.Article) spacing.s6 else spacing.s5),
    ) {
        PostHeaderV2(post = post, state = state, onAuthorClick = onAuthorClick)
        Spacer(Modifier.height(spacing.s3))
        // A deleted floor keeps its place in the stream: the server still lists it, so the
        // reader shows the placeholder instead of a body the site no longer serves.
        if (post.isDeleted) {
            Text(
                text = "该楼层已删除",
                style = typography.meta,
                color = colors.inkMuted,
                modifier = Modifier.testTag("thread-post-deleted-${post.id}"),
            )
        } else SelectionContainer {
            Column {
                if (state.sourceMode) {
                    // Source mode shows the connector's exact Markdown, not a second
                    // rendering of it: the gutter must line up with what was delivered.
                    ThreadSourceBodyV2(post = post)
                } else {
                    ThreadRichBodyV2(
                        source = post.body,
                        style = if (state.variant == ThreadVariantV2.Article) {
                            typography.articleBody
                        } else {
                            typography.postBody
                        },
                        color = colors.ink,
                        maxLines = if (longBody && !expanded) 12 else Int.MAX_VALUE,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (longBody) {
                        ThreadButton(
                            onClick = { onEvent(ThreadEventV2.ToggleBodyExpanded(post.id)) },
                            text = if (expanded) "收起" else "展开全文",
                            variant = ThreadButtonVariant.Quiet,
                            size = ThreadButtonSize.Compact,
                        )
                    }
                }
            }
        }
        post.quote?.let { quote ->
            Spacer(Modifier.height(spacing.s3))
            QuoteBlockV2(quote = quote)
        }
        if (post.images.isNotEmpty()) {
            Spacer(Modifier.height(spacing.s3))
            PostMediaGridV2(images = post.images)
        }
        if (post.media.isNotEmpty()) {
            Spacer(Modifier.height(spacing.s3))
            PostMediaClipsV2(clips = post.media)
        }
        if (dialect.supportsPoll && post.poll != null) {
            Spacer(Modifier.height(spacing.s3))
            PollBlockV2(
                poll = post.poll,
                selection = state.pollSelection(post),
                canVote = dialect.supportsPollVoting,
                submitting = post.id in state.pollSubmitting,
                onToggle = { optionId -> onEvent(ThreadEventV2.TogglePollOption(post.id, optionId)) },
                onSubmit = { onEvent(ThreadEventV2.SubmitPollVote(post.id)) },
            )
        }
        if (post.boosts.isNotEmpty()) {
            Spacer(Modifier.height(spacing.s3))
            BoostBlockV2(post = post, state = state, onEvent = onEvent)
        }
        // Q&A votes sit above the action bar: the count belongs to the answer's own content.
        if (dialect.supportsPostVoting && post.voting != null) {
            PostVoteControlV2(
                voting = post.voting,
                onVote = { direction -> onEvent(ThreadEventV2.VotePost(post.id, direction)) },
                onShowVoters = { onEvent(ThreadEventV2.OpenQaVoters(post.id)) },
            )
            QaCommentsToggleV2(post = post, state = state, onEvent = onEvent)
            QaCommentsBlockV2(post = post, state = state, onEvent = onEvent)
            QaVotersPanelV2(
                state = state.qaVoters.takeIf { it.targetPostId == post.id }
                    ?: ThreadQaVotersStateV2(),
                onDismiss = { onEvent(ThreadEventV2.DismissQaVoters) },
            )
        }
        NestedRepliesV2(post = post, state = state, onEvent = onEvent)
        if (state.variant != ThreadVariantV2.Article) {
            if (state.availableReactions.isNotEmpty()) {
                Spacer(Modifier.height(spacing.s2))
                ReactionBarV2(
                    post = post,
                    availableReactions = state.availableReactions,
                    paletteOpen = state.reactionPalettePostId == post.id,
                    usersState = state.reactionUsers,
                    onEvent = onEvent,
                )
            }
            Spacer(Modifier.height(spacing.s2))
            PostActionBarV2(post = post, state = state, onEvent = onEvent)
            if (post.kind == PostKindV2.Original) {
                TopicVotersPanelV2(
                    state = state.topicVoters,
                    onDismiss = { onEvent(ThreadEventV2.DismissTopicVoters) },
                )
            }
        }
    }
    ThreadDivider(inset = ThreadDividerInset.Start16)
}

@Composable
private fun PostHeaderV2(
    post: ThreadPostV2,
    state: ThreadStateV2,
    onAuthorClick: ((String) -> Unit)? = null,
) {
    val colors = ThreadThemeV2.colors
    val spacing = ThreadThemeV2.spacing
    val typography = ThreadThemeV2.typography
    val header = state.header
    val identity = state.identityLabel(post)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (onAuthorClick != null) {
                    Modifier
                        .clickable(role = Role.Button) { onAuthorClick(post.authorId) }
                        .semantics {
                            contentDescription = "打开 ${post.authorName} 的用户主页"
                        }
                } else {
                    Modifier
                },
            ),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(spacing.s3),
    ) {
        ThreadAvatar(
            name = post.authorName,
            size = ThreadAvatarSizeV2.Md,
            source = if (post.kind == PostKindV2.Original) header?.accent else null,
            contentDescription = "${post.authorName} 的头像",
        )
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.s2),
            ) {
                Text(
                    text = post.authorName,
                    style = typography.label,
                    color = colors.ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                post.identityBadges.take(3).forEach { badge ->
                    ThreadBadge(text = badge.label, tone = badge.tone.toBadgeTone())
                }
                if (post.acceptedAnswer) {
                    ThreadBadge(text = "已采纳", tone = ThreadBadgeTone.Ok)
                }
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.s2),
            ) {
                Text(
                    text = post.timeLabel,
                    style = typography.meta,
                    color = colors.inkMuted,
                    maxLines = 1,
                )
                if (post.edited) {
                    Text(
                        text = "已编辑",
                        style = typography.micro,
                        color = colors.inkMuted,
                        maxLines = 1,
                    )
                }
            }
        }
        Column(horizontalAlignment = Alignment.End) {
            if (identity != null) {
                ThreadTag(text = identity)
            }
        }
    }
}

@Composable
private fun QuoteBlockV2(quote: PostQuoteV2) {
    val colors = ThreadThemeV2.colors
    val spacing = ThreadThemeV2.spacing
    val typography = ThreadThemeV2.typography
    var expanded by remember(quote.postId) { mutableStateOf(false) }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min)
            .background(colors.surfaceSunken),
    ) {
        Box(
            Modifier
                .width(2.dp)
                .fillMaxHeight()
                .background(colors.accent),
        )
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = spacing.s3, vertical = spacing.s2),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.s2),
            ) {
                Text(
                    text = quote.authorName,
                    style = typography.meta,
                    color = colors.inkSecondary,
                    maxLines = 1,
                )
                quote.refLabel?.let { ThreadTag(text = it) }
                Spacer(Modifier.weight(1f))
                ThreadButton(
                    onClick = { expanded = !expanded },
                    text = if (expanded) "收起" else "展开",
                    variant = ThreadButtonVariant.Quiet,
                    size = ThreadButtonSize.Compact,
                )
            }
            Text(
                text = quote.excerpt,
                style = typography.uiBody,
                color = colors.inkSecondary,
                maxLines = if (expanded) Int.MAX_VALUE else 3,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/**
 * C26 PostActionBar: `Reply · Quote · Like(count) · Save · Share · ⋯`.
 *
 * Quote only exists when the dialect supports it; like uses the dialect word
 * (`赞/Agree/♥`). Optimistic state is painted immediately; the reducer rolls it
 * back if the store reports failure.
 */
@Composable
private fun PostActionBarV2(
    post: ThreadPostV2,
    state: ThreadStateV2,
    onEvent: (ThreadEventV2) -> Unit,
) {
    val spacing = ThreadThemeV2.spacing
    val typography = ThreadThemeV2.typography
    val colors = ThreadThemeV2.colors
    val dialect = state.dialect

    Column(modifier = Modifier.fillMaxWidth()) {
        // `discourse-policy`: the floor's own agreement row, above the action bar.
        post.policy?.takeIf { it.isVisible }?.let { policy ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = spacing.s1)
                    .testTag(POST_POLICY_ROW_TAG),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.s2),
            ) {
                Text(
                    text = when {
                        policy.accepted -> "已接受本楼约定"
                        policy.revoked -> "已撤销接受本楼约定"
                        else -> "本楼包含需要接受的约定"
                    },
                    style = typography.meta,
                    color = if (policy.accepted) colors.ok else colors.inkSecondary,
                )
                if (policy.canAccept) {
                    ThreadButton(
                        onClick = { onEvent(ThreadEventV2.TogglePolicy(post.id)) },
                        text = "接受约定",
                        variant = ThreadButtonVariant.Secondary,
                        size = ThreadButtonSize.Compact,
                        modifier = Modifier.testTag(POST_POLICY_ACTION_TAG),
                    )
                } else if (policy.canRevoke) {
                    ThreadButton(
                        onClick = { onEvent(ThreadEventV2.TogglePolicy(post.id)) },
                        text = "撤销接受",
                        variant = ThreadButtonVariant.Quiet,
                        size = ThreadButtonSize.Compact,
                        modifier = Modifier.testTag(POST_POLICY_ACTION_TAG),
                    )
                }
            }
        }
        Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 44.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.s1),
    ) {
        if (state.canCompose) {
            ThreadButton(
                onClick = { onEvent(ThreadEventV2.ReplyTo(post.id)) },
                text = "↩ 回复",
                variant = ThreadButtonVariant.Quiet,
                size = ThreadButtonSize.Compact,
            )
        }
        if (dialect.supportsQuote && state.canCompose) {
            ThreadButton(
                onClick = { onEvent(ThreadEventV2.Quote(post.id)) },
                text = "❝ 引用",
                variant = ThreadButtonVariant.Quiet,
                size = ThreadButtonSize.Compact,
            )
        }
        if (post.kind == PostKindV2.Original && dialect.supportsTopicVote) {
            state.header?.topicVote?.let { vote ->
                TopicVoteControlV2(
                    vote = vote,
                    onVote = { onEvent(ThreadEventV2.VoteTopic) },
                    onShowVoters = { onEvent(ThreadEventV2.OpenTopicVoters) },
                )
            }
        }
        if (dialect.supportsLike) {
            // A long press on the like opens the reaction palette (reference action bar);
            // the tap still toggles the like, and the palette's own "＋" stays available.
            Box {
                ThreadButton(
                    onClick = { onEvent(ThreadEventV2.ToggleLike(post.id)) },
                    onLongClick = {
                        onEvent(ThreadEventV2.OpenReactionPalette(post.id))
                    },
                    modifier = Modifier.testTag("post-like-${post.id}"),
                    text = "${if (post.liked) "♥" else "♡"} ${dialect.likeLabel} " +
                        compactPostCountV2(post.likeCount),
                    variant = if (post.liked) {
                        ThreadButtonVariant.Secondary
                    } else {
                        ThreadButtonVariant.Quiet
                    },
                    size = ThreadButtonSize.Compact,
                    contentDescription = if (post.liked) {
                        "${dialect.likeLabel}，已赞，${compactPostCountV2(post.likeCount)}"
                    } else {
                        "${dialect.likeLabel}，${compactPostCountV2(post.likeCount)}"
                    },
                )
            }
        }
        if (dialect.supportsDownvote) {
            // Tieba 踩: the ack carries no count, so the label keeps the last server-reported
            // `disagreeCount` and the state only records that the action was accepted.
            ThreadButton(
                onClick = { onEvent(ThreadEventV2.DownvotePost(post.id)) },
                text = buildString {
                    append(if (post.downvoted) "✓ 已踩" else "👎 踩")
                    if (post.downvoteCount > 0) append(" ${compactPostCountV2(post.downvoteCount)}")
                },
                variant = ThreadButtonVariant.Quiet,
                size = ThreadButtonSize.Compact,
                enabled = !post.downvoted,
                contentDescription = "点踩 ${post.authorName} 的这条回复",
            )
        }
        if (dialect.supportsSave) {
            ThreadButton(
                onClick = { onEvent(ThreadEventV2.ToggleSaved(post.id)) },
                text = if (post.saved) "★ 已收藏" else "☆ 收藏",
                variant = ThreadButtonVariant.Quiet,
                size = ThreadButtonSize.Compact,
            )
        }
        // Boost is the site's own amplification gesture, not a reaction: it opens a sheet that
        // publishes a standalone body. It is offered only when the site advertises the plugin
        // *and* this post still accepts one — a post whose boost the reader already gave says
        // `can_boost: false` and gets no entry.
        if (state.canAddBoost(post)) {
            ThreadButton(
                onClick = { onEvent(ThreadEventV2.OpenBoostComposer(post.id)) },
                text = "Boost",
                variant = ThreadButtonVariant.Quiet,
                size = ThreadButtonSize.Compact,
                contentDescription = "为 ${post.authorName} 的这条回复发送 Boost",
                modifier = Modifier.testTag(BOOST_ADD_TAG),
            )
        }
        ThreadButton(
            onClick = { onEvent(ThreadEventV2.SharePost(post.id)) },
            text = "⤴ 分享",
            variant = ThreadButtonVariant.Quiet,
            size = ThreadButtonSize.Compact,
        )
        Spacer(Modifier.weight(1f))
        ThreadPopoverMenu(
            expanded = state.menuPostId == post.id,
            onDismissRequest = { onEvent(ThreadEventV2.DismissMenu) },
            items = postMenuItems(post, state, onEvent),
            anchor = {
                ThreadIconButton(
                    contentDescription = "更多操作",
                    onClick = { onEvent(ThreadEventV2.OpenMenu(post.id)) },
                    size = ThreadIconButtonSizeV2.Compact,
                ) { Text("⋯", style = typography.label, color = colors.inkSecondary) }
            },
        )
        }
    }
}

private const val POST_POLICY_ROW_TAG = "thread-post-policy"
private const val POST_POLICY_ACTION_TAG = "thread-post-policy-action"

private fun postMenuItems(
    post: ThreadPostV2,
    state: ThreadStateV2,
    onEvent: (ThreadEventV2) -> Unit,
): List<ThreadPopoverEntryV2> = buildList {
    add(ThreadPopoverEntryV2.Item("复制链接", { onEvent(ThreadEventV2.CopyPostLink(post.id)) }))
    add(ThreadPopoverEntryV2.Item("分享", { onEvent(ThreadEventV2.SharePost(post.id)) }))
    if (post.canAcceptAnswer || post.acceptedAnswer) {
        add(
            ThreadPopoverEntryV2.Item(
                label = if (post.acceptedAnswer) "取消采纳答案" else "采纳为答案",
                onClick = { onEvent(ThreadEventV2.ToggleAcceptedAnswer(post.id)) },
            ),
        )
    }
    if (state.dialect.supportsReport && post.canReport) {
        add(ThreadPopoverEntryV2.Item("举报", { onEvent(ThreadEventV2.ReportPost(post.id)) }))
    }
    add(ThreadPopoverEntryV2.Item("屏蔽作者", { onEvent(ThreadEventV2.BlockAuthor(post.id)) }))
    if (post.canEdit || post.canDelete) {
        add(ThreadPopoverEntryV2.Divider)
    }
    if (post.canRecover) {
        add(
            ThreadPopoverEntryV2.Item(
                label = "恢复",
                onClick = { onEvent(ThreadEventV2.RecoverPost(post.id)) },
            ),
        )
    }
    if (post.canEdit) {
        add(ThreadPopoverEntryV2.Item("编辑", { onEvent(ThreadEventV2.EditPost(post.id)) }))
    }
    if (post.canDelete) {
        add(
            ThreadPopoverEntryV2.Item(
                label = "删除",
                onClick = { onEvent(ThreadEventV2.RequestDeletePost(post.id)) },
                destructive = true,
            ),
        )
    }
}

private fun PostBadgeToneV2.toBadgeTone(): ThreadBadgeTone = when (this) {
    PostBadgeToneV2.Neutral -> ThreadBadgeTone.Neutral
    PostBadgeToneV2.Accent -> ThreadBadgeTone.Accent
    PostBadgeToneV2.Warn -> ThreadBadgeTone.Warn
    PostBadgeToneV2.Ok -> ThreadBadgeTone.Ok
    PostBadgeToneV2.Danger -> ThreadBadgeTone.Danger
    PostBadgeToneV2.Source -> ThreadBadgeTone.Source
}

private const val HIGHLIGHT_MS = 1_400L
