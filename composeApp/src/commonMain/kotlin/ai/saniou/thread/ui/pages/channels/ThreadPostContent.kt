package ai.saniou.thread.ui.pages.channels

import ai.saniou.coreui.components.content.LocalBodyDisplay
import ai.saniou.coreui.design.primitives.ThreadChip
import ai.saniou.coreui.design.primitives.ThreadChipVariant
import ai.saniou.coreui.design.tokens.ThreadTheme
import ai.saniou.coreui.design.tokens.threadReadingMeasure
import ai.saniou.coreui.components.media.MediaKind
import ai.saniou.coreui.components.media.MediaRef
import ai.saniou.thread.feature.thread.PostQuote
import ai.saniou.thread.feature.thread.ThreadEvent
import ai.saniou.thread.feature.thread.ThreadPollOption
import ai.saniou.thread.feature.thread.ThreadPoll
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp

/**
 * The non-text content a floor can carry: quote, images, poll, attachments. A floor
 * without one draws nothing.
 */
@Composable
internal fun PostContent(
    post: ai.saniou.thread.feature.thread.ThreadPost,
    onEvent: (ThreadEvent) -> Unit,
    modifier: Modifier = Modifier,
    /** The dialect's real vote capability; false makes the poll a read-only result card. */
    canVotePoll: Boolean = true,
) {
    val spacing = ThreadTheme.spacing
    val measure = threadReadingMeasure()
    Column(
        // `widthIn` must wrap `fillMaxWidth`, not the other way round: the reversed order
        // fixes the width to the parent first and then has nothing left to cap, which is
        // how the poll card stretched to 1057px on a 1920px window.
        modifier = modifier.widthIn(max = measure).fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(spacing.s12),
    ) {
        post.quote?.let { QuoteBlock(it) }
        // `post.id` lets the grid hand the viewer the thread-wide list at the right index.
        val display = LocalBodyDisplay.current
        if (display.showImages) {
            PostImages(
                images = post.images.filter { it.kind == MediaKind.Image },
                postId = post.id,
            )
        }
        post.poll?.let {
            PollCard(postId = post.id, poll = it, canVote = canVotePoll, onEvent = onEvent)
        }
        val attachments = post.media.filter { it.kind != MediaKind.Image }
        if (display.showVideo) {
            PostAttachments(media = attachments)
        } else if (attachments.isNotEmpty()) {
            HiddenMediaNote(
                text = "视频/音频附件已隐藏",
                testTag = "post-attachments-hidden",
            )
        }
    }
}

/** Quote / `>>No.x` reference: accent bar, author and excerpt, no card border. */
@Composable
private fun QuoteBlock(quote: PostQuote) {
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
 * Poll card of the board: soft accent panel, plain option rows with a 4dp track and the real
 * percentage, and a right-aligned footer *outside* the panel.
 *
 * Nothing is invented: withheld results draw no bars, and a closed poll says so. The
 * `更新投票` chip is open-only; a source without a vote endpoint says why it is read-only.
 */
@Composable
private fun PollCard(
    postId: String,
    poll: ThreadPoll,
    canVote: Boolean,
    onEvent: (ThreadEvent) -> Unit,
) {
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
        modifier = Modifier.fillMaxWidth().testTag(ThreadPostContentTestTags.PollCard),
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
                        enabled = canVote && !poll.closed,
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
        if (footer.isNotBlank() || (!poll.closed && poll.voted) || !canVote) {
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
                if (!canVote) {
                    BasicText(
                        text = "当前来源不支持应用内投票",
                        style = typography.meta.copy(color = colors.inkMuted),
                        modifier = Modifier.testTag(ThreadPostContentTestTags.PollReadOnly),
                    )
                } else if (!poll.closed && poll.voted) {
                    ThreadChip(
                        label = "更新投票",
                        variant = ThreadChipVariant.Filter,
                        onClick = { onEvent(ThreadEvent.SubmitPollVote(postId)) },
                    )
                }
            }
        }
    }
}

/** Below this width the label and result track stack instead of truncating. */
private val POLL_INLINE_MIN_WIDTH = 420.dp

/** Test tags of the non-text blocks, so a width assertion names the block it measured. */
object ThreadPostContentTestTags {
    const val PollCard = "thread-poll-card"
    const val PollReadOnly = "thread-poll-readonly"

    fun pollOption(id: String): String = "thread-poll-option-$id"
}

/** One option: radio ring, label, 4dp result track, right-aligned percentage. */
@Composable
private fun PollOptionRow(
    postId: String,
    poll: ThreadPoll,
    option: ThreadPollOption,
    enabled: Boolean,
    onEvent: (ThreadEvent) -> Unit,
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
    // One row when the label and the track both fit; the label's own line above the track
    // when they do not. At 1024 the reading column is ~330dp, and splitting that in half
    // truncated every option mid-word ("Thu / nd…") — so the breakpoint is a real
    // measurement, not a guess.
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(radii.sm))
            .clickable(
                enabled = enabled,
                role = Role.RadioButton,
                onClick = { onEvent(ThreadEvent.TogglePollOption(postId, option.id)) },
            )
            .semantics { this.selected = selected }
            .testTag(ThreadPostContentTestTags.pollOption(option.id))
            .padding(vertical = spacing.s4),
    ) {
        val stacked = maxWidth < POLL_INLINE_MIN_WIDTH
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.s8),
        ) {
            PollRadio(selected = selected)
            if (stacked) {
                // Narrow row: the label gets the whole width beside the radio, and the
                // result line (track + percentage) moves under it. Keeping the percentage
                // on the label's line left ~150dp for a 15sp word and broke it mid-word.
                Column(modifier = Modifier.weight(1f)) {
                    BasicText(
                        text = option.label,
                        style = typography.body.copy(color = colors.onAccentSoft),
                    )
                    if (poll.resultsVisible) {
                        Spacer(modifier = Modifier.height(spacing.s4))
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(spacing.s8),
                        ) {
                            PollResultTrack(
                                fraction = fraction,
                                modifier = Modifier.weight(1f),
                            )
                            PollPercent(option.percent)
                        }
                    }
                }
            } else {
                BasicText(
                    text = option.label,
                    style = typography.body.copy(color = colors.onAccentSoft),
                    // No fixed 180dp cap: the label takes the space it needs and the
                    // result track takes the rest. The old 180dp cap truncated every
                    // option mid-word ("Thunderbir…").
                    modifier = Modifier.weight(1f),
                )
                if (poll.resultsVisible) {
                    PollResultTrack(fraction = fraction, modifier = Modifier.weight(1f))
                    PollPercent(option.percent)
                }
            }
        }
    }
}

/** The right-aligned percentage; fixed width so the rows' tracks line up. */
@Composable
private fun PollPercent(percent: Float) {
    BasicText(
        text = "${percent.toInt()}%",
        style = ThreadTheme.typography.meta.copy(
            color = ThreadTheme.colors.onAccentSoft,
            fontFeatureSettings = "tnum",
            textAlign = TextAlign.End,
        ),
        modifier = Modifier.width(44.dp),
        maxLines = 1,
    )
}

/** The 4dp result bar. Its width comes from the row, so it is never clipped. */
@Composable
private fun PollResultTrack(fraction: Float, modifier: Modifier = Modifier) {
    val colors = ThreadTheme.colors
    Box(
        modifier = modifier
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

/**
 * A hidden media surface still says what was hidden instead of silently vanishing:
 * the reader set 阅读 ▸ 图片/视频, and the floor's layout must not pretend the post
 * had no attachment.
 */
@Composable
private fun HiddenMediaNote(text: String, testTag: String) {
    BasicText(
        text = text,
        style = ThreadTheme.typography.meta.copy(color = ThreadTheme.colors.inkMuted),
        modifier = Modifier.testTag(testTag),
    )
}

/** Video/audio attachments: a row with the kind and the source's own description. */
@Composable
private fun PostAttachments(media: List<MediaRef>) {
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
                        text = if (item.kind == MediaKind.Video) "▶" else "♪",
                        style = typography.label.copy(color = colors.inkSecondary),
                    )
                }
                BasicText(
                    text = item.label?.takeIf { it.isNotBlank() }
                        ?: if (item.kind == MediaKind.Video) "视频附件" else "音频附件",
                    style = typography.meta.copy(color = colors.inkSecondary),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
