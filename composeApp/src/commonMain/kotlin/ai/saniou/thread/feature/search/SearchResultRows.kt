package ai.saniou.thread.feature.search

import ai.saniou.coreui.components.content.ThreadRichBody
import ai.saniou.coreui.components.patterns.ThreadListRow
import ai.saniou.coreui.components.primitives.ThreadBadge
import ai.saniou.coreui.components.primitives.ThreadBadgeTone
import ai.saniou.coreui.components.primitives.ThreadImage
import ai.saniou.coreui.components.theme.ThreadTheme
import ai.saniou.thread.feature.format.compactCountLabel
import ai.saniou.thread.feature.wiring.listHeading
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/** How many thumbnails a row may show before it is capped to a `+N` hint. */
private const val MEDIA_STRIP_MAX = 3
private val MEDIA_THUMB_SIZE = 40.dp

/**
 * Result rows for the Search page.
 *
 * A row is always a [ThreadListRow] (C10), so the list rhythm, selection paint and
 * keyboard ring come from the shared row rather than a search-only card. Two extras are
 * composed *inside* the row's trailing/meta slots:
 *
 * - **highlight** (`search.highlight`): the server's snippet is markup (`<b>…</b>` for
 *   Discourse, plain text for Tieba). It is rendered by the shared
 *   [ThreadRichBody]/[ai.saniou.coreui.components.content.BodyMarkup] grammar instead of a
 *   second highlighter, so emphasis, links and spoilers behave exactly as in the reader.
 *   A payload with no markup falls back to the plain [SearchTopic.excerpt] meta line.
 * - **media** (`search.media`): up to [MEDIA_STRIP_MAX] thumbnails, or a single video
 *   badge. The payload decides: an empty list draws nothing at all, so a text-only source
 *   never gets an empty strip.
 */
@Composable
internal fun TopicRow(
    hit: SearchTopic,
    selected: Boolean,
    onClick: () -> Unit,
    highlightTerms: List<String> = emptyList(),
) {
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val meta = listOf(hit.sourceName, hit.authorName)
        .filter { it.isNotBlank() }
        .joinToString(" · ")
    val heading = listHeading(hit.title, hit.excerpt, hit.usesPlaceholderSentinels)
    Column(Modifier.fillMaxWidth()) {
        ThreadListRow(
            title = heading?.text.orEmpty(),
            meta = meta,
            onClick = onClick,
            avatarName = hit.authorName.ifBlank { null },
            avatarSource = hit.accent,
            // A source that sends no portrait (A岛/NMB) keeps the slot, not a disc.
            showAvatar = hit.showAuthorAvatar,
            badges = {
                ThreadBadge(
                    text = hit.sourceName,
                    tone = ThreadBadgeTone.Source,
                    source = hit.accent,
                )
                if (hit.isLocal) ThreadBadge(text = "本地缓存", tone = ThreadBadgeTone.Neutral)
            },
            trailing = {
                Column(
                    horizontalAlignment = Alignment.End,
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = "${compactCountLabel(hit.replyCount)} 回复",
                        style = typography.meta,
                        color = colors.inkMuted,
                        maxLines = 1,
                    )
                    Text(
                        text = hit.timeLabel,
                        style = typography.micro,
                        color = colors.inkMuted,
                        maxLines = 1,
                    )
                }
            },
            selected = selected,
            minHeight = if (ThreadTheme.window.isPhone) 72.dp else 76.dp,
            contentDescription = "主题：${heading?.text.orEmpty()}，${hit.sourceName}",
        )
        SearchRowExtras(
            snippet = if (heading?.fromBody == true) null else hit.excerpt,
            snippetMarkup = if (heading?.fromBody == true) null else hit.excerptMarkup,
            media = hit.media,
            highlightTerms = highlightTerms,
        )
    }
}

@Composable
internal fun PostRow(
    hit: SearchPost,
    selected: Boolean,
    onClick: () -> Unit,
    highlightTerms: List<String> = emptyList(),
) {
    val colors = ThreadTheme.colors
    val topic = hit.topicTitle?.takeIf { it.isNotBlank() } ?: "主题 #${hit.topicId}"
    val meta = listOf(hit.sourceName, topic, hit.authorName, hit.timeLabel)
        .filter { it.isNotBlank() }
        .joinToString(" · ")
    Column(Modifier.fillMaxWidth()) {
        val markup = hit.excerptMarkup?.takeIf { it.isNotBlank() }
        ThreadListRow(
            title = hit.excerpt.ifBlank { "（空回复）" },
            meta = meta,
            onClick = onClick,
            // A reply's snippet *is* its title, so a marked-up snippet replaces the plain
            // one instead of being repeated underneath it. The row stays a single text run.
            titleContent = markup?.let {
                {
                    ThreadRichBody(
                        source = it,
                        style = ThreadTheme.typography.rowTitle,
                        color = colors.ink,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        highlightStyle = searchHighlightStyle(),
                        highlightTerms = highlightTerms,
                    )
                }
            },
            avatarName = hit.authorName.ifBlank { null },
            avatarSource = hit.accent,
            // A source that sends no portrait (A岛/NMB) keeps the slot, not a disc.
            showAvatar = hit.showAuthorAvatar,
            badges = {
                if (hit.isLocal) {
                    ThreadBadge(text = "本地缓存", tone = ThreadBadgeTone.Neutral)
                }
            },
            selected = selected,
            minHeight = 64.dp,
            contentDescription = "回复：${hit.excerpt}",
        )
        if (hit.media.isNotEmpty()) {
            SearchRowExtras(
                snippet = null,
                snippetMarkup = null,
                media = hit.media,
                highlightTerms = highlightTerms,
            )
        }
    }
}

/**
 * `search.users`: name plus whatever the source actually reported.
 *
 * `intro` and `level` stay null when absent, so an unenriched source shows only the
 * `用户 · source` meta instead of a fabricated "Lv.0 / 无简介".
 */
@Composable
internal fun UserRow(
    hit: SearchUser,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val meta = buildList {
        add("用户")
        add(hit.sourceName)
        hit.level?.let { add("Lv.$it") }
        hit.intro?.takeIf { it.isNotBlank() }?.let { add(it.take(60)) }
    }.joinToString(" · ")
    ThreadListRow(
        title = hit.name,
        meta = meta,
        onClick = onClick,
        avatar = hit.avatarUrl?.takeIf { it.isNotBlank() }?.let { url ->
            {
                ThreadImage(
                    url = url,
                    contentDescription = null,
                    modifier = Modifier
                        .size(24.dp)
                        .clip(RoundedCornerShape(ThreadTheme.radii.full)),
                )
            }
        },
        avatarName = hit.name,
        avatarSource = hit.accent,
        selected = selected,
        minHeight = 56.dp,
        contentDescription = "用户：${hit.name}",
    )
}

@Composable
internal fun ChannelRow(
    hit: SearchChannel,
    selected: Boolean,
    onClick: () -> Unit,
) {
    ThreadListRow(
        title = hit.name,
        meta = hit.description.ifBlank { "板块 · ${hit.sourceName}" },
        onClick = onClick,
        badges = {
            ThreadBadge(
                text = hit.sourceName,
                tone = ThreadBadgeTone.Source,
                source = hit.accent,
            )
        },
        selected = selected,
        minHeight = 56.dp,
        contentDescription = "板块：${hit.name}",
    )
}

@Composable
internal fun TagChips(
    tags: List<SearchTag>,
    selectedKey: String?,
    onSelect: (SearchTag) -> Unit,
) {
    val spacing = ThreadTheme.spacing
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = spacing.s5, vertical = spacing.s3),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.s3),
    ) {
        tags.forEach { tag ->
            ai.saniou.coreui.components.primitives.ThreadFilterChip(
                label = tag.tag,
                selected = selectedKey == SearchRow.Tag(tag).key,
                onClick = { onSelect(tag) },
            )
        }
    }
}

/**
 * Paint for a matched span.
 *
 * Deliberately **not** `accentSoft`: that token is also the selected-row background, so a
 * hit inside the selected row would paint itself invisible. The warm `warnSoft` fill is
 * distinct from all three row states (transparent / `surfaceSunken` hover / `accentSoft`
 * selected) and stays legible in Paper, Graphite and Amoled.
 */
@Composable
internal fun searchHighlightStyle(): SpanStyle {
    val colors = ThreadTheme.colors
    return SpanStyle(
        background = colors.warnSoft,
        color = colors.ink,
        fontWeight = FontWeight.Medium,
    )
}

/**
 * The literal terms to mark when the payload is plain text.
 *
 * The submitted query is the only honest source: it is what the user asked the source for.
 * Discourse operators (`@user`, `#cat`, `tags:x`, `order:latest`, `after:2026-01-01`) are
 * dropped because they never appear verbatim in a body, and a one-character needle is
 * rejected by the parser itself.
 */
internal fun String.highlightTerms(): List<String> = split(' ', '\n', '\t')
    .map { it.trim() }
    .filter { it.isNotEmpty() && !it.startsWith("@") && !it.startsWith("#") }
    .filter { ':' !in it }
    .filter { it.length >= 2 }
    .distinctBy { it.lowercase() }
    .take(HIGHLIGHT_TERM_LIMIT)

private const val HIGHLIGHT_TERM_LIMIT = 8

/**
 * The snippet/media block under a row.
 *
 * [snippetMarkup] is rendered as markup when present (highlight), otherwise [snippet] is
 * plain text. Media is a capped strip; a video payload collapses to one badge because a
 * still frame would misrepresent it.
 */
@Composable
internal fun SearchRowExtras(
    snippet: String?,
    snippetMarkup: String?,
    media: List<SearchMedia>,
    highlightTerms: List<String> = emptyList(),
) {
    val colors = ThreadTheme.colors
    val spacing = ThreadTheme.spacing
    val markup = snippetMarkup?.takeIf { it.isNotBlank() }
    val plain = snippet?.takeIf { it.isNotBlank() }
    if (markup == null && plain == null && media.isEmpty()) return
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = spacing.s5, end = spacing.s5, bottom = spacing.s2),
        verticalArrangement = Arrangement.spacedBy(spacing.s2),
    ) {
        when {
            markup != null -> ThreadRichBody(
                source = markup,
                modifier = Modifier.fillMaxWidth(),
                style = ThreadTheme.typography.meta,
                color = colors.inkSecondary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                highlightStyle = searchHighlightStyle(),
                highlightTerms = highlightTerms,
            )

            plain != null -> ThreadRichBody(
                source = plain,
                modifier = Modifier.fillMaxWidth(),
                style = ThreadTheme.typography.meta,
                color = colors.inkSecondary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                highlightStyle = searchHighlightStyle(),
                highlightTerms = highlightTerms,
            )
        }
        if (media.isNotEmpty()) SearchMediaStrip(media)
    }
}

@Composable
private fun SearchMediaStrip(media: List<SearchMedia>) {
    val colors = ThreadTheme.colors
    val spacing = ThreadTheme.spacing
    val radii = ThreadTheme.radii
    val video = media.firstOrNull { it.isVideo }
    if (video != null) {
        MediaBadge(label = "视频", contentDescription = "视频附件")
        return
    }
    val shown = media.take(MEDIA_STRIP_MAX)
    val hidden = media.size - shown.size
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.s2),
    ) {
        shown.forEach { item ->
            Box(
                modifier = Modifier
                    .size(MEDIA_THUMB_SIZE)
                    .clip(RoundedCornerShape(radii.sm))
                    .background(colors.surfaceSunken)
                    .clearAndSetSemantics { contentDescription = "图片附件" },
            ) {
                ThreadImage(
                    url = item.thumbnailUrl ?: item.url,
                    contentDescription = null,
                    modifier = Modifier.size(MEDIA_THUMB_SIZE),
                )
            }
        }
        if (hidden > 0) MediaBadge(label = "+$hidden", contentDescription = "还有 $hidden 个附件")
    }
}

@Composable
private fun MediaBadge(label: String, contentDescription: String) {
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val radii = ThreadTheme.radii
    Box(
        modifier = Modifier
            .heightIn(min = 24.dp)
            .clip(RoundedCornerShape(radii.xs))
            .background(colors.surfaceSunken)
            .semantics { this.contentDescription = contentDescription }
            .padding(horizontal = 6.dp, vertical = 2.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text = label, style = typography.micro, color = colors.inkMuted, maxLines = 1)
    }
}
