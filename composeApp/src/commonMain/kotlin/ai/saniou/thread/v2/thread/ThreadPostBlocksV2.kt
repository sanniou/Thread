package ai.saniou.thread.v2.thread

import ai.saniou.coreui.v2.primitives.ThreadAvatar
import ai.saniou.coreui.v2.primitives.ThreadAvatarSizeV2
import ai.saniou.coreui.v2.primitives.ThreadBadge
import ai.saniou.coreui.v2.primitives.ThreadBadgeTone
import ai.saniou.coreui.v2.primitives.ThreadButton
import ai.saniou.coreui.v2.primitives.ThreadButtonSize
import ai.saniou.coreui.v2.primitives.ThreadButtonVariant
import ai.saniou.coreui.v2.primitives.ThreadSurface
import ai.saniou.coreui.v2.primitives.ThreadTag
import ai.saniou.coreui.v2.theme.ThreadThemeV2
import ai.saniou.thread.domain.model.block.BlockHideMode
import ai.saniou.thread.v2.block.BlockedRowPlaceholderV2
import ai.saniou.thread.v2.block.LocalBlockHideModeV2
import ai.saniou.thread.v2.block.rowBlockRevealV2
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

@Composable
internal fun NestedRepliesV2(
    post: ThreadPostV2,
    state: ThreadStateV2,
    onEvent: (ThreadEventV2) -> Unit,
) {
    val spacing = ThreadThemeV2.spacing
    val colors = ThreadThemeV2.colors
    val typography = ThreadThemeV2.typography
    val reading = LocalThreadReadingV2.current
    if (!state.nestedVisible || !state.dialect.showsNestedReplies) return
    val visible = state.visibleNested(post)
    val loading = state.nestedLoading(post.id)
    val error = state.nestedError(post.id)
    val canLoadMore = state.canLoadMoreNested(post)
    // A parent with a server-side sub-comment count but no preview row must still be reachable:
    // the button is the only way to ask for the first page.
    val reachable = visible.isNotEmpty() || loading || error != null || canLoadMore
    if (!reachable) return

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 44.dp, top = spacing.s3),
        verticalArrangement = Arrangement.spacedBy(spacing.s2),
    ) {
        val quotable = state.dialect.supportsQuote && state.canCompose
        // Tapping a preview row is the second, larger hit target for the same server read the
        // button below performs; it never pretends to open a page that was already loaded.
        val openRow: (() -> Unit)? = if (canLoadMore && !loading) {
            { onEvent(ThreadEventV2.LoadNestedReplies(post.id)) }
        } else {
            null
        }
        visible.forEach { reply ->
            NestedReplyRowV2(
                reply = reply,
                maxDepth = state.dialect.maxNestingDepth,
                canQuote = quotable,
                onQuote = { onEvent(ThreadEventV2.Quote(reply.id)) },
                onOpen = openRow,
            )
        }
        when {
            loading -> Text(
                text = "正在加载楼中楼…",
                style = typography.micro,
                color = colors.inkMuted,
            )

            error != null -> Row(
                horizontalArrangement = Arrangement.spacedBy(spacing.s2),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = error,
                    style = typography.micro,
                    color = colors.inkMuted,
                )
                ThreadButton(
                    onClick = { onEvent(ThreadEventV2.LoadNestedReplies(post.id)) },
                    text = "重试",
                    variant = ThreadButtonVariant.Quiet,
                    size = ThreadButtonSize.Compact,
                )
                // A source without a 楼中楼 connector still has the inline preview; the reader
                // must not lose it just because the server page is unavailable.
                if (state.hasMoreNested(post)) {
                    ThreadButton(
                        onClick = { onEvent(ThreadEventV2.ToggleNested(post.id)) },
                        text = "展开预览",
                        variant = ThreadButtonVariant.Quiet,
                        size = ThreadButtonSize.Compact,
                    )
                }
            }

            canLoadMore -> ThreadButton(
                onClick = { onEvent(ThreadEventV2.LoadNestedReplies(post.id)) },
                text = nestedActionLabelV2(
                    total = state.nestedTotal(post),
                    shown = visible.size,
                    continuing = state.nestedPage(post.id) != null,
                    known = post.nestedTotalKnown,
                ),
                variant = ThreadButtonVariant.Quiet,
                size = ThreadButtonSize.Compact,
            )

            // The preview itself was truncated and no server page exists yet: expand it in
            // place. Once a page loaded, the preview is gone, so this must not reappear.
            state.nestedPage(post.id) == null && state.hasMoreNested(post) -> ThreadButton(
                onClick = { onEvent(ThreadEventV2.ToggleNested(post.id)) },
                text = if (post.nestedTotalKnown) "展开 ${post.nestedTotal} 条回复" else "展开楼中楼预览",
                variant = ThreadButtonVariant.Quiet,
                size = ThreadButtonSize.Compact,
            )

            visible.size > ThreadStateV2.NESTED_PREVIEW_COUNT && post.id in state.expandedNested ->
                ThreadButton(
                    onClick = { onEvent(ThreadEventV2.ToggleNested(post.id)) },
                    text = "收起回复",
                    variant = ThreadButtonVariant.Quiet,
                    size = ThreadButtonSize.Compact,
                )
        }
        // The sheet is the full-page presentation; the inline block stays a preview. Only a
        // page that really has the sheet shows the entry, so a preview never offers a dead tap.
        if (reading.nestedSheetAvailable) {
            ThreadButton(
                onClick = { reading.openNestedSheet(post) },
                text = if (post.nestedTotalKnown) {
                    "在面板中查看 ${post.nestedTotal} 条回复"
                } else {
                    "在面板中查看楼中楼"
                },
                variant = ThreadButtonVariant.Quiet,
                size = ThreadButtonSize.Compact,
            )
        }
        // The continuation hint describes the preview's depth cap. Once a server page loaded,
        // the shown rows are the server's own flat list, so the hint would be a lie.
        if (state.nestedPage(post.id) == null && state.hasContinuation(post)) {
            Text(
                text = "更深的回复请在楼中楼中查看",
                style = typography.micro,
                color = colors.inkMuted,
            )
        }
    }
}

/**
 * "查看全部 N 条回复" on the first request, "加载更多回复" once a page is loaded.
 *
 * The count is the server's own sub-comment total; when it never sent one the label drops the
 * number instead of counting the rows already on screen.
 */
private fun nestedActionLabelV2(
    total: Int,
    shown: Int,
    continuing: Boolean,
    known: Boolean,
): String = when {
    continuing -> "加载更多回复"
    !known || total <= 0 -> "查看楼中楼"
    shown <= 0 -> "查看 $total 条楼中楼"
    total > shown -> "查看全部 $total 条回复"
    else -> "加载更多回复"
}

/**
 * C30 NestedReplyRow: Tieba 楼中楼 / Discourse tree / NMB inline refs.
 * Indent is capped at the dialect depth; deeper replies become a continuation row.
 */
@Composable
private fun NestedReplyRowV2(
    reply: ThreadNestedReplyV2,
    maxDepth: Int,
    canQuote: Boolean,
    onQuote: () -> Unit,
    onOpen: (() -> Unit)?,
) {
    val colors = ThreadThemeV2.colors
    val spacing = ThreadThemeV2.spacing
    val typography = ThreadThemeV2.typography
    val reveal = rowBlockRevealV2()
    val hideMode = LocalBlockHideModeV2.current
    val depth = reply.depth.coerceIn(0, maxDepth)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (onOpen != null) {
                    Modifier.clickable(role = Role.Button, onClickLabel = "查看楼中楼", onClick = onOpen)
                } else {
                    Modifier
                },
            )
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
            // A 楼中楼 row from a blocked author is hidden by the same rule as a floor, so it
            // gets the same placeholder instead of a silently shorter reply list.
            val reason = reply.blockedReason
            if (reason != null && hideMode == BlockHideMode.HIDDEN && !reveal.isRevealed(reply.id)) {
                return@Row
            }
            if (reason != null && !reveal.isRevealed(reply.id)) {
                BlockedRowPlaceholderV2(
                    reason = reason,
                    onReveal = { reveal.reveal(reply.id) },
                    label = "已屏蔽的楼中楼",
                )
            } else {
                Text(
                    text = reply.body,
                    style = scaleReadingBodyStyleV2(
                        typography.uiBody,
                        LocalThreadReadingV2.current.bodyScale,
                    ),
                    color = colors.ink,
                    maxLines = 4,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (canQuote) {
            ThreadButton(
                onClick = onQuote,
                text = "回复",
                variant = ThreadButtonVariant.Quiet,
                size = ThreadButtonSize.Compact,
            )
        }
    }
}
