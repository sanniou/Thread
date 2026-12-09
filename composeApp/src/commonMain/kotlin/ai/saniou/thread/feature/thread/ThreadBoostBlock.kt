package ai.saniou.thread.feature.thread

import ai.saniou.coreui.components.content.ThreadRichBody
import ai.saniou.coreui.components.patterns.ThreadPopoverEntry
import ai.saniou.coreui.components.patterns.ThreadPopoverMenu
import ai.saniou.coreui.components.primitives.ThreadAvatar
import ai.saniou.coreui.components.primitives.ThreadAvatarSize
import ai.saniou.coreui.components.primitives.ThreadBadge
import ai.saniou.coreui.components.primitives.ThreadBadgeTone
import ai.saniou.coreui.components.primitives.ThreadButton
import ai.saniou.coreui.components.primitives.ThreadButtonSize
import ai.saniou.coreui.components.primitives.ThreadButtonVariant
import ai.saniou.coreui.components.primitives.ThreadIconButton
import ai.saniou.coreui.components.primitives.ThreadIconButtonSize
import ai.saniou.coreui.components.theme.ThreadTheme
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/** Test tags so smoke tests address the real nodes instead of guessing at text. */
internal const val BOOST_BLOCK_TAG = "boost-block"
internal const val BOOST_ADD_TAG = "boost-add"

/**
 * The Boost strip under a post body.
 *
 * Renders nothing at all when the floor has no boosts: an empty bordered box would read as
 * "the plugin is installed and nobody used it", which this page cannot claim for a site
 * without `discourse-boosts`.
 *
 * Each row shows the author the server named and renders the body through [ThreadRichBody] —
 * the same grammar as a post body, so a boost looks like the post it belongs to. Delete/flag
 * appear only when that row's own server flags allow them.
 */
@Composable
internal fun BoostBlock(
    post: ThreadPost,
    state: ThreadState,
    onEvent: (ThreadEvent) -> Unit,
) {
    if (post.boosts.isEmpty()) return
    val colors = ThreadTheme.colors
    val spacing = ThreadTheme.spacing
    val typography = ThreadTheme.typography

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag(BOOST_BLOCK_TAG)
            .clip(RoundedCornerShape(ThreadTheme.radii.sm))
            .background(colors.surfaceSunken)
            .padding(horizontal = spacing.s3, vertical = spacing.s2),
        verticalArrangement = Arrangement.spacedBy(spacing.s2),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.s2),
        ) {
            Text(text = "Boost", style = typography.micro, color = colors.inkMuted)
            Text(
                text = post.boosts.size.toString(),
                style = typography.numeric,
                color = colors.inkMuted,
            )
        }
        post.boosts.forEach { boost ->
            BoostRow(
                boost = boost,
                postId = post.id,
                deleting = boost.id in state.boostDeleting,
                menuOpen = state.boostMenuId == boost.id,
                onEvent = onEvent,
            )
        }
    }
}

@Composable
private fun BoostRow(
    boost: ThreadBoost,
    postId: String,
    deleting: Boolean,
    menuOpen: Boolean,
    onEvent: (ThreadEvent) -> Unit,
) {
    val colors = ThreadTheme.colors
    val spacing = ThreadTheme.spacing
    val typography = ThreadTheme.typography
    val ref = remember(postId, boost.id) { BoostRef(postId = postId, boostId = boost.id) }
    // Collapsed by default: a long boost must not push the reply out of the reading column.
    var expanded by remember(boost.id) { mutableStateOf(false) }
    val longBody = boost.body.length > BOOST_COLLAPSE_CHARS

    Row(
        modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min),
        horizontalArrangement = Arrangement.spacedBy(spacing.s2),
        verticalAlignment = Alignment.Top,
    ) {
        Box(
            modifier = Modifier
                .width(2.dp)
                .fillMaxHeight()
                .background(colors.accentSoft),
        )
        Column(modifier = Modifier.weight(1f)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.s2),
            ) {
                ThreadAvatar(
                    name = boost.authorName,
                    size = ThreadAvatarSize.Xs,
                    contentDescription = null,
                )
                Text(
                    text = boost.authorName,
                    style = typography.micro,
                    color = colors.inkSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (boost.alreadyFlagged) {
                    ThreadBadge(text = "已举报", tone = ThreadBadgeTone.Warn)
                }
                Box(Modifier.weight(1f))
                if (deleting) {
                    Text(
                        text = "删除中…",
                        style = typography.micro,
                        color = colors.inkMuted,
                        maxLines = 1,
                    )
                } else if (boost.hasActions) {
                    ThreadPopoverMenu(
                        expanded = menuOpen,
                        onDismissRequest = { onEvent(ThreadEvent.DismissBoostMenu) },
                        items = boostMenuItems(boost, ref, onEvent),
                        anchor = {
                            ThreadIconButton(
                                contentDescription = "Boost 操作",
                                onClick = { onEvent(ThreadEvent.OpenBoostMenu(ref)) },
                                size = ThreadIconButtonSize.Compact,
                            ) { Text("⋯", style = typography.label, color = colors.inkMuted) }
                        },
                    )
                }
            }
            ThreadRichBody(
                source = boost.body,
                style = typography.uiBody,
                color = colors.ink,
                maxLines = if (longBody && !expanded) 3 else Int.MAX_VALUE,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 2.dp),
            )
            if (longBody) {
                ThreadButton(
                    onClick = { expanded = !expanded },
                    text = if (expanded) "收起" else "展开",
                    variant = ThreadButtonVariant.Quiet,
                    size = ThreadButtonSize.Compact,
                )
            }
        }
    }
}

/**
 * Only the actions the server's own flags allow.
 *
 * A boost the reader already flagged offers no flag entry (`user_flag_status > 0`); a boost the
 * server says is not deletable offers no delete entry. Nothing is inferred from authorship —
 * a moderator may delete a boost they did not write.
 */
private fun boostMenuItems(
    boost: ThreadBoost,
    ref: BoostRef,
    onEvent: (ThreadEvent) -> Unit,
): List<ThreadPopoverEntry> = buildList {
    if (boost.canFlag && !boost.alreadyFlagged) {
        add(ThreadPopoverEntry.Item("举报", { onEvent(ThreadEvent.OpenBoostFlag(ref)) }))
    }
    if (boost.canDelete) {
        add(
            ThreadPopoverEntry.Item(
                label = "删除",
                onClick = { onEvent(ThreadEvent.RequestDeleteBoost(ref)) },
                destructive = true,
            ),
        )
    }
}

private const val BOOST_COLLAPSE_CHARS = 160
