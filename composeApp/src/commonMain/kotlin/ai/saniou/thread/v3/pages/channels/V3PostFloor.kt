package ai.saniou.thread.v3.pages.channels

import ai.saniou.coreui.v3.primitives.V3Button
import ai.saniou.coreui.v3.primitives.V3ButtonSize
import ai.saniou.coreui.v3.primitives.V3ButtonVariant
import ai.saniou.coreui.v3.tokens.ThreadV3Theme
import ai.saniou.coreui.v3.tokens.v3ReadingMeasure
import ai.saniou.thread.v2.thread.ThreadEventV2
import ai.saniou.thread.v2.thread.ThreadPostV2
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow

/**
 * One floor of contract §7.2.
 *
 * The header is `#N` in `meta`, the author in `bodyStrong`, the server's own badges and time,
 * then the actions right-aligned: the like control paints the real `liked` flag as a filled
 * (Secondary) or outline (Ghost) button and prints the real count, and reply is ghost text.
 * The body stops at the 68-character measure and starts on the same 16dp gutter as the title.
 */
@Composable
internal fun PostFloor(
    post: ThreadPostV2,
    canReply: Boolean,
    supportsLike: Boolean,
    likeLabel: String,
    onEvent: (ThreadEventV2) -> Unit,
) {
    val colors = ThreadV3Theme.colors
    val typography = ThreadV3Theme.typography
    val spacing = ThreadV3Theme.spacing
    val measure = v3ReadingMeasure()
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = spacing.s16, vertical = spacing.s16),
        verticalArrangement = Arrangement.spacedBy(spacing.s8),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.s8),
            ) {
                if (post.floor != null) {
                    BasicText(
                        text = "#${post.floor}",
                        style = typography.meta.copy(
                            color = colors.inkMuted,
                            fontFeatureSettings = "tnum",
                        ),
                    )
                }
                BasicText(
                    text = post.authorName.ifBlank { "匿名" },
                    style = typography.bodyStrong.copy(color = colors.ink),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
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
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.s4),
            ) {
                if (supportsLike) {
                    V3Button(
                        text = if (post.likeCount > 0) "$likeLabel ${post.likeCount}" else likeLabel,
                        onClick = { onEvent(ThreadEventV2.ToggleLike(post.id)) },
                        variant = if (post.liked) V3ButtonVariant.Secondary else V3ButtonVariant.Ghost,
                        size = V3ButtonSize.Small,
                        leadingIcon = {
                            BasicText(
                                text = if (post.liked) "♥" else "♡",
                                style = typography.label.copy(
                                    color = if (post.liked) colors.accent else colors.inkMuted,
                                ),
                            )
                        },
                    )
                }
                if (canReply) {
                    V3Button(
                        text = "回复",
                        onClick = { onEvent(ThreadEventV2.ReplyTo(post.id)) },
                        variant = V3ButtonVariant.Ghost,
                        size = V3ButtonSize.Small,
                    )
                }
            }
        }
        BasicText(
            text = if (post.isDeleted) "该楼层已被删除。" else post.body.ifBlank { "（空内容）" },
            style = typography.body.copy(
                color = if (post.isDeleted) colors.inkMuted else colors.ink,
            ),
            modifier = Modifier.widthIn(max = measure),
        )
    }
}
