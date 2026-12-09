package ai.saniou.thread.ui.pages.channels

import ai.saniou.coreui.design.primitives.ThreadChip
import ai.saniou.coreui.design.primitives.ThreadChipVariant
import ai.saniou.coreui.design.primitives.ThreadRemoteImage
import ai.saniou.coreui.design.tokens.ThreadTheme
import ai.saniou.coreui.design.tokens.threadReadingMeasure
import ai.saniou.coreui.v2.media.MediaKindV2
import ai.saniou.coreui.v2.media.MediaRefV2
import ai.saniou.thread.v2.thread.PostMediaV2
import ai.saniou.thread.v2.thread.PostQuoteV2
import ai.saniou.thread.v2.thread.ThreadEventV2
import ai.saniou.thread.v2.thread.ThreadPollOptionV2
import ai.saniou.thread.v2.thread.ThreadPollV2
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp

/**
 * The non-text content a floor can carry: quote, images, poll, attachments.
 *
 * Every branch renders a real payload field (`PostQuoteV2`, `PostMediaV2`, `ThreadPollV2`);
 * a floor without one draws nothing. This is what makes the reading pane look like the board
 * instead of a wall of text — the board's "richness" is these blocks, not decoration.
 */
@Composable
internal fun PostContent(
    post: ai.saniou.thread.v2.thread.ThreadPostV2,
    onEvent: (ThreadEventV2) -> Unit,
    modifier: Modifier = Modifier,
) {
    val spacing = ThreadTheme.spacing
    val measure = threadReadingMeasure()
    Column(
        modifier = modifier.fillMaxWidth().widthIn(max = measure),
        verticalArrangement = Arrangement.spacedBy(spacing.s12),
    ) {
        post.quote?.let { QuoteBlock(it) }
        PostImages(images = post.images.filter { it.kind == MediaKindV2.Image })
        post.poll?.let { PollCard(postId = post.id, poll = it, onEvent = onEvent) }
        PostAttachments(media = post.media.filter { it.kind != MediaKindV2.Image })
    }
}

/** Quote / `>>No.x` reference: accent bar on the left, author and excerpt, no card border. */
@Composable
private fun QuoteBlock(quote: PostQuoteV2) {
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val spacing = ThreadTheme.spacing
    Row(modifier = Modifier.fillMaxWidth()) {
        Box(
            modifier = Modifier
                .width(spacing.s2)
                .height(if (quote.excerpt.length > 40) spacing.s40 else spacing.s24)
                .background(colors.accent.copy(alpha = 0.55f)),
        )
        Column(
            modifier = Modifier.padding(start = spacing.s12),
            verticalArrangement = Arrangement.spacedBy(spacing.s2),
        ) {
            val who = listOfNotNull(
                quote.refLabel,
                quote.authorName.takeIf { it.isNotBlank() },
                quote.floor?.let { "#$it" },
            ).joinToString(" · ")
            if (who.isNotBlank()) {
                BasicText(
                    text = who,
                    style = typography.meta.copy(color = colors.inkMuted),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            BasicText(
                text = quote.excerpt,
                style = typography.body.copy(color = colors.inkSecondary),
                maxLines = 4,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/**
 * Image grid: one image fills the measure at its own ratio, two or more tile into rows of two.
 *
 * The board shows a single wide image above the poll; keeping the same measure means the
 * image never looks wider than the text it belongs to.
 */
@Composable
internal fun PostImages(images: List<PostMediaV2>) {
    if (images.isEmpty()) return
    // The appearance document can hide inline images; the reader still shows the
    // attachment rows so a file is not silently lost.
    if (!ThreadTheme.showPostImages) return
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val spacing = ThreadTheme.spacing
    val radii = ThreadTheme.radius
    val shape = RoundedCornerShape(radii.md)
    // The board shows up to nine images in a 3-column grid; a tenth is represented
    // by the +N badge on the last tile, never silently dropped.
    val visible = images.take(9)
    val hidden = images.size - visible.size
    val opener = LocalThreadImageOpener.current
    val urls = images.map { it.url }
    if (visible.size == 1) {
        val single = visible.first()
        val ratio = single.aspectRatio()
        ThreadRemoteImage(
            url = single.url,
            contentDescription = single.description,
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(ratio)
                .clip(shape)
                .clickable { opener?.open(urls, 0) },
        )
        return
    }
    Column(verticalArrangement = Arrangement.spacedBy(spacing.s8)) {
        visible.chunked(3).forEachIndexed { rowIndex, row ->
            Row(horizontalArrangement = Arrangement.spacedBy(spacing.s8)) {
                row.forEachIndexed { columnIndex, image ->
                    // Index into the full list, not the visible window: the viewer must open
                    // on the image that was clicked and still page through the rest.
                    val imageIndex = rowIndex * 3 + columnIndex
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .aspectRatio(16f / 9f)
                            .clip(shape)
                            .clickable { opener?.open(urls, imageIndex) },
                    ) {
                        ThreadRemoteImage(
                            url = image.thumbnailUrl ?: image.url,
                            contentDescription = image.description,
                            modifier = Modifier.fillMaxSize(),
                            contentScale = ContentScale.Crop,
                        )
                        if (hidden > 0 && imageIndex == visible.lastIndex) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(colors.scrim.copy(alpha = 0.55f))
                                    .semantics { contentDescription = "还有 $hidden 张图片" },
                                contentAlignment = Alignment.Center,
                            ) {
                                BasicText(
                                    text = "+$hidden",
                                    style = typography.heading.copy(color = colors.onAccent),
                                )
                            }
                        }
                    }
                }
                repeat(3 - row.size) { Spacer(modifier = Modifier.weight(1f)) }
            }
        }
    }
}

/** Server-provided ratio, clamped so a corrupt pair cannot collapse the layout. */
private fun PostMediaV2.aspectRatio(): Float {
    val w = width ?: return 16f / 9f
    val h = height ?: return 16f / 9f
    if (w <= 0 || h <= 0) return 16f / 9f
    return (w.toFloat() / h.toFloat()).coerceIn(0.6f, 2.4f)
}

/**
 * Poll card of the board: soft accent panel, plain option rows with a 4dp track and the real
 * percentage, and a right-aligned footer *outside* the panel.
 *
 * Nothing is invented: when the server withheld results (`resultsVisible == false`) the bars
 * are not drawn at all, and a closed poll says so instead of hiding the fact. The `更新投票`
 * chip exists only when this reader already voted and the poll is still open.
 */
@Composable
private fun PollCard(postId: String, poll: ThreadPollV2, onEvent: (ThreadEventV2) -> Unit) {
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val spacing = ThreadTheme.spacing
    val radii = ThreadTheme.radius
    val question = buildAnnotatedString {
        append(poll.question)
        if (!poll.multiSelect) {
            withStyle(
                SpanStyle(
                    color = colors.onAccentSoft.copy(alpha = 0.62f),
                    fontSize = typography.meta.fontSize,
                    fontWeight = typography.meta.fontWeight,
                ),
            ) {
                append(" （单选）")
            }
        }
    }
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(spacing.s8),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(radii.panel))
                .background(colors.accentSoft)
                .padding(spacing.s16),
            verticalArrangement = Arrangement.spacedBy(spacing.s12),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.s8),
            ) {
                if (!poll.multiSelect) PollKindGlyph()
                BasicText(
                    text = question,
                    style = typography.bodyStrong.copy(color = colors.onAccentSoft),
                    modifier = Modifier.weight(1f),
                )
            }
            Column(verticalArrangement = Arrangement.spacedBy(spacing.s4)) {
                poll.options.forEach { option ->
                    PollOptionRow(
                        postId = postId,
                        poll = poll,
                        option = option,
                        onEvent = onEvent,
                    )
                }
            }
        }
        val footer = buildList {
            if (poll.totalVotes > 0) add("共 ${poll.totalVotes} 人参与")
            if (poll.closed) add("投票已结束")
            if (!poll.resultsVisible) add("结果暂不可见")
            if (poll.multiSelect) add("可多选")
        }.joinToString(" · ")
        if (footer.isNotBlank() || (!poll.closed && poll.voted)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(spacing.s12, Alignment.End),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (footer.isNotBlank()) {
                    BasicText(
                        text = footer,
                        style = typography.meta.copy(
                            color = colors.inkSecondary,
                            textAlign = TextAlign.End,
                        ),
                    )
                }
                if (!poll.closed && poll.voted) {
                    ThreadChip(
                        label = "更新投票",
                        variant = ThreadChipVariant.Filter,
                        onClick = { onEvent(ThreadEventV2.SubmitPollVote(postId)) },
                    )
                }
            }
        }
    }
}

/** One option: radio ring, label, 4dp result track, right-aligned percentage. */
@Composable
private fun PollOptionRow(
    postId: String,
    poll: ThreadPollV2,
    option: ThreadPollOptionV2,
    onEvent: (ThreadEventV2) -> Unit,
) {
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val spacing = ThreadTheme.spacing
    val radii = ThreadTheme.radius
    val motion = ThreadTheme.motion
    val selected = option.id in poll.votedOptionIds
    val fraction by animateFloatAsState(
        targetValue = if (poll.resultsVisible) (option.percent / 100f).coerceIn(0f, 1f) else 0f,
        animationSpec = motion.tweenSpec(motion.sheetMs, motion.easeOutCubic),
        label = "thread-poll-${option.id}",
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(radii.sm))
            .clickable(
                enabled = !poll.closed,
                role = Role.RadioButton,
                onClick = { onEvent(ThreadEventV2.TogglePollOption(postId, option.id)) },
            )
            .semantics { this.selected = selected }
            .padding(vertical = spacing.s4),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.s8),
    ) {
        PollRadio(selected = selected)
        BasicText(
            text = option.label,
            style = typography.body.copy(color = colors.onAccentSoft),
            modifier = Modifier.widthIn(max = 180.dp),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (poll.resultsVisible) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(4.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(colors.surface.copy(alpha = 0.75f)),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(fraction)
                        .fillMaxHeight()
                        .background(colors.accent),
                )
            }
            BasicText(
                text = "${option.percent.toInt()}%",
                style = typography.meta.copy(
                    color = colors.onAccentSoft,
                    fontFeatureSettings = "tnum",
                    textAlign = TextAlign.End,
                ),
                modifier = Modifier.width(44.dp),
                maxLines = 1,
            )
        } else {
            Spacer(modifier = Modifier.weight(1f))
        }
    }
}

/** 16dp radio ring; the accent dot marks the options this reader chose. */
@Composable
private fun PollRadio(selected: Boolean) {
    val colors = ThreadTheme.colors
    Box(
        modifier = Modifier
            .size(16.dp)
            .clip(CircleShape)
            .border(
                width = 1.5.dp,
                color = if (selected) colors.accent else colors.onAccentSoft.copy(alpha = 0.45f),
                shape = CircleShape,
            ),
        contentAlignment = Alignment.Center,
    ) {
        if (selected) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(colors.accent),
            )
        }
    }
}

/** Small bar-chart mark that says this block is a poll; drawn so it needs no icon font. */
@Composable
private fun PollKindGlyph() {
    val colors = ThreadTheme.colors
    val radii = ThreadTheme.radius
    Box(
        modifier = Modifier
            .size(20.dp)
            .clip(RoundedCornerShape(radii.sm))
            .background(colors.accent.copy(alpha = 0.14f)),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.size(12.dp)) {
            val barWidth = size.width * 0.20f
            val heights = listOf(0.35f, 0.60f, 1f)
            heights.forEachIndexed { index, fraction ->
                val height = size.height * fraction
                drawRoundRect(
                    color = colors.accent,
                    topLeft = Offset(size.width * (0.06f + index * 0.34f), size.height - height),
                    size = Size(barWidth, height),
                    cornerRadius = CornerRadius(barWidth / 2f),
                )
            }
        }
    }
}

/** Video/audio attachments: a row with the kind and the source's own description. */
@Composable
private fun PostAttachments(media: List<MediaRefV2>) {
    if (media.isEmpty()) return
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val spacing = ThreadTheme.spacing
    Column(verticalArrangement = Arrangement.spacedBy(spacing.s8)) {
        media.forEach { item ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.s8),
            ) {
                Box(
                    modifier = Modifier
                        .size(spacing.s24)
                        .clip(RoundedCornerShape(ThreadTheme.radius.sm))
                        .background(colors.surfaceSunken),
                    contentAlignment = Alignment.Center,
                ) {
                    BasicText(
                        text = if (item.kind == MediaKindV2.Video) "▶" else "♪",
                        style = typography.label.copy(color = colors.inkSecondary),
                    )
                }
                BasicText(
                    text = item.label?.takeIf { it.isNotBlank() }
                        ?: if (item.kind == MediaKindV2.Video) "视频附件" else "音频附件",
                    style = typography.meta.copy(color = colors.inkSecondary),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
