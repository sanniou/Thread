package ai.saniou.thread.ui.pages.channels

import ai.saniou.coreui.design.primitives.ThreadAvatar
import ai.saniou.coreui.design.primitives.ThreadButton
import ai.saniou.coreui.design.primitives.ThreadButtonSize
import ai.saniou.coreui.design.primitives.ThreadButtonVariant
import ai.saniou.coreui.design.primitives.ThreadIcon
import ai.saniou.coreui.design.primitives.ThreadIconName
import ai.saniou.coreui.design.primitives.ThreadIconButton
import ai.saniou.coreui.design.primitives.ThreadIconButtonSize
import ai.saniou.coreui.design.primitives.ThreadIconButtonVariant
import ai.saniou.coreui.design.primitives.ThreadSurface
import ai.saniou.coreui.design.tokens.ThreadLayout
import ai.saniou.coreui.design.tokens.ThreadTheme
import ai.saniou.coreui.design.tokens.threadReadingMeasure
import ai.saniou.thread.feature.thread.LocalThreadReading
import ai.saniou.thread.feature.thread.ThreadEvent
import ai.saniou.thread.feature.thread.CopyPostBody
import ai.saniou.thread.feature.thread.ThreadNestedReply
import ai.saniou.thread.feature.thread.ThreadPost
import ai.saniou.thread.feature.thread.ThreadState
import ai.saniou.thread.feature.block.BlockReveal
import ai.saniou.thread.feature.block.LocalBlockHideMode
import ai.saniou.thread.feature.block.rowBlockReveal
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties

/**
 * One floor of contract §7.2.
 *
 * The header keeps `#N` in a fixed 32dp gutter left of the avatar, then the author in
 * `bodyStrong`, the server's own badges and time, and the actions right-aligned: the like
 * control paints the real `liked` flag as a filled or outline thumb and prints the real count.
 * A per-floor 回复 glyph targets that floor; the dock shows the chosen target. The body stops
 * at the 68-character measure and starts on the same 16dp gutter as the title.
 */
@Composable
internal fun PostFloor(
    post: ThreadPost,
    supportsLike: Boolean,
    likeLabel: String,
    /**
     * Source-resolved identity chip (`#12` for a floor, `No.69920996` for NMB).
     *
     * Never assume `#<floor>`: an NMB reply's id is an identity, not an ordinal, and
     * printing `#` in front of it clipped `#699` out of an 8-digit post id.
     */
    identityLabel: String? = post.postLabel
        ?: post.floor?.takeIf { it > 0 }?.let { "#$it" },
    /**
     * Whether this source paints an author portrait.
     *
     * A source without portrait URLs (NMB) keeps the text column on the same gutter but draws
     * no initials disc: the disc would be an image stand-in the payload never backed.
     */
    showsAuthorAvatar: Boolean = true,
    /** True when the dialect has a reply endpoint; hides the per-floor 回复 glyph otherwise. */
    canReply: Boolean = false,
    /** The dialect's poll-vote capability; false renders the poll read-only. */
    supportsPollVoting: Boolean = true,
    /** The source has a report path; a nested row only shows 举报 when true. */
    supportsReport: Boolean = false,
    /** The source can quote a floor and the reader can compose; gates 引用 in the menu. */
    canQuote: Boolean = false,
    /** The source's 楼中楼 endpoint accepts its own like (`opAgree obj_type=2`). */
    supportsNestedActions: Boolean = false,
    nested: List<ThreadNestedReply> = emptyList(),
    nestedTotal: Int = 0,
    canLoadNested: Boolean = false,
    /** Opens the real profile surface for an author id on the current source. */
    onOpenProfile: ((String) -> Unit)? = null,
    /**
     * In-body `>>No.N` references. The host resolves them through the source's reference
     * endpoint; null keeps the references as prose (previews and tests).
     */
    onQuoteRef: ((Long) -> Unit)? = null,
    onEvent: (ThreadEvent) -> Unit,
    state: ThreadState? = null,
) {
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val spacing = ThreadTheme.spacing
    val measure = threadReadingMeasure()
    val reading = LocalThreadReading.current
    val sourceMode = state?.sourceMode == true
    val expandedBody = state?.isBodyExpanded(post.id) == true
    // One row-level reveal: the floor placeholder and its nested rows read the same holder.
    val reveal = rowBlockReveal()
    val hideMode = LocalBlockHideMode.current
    val blockedReason = post.blockedReason
    if (blockedReason != null && !reveal.isRevealed(post.id)) {
        // 完全隐藏 drops the row from layout; the page banner still counts it. Otherwise the
        // row keeps its place and prints only the rule, never the hidden body.
        if (hideMode == ai.saniou.thread.domain.model.block.BlockHideMode.HIDDEN) return
        BlockedFloorRow(
            floor = post.floor,
            reference = identityLabel,
            reason = blockedReason,
            onReveal = { reveal.reveal(post.id) },
        )
        return
    }
    val reference = if (post.postLabel != null) identityLabel else null
    val focused = state?.focusPostId == post.id
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(
                if (focused) colors.accentSoft.copy(alpha = 0.18f) else colors.canvas,
            )
            .padding(horizontal = spacing.s16, vertical = spacing.s20),
        horizontalArrangement = Arrangement.spacedBy(spacing.s8),
    ) {
        // The gutter is wide enough for the source's own reference: a floor needs 32dp,
        // but `No.69920996` is an identity, not a number to truncate into `#699`.
        Box(
            modifier = Modifier.width(
                if (post.postLabel != null) ThreadPostLabelGutter else ThreadFloorGutter,
            ),
        ) {
            if (identityLabel != null) {
                BasicText(
                    text = identityLabel,
                    style = typography.meta.copy(
                        color = colors.inkMuted,
                        fontFeatureSettings = "tnum",
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        // The board gives every floor its author avatar; the OP's is the same size as a
        // reply's, because the title block already carries the larger byline. Avatar and
        // name both open the author's real profile on this source when the host wired it.
        if (showsAuthorAvatar) {
            AuthorAvatar(
                name = post.authorName,
                avatarUrl = post.authorAvatarUrl,
                authorId = post.authorId,
                onOpenProfile = onOpenProfile,
                modifier = Modifier.testTag(ThreadPostAvatarTag),
            )
        } else {
            // Keep the body column aligned where the absent portrait would have been.
            Spacer(modifier = Modifier.width(ThreadLayout.avatarSmall))
        }
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(spacing.s8),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.s8),
            ) {
                BasicText(
                    text = post.authorName.ifBlank { "匿名" },
                    style = typography.bodyStrong.copy(color = colors.ink),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = authorClickable(post.authorId, onOpenProfile, post.authorName),
                )
                post.identityBadges.forEach { badge ->
                    BasicText(
                        text = badge.label,
                        style = typography.label.copy(color = colors.accent),
                    )
                }
                if (post.timeLabel.isNotBlank()) {
                    BasicText(
                        text = post.timeLabel,
                        style = typography.meta.copy(color = colors.inkMuted),
                        maxLines = 1,
                    )
                }
                Spacer(modifier = Modifier.weight(1f))
                if (canReply) {
                    FloorAction(
                        icon = ThreadIconName.Reply,
                        label = null,
                        tint = colors.inkMuted,
                        contentDescription = when {
                            reference != null -> "回复 $reference"
                            post.floor != null -> "回复第 ${post.floor} 楼"
                            else -> "回复本楼"
                        },
                        onClick = { onEvent(ThreadEvent.ReplyTo(post.id)) },
                    )
                }
                if (supportsLike) {
                    FloorAction(
                        icon = if (post.liked) {
                            ThreadIconName.ThumbUpFilled
                        } else {
                            ThreadIconName.ThumbUp
                        },
                        label = if (post.likeCount > 0) post.likeCount.toString() else null,
                        tint = if (post.liked) colors.accent else colors.inkMuted,
                        contentDescription = buildString {
                            append(if (post.liked) "取消$likeLabel" else likeLabel)
                            if (reference != null) {
                                append(" $reference")
                            } else {
                                post.floor?.let { append("第 $it 楼") }
                            }
                        },
                        onClick = { onEvent(ThreadEvent.ToggleLike(post.id)) },
                    )
                }
                FloorMenu(
                    post = post,
                    identityLabel = identityLabel,
                    canQuote = canQuote,
                    onEvent = onEvent,
                    state = state,
                    reading = reading,
                )
            }
            when {
                post.isDeleted -> BasicText(
                    text = "该楼层已被删除。",
                    style = typography.body.copy(color = colors.inkMuted),
                    modifier = Modifier.widthIn(max = measure),
                )

                post.body.isBlank() -> BasicText(
                    text = "（空内容）",
                    style = typography.body.copy(color = colors.inkMuted),
                    modifier = Modifier.widthIn(max = measure),
                )

                sourceMode -> ThreadSourceBody(
                    post = post,
                    modifier = Modifier.widthIn(max = measure),
                )

                // HTML/Markdown stays inline-formatted instead of leaking tags and `**`.
                // Press-and-hold copies the prose; a link or a child control handles its
                // own press first, so the copy never fires on top of a tap target.
                else -> Box(modifier = Modifier.testTag(threadPostBodyTag(post.id))) {
                    val longBody = post.body.length > 600 || post.body.count { it == '\n' } >= 12
                    Column(verticalArrangement = Arrangement.spacedBy(spacing.s4)) {
                        ThreadRichBody(
                            source = post.body,
                            onQuoteRef = onQuoteRef,
                            onLongPressCopy = { onEvent(CopyPostBody(post.id)) },
                            maxLines = if (longBody && !expandedBody) 12 else Int.MAX_VALUE,
                            overflow = if (longBody && !expandedBody) {
                                TextOverflow.Ellipsis
                            } else {
                                TextOverflow.Clip
                            },
                            focusText = if (post.kind == ai.saniou.thread.feature.thread.PostKind.Original) {
                                reading.headingFocus?.heading?.text
                            } else {
                                null
                            },
                            focusNonce = reading.headingFocus?.nonce ?: 0,
                        )
                        if (longBody && state != null) {
                            ThreadButton(
                                text = if (expandedBody) "收起正文" else "展开全文",
                                onClick = { onEvent(ThreadEvent.ToggleBodyExpanded(post.id)) },
                                variant = ThreadButtonVariant.Ghost,
                                size = ThreadButtonSize.Small,
                            )
                        }
                    }
                }
            }
            // Real payload blocks (quote / images / poll / attachments). A floor without any
            // draws nothing, which is why this is not gated on a "has media" flag.
            PostContent(
                post = post,
                onEvent = onEvent,
                canVotePoll = supportsPollVoting,
            )
            if (state != null) {
                BoostBlock(post = post, state = state, onEvent = onEvent)
                if (state.dialect.supportsPostVoting && post.voting != null) {
                    PostVoteControl(
                        voting = post.voting,
                        onVote = { direction -> onEvent(ThreadEvent.VotePost(post.id, direction)) },
                        onShowVoters = { onEvent(ThreadEvent.OpenQaVoters(post.id)) },
                    )
                    QaCommentsToggle(post = post, state = state, onEvent = onEvent)
                    QaCommentsBlock(post = post, state = state, onEvent = onEvent)
                    QaVotersPanel(state = state, postId = post.id, onEvent = onEvent)
                }
            }
            // 楼中楼: the board indents the replies under the parent with an accent rule.
            // The preview is the first page's head; loading the rest is an explicit action so
            // the reader never sees a preview silently presented as the whole thread.
            if (nested.isNotEmpty()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = ThreadLayout.avatarSmall + spacing.s12),
                    verticalArrangement = Arrangement.spacedBy(spacing.s12),
                ) {
                    nested.forEach { reply ->
                        NestedReplyRow(
                            postId = post.id,
                            reply = reply,
                            canReply = canReply,
                            supportsLike = supportsLike && supportsNestedActions,
                            supportsReport = supportsReport && supportsNestedActions,
                            reveal = reveal,
                            onReply = { onEvent(ThreadEvent.ReplyTo(reply.id)) },
                            onEvent = onEvent,
                        )
                    }
                    if (canLoadNested) {
                        BasicText(
                            text = if (nestedTotal > nested.size) {
                                "查看全部 $nestedTotal 条楼中楼"
                            } else {
                                "查看更多楼中楼"
                            },
                            style = typography.meta.copy(color = colors.accent),
                            modifier = Modifier
                                .clip(RoundedCornerShape(ThreadTheme.radius.sm))
                                .clickable { onEvent(ThreadEvent.LoadNestedReplies(post.id)) }
                                .padding(vertical = spacing.s4),
                        )
                    }
                    if (state != null && state.hasMoreNested(post)) {
                        ThreadButton(
                            text = "展开全部预览",
                            onClick = { onEvent(ThreadEvent.ToggleNested(post.id)) },
                            variant = ThreadButtonVariant.Ghost,
                            size = ThreadButtonSize.Small,
                        )
                    } else if (state != null && post.id in state.expandedNested) {
                        ThreadButton(
                            text = "收起楼中楼预览",
                            onClick = { onEvent(ThreadEvent.ToggleNested(post.id)) },
                            variant = ThreadButtonVariant.Ghost,
                            size = ThreadButtonSize.Small,
                        )
                    }
                    if (reading.nestedSheetAvailable) {
                        ThreadButton(
                            text = "在楼中楼面板查看",
                            onClick = { reading.openNestedSheet(post) },
                            variant = ThreadButtonVariant.Ghost,
                            size = ThreadButtonSize.Small,
                        )
                    }
                }
            } else if (reading.nestedSheetAvailable) {
                ThreadButton(
                    text = "楼中楼",
                    onClick = { reading.openNestedSheet(post) },
                    variant = ThreadButtonVariant.Ghost,
                    size = ThreadButtonSize.Small,
                    modifier = Modifier.padding(start = ThreadLayout.avatarSmall + spacing.s12),
                )
            }
            if (state != null) {
                if (state.variant != ai.saniou.thread.feature.thread.ThreadVariant.Article) {
                    if (state.availableReactions.isNotEmpty()) {
                        ReactionBar(
                            post = post,
                            availableReactions = state.availableReactions,
                            paletteOpen = state.reactionPalettePostId == post.id,
                            usersState = state.reactionUsers,
                            onEvent = onEvent,
                        )
                    }
                    PostActionBar(post = post, state = state, onEvent = onEvent)
                    if (post.kind == ai.saniou.thread.feature.thread.PostKind.Original) {
                        TopicVotersPanel(state = state, onEvent = onEvent)
                    }
                }
            }
        }
    }
}

/** Tag of a floor's author portrait, so a test can prove a portrait-less source draws none. */
const val ThreadPostAvatarTag: String = "thread-post-author-avatar"

/** Tag of the body region whose press-and-hold copies the floor's plain text. */
fun threadPostBodyTag(postId: String): String = "thread-post-body-$postId"

/** Fixed width of the floor-number gutter, before the avatar. */
internal val ThreadFloorGutter: androidx.compose.ui.unit.Dp = 32.dp

/** Wider gutter for a source's own reference (`No.69920996`), which is not a floor. */
internal val ThreadPostLabelGutter: androidx.compose.ui.unit.Dp = 80.dp

/** Icon + optional count, no chrome: the board's floor actions are plain glyphs. */
@Composable
private fun FloorAction(
    icon: ThreadIconName,
    label: String?,
    tint: androidx.compose.ui.graphics.Color,
    contentDescription: String,
    onClick: () -> Unit,
) {
    val typography = ThreadTheme.typography
    val spacing = ThreadTheme.spacing
    val interaction = remember { MutableInteractionSource() }
    Row(
        modifier = Modifier
            // 44dp minimum touch target around a ~20dp glyph row; the glyph stays small,
            // the pressable area does not.
            .heightIn(min = ThreadLayout.minTouchTarget)
            .clip(RoundedCornerShape(ThreadTheme.radius.sm))
            .clickable(
                interactionSource = interaction,
                indication = null,
                role = Role.Button,
                onClick = onClick,
            )
            .semantics { this.contentDescription = contentDescription }
            .padding(horizontal = spacing.s8, vertical = spacing.s2),
        verticalAlignment = Alignment.CenterVertically,
        // 8dp between 44dp hit targets keeps neighbouring actions from touching.
        horizontalArrangement = Arrangement.spacedBy(spacing.s8),
    ) {
        ThreadIcon(name = icon, size = ThreadLayout.iconSmall, tint = tint)
        if (label != null) {
            BasicText(
                text = label,
                style = typography.meta.copy(
                    color = tint,
                    fontFeatureSettings = "tnum",
                ),
                maxLines = 1,
            )
        }
    }
}

/**
 * 楼层 ⋯ 菜单：引用 / 复制链接 / 举报 / 屏蔽作者 / 编辑 / 删除，按服务端声明的权限显示。
 *
 * Anchored `Popup`, not a Material dropdown: the menu is a `ThreadSurface` so it follows
 * the same radius/hairline/ink tokens as the rest of the reader.
 */
@Composable
private fun FloorMenu(
    post: ThreadPost,
    identityLabel: String?,
    canQuote: Boolean,
    onEvent: (ThreadEvent) -> Unit,
    state: ThreadState?,
    reading: ai.saniou.thread.feature.thread.ThreadReadingActions,
) {
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val spacing = ThreadTheme.spacing
    var open by remember { mutableStateOf(false) }
    Box {
        ThreadIconButton(
            contentDescription = when {
                post.postLabel != null && identityLabel != null -> "$identityLabel 更多操作"
                post.floor != null -> "第 ${post.floor} 楼更多操作"
                else -> "更多操作"
            },
            onClick = { open = true },
            variant = ThreadIconButtonVariant.Plain,
            size = ThreadIconButtonSize.Small,
        ) {
            ThreadIcon(name = ThreadIconName.More, tint = colors.inkMuted)
        }
        if (open) {
            Popup(
                onDismissRequest = { open = false },
                properties = PopupProperties(focusable = true),
            ) {
                ThreadSurface(
                    modifier = Modifier.width(168.dp),
                    level = ai.saniou.coreui.design.tokens.ThreadSurfaceLevel.Raised,
                    contentPadding = spacing.s6,
                ) {
                    if (canQuote && !post.isDeleted) {
                        FloorMenuRow("引用") {
                            open = false
                            onEvent(ThreadEvent.Quote(post.id))
                        }
                    }
                    FloorMenuRow("复制链接") {
                        open = false
                        onEvent(ThreadEvent.CopyPostLink(post.id))
                    }
                    if (!post.isDeleted) {
                        FloorMenuRow("复制正文") {
                            open = false
                            onEvent(CopyPostBody(post.id))
                        }
                    }
                    if (post.canViewEditHistory) {
                        FloorMenuRow("编辑历史") {
                            open = false
                            reading.openRevisions(post)
                        }
                    }
                    if (state != null && state.dialect.supportsTopicViewFilters &&
                        !post.isOwn && post.authorName.isNotBlank()
                    ) {
                        FloorMenuRow("只看 @${post.authorName}") {
                            open = false
                            onEvent(
                                ai.saniou.thread.feature.thread.SetThreadViewFilter(
                                    ai.saniou.thread.feature.thread.ThreadViewFilter.user(
                                        post.authorName,
                                    ),
                                ),
                            )
                        }
                    }
                    if (post.canAcceptAnswer || post.acceptedAnswer) {
                        FloorMenuRow(if (post.acceptedAnswer) "取消接受答案" else "接受答案") {
                            open = false
                            onEvent(ThreadEvent.ToggleAcceptedAnswer(post.id))
                        }
                    }
                    if (post.isDeleted && post.canRecover) {
                        FloorMenuRow("恢复楼层") {
                            open = false
                            onEvent(ThreadEvent.RecoverPost(post.id))
                        }
                    }
                    FloorMenuRow("分享") {
                        open = false
                        onEvent(ThreadEvent.SharePost(post.id))
                    }
                    if (post.canReport) {
                        FloorMenuRow("举报") {
                            open = false
                            onEvent(ThreadEvent.ReportPost(post.id))
                        }
                    }
                    if (!post.isOwn && post.authorId.isNotBlank()) {
                        FloorMenuRow("屏蔽作者") {
                            open = false
                            onEvent(ThreadEvent.BlockAuthor(post.id))
                        }
                    }
                    if (!post.isOwn && post.floor != 1L) {
                        FloorMenuRow("屏蔽本楼") {
                            open = false
                            onEvent(ThreadEvent.BlockPost(post.id))
                        }
                    }
                    if (post.canEdit) {
                        FloorMenuRow("编辑") {
                            open = false
                            onEvent(ThreadEvent.EditPost(post.id))
                        }
                    }
                    if (post.canDelete) {
                        FloorMenuRow("删除") {
                            open = false
                            onEvent(ThreadEvent.RequestDeletePost(post.id))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FloorMenuRow(label: String, onClick: () -> Unit) {
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val spacing = ThreadTheme.spacing
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = ThreadLayout.minTouchTarget)
            .clip(RoundedCornerShape(ThreadTheme.radius.sm))
            .clickable(onClick = onClick)
            .padding(horizontal = spacing.s12, vertical = spacing.s8),
        contentAlignment = Alignment.CenterStart,
    ) {
        BasicText(
            text = label,
            style = typography.body.copy(color = colors.ink),
        )
    }
}
