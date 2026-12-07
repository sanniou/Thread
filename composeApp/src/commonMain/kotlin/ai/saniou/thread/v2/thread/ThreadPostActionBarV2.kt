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


@Composable
internal fun PostActionBarV2(
    post: ThreadPostV2,
    state: ThreadStateV2,
    onEvent: (ThreadEventV2) -> Unit,
) {
    val spacing = ThreadThemeV2.spacing
    val typography = ThreadThemeV2.typography
    val colors = ThreadThemeV2.colors
    val dialect = state.dialect
    val reading = LocalThreadReadingV2.current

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
            items = postMenuItems(post, state, onEvent, reading),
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

private fun postMenuItems(
    post: ThreadPostV2,
    state: ThreadStateV2,
    onEvent: (ThreadEventV2) -> Unit,
    reading: ThreadReadingActionsV2,
): List<ThreadPopoverEntryV2> = buildList {
    add(ThreadPopoverEntryV2.Item("复制链接", { onEvent(ThreadEventV2.CopyPostLink(post.id)) }))
    add(ThreadPopoverEntryV2.Item("分享", { onEvent(ThreadEventV2.SharePost(post.id)) }))
    // 在浏览器打开: this floor's own permalink, only when the source delivered one. The
    // topic link is the header's action; a floor without a link gets no entry here.
    if (post.link.isNotBlank()) {
        add(
            ThreadPopoverEntryV2.Item(
                label = "在浏览器打开",
                onClick = { onEvent(OpenExternalUrl(post.link)) },
            ),
        )
    }
    if (post.canViewEditHistory) {
        add(ThreadPopoverEntryV2.Item("编辑历史", { reading.openRevisions(post) }))
    }
    if (state.dialect.supportsTopicViewFilters && post.authorName.isNotBlank()) {
        add(
            ThreadPopoverEntryV2.Item(
                label = "只看 @${post.authorName}",
                onClick = {
                    onEvent(
                        SetThreadViewFilter(ThreadViewFilterV2.user(post.authorName)),
                    )
                },
            ),
        )
    }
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

private const val POST_POLICY_ROW_TAG = "thread-post-policy"
private const val POST_POLICY_ACTION_TAG = "thread-post-policy-action"

internal fun PostBadgeToneV2.toBadgeTone(): ThreadBadgeTone = when (this) {
    PostBadgeToneV2.Neutral -> ThreadBadgeTone.Neutral
    PostBadgeToneV2.Accent -> ThreadBadgeTone.Accent
    PostBadgeToneV2.Warn -> ThreadBadgeTone.Warn
    PostBadgeToneV2.Ok -> ThreadBadgeTone.Ok
    PostBadgeToneV2.Danger -> ThreadBadgeTone.Danger
    PostBadgeToneV2.Source -> ThreadBadgeTone.Source
}
