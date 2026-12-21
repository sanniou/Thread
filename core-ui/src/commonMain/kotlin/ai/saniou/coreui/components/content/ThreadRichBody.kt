package ai.saniou.coreui.components.content

import ai.saniou.coreui.components.patterns.threadBodyLongPress
import ai.saniou.coreui.components.primitives.ThreadImage
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.text.InlineTextContent
import ai.saniou.coreui.components.theme.ThreadTheme
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore

/**
 * Renders forum body markup with the shared [BodyMarkup] grammar.
 *
 * The reading surface and the composer preview both call this composable, which is
 * what makes the preview a real render of the post rather than a styled duplicate
 * of the editor text. Links stay tappable through [androidx.compose.ui.text.LinkAnnotation.Url].
 *
 * A Discourse spoiler (`<details><summary>…</summary>…</details>`) renders as a collapsed
 * block: the summary is always visible, the body only after the reader expands it. The
 * expansion is local composable state, so the reading surface does not need a reducer entry
 * for it, and a recomposition of the post list keeps the block where it was.
 *
 * Search hits pass [highlightStyle] (and, for plain-text payloads, [highlightTerms]) so the
 * match is painted by the *same* parser that renders the body. A second highlighter would
 * have to re-derive the plain text from the markup and would drift from the reading surface.
 */
@Composable
fun ThreadRichBody(
    source: String,
    modifier: Modifier = Modifier,
    style: TextStyle = ThreadTheme.typography.postBody,
    color: Color = ThreadTheme.colors.ink,
    maxLines: Int = Int.MAX_VALUE,
    overflow: TextOverflow = TextOverflow.Clip,
    highlightStyle: SpanStyle? = null,
    highlightTerms: List<String> = emptyList(),
    /** `>>No.N` references become chips that jump to the floor. */
    onQuoteRef: ((Long) -> Unit)? = null,
    /** TOC jump target: the heading text the reader picked, marked in the body. */
    focusText: String? = null,
    /** Bumped on every TOC tap so a repeated tap re-marks the same heading. */
    focusNonce: Int = 0,
    /** Prefix for relative emoticon sources; null keeps an unresolvable emoji as its alt text. */
    baseUrl: String? = null,
    /**
     * Press-and-hold on the body's prose. The detector skips links and consumed presses, so
     * a link, a spoiler header or a text selection keeps its own gesture.
     */
    onLongPressCopy: (() -> Unit)? = null,
) {
    val accent = ThreadTheme.colors.accent
    val marker = ThreadTheme.colors.accentSoft
    val display = LocalBodyDisplay.current
    val prepared = remember(source, baseUrl) { BodyRichContent.prepare(source, baseUrl) }
    // 中英混排: the transform runs on the cleaned source (rich blocks already lifted
    // out), before markup parsing. Code/URLs/tags are copied verbatim by the transform.
    val bodySource = remember(prepared.source, display.panguSpacing) {
        if (display.panguSpacing) insertCjkLatinSpacing(prepared.source) else prepared.source
    }
    val blocks = prepared.blocks
    val segments = remember(bodySource) { splitBodySegments(bodySource) }
    // A feed preview passes maxLines: a card or a diagram under truncated text would
    // outlive the text it belongs to, so blocks only render on the full reading surface.
    val showBlocks = maxLines == Int.MAX_VALUE
    if (segments.size == 1 && segments.single() is BodySegment.Text) {
        val text = remember(
            bodySource,
            prepared.emoji,
            highlightStyle,
            highlightTerms,
            onQuoteRef,
            focusText,
            focusNonce,
        ) {
            decoratedBody(
                source = bodySource,
                emoji = prepared.emoji,
                highlightStyle = highlightStyle,
                highlightTerms = highlightTerms,
                onQuoteRef = onQuoteRef,
                focusText = focusText,
                marker = SpanStyle(background = marker),
                accent = accent,
            )
        }
        Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(ThreadTheme.spacing.s2)) {
            EmojiText(
                text = text,
                emoji = prepared.emoji,
                style = style,
                color = color,
                maxLines = maxLines,
                overflow = overflow,
                emojiSize = display.emojiSize,
                onLongPressCopy = onLongPressCopy,
            )
            if (showBlocks) {
                blocks.forEach { ThreadRichBlock(it, linkPreviews = display.showLinkPreviews) }
            }
        }
        return
    }
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(ThreadTheme.spacing.s2)) {
        segments.forEach { segment ->
            when (segment) {
                is BodySegment.Text -> {
                    val segmentBody = remember(segment.text, baseUrl) {
                        BodyRichContent.prepare(segment.text, baseUrl, extractBlocks = false)
                    }
                    val text = remember(segmentBody.source, segmentBody.emoji, onQuoteRef) {
                        decoratedBody(
                            source = segmentBody.source,
                            emoji = segmentBody.emoji,
                            highlightStyle = null,
                            highlightTerms = emptyList(),
                            onQuoteRef = onQuoteRef,
                            focusText = null,
                            marker = SpanStyle(),
                            accent = accent,
                        )
                    }
                    EmojiText(
                        text = text,
                        emoji = segmentBody.emoji,
                        style = style,
                        color = color,
                        maxLines = maxLines,
                        overflow = overflow,
                        emojiSize = display.emojiSize,
                        onLongPressCopy = onLongPressCopy,
                    )
                }

                is BodySegment.Spoiler -> SpoilerBlock(
                    summary = segment.summary,
                    body = segment.body,
                    style = style,
                    color = color,
                    baseUrl = baseUrl,
                    emojiSize = display.emojiSize,
                )

                is BodySegment.UntitledSpoiler -> SpoilerBlock(
                    summary = SPOILER_FALLBACK_SUMMARY,
                    body = segment.body,
                    style = style,
                    color = color,
                    baseUrl = baseUrl,
                    emojiSize = display.emojiSize,
                )
            }
        }
        if (showBlocks) {
            blocks.forEach { ThreadRichBlock(it, linkPreviews = display.showLinkPreviews) }
        }
    }
}

/**
 * Parse, decorate and attach emoticon annotations in one place.
 *
 * Order matters: the reference and heading marker are computed on the parsed text, then the
 * emoticon annotations are added on top. Doing it the other way round would let a marker
 * style swallow a placeholder range and the image would never be composed.
 */
private fun decoratedBody(
    source: String,
    emoji: List<BodyInlineEmoji>,
    highlightStyle: SpanStyle?,
    highlightTerms: List<String>,
    onQuoteRef: ((Long) -> Unit)?,
    focusText: String?,
    marker: SpanStyle,
    accent: Color,
): AnnotatedString {
    var text = BodyMarkup.parse(source, highlightStyle, highlightTerms)
    if (onQuoteRef != null) {
        text = text.withQuoteRefs(style = SpanStyle(color = accent), onQuoteRef = onQuoteRef)
    }
    if (focusText != null) {
        text = text.withHeadingMarker(focusText, marker)
    }
    return text.withInlineEmoji(emoji)
}

private fun AnnotatedString.withInlineEmoji(emoji: List<BodyInlineEmoji>): AnnotatedString {
    if (emoji.isEmpty()) return this
    val builder = AnnotatedString.Builder(this)
    var cursor = 0
    emoji.forEach { inline ->
        val at = text.indexOf(BodyRichContent.PLACEHOLDER, cursor)
        if (at < 0) return@forEach
        builder.addStringAnnotation(BodyRichContent.INLINE_CONTENT_TAG, inline.id, at, at + 1)
        cursor = at + 1
    }
    return builder.toAnnotatedString()
}

@Composable
private fun EmojiText(
    text: AnnotatedString,
    emoji: List<BodyInlineEmoji>,
    style: TextStyle,
    color: Color,
    maxLines: Int,
    overflow: TextOverflow,
    emojiSize: BodyEmojiSize,
    onLongPressCopy: (() -> Unit)? = null,
) {
    val inlineContent = inlineEmoji(emoji, emojiSize)
    var layout by remember(text) { mutableStateOf<TextLayoutResult?>(null) }
    val modifier = if (onLongPressCopy == null) {
        Modifier
    } else {
        // The hold target spans the whole reading column, not only the glyph bounds.
        Modifier.fillMaxWidth().threadBodyLongPress(text, { layout }, onLongPressCopy)
    }
    val onLayout: (TextLayoutResult) -> Unit = { layout = it }
    if (inlineContent.isEmpty()) {
        Text(
            text = text,
            modifier = modifier,
            onTextLayout = onLayout,
            style = style,
            color = color,
            maxLines = maxLines,
            overflow = overflow,
        )
    } else {
        Text(
            text = text,
            modifier = modifier,
            onTextLayout = onLayout,
            inlineContent = inlineContent,
            style = style,
            color = color,
            maxLines = maxLines,
            overflow = overflow,
        )
    }
}

@Composable
private fun inlineEmoji(
    emoji: List<BodyInlineEmoji>,
    emojiSize: BodyEmojiSize,
): Map<String, InlineTextContent> {
    if (emoji.isEmpty()) return emptyMap()
    return remember(emoji, emojiSize) {
        emoji.associate { inline ->
            inline.id to InlineTextContent(
                placeholder = inlineEmojiPlaceholder(emojiSize),
                children = { _ ->
                    ThreadImage(
                        url = inline.url,
                        contentDescription = inline.label,
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Fit,
                    )
                },
            )
        }
    }
}

/** The inline placeholder a body emoji occupies at the reader's chosen size. */
internal fun inlineEmojiPlaceholder(size: BodyEmojiSize): Placeholder = Placeholder(
    width = size.sizeSp.sp,
    height = size.sizeSp.sp,
    placeholderVerticalAlign = PlaceholderVerticalAlign.TextCenter,
)

/**
 * One collapsed spoiler block.
 *
 * The header is a single clickable row that carries the accessible label
 * ("剧透，点击展开" / "收起剧透") and a chevron; the body is composed only while expanded so
 * its text cannot be selected, copied or announced beforehand.
 */
@Composable
private fun SpoilerBlock(
    summary: String,
    body: List<BodySegment>,
    style: TextStyle,
    color: Color,
    baseUrl: String?,
    emojiSize: BodyEmojiSize,
) {
    val colors = ThreadTheme.colors
    val spacing = ThreadTheme.spacing
    var expanded by remember(summary) { mutableStateOf(false) }
    val label = if (expanded) SPOILER_COLLAPSE_LABEL else SPOILER_EXPAND_LABEL
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(colors.surfaceSunken),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(role = Role.Button) { expanded = !expanded }
                .semantics {
                    role = Role.Button
                    contentDescription = label
                }
                .padding(horizontal = spacing.s3, vertical = spacing.s2),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.s2),
        ) {
            Icon(
                imageVector = if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                contentDescription = null,
                tint = colors.inkSecondary,
                modifier = Modifier
                    .size(16.dp)
                    .clearAndSetSemantics { },
            )
            val summaryText = remember(summary) { BodyMarkup.parse(summary) }
            Text(
                text = summaryText,
                style = style,
                color = colors.inkSecondary,
            )
        }
        if (expanded) {
            Column(
                modifier = Modifier.padding(
                    start = spacing.s3,
                    end = spacing.s3,
                    bottom = spacing.s3,
                ),
                verticalArrangement = Arrangement.spacedBy(spacing.s2),
            ) {
                body.forEach { segment ->
                    when (segment) {
                        is BodySegment.Text -> {
                            val segmentBody = remember(segment.text, baseUrl) {
                                BodyRichContent.prepare(segment.text, baseUrl, extractBlocks = false)
                            }
                            val text = remember(segmentBody.source, segmentBody.emoji) {
                                decoratedBody(
                                    source = segmentBody.source,
                                    emoji = segmentBody.emoji,
                                    highlightStyle = null,
                                    highlightTerms = emptyList(),
                                    onQuoteRef = null,
                                    focusText = null,
                                    marker = SpanStyle(),
                                    accent = colors.accent,
                                )
                            }
                            EmojiText(
                                text = text,
                                emoji = segmentBody.emoji,
                                style = style,
                                color = color,
                                maxLines = Int.MAX_VALUE,
                                overflow = TextOverflow.Clip,
                                emojiSize = emojiSize,
                            )
                        }

                        is BodySegment.Spoiler -> SpoilerBlock(
                            summary = segment.summary,
                            body = segment.body,
                            style = style,
                            color = color,
                            baseUrl = baseUrl,
                            emojiSize = emojiSize,
                        )

                        is BodySegment.UntitledSpoiler -> SpoilerBlock(
                            summary = SPOILER_FALLBACK_SUMMARY,
                            body = segment.body,
                            style = style,
                            color = color,
                            baseUrl = baseUrl,
                            emojiSize = emojiSize,
                        )
                    }
                }
            }
        }
    }
}
