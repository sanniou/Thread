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
import ai.saniou.coreui.components.content.LocalBodyDisplay
import ai.saniou.coreui.components.content.ThreadRichBody
import ai.saniou.coreui.components.patterns.ThreadPopoverEntry
import ai.saniou.coreui.components.patterns.ThreadPopoverMenu
import ai.saniou.coreui.components.patterns.threadLongPress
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

/**
 * C25 PostItem: the reading atom.
 *
 * One header (dialect identity), one selectable body, media/quote/poll slots,
 * nested replies and exactly one [PostActionBar]. The header never repeats the
 * post actions, and the action bar is never duplicated at the bottom of the page.
 */
@Composable
internal fun ThreadPostItem(
    post: ThreadPost,
    state: ThreadState,
    onEvent: (ThreadEvent) -> Unit,
    onAuthorClick: ((String) -> Unit)? = null,
) {
    val colors = ThreadTheme.colors
    val spacing = ThreadTheme.spacing
    val typography = ThreadTheme.typography
    val dialect = state.dialect
    val reading = LocalThreadReading.current
    val display = LocalBodyDisplay.current
    // Per-floor reveal for a body whose media is hidden by the reader's preference.
    // The preference stays the default; this only avoids forcing a trip to Settings.
    var mediaRevealed by remember(post.id) { mutableStateOf(false) }
    val showImages = display.showImages || mediaRevealed
    val showMedia = display.showVideo || mediaRevealed
    val longBody = post.body.length > ThreadState.LONG_POST_CHAR_LIMIT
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
    val reveal = rowBlockReveal()
    val hideMode = LocalBlockHideMode.current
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
            BlockedRowPlaceholder(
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
            .threadPointerActions(
                onSecondaryClick = { onEvent(ThreadEvent.OpenMenu(post.id)) },
            )
            // Touch parity: press-and-hold opens the exact same menu as the `⋯` button and
            // the secondary click. The long-press never fires on a child that already
            // handled the down (buttons, links, selectable text).
            .threadLongPress { onEvent(ThreadEvent.OpenMenu(post.id)) }
            .padding(vertical = if (state.variant == ThreadVariant.Article) spacing.s6 else spacing.s5),
    ) {
        PostHeader(post = post, state = state, onAuthorClick = onAuthorClick)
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
                    ThreadSourceBody(post = post)
                } else {
                    ThreadRichBody(
                        source = post.body,
                        style = scaleReadingBodyStyle(
                            if (state.variant == ThreadVariant.Article) {
                                typography.articleBody
                            } else {
                                typography.postBody
                            },
                            reading.bodyScale,
                        ),
                        color = colors.ink,
                        maxLines = if (longBody && !expanded) 12 else Int.MAX_VALUE,
                        overflow = TextOverflow.Ellipsis,
                        // `>>No.N` is a floor reference in both Tieba and NMB bodies.
                        onQuoteRef = reading.quoteRefJump,
                        // The TOC marks the heading the reader picked in the first post only.
                        focusText = if (post.kind == PostKind.Original) {
                            reading.headingFocus?.heading?.text
                        } else {
                            null
                        },
                        focusNonce = reading.headingFocus?.nonce ?: 0,
                    )
                    if (longBody) {
                        ThreadButton(
                            onClick = { onEvent(ThreadEvent.ToggleBodyExpanded(post.id)) },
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
            val quotedFloor = quote.floor
            // Resolve by id first, then by the carried floor: a quote can name a floor the
            // window reloaded under a different post id.
            val quotedPost = state.post(quote.postId)
                ?: quotedFloor?.let { floor -> state.posts.firstOrNull { it.floor == floor } }
            QuoteBlock(
                quote = quote,
                onCopyText = { onEvent(CopyQuoteText(post.id)) },
                // Only offered when the quote really carries a floor; the label is derived
                // from that floor, never from the row's own position.
                onCopyFloor = quotedFloor?.let { { onEvent(CopyQuoteFloor(post.id)) } },
                onOpenQuoteFloor = {
                    when {
                        quotedPost != null && reading.nestedSheetAvailable ->
                            reading.openNestedSheet(quotedPost)

                        // A surface without the sheet (a preview) still has the floor loaded:
                        // jump to it rather than pretending the quote is unreachable.
                        quotedPost != null && quotedFloor != null -> reading.quoteRefJump(quotedFloor)
                        quotedPost != null -> onEvent(ShowNotice("该楼层没有楼层号"))
                        else -> onEvent(ShowNotice("该楼层不在已加载范围内"))
                    }
                },
            )
        }
        if (post.images.isNotEmpty()) {
            Spacer(Modifier.height(spacing.s3))
            if (showImages) {
                PostMediaGrid(images = post.images)
            } else {
                HiddenMediaRow(
                    label = "${post.images.size} 张图片已隐藏",
                    testTag = "thread-post-images-hidden-${post.id}",
                    onReveal = { mediaRevealed = true },
                )
            }
        }
        if (post.media.isNotEmpty()) {
            Spacer(Modifier.height(spacing.s3))
            if (showMedia) {
                PostMediaClips(clips = post.media)
            } else {
                HiddenMediaRow(
                    label = "${post.media.size} 个视频/音频已隐藏",
                    testTag = "thread-post-media-hidden-${post.id}",
                    onReveal = { mediaRevealed = true },
                )
            }
        }
        if (dialect.supportsPoll && post.poll != null) {
            Spacer(Modifier.height(spacing.s3))
            PollBlock(
                poll = post.poll,
                selection = state.pollSelection(post),
                canVote = dialect.supportsPollVoting,
                submitting = post.id in state.pollSubmitting,
                onToggle = { optionId -> onEvent(ThreadEvent.TogglePollOption(post.id, optionId)) },
                onSubmit = { onEvent(ThreadEvent.SubmitPollVote(post.id)) },
            )
        }
        if (post.boosts.isNotEmpty()) {
            Spacer(Modifier.height(spacing.s3))
            BoostBlock(post = post, state = state, onEvent = onEvent)
        }
        // Q&A votes sit above the action bar: the count belongs to the answer's own content.
        if (dialect.supportsPostVoting && post.voting != null) {
            PostVoteControl(
                voting = post.voting,
                onVote = { direction -> onEvent(ThreadEvent.VotePost(post.id, direction)) },
                onShowVoters = { onEvent(ThreadEvent.OpenQaVoters(post.id)) },
            )
            QaCommentsToggle(post = post, state = state, onEvent = onEvent)
            QaCommentsBlock(post = post, state = state, onEvent = onEvent)
            QaVotersPanel(
                state = state.qaVoters.takeIf { it.targetPostId == post.id }
                    ?: ThreadQaVotersState(),
                onDismiss = { onEvent(ThreadEvent.DismissQaVoters) },
            )
        }
        NestedReplies(post = post, state = state, onEvent = onEvent)
        if (state.variant != ThreadVariant.Article) {
            if (state.availableReactions.isNotEmpty()) {
                Spacer(Modifier.height(spacing.s2))
                ReactionBar(
                    post = post,
                    availableReactions = state.availableReactions,
                    paletteOpen = state.reactionPalettePostId == post.id,
                    usersState = state.reactionUsers,
                    onEvent = onEvent,
                )
            }
            Spacer(Modifier.height(spacing.s2))
            PostActionBar(post = post, state = state, onEvent = onEvent)
            if (post.kind == PostKind.Original) {
                TopicVotersPanel(
                    state = state.topicVoters,
                    onDismiss = { onEvent(ThreadEvent.DismissTopicVoters) },
                )
            }
        }
    }
    ThreadDivider(inset = ThreadDividerInset.Start16)
}


private const val HIGHLIGHT_MS = 1_400L

/**
 * 图片/视频隐藏时的占位行：数量仍然真实，读者可以只为这一楼展开，而不是被
 * 迫打开全局设置。偏好本身不变，下一楼仍按偏好决定。
 */
@Composable
private fun HiddenMediaRow(
    label: String,
    testTag: String,
    onReveal: () -> Unit,
) {
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val spacing = ThreadTheme.spacing
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(colors.surfaceSunken)
            .padding(horizontal = spacing.s3, vertical = spacing.s2)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.s3),
    ) {
        Text(
            text = label,
            style = typography.meta,
            color = colors.inkMuted,
            modifier = Modifier.weight(1f),
        )
        ThreadButton(
            onClick = onReveal,
            text = "显示",
            variant = ThreadButtonVariant.Quiet,
            size = ThreadButtonSize.Compact,
        )
    }
}
