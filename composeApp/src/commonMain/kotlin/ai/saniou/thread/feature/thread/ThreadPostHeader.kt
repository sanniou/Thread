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

internal fun PostBadgeTone.toBadgeTone(): ThreadBadgeTone = when (this) {
    PostBadgeTone.Neutral -> ThreadBadgeTone.Neutral
    PostBadgeTone.Accent -> ThreadBadgeTone.Accent
    PostBadgeTone.Warn -> ThreadBadgeTone.Warn
    PostBadgeTone.Ok -> ThreadBadgeTone.Ok
    PostBadgeTone.Danger -> ThreadBadgeTone.Danger
    PostBadgeTone.Source -> ThreadBadgeTone.Source
}

@Composable
internal fun PostHeader(
    post: ThreadPost,
    state: ThreadState,
    onAuthorClick: ((String) -> Unit)? = null,
) {
    val colors = ThreadTheme.colors
    val spacing = ThreadTheme.spacing
    val typography = ThreadTheme.typography
    val header = state.header
    val identity = state.identityLabel(post)
    // Immersive reading hides the avatar and the time/edit row; the author and the identity
    // badges stay, because "who said this" is the content the mode is for.
    val immersive = LocalThreadReading.current.immersive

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
        if (!immersive) {
            // A source without portraits (NMB) keeps the text column on the same gutter
            // without painting an initials disc the payload never backed.
            if (state.dialect.supportsAuthorAvatars) {
                ThreadAvatar(
                    name = post.authorName,
                    size = ThreadAvatarSize.Md,
                    source = if (post.kind == PostKind.Original) header?.accent else null,
                    contentDescription = "${post.authorName} 的头像",
                )
            } else {
                Spacer(Modifier.width(ThreadAvatarSize.Md.size))
            }
        }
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
            if (!immersive) {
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
        }
        Column(horizontalAlignment = Alignment.End) {
            if (identity != null) {
                ThreadTag(text = identity)
            }
        }
    }
}

@Composable
internal fun QuoteBlock(
    quote: PostQuote,
    onCopyText: () -> Unit = {},
    /** Non-null only when the quote carries a floor; the menu item is absent otherwise. */
    onCopyFloor: (() -> Unit)? = null,
    /** Opens the quoted floor in its own surface; null keeps the entry disabled. */
    onOpenQuoteFloor: (() -> Unit)? = null,
) {
    val colors = ThreadTheme.colors
    val spacing = ThreadTheme.spacing
    val typography = ThreadTheme.typography
    var expanded by remember(quote.postId) { mutableStateOf(false) }
    var menuOpen by remember(quote.postId) { mutableStateOf(false) }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min)
            .background(colors.surfaceSunken)
            .testTag("$QUOTE_BLOCK_TAG_PREFIX${quote.postId}"),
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
                ThreadPopoverMenu(
                    expanded = menuOpen,
                    onDismissRequest = { menuOpen = false },
                    items = quoteMenuItems(
                        quote = quote,
                        expanded = expanded,
                        onToggleExpanded = { expanded = !expanded },
                        onCopyText = onCopyText,
                        onCopyFloor = onCopyFloor,
                        onOpenQuoteFloor = onOpenQuoteFloor,
                    ),
                    anchor = {
                        ThreadIconButton(
                            contentDescription = "引用操作",
                            onClick = { menuOpen = true },
                            size = ThreadIconButtonSize.Compact,
                            modifier = Modifier.testTag(QUOTE_MENU_ANCHOR_TAG),
                        ) { Text("⋯", style = typography.label, color = colors.inkSecondary) }
                    },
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
 * The four real quote actions.
 *
 * `复制引用号` prints the floor the quote carries (`quote.floor`), not `refLabel` and not the
 * row's own position: a quote without a floor gets a disabled row that says why, so the menu
 * never fabricates `#0` or `#2` from where the block happens to sit.
 */
private fun quoteMenuItems(
    quote: PostQuote,
    expanded: Boolean,
    onToggleExpanded: () -> Unit,
    onCopyText: () -> Unit,
    onCopyFloor: (() -> Unit)?,
    onOpenQuoteFloor: (() -> Unit)?,
): List<ThreadPopoverEntry> = buildList {
    add(
        ThreadPopoverEntry.Item(
            label = "复制内容",
            onClick = onCopyText,
            enabled = quote.excerpt.isNotBlank(),
        ),
    )
    val reference = quote.floor?.takeIf { it > 0 }?.let { "#$it" }
        ?: quote.refLabel?.takeIf { it.isNotBlank() }
    if (reference != null && onCopyFloor != null) {
        add(ThreadPopoverEntry.Item(label = "复制引用号 $reference", onClick = onCopyFloor))
    } else {
        add(
            ThreadPopoverEntry.Item(
                label = "复制引用号（该引用未带楼层号）",
                onClick = {},
                enabled = false,
            ),
        )
    }
    add(
        ThreadPopoverEntry.Item(
            label = if (expanded) "折叠引用" else "展开引用",
            onClick = onToggleExpanded,
        ),
    )
    add(
        ThreadPopoverEntry.Item(
            label = "单独弹出",
            onClick = { onOpenQuoteFloor?.invoke() },
            enabled = onOpenQuoteFloor != null,
        ),
    )
}

internal const val QUOTE_BLOCK_TAG_PREFIX = "thread-quote-"
internal const val QUOTE_MENU_ANCHOR_TAG = "thread-quote-menu"
