package ai.saniou.thread.feature.thread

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
import ai.saniou.coreui.components.content.ThreadRichBody
import ai.saniou.coreui.components.patterns.ThreadPopoverEntry
import ai.saniou.coreui.components.patterns.ThreadPopoverMenu
import ai.saniou.coreui.components.patterns.threadPointerActions
import ai.saniou.coreui.components.primitives.ThreadAvatar
import ai.saniou.coreui.components.primitives.ThreadAvatarSize
import ai.saniou.coreui.components.primitives.ThreadBadge
import ai.saniou.coreui.components.primitives.ThreadBadgeTone
import ai.saniou.coreui.components.primitives.ThreadButton
import ai.saniou.coreui.components.primitives.ThreadButtonSize
import ai.saniou.coreui.components.primitives.ThreadButtonVariant
import ai.saniou.coreui.components.primitives.ThreadDivider
import ai.saniou.coreui.components.primitives.ThreadDividerInset
import ai.saniou.coreui.components.primitives.ThreadIconButton
import ai.saniou.coreui.components.primitives.ThreadIconButtonSize
import ai.saniou.coreui.components.primitives.ThreadTag
import ai.saniou.coreui.components.theme.ThreadTheme
import ai.saniou.thread.domain.model.block.BlockHideMode
import ai.saniou.thread.feature.block.BlockedRowPlaceholder
import ai.saniou.thread.feature.block.LocalBlockHideMode
import ai.saniou.thread.feature.block.rowBlockReveal


@Composable
internal fun PostActionBar(
    post: ThreadPost,
    state: ThreadState,
    onEvent: (ThreadEvent) -> Unit,
) {
    val spacing = ThreadTheme.spacing
    val typography = ThreadTheme.typography
    val colors = ThreadTheme.colors
    val dialect = state.dialect
    val reading = LocalThreadReading.current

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
                        onClick = { onEvent(ThreadEvent.TogglePolicy(post.id)) },
                        text = "接受约定",
                        variant = ThreadButtonVariant.Secondary,
                        size = ThreadButtonSize.Compact,
                        modifier = Modifier.testTag(POST_POLICY_ACTION_TAG),
                    )
                } else if (policy.canRevoke) {
                    ThreadButton(
                        onClick = { onEvent(ThreadEvent.TogglePolicy(post.id)) },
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
                onClick = { onEvent(ThreadEvent.ReplyTo(post.id)) },
                text = "↩ 回复",
                variant = ThreadButtonVariant.Quiet,
                size = ThreadButtonSize.Compact,
            )
        }
        if (dialect.supportsQuote && state.canCompose) {
            ThreadButton(
                onClick = { onEvent(ThreadEvent.Quote(post.id)) },
                text = "❝ 引用",
                variant = ThreadButtonVariant.Quiet,
                size = ThreadButtonSize.Compact,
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
            // A long press on the like opens the reaction palette (reference action bar);
            // the tap still toggles the like, and the palette's own "＋" stays available.
            Box {
                ThreadButton(
                    onClick = { onEvent(ThreadEvent.ToggleLike(post.id)) },
                    onLongClick = {
                        onEvent(ThreadEvent.OpenReactionPalette(post.id))
                    },
                    modifier = Modifier.testTag("post-like-${post.id}"),
                    text = "${if (post.liked) "♥" else "♡"} ${dialect.likeLabel} " +
                        compactPostCount(post.likeCount),
                    variant = if (post.liked) {
                        ThreadButtonVariant.Secondary
                    } else {
                        ThreadButtonVariant.Quiet
                    },
                    size = ThreadButtonSize.Compact,
                    contentDescription = if (post.liked) {
                        "${dialect.likeLabel}，已赞，${compactPostCount(post.likeCount)}"
                    } else {
                        "${dialect.likeLabel}，${compactPostCount(post.likeCount)}"
                    },
                )
            }
        }
        if (dialect.supportsDownvote) {
            // Tieba 踩: the ack carries no count, so the label keeps the last server-reported
            // `disagreeCount` and the state only records that the action was accepted.
            ThreadButton(
                onClick = { onEvent(ThreadEvent.DownvotePost(post.id)) },
                text = buildString {
                    append(if (post.downvoted) "✓ 已踩" else "👎 踩")
                    if (post.downvoteCount > 0) append(" ${compactPostCount(post.downvoteCount)}")
                },
                variant = ThreadButtonVariant.Quiet,
                size = ThreadButtonSize.Compact,
                enabled = !post.downvoted,
                contentDescription = "点踩 ${post.authorName} 的这条回复",
            )
        }
        if (dialect.supportsSave) {
            ThreadButton(
                onClick = { onEvent(ThreadEvent.ToggleSaved(post.id)) },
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
                onClick = { onEvent(ThreadEvent.OpenBoostComposer(post.id)) },
                text = "Boost",
                variant = ThreadButtonVariant.Quiet,
                size = ThreadButtonSize.Compact,
                contentDescription = "为 ${post.authorName} 的这条回复发送 Boost",
                modifier = Modifier.testTag(BOOST_ADD_TAG),
            )
        }
        ThreadButton(
            onClick = { onEvent(ThreadEvent.SharePost(post.id)) },
            text = "⤴ 分享",
            variant = ThreadButtonVariant.Quiet,
            size = ThreadButtonSize.Compact,
        )
        Spacer(Modifier.weight(1f))
        ThreadPopoverMenu(
            expanded = state.menuPostId == post.id,
            onDismissRequest = { onEvent(ThreadEvent.DismissMenu) },
            items = postMenuItems(post, state, onEvent, reading),
            anchor = {
                ThreadIconButton(
                    contentDescription = "更多操作",
                    onClick = { onEvent(ThreadEvent.OpenMenu(post.id)) },
                    size = ThreadIconButtonSize.Compact,
                ) { Text("⋯", style = typography.label, color = colors.inkSecondary) }
            },
        )
        }
    }
}

private fun postMenuItems(
    post: ThreadPost,
    state: ThreadState,
    onEvent: (ThreadEvent) -> Unit,
    reading: ThreadReadingActions,
): List<ThreadPopoverEntry> = buildList {
    add(ThreadPopoverEntry.Item("复制链接", { onEvent(ThreadEvent.CopyPostLink(post.id)) }))
    add(ThreadPopoverEntry.Item("分享", { onEvent(ThreadEvent.SharePost(post.id)) }))
    // 在浏览器打开: this floor's own permalink, only when the source delivered one. The
    // topic link is the header's action; a floor without a link gets no entry here.
    if (post.link.isNotBlank()) {
        add(
            ThreadPopoverEntry.Item(
                label = "在浏览器打开",
                onClick = { onEvent(OpenExternalUrl(post.link)) },
            ),
        )
    }
    if (post.canViewEditHistory) {
        add(ThreadPopoverEntry.Item("编辑历史", { reading.openRevisions(post) }))
    }
    if (state.dialect.supportsTopicViewFilters && post.authorName.isNotBlank()) {
        add(
            ThreadPopoverEntry.Item(
                label = "只看 @${post.authorName}",
                onClick = {
                    onEvent(
                        SetThreadViewFilter(ThreadViewFilter.user(post.authorName)),
                    )
                },
            ),
        )
    }
    if (post.canAcceptAnswer || post.acceptedAnswer) {
        add(
            ThreadPopoverEntry.Item(
                label = if (post.acceptedAnswer) "取消采纳答案" else "采纳为答案",
                onClick = { onEvent(ThreadEvent.ToggleAcceptedAnswer(post.id)) },
            ),
        )
    }
    if (state.dialect.supportsReport && post.canReport) {
        add(ThreadPopoverEntry.Item("举报", { onEvent(ThreadEvent.ReportPost(post.id)) }))
    }
    add(ThreadPopoverEntry.Item("屏蔽作者", { onEvent(ThreadEvent.BlockAuthor(post.id)) }))
    if (post.canEdit || post.canDelete) {
        add(ThreadPopoverEntry.Divider)
    }
    if (post.canRecover) {
        add(
            ThreadPopoverEntry.Item(
                label = "恢复",
                onClick = { onEvent(ThreadEvent.RecoverPost(post.id)) },
            ),
        )
    }
    if (post.canEdit) {
        add(ThreadPopoverEntry.Item("编辑", { onEvent(ThreadEvent.EditPost(post.id)) }))
    }
    if (post.canDelete) {
        add(
            ThreadPopoverEntry.Item(
                label = "删除",
                onClick = { onEvent(ThreadEvent.RequestDeletePost(post.id)) },
                destructive = true,
            ),
        )
    }
}

private const val POST_POLICY_ROW_TAG = "thread-post-policy"
private const val POST_POLICY_ACTION_TAG = "thread-post-policy-action"

internal fun PostBadgeTone.toBadgeTone(): ThreadBadgeTone = when (this) {
    PostBadgeTone.Neutral -> ThreadBadgeTone.Neutral
    PostBadgeTone.Accent -> ThreadBadgeTone.Accent
    PostBadgeTone.Warn -> ThreadBadgeTone.Warn
    PostBadgeTone.Ok -> ThreadBadgeTone.Ok
    PostBadgeTone.Danger -> ThreadBadgeTone.Danger
    PostBadgeTone.Source -> ThreadBadgeTone.Source
}
