package ai.saniou.thread.v2.thread

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.foundation.clickable
import androidx.compose.ui.semantics.Role
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ai.saniou.coreui.v2.content.ThreadRichBodyV2
import ai.saniou.coreui.v2.patterns.ThreadPopoverEntryV2
import ai.saniou.coreui.v2.patterns.ThreadPopoverMenu
import ai.saniou.coreui.v2.primitives.ThreadAvatar
import ai.saniou.coreui.v2.primitives.ThreadAvatarSizeV2
import ai.saniou.coreui.v2.primitives.ThreadBadge
import ai.saniou.coreui.v2.primitives.LocalThreadMediaViewerV2
import ai.saniou.coreui.v2.primitives.ThreadMediaItemV2
import ai.saniou.coreui.v2.primitives.ThreadImageV2
import ai.saniou.coreui.v2.primitives.ThreadBadgeTone
import ai.saniou.coreui.v2.primitives.ThreadButton
import ai.saniou.coreui.v2.primitives.ThreadButtonSize
import ai.saniou.coreui.v2.primitives.ThreadButtonVariant
import ai.saniou.coreui.v2.primitives.ThreadDivider
import ai.saniou.coreui.v2.primitives.ThreadDividerInset
import ai.saniou.coreui.v2.primitives.ThreadIconButton
import ai.saniou.coreui.v2.primitives.ThreadIconButtonSizeV2
import ai.saniou.coreui.v2.primitives.ThreadSurface
import ai.saniou.coreui.v2.primitives.ThreadTag
import ai.saniou.coreui.v2.theme.ThreadThemeV2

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

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = if (state.variant == ThreadVariantV2.Article) spacing.s6 else spacing.s5),
    ) {
        PostHeaderV2(post = post, state = state, onAuthorClick = onAuthorClick)
        Spacer(Modifier.height(spacing.s3))
        SelectionContainer {
            Column {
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
        post.quote?.let { quote ->
            Spacer(Modifier.height(spacing.s3))
            QuoteBlockV2(quote = quote)
        }
        if (post.images.isNotEmpty()) {
            Spacer(Modifier.height(spacing.s3))
            PostMediaGridV2(images = post.images)
        }
        if (dialect.supportsPoll && post.poll != null) {
            Spacer(Modifier.height(spacing.s3))
            PollBlockV2(poll = post.poll, canVote = dialect.supportsPollVoting)
        }
        NestedRepliesV2(post = post, state = state, onEvent = onEvent)
        if (state.variant != ThreadVariantV2.Article) {
            Spacer(Modifier.height(spacing.s2))
            PostActionBarV2(post = post, state = state, onEvent = onEvent)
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
 * C33 MediaGrid: 1/2/3/4+ deterministic layouts with a `+N` tile. Cells reserve
 * their aspect box before load so the stream never shifts.
 */
@Composable
private fun PostMediaGridV2(images: List<PostMediaV2>) {
    val spacing = ThreadThemeV2.spacing
    if (images.isEmpty()) return
    val openViewer = LocalThreadMediaViewerV2.current
    val viewerItems = remember(images) {
        images.map { image ->
            ThreadMediaItemV2(
                url = image.url,
                thumbnailUrl = image.thumbnailUrl,
                description = image.description,
                width = image.width,
                height = image.height,
            )
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(spacing.s2)) {
        when (images.size) {
            1 -> MediaCellV2(
                index = 0,
                total = 1,
                label = "图片",
                image = images[0],
                onClick = { openViewer?.invoke(viewerItems, 0) },
                modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f),
            )

            2 -> Row(horizontalArrangement = Arrangement.spacedBy(spacing.s2)) {
                MediaCellV2(0, 2, "1", Modifier.weight(1f).aspectRatio(1f), images[0]) { openViewer?.invoke(viewerItems, 0) }
                MediaCellV2(1, 2, "2", Modifier.weight(1f).aspectRatio(1f), images[1]) { openViewer?.invoke(viewerItems, 1) }
            }

            3 -> Row(
                modifier = Modifier.height(200.dp),
                horizontalArrangement = Arrangement.spacedBy(spacing.s2),
            ) {
                MediaCellV2(0, 3, "1", Modifier.weight(2f).fillMaxHeight(), images[0]) { openViewer?.invoke(viewerItems, 0) }
                Column(
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                    verticalArrangement = Arrangement.spacedBy(spacing.s2),
                ) {
                    MediaCellV2(1, 3, "2", Modifier.weight(1f).fillMaxWidth(), images[1]) { openViewer?.invoke(viewerItems, 1) }
                    MediaCellV2(2, 3, "3", Modifier.weight(1f).fillMaxWidth(), images[2]) { openViewer?.invoke(viewerItems, 2) }
                }
            }

            else -> {
                val visible = images.take(6)
                val remainder = images.size - visible.size
                visible.chunked(3).forEachIndexed { rowIndex, row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(spacing.s2)) {
                        row.forEachIndexed { columnIndex, _ ->
                            val index = rowIndex * 3 + columnIndex
                            val isLast = index == visible.lastIndex
                            MediaCellV2(
                                index = index,
                                total = images.size,
                                label = if (isLast && remainder > 0) "+$remainder" else "${index + 1}",
                                image = visible.getOrNull(index),
                                onClick = { openViewer?.invoke(viewerItems, index) },
                                modifier = Modifier.weight(1f).aspectRatio(1f),
                            )
                        }
                        repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
        }
    }
}

@Composable
private fun MediaCellV2(
    index: Int,
    total: Int,
    label: String,
    modifier: Modifier,
    image: PostMediaV2? = null,
    onClick: () -> Unit,
) {
    val colors = ThreadThemeV2.colors
    Box(
        modifier = modifier
            .clip(ThreadThemeV2.radii.smShape)
            .background(colors.surfaceSunken)
            .clickable(onClick = onClick)
            .semantics { contentDescription = image?.description ?: "图片 ${index + 1}/$total" },
        contentAlignment = Alignment.Center,
    ) {
        ThreadImageV2(
            url = image?.thumbnailUrl ?: image?.url,
            contentDescription = image?.description ?: "图片 ${index + 1}/$total",
            modifier = Modifier.fillMaxSize(),
        )
        if (label.startsWith("+")) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(colors.scrim),
                contentAlignment = Alignment.Center,
            ) {
                Text(text = label, style = ThreadThemeV2.typography.sectionTitle, color = colors.onAccent)
            }
        }
    }
}

@Composable
private fun PollBlockV2(poll: ThreadPollV2, canVote: Boolean) {
    val colors = ThreadThemeV2.colors
    val spacing = ThreadThemeV2.spacing
    val typography = ThreadThemeV2.typography
    ThreadSurface(
        modifier = Modifier.fillMaxWidth(),
        color = colors.surfaceSunken,
        shape = ThreadThemeV2.radii.smShape,
    ) {
        Column(
            modifier = Modifier.padding(spacing.s4),
            verticalArrangement = Arrangement.spacedBy(spacing.s3),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = poll.question,
                    style = typography.label,
                    color = colors.ink,
                    modifier = Modifier.weight(1f),
                )
                when {
                    poll.closed -> ThreadBadge(text = "已结束")
                    poll.voted -> ThreadBadge(text = "已投票", tone = ThreadBadgeTone.Ok)
                }
            }
            poll.options.forEach { option ->
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row {
                        Text(
                            text = option.label,
                            style = typography.uiBody,
                            color = colors.ink,
                            modifier = Modifier.weight(1f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = "${(option.percent * 100).toInt()}%",
                            style = typography.numeric,
                            color = colors.inkMuted,
                        )
                    }
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .height(4.dp)
                            .background(colors.hairline),
                    ) {
                        Box(
                            Modifier
                                .fillMaxWidth(option.percent.coerceIn(0f, 1f))
                                .fillMaxHeight()
                                .background(colors.accent),
                        )
                    }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "${poll.totalVotes} 票" + if (poll.multiSelect) " · 多选" else "",
                    style = typography.meta,
                    color = colors.inkMuted,
                    modifier = Modifier.weight(1f),
                )
                if (!canVote) {
                    Text(
                        text = "当前来源不支持应用内投票",
                        style = typography.micro,
                        color = colors.inkMuted,
                    )
                }
            }
        }
    }
}

@Composable
private fun NestedRepliesV2(
    post: ThreadPostV2,
    state: ThreadStateV2,
    onEvent: (ThreadEventV2) -> Unit,
) {
    val spacing = ThreadThemeV2.spacing
    val colors = ThreadThemeV2.colors
    val typography = ThreadThemeV2.typography
    val visible = state.visibleNested(post)
    if (visible.isEmpty()) return

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 44.dp, top = spacing.s3),
        verticalArrangement = Arrangement.spacedBy(spacing.s2),
    ) {
        visible.forEach { reply ->
            NestedReplyRowV2(reply = reply, maxDepth = state.dialect.maxNestingDepth)
        }
        if (state.hasMoreNested(post)) {
            ThreadButton(
                onClick = { onEvent(ThreadEventV2.ToggleNested(post.id)) },
                text = "查看全部 ${post.nestedTotal} 条回复",
                variant = ThreadButtonVariant.Quiet,
                size = ThreadButtonSize.Compact,
            )
        } else if (post.id in state.expandedNested && post.nestedTotal > 0) {
            ThreadButton(
                onClick = { onEvent(ThreadEventV2.ToggleNested(post.id)) },
                text = "收起回复",
                variant = ThreadButtonVariant.Quiet,
                size = ThreadButtonSize.Compact,
            )
        }
        if (state.hasContinuation(post)) {
            Text(
                text = "更深的回复请在楼中楼中查看",
                style = typography.micro,
                color = colors.inkMuted,
            )
        }
    }
}

/**
 * C30 NestedReplyRow: Tieba 楼中楼 / Discourse tree / NMB inline refs.
 * Indent is capped at the dialect depth; deeper replies become a continuation row.
 */
@Composable
private fun NestedReplyRowV2(reply: ThreadNestedReplyV2, maxDepth: Int) {
    val colors = ThreadThemeV2.colors
    val spacing = ThreadThemeV2.spacing
    val typography = ThreadThemeV2.typography
    val depth = reply.depth.coerceIn(0, maxDepth)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = (depth * 16).dp),
        horizontalArrangement = Arrangement.spacedBy(spacing.s2),
        verticalAlignment = Alignment.Top,
    ) {
        ThreadAvatar(
            name = reply.authorName,
            size = ThreadAvatarSizeV2.Xs,
            contentDescription = null,
        )
        Column(modifier = Modifier.weight(1f)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.s2),
            ) {
                Text(
                    text = reply.authorName,
                    style = typography.micro,
                    color = colors.inkSecondary,
                    maxLines = 1,
                )
                reply.replyToName?.let { target ->
                    Text(
                        text = "回复 $target",
                        style = typography.micro,
                        color = colors.inkMuted,
                        maxLines = 1,
                    )
                }
                reply.refLabel?.let { ThreadTag(text = it) }
                Spacer(Modifier.weight(1f))
                Text(
                    text = reply.timeLabel,
                    style = typography.micro,
                    color = colors.inkMuted,
                    maxLines = 1,
                )
            }
            Text(
                text = reply.body,
                style = typography.uiBody,
                color = colors.ink,
                maxLines = 4,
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
        if (dialect.supportsLike) {
            ThreadButton(
                onClick = { onEvent(ThreadEventV2.ToggleLike(post.id)) },
                text = "${if (post.liked) "♥" else "♡"} ${dialect.likeLabel} ${post.likeCount}",
                variant = if (post.liked) ThreadButtonVariant.Secondary else ThreadButtonVariant.Quiet,
                size = ThreadButtonSize.Compact,
                contentDescription = if (post.liked) {
                    "${dialect.likeLabel}，已赞，${post.likeCount}"
                } else {
                    "${dialect.likeLabel}，${post.likeCount}"
                },
            )
        }
        ThreadButton(
            onClick = { onEvent(ThreadEventV2.ToggleSaved(post.id)) },
            text = if (post.saved) "★ 已收藏" else "☆ 收藏",
            variant = ThreadButtonVariant.Quiet,
            size = ThreadButtonSize.Compact,
        )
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

private fun postMenuItems(
    post: ThreadPostV2,
    state: ThreadStateV2,
    onEvent: (ThreadEventV2) -> Unit,
): List<ThreadPopoverEntryV2> = buildList {
    add(ThreadPopoverEntryV2.Item("复制链接", { onEvent(ThreadEventV2.CopyPostLink(post.id)) }))
    add(ThreadPopoverEntryV2.Item("分享", { onEvent(ThreadEventV2.SharePost(post.id)) }))
    if (state.dialect.supportsReport && post.canReport) {
        add(ThreadPopoverEntryV2.Item("举报", { onEvent(ThreadEventV2.ReportPost(post.id)) }))
    }
    add(ThreadPopoverEntryV2.Item("屏蔽作者", { onEvent(ThreadEventV2.BlockAuthor(post.id)) }))
    if (post.canEdit || post.canDelete) {
        add(ThreadPopoverEntryV2.Divider)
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
