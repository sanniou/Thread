package ai.saniou.thread.v2.thread

import ai.saniou.coreui.v2.content.ThreadRichBodyV2
import ai.saniou.coreui.v2.patterns.ThreadPopoverEntryV2
import ai.saniou.coreui.v2.patterns.ThreadPopoverMenu
import ai.saniou.coreui.v2.primitives.ThreadAvatar
import ai.saniou.coreui.v2.primitives.ThreadAvatarSizeV2
import ai.saniou.coreui.v2.primitives.ThreadBadge
import ai.saniou.coreui.v2.primitives.ThreadBadgeTone
import ai.saniou.coreui.v2.primitives.ThreadButton
import ai.saniou.coreui.v2.primitives.ThreadButtonSize
import ai.saniou.coreui.v2.primitives.ThreadButtonVariant
import ai.saniou.coreui.v2.primitives.ThreadIconButton
import ai.saniou.coreui.v2.primitives.ThreadIconButtonSizeV2
import ai.saniou.coreui.v2.theme.ThreadThemeV2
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
 * Each row shows the author the server named and renders the body through [ThreadRichBodyV2] —
 * the same grammar as a post body, so a boost looks like the post it belongs to. Delete/flag
 * appear only when that row's own server flags allow them.
 */
@Composable
internal fun BoostBlockV2(
    post: ThreadPostV2,
    state: ThreadStateV2,
    onEvent: (ThreadEventV2) -> Unit,
) {
    if (post.boosts.isEmpty()) return
    val colors = ThreadThemeV2.colors
    val spacing = ThreadThemeV2.spacing
    val typography = ThreadThemeV2.typography

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag(BOOST_BLOCK_TAG)
            .clip(RoundedCornerShape(ThreadThemeV2.radii.sm))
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
            BoostRowV2(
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
private fun BoostRowV2(
    boost: ThreadBoostV2,
    postId: String,
    deleting: Boolean,
    menuOpen: Boolean,
    onEvent: (ThreadEventV2) -> Unit,
) {
    val colors = ThreadThemeV2.colors
    val spacing = ThreadThemeV2.spacing
    val typography = ThreadThemeV2.typography
    val ref = remember(postId, boost.id) { BoostRefV2(postId = postId, boostId = boost.id) }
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
                    size = ThreadAvatarSizeV2.Xs,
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
                        onDismissRequest = { onEvent(ThreadEventV2.DismissBoostMenu) },
                        items = boostMenuItems(boost, ref, onEvent),
                        anchor = {
                            ThreadIconButton(
                                contentDescription = "Boost 操作",
                                onClick = { onEvent(ThreadEventV2.OpenBoostMenu(ref)) },
                                size = ThreadIconButtonSizeV2.Compact,
                            ) { Text("⋯", style = typography.label, color = colors.inkMuted) }
                        },
                    )
                }
            }
            ThreadRichBodyV2(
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
    boost: ThreadBoostV2,
    ref: BoostRefV2,
    onEvent: (ThreadEventV2) -> Unit,
): List<ThreadPopoverEntryV2> = buildList {
    if (boost.canFlag && !boost.alreadyFlagged) {
        add(ThreadPopoverEntryV2.Item("举报", { onEvent(ThreadEventV2.OpenBoostFlag(ref)) }))
    }
    if (boost.canDelete) {
        add(
            ThreadPopoverEntryV2.Item(
                label = "删除",
                onClick = { onEvent(ThreadEventV2.RequestDeleteBoost(ref)) },
                destructive = true,
            ),
        )
    }
}

private const val BOOST_COLLAPSE_CHARS = 160
