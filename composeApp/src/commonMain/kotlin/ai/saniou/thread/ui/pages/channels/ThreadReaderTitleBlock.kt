package ai.saniou.thread.ui.pages.channels

import ai.saniou.coreui.design.primitives.ThreadAvatar
import ai.saniou.coreui.design.primitives.ThreadChip
import ai.saniou.coreui.design.primitives.ThreadChipVariant
import ai.saniou.coreui.design.tokens.LocalThreadReadingWidth
import ai.saniou.coreui.design.tokens.ThreadLayout
import ai.saniou.coreui.design.tokens.ThreadTheme
import ai.saniou.coreui.design.tokens.threadReadingMeasure
import ai.saniou.thread.feature.thread.PostKind
import ai.saniou.thread.feature.thread.ThreadEvent
import ai.saniou.thread.feature.thread.ThreadState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/**
 * Title block of contract §7.2: 32 above, 24 below, body gutter 16. The byline is the real
 * avatar + author + the original floor's own relative time, plus the thread's post total when
 * the payload reported one — never a computed "N 分钟前".
 */
@Composable
internal fun ReaderTitleBlock(state: ThreadState, onEvent: (ThreadEvent) -> Unit) {
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val spacing = ThreadTheme.spacing
    val header = state.header ?: return
    // The persisted 阅读宽度, when set; the 68-character ceiling is the fallback inside
    // `threadReadingMeasure`, so a preview or a host without preferences is unchanged.
    val measure = threadReadingMeasure(width = LocalThreadReadingWidth.current)
    val original = state.posts.firstOrNull { it.kind == PostKind.Original }
    val bylineTime = original?.timeLabel?.takeIf { it.isNotBlank() }
        ?: header.lastReplyLabel.orEmpty()
    val floorTotal = state.totalItems
    Column(
        modifier = Modifier
            .fillMaxWidth()
            // Board hero: a soft top-down wash behind the title, not a photo and not a card.
            .background(
                Brush.verticalGradient(
                    listOf(colors.accentSoft.copy(alpha = 0.85f), colors.surface),
                ),
            )
            .padding(start = spacing.s24, end = spacing.s24, top = spacing.s24, bottom = spacing.s16),
        verticalArrangement = Arrangement.spacedBy(spacing.s16),
    ) {
        BasicText(
            text = header.title.ifBlank { "无标题主题" },
            style = typography.display.copy(color = colors.ink),
            modifier = Modifier.widthIn(max = measure),
        )
        // Byline row: real avatar, name, the source's own time, then the action capsules on
        // the right — the board keeps the counts next to the author, not next to the title.
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.s12),
        ) {
            ThreadAvatar(name = header.authorName, size = ThreadLayout.avatarMedium)
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(spacing.s2),
            ) {
                BasicText(
                    text = header.authorName.ifBlank { "匿名" },
                    style = typography.bodyStrong.copy(color = colors.ink),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val meta = buildList {
                    if (bylineTime.isNotBlank()) add(bylineTime)
                    if (header.channelName.isNotBlank()) add("来自 ${header.channelName}")
                    if (floorTotal != null) add("共 $floorTotal 楼")
                }.joinToString(" · ")
                if (meta.isNotBlank()) {
                    BasicText(
                        text = meta,
                        style = typography.meta.copy(
                            color = colors.inkMuted,
                            fontFeatureSettings = "tnum",
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (header.replyCount > 0) {
                ReaderPill(text = "回复 ${compactCountThread(header.replyCount)}")
            }
            header.viewCount?.let { views ->
                ReaderPill(text = "浏览 ${compactCountThread(views)}")
            }
            ReaderPill(
                text = if (original?.saved == true) "已收藏" else "收藏",
                active = original?.saved == true,
                onClick = original?.let { { onEvent(ThreadEvent.ToggleSaved(it.id)) } },
            )
        }
        if (header.tags.isNotEmpty()) {
            Row(
                modifier = Modifier.widthIn(max = measure),
                horizontalArrangement = Arrangement.spacedBy(spacing.s6),
            ) {
                header.tags.take(4).forEach { tag ->
                    ThreadChip(label = "#$tag", variant = ThreadChipVariant.Tag)
                }
            }
        }
    }
}

/** Board capsule: translucent surface, 1dp hairline, 12 radius; never a Material button. */
@Composable
private fun ReaderPill(text: String, active: Boolean = false, onClick: (() -> Unit)? = null) {
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val spacing = ThreadTheme.spacing
    val radii = ThreadTheme.radius
    val interaction = remember { MutableInteractionSource() }
    BasicText(
        text = text,
        style = typography.meta.copy(
            color = if (active) colors.accent else colors.inkSecondary,
            fontFeatureSettings = "tnum",
        ),
        modifier = Modifier
            .clip(RoundedCornerShape(radii.full))
            .background(colors.surfaceRaised.copy(alpha = 0.72f))
            .border(1.dp, colors.hairline, RoundedCornerShape(radii.full))
            .then(
                if (onClick == null) Modifier else Modifier.clickable(
                    interactionSource = interaction,
                    indication = null,
                    role = Role.Button,
                    onClick = onClick,
                ),
            )
            .padding(horizontal = spacing.s12, vertical = spacing.s6),
    )
}

/** 1.2k style shortening; the value is real, only the formatting is compact. */
internal fun compactCountThread(value: Long): String = when {
    value >= 10_000 -> "${value / 1000}k"
    value >= 1_000 -> String.format("%.1fk", value / 1000.0).replace(".0k", "k")
    else -> value.toString()
}
