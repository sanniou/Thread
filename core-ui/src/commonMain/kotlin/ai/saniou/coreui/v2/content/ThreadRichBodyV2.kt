package ai.saniou.coreui.v2.content

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ai.saniou.coreui.v2.theme.ThreadThemeV2
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore

/**
 * Renders forum body markup with the shared [BodyMarkupV2] grammar.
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
fun ThreadRichBodyV2(
    source: String,
    modifier: Modifier = Modifier,
    style: TextStyle = ThreadThemeV2.typography.postBody,
    color: Color = ThreadThemeV2.colors.ink,
    maxLines: Int = Int.MAX_VALUE,
    overflow: TextOverflow = TextOverflow.Clip,
    highlightStyle: SpanStyle? = null,
    highlightTerms: List<String> = emptyList(),
) {
    val segments = remember(source) { splitBodySegmentsV2(source) }
    if (segments.size == 1 && segments.single() is BodySegmentV2.Text) {
        val text = remember(source, highlightStyle, highlightTerms) {
            BodyMarkupV2.parse(source, highlightStyle, highlightTerms)
        }
        Text(
            text = text,
            modifier = modifier,
            style = style,
            color = color,
            maxLines = maxLines,
            overflow = overflow,
        )
        return
    }
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(ThreadThemeV2.spacing.s2)) {
        segments.forEach { segment ->
            when (segment) {
                is BodySegmentV2.Text -> {
                    val text = remember(segment.text, highlightStyle, highlightTerms) {
                        BodyMarkupV2.parse(segment.text, highlightStyle, highlightTerms)
                    }
                    Text(
                        text = text,
                        style = style,
                        color = color,
                        maxLines = maxLines,
                        overflow = overflow,
                    )
                }

                is BodySegmentV2.Spoiler -> SpoilerBlockV2(
                    summary = segment.summary,
                    body = segment.body,
                    style = style,
                    color = color,
                )

                is BodySegmentV2.UntitledSpoiler -> SpoilerBlockV2(
                    summary = SPOILER_FALLBACK_SUMMARY,
                    body = segment.body,
                    style = style,
                    color = color,
                )
            }
        }
    }
}

/**
 * One collapsed spoiler block.
 *
 * The header is a single clickable row that carries the accessible label
 * ("剧透，点击展开" / "收起剧透") and a chevron; the body is composed only while expanded so
 * its text cannot be selected, copied or announced beforehand.
 */
@Composable
private fun SpoilerBlockV2(
    summary: String,
    body: List<BodySegmentV2>,
    style: TextStyle,
    color: Color,
) {
    val colors = ThreadThemeV2.colors
    val spacing = ThreadThemeV2.spacing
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
            val summaryText = remember(summary) { BodyMarkupV2.parse(summary) }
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
                        is BodySegmentV2.Text -> {
                            val text = remember(segment.text) { BodyMarkupV2.parse(segment.text) }
                            Text(text = text, style = style, color = color)
                        }

                        is BodySegmentV2.Spoiler -> SpoilerBlockV2(
                            summary = segment.summary,
                            body = segment.body,
                            style = style,
                            color = color,
                        )

                        is BodySegmentV2.UntitledSpoiler -> SpoilerBlockV2(
                            summary = SPOILER_FALLBACK_SUMMARY,
                            body = segment.body,
                            style = style,
                            color = color,
                        )
                    }
                }
            }
        }
    }
}
