package ai.saniou.thread.feature.article

import ai.saniou.coreui.components.patterns.ThreadListRow
import ai.saniou.coreui.components.primitives.ThreadBadgeDot
import ai.saniou.coreui.components.primitives.ThreadBadgeTone
import ai.saniou.coreui.components.primitives.ThreadButton
import ai.saniou.coreui.components.primitives.ThreadButtonSize
import ai.saniou.coreui.components.primitives.ThreadButtonVariant
import ai.saniou.coreui.components.primitives.ThreadDivider
import ai.saniou.coreui.components.primitives.ThreadEmptyReason
import ai.saniou.coreui.components.primitives.ThreadEmptyState
import ai.saniou.coreui.components.primitives.ThreadErrorState
import ai.saniou.coreui.components.primitives.ThreadIconButton
import ai.saniou.coreui.components.primitives.ThreadIconButtonSize
import ai.saniou.coreui.components.primitives.ThreadSkeletonLine
import ai.saniou.coreui.components.primitives.LocalThreadMediaViewer
import ai.saniou.coreui.components.primitives.ThreadImage
import ai.saniou.coreui.components.primitives.ThreadMediaViewerHost
import ai.saniou.coreui.components.primitives.ThreadTag
import ai.saniou.coreui.components.theme.LocalReadingMeasure
import ai.saniou.coreui.components.theme.ReadingMeasure
import ai.saniou.coreui.components.theme.ThreadFontStacks
import ai.saniou.coreui.components.theme.ThreadTheme
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.foundation.clickable
import ai.saniou.coreui.components.media.ThreadMediaSlot
import ai.saniou.coreui.components.primitives.ThreadMediaItem
import ai.saniou.coreui.components.primitives.ThreadImageViewer
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
internal fun ArticleBody(
    state: ArticleState,
    onEvent: (ArticleEvent) -> Unit,
    onOpenRelated: (ArticleSummary) -> Unit,
) {
    val article = state.article ?: return
    val spacing = ThreadTheme.spacing
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = spacing.s10),
    ) {
        item(key = "article-head") {
            ArticleHead(article)
        }
        if (article.media.isNotEmpty()) {
            item(key = "article-media") {
                ArticleMedia(article)
            }
        }
        itemsIndexed(article.blocks, key = { index, _ -> "article-block-$index" }) { _, block ->
            ArticleBlockView(block)
        }
        item(key = "article-actions") {
            ArticleActions(state = state, onEvent = onEvent)
        }
        if (state.related.isNotEmpty()) {
            item(key = "article-related") {
                ArticleRelated(items = state.related, onOpenRelated = onOpenRelated)
            }
        }
    }
}

@Composable
internal fun ArticleHead(article: Article) {
    val colors = ThreadTheme.colors
    val spacing = ThreadTheme.spacing
    val typography = ThreadTheme.typography
    val measure = LocalReadingMeasure.current
    val titleStyle = typography.articleBody.copy(
        fontFamily = ThreadFontStacks.ui,
        fontSize = 32.sp,
        lineHeight = 40.sp,
        fontWeight = FontWeight.SemiBold,
        textAlign = TextAlign.Start,
    ).withReadingLineHeight(
        multiplier = measure.lineHeightMultiplier,
        minLineHeight = 40f,
        maxLineHeight = 56f,
    )
    ReadingColumn {
        Spacer(Modifier.height(spacing.s8))
        SelectionContainer {
            Text(
                text = article.title,
                style = titleStyle,
                color = colors.ink,
            )
        }
        Spacer(Modifier.height(spacing.s4))
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.s2),
        ) {
            article.author?.takeIf { it.isNotBlank() }?.let { author ->
                ThreadTag(text = author, source = article.accent)
                Text("·", style = typography.meta, color = colors.inkMuted)
            }
            if (article.publishedLabel.isNotBlank()) {
                Text(
                    text = article.publishedLabel,
                    style = typography.meta,
                    color = colors.inkMuted,
                    maxLines = 1,
                )
                Text("·", style = typography.meta, color = colors.inkMuted)
            }
            Text(
                text = article.readingLabel,
                style = typography.meta,
                color = colors.inkMuted,
                maxLines = 1,
            )
        }
        if (article.hasHero) {
            Spacer(Modifier.height(spacing.s7))
            ArticleHero(article)
        }
        Spacer(Modifier.height(spacing.s7))
        ThreadDivider()
        Spacer(Modifier.height(spacing.s6))
    }
}

/**
 * Reserved hero box. There is no image loader in the stack yet, so drawing a
 * grey 16:9 well plus an explicit caption is the honest rendering — never a fake
 * remote image or a stock photo.
 */
@Composable
internal fun ArticleHero(article: Article) {
    val colors = ThreadTheme.colors
    val radii = ThreadTheme.radii
    val openViewer = LocalThreadMediaViewer.current
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(16f / 9f)
            .clip(radii.mdShape)
            .background(colors.surfaceSunken)
            .clickable(enabled = article.hasHero) {
                openViewer?.invoke(
                    listOf(
                        ThreadMediaItem(
                            url = article.imageUrl ?: return@clickable,
                            description = "文章封面",
                        ),
                    ),
                    0,
                )
            }
            .testTag(ARTICLE_HERO_TAG),
        contentAlignment = Alignment.Center,
    ) {
        ThreadImage(
            url = article.imageUrl,
            contentDescription = "文章封面",
            modifier = Modifier.fillMaxSize(),
        )
    }
}

/**
 * Video/audio URLs found in the article body.
 *
 * Feed bodies are often HTML with a `<video>`/`<audio>` tag or a bare media link;
 * the block parser only produces text, so the clips are extracted once in the
 * wiring and rendered here. A source that supplies none renders nothing.
 */
@Composable
internal fun ArticleMedia(article: Article) {
    val spacing = ThreadTheme.spacing
    ReadingColumn {
        Spacer(Modifier.height(spacing.s4))
        article.media.forEach { clip ->
            ThreadMediaSlot(clip = clip)
            Spacer(Modifier.height(spacing.s2))
        }
    }
}

@Composable
internal fun ArticleBlockView(block: ArticleBlock) {
    val colors = ThreadTheme.colors
    val spacing = ThreadTheme.spacing
    val typography = ThreadTheme.typography
    val bodyStyle = typography.articleBody.withReadingLineHeight(
        LocalReadingMeasure.current.lineHeightMultiplier,
    )

    ReadingColumn {
        when (block.kind) {
            ArticleBlockKind.Paragraph -> {
                SelectionContainer {
                    Text(
                        text = block.text,
                        style = bodyStyle,
                        color = colors.ink,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                Spacer(Modifier.height(spacing.s5))
            }

            ArticleBlockKind.Heading -> {
                Spacer(Modifier.height(spacing.s5))
                SelectionContainer {
                    Text(
                        text = block.text,
                        style = bodyStyle.copy(
                            fontSize = if (block.level <= 2) 22.sp else 19.sp,
                            lineHeight = if (block.level <= 2) 30.sp else 26.sp,
                            fontWeight = FontWeight.SemiBold,
                        ),
                        color = colors.ink,
                    )
                }
                Spacer(Modifier.height(spacing.s4))
            }

            ArticleBlockKind.Quote -> {
                Row(
                    modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min),
                    horizontalArrangement = Arrangement.spacedBy(spacing.s5),
                ) {
                    Box(
                        Modifier
                            .width(2.dp)
                            .fillMaxHeight()
                            .background(colors.lineStrong),
                    )
                    SelectionContainer(modifier = Modifier.weight(1f)) {
                        Text(
                            text = block.text,
                            style = bodyStyle.copy(fontStyle = FontStyle.Italic),
                            color = colors.inkSecondary,
                        )
                    }
                }
                Spacer(Modifier.height(spacing.s5))
            }

            ArticleBlockKind.Bullet, ArticleBlockKind.Numbered -> {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(spacing.s3),
                ) {
                    Text(
                        text = block.marker ?: if (block.kind == ArticleBlockKind.Bullet) "•" else "·",
                        style = bodyStyle.copy(color = colors.accent),
                    )
                    SelectionContainer(modifier = Modifier.weight(1f)) {
                        Text(text = block.text, style = bodyStyle, color = colors.ink)
                    }
                }
                Spacer(Modifier.height(spacing.s3))
            }

            ArticleBlockKind.Code -> {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(ThreadTheme.radii.smShape)
                        .background(colors.surfaceSunken)
                        .padding(spacing.s5),
                ) {
                    Text(
                        text = block.text,
                        style = typography.code,
                        color = colors.inkSecondary,
                        softWrap = false,
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                    )
                }
                Spacer(Modifier.height(spacing.s5))
            }
        }
    }
}

@Composable
internal fun ReadingColumn(content: @Composable ColumnScope.() -> Unit) {
    val measure = LocalReadingMeasure.current
    val gutter = if (ThreadTheme.window.isPhone) {
        ThreadTheme.spacing.gutterPagePhone
    } else {
        ThreadTheme.spacing.gutterPageWide
    }
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.Center,
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = measure.maxWidthDp.dp)
                .fillMaxWidth()
                .padding(horizontal = gutter),
            content = content,
        )
    }
}

/**
 * Scales a reading style's line height by the persisted multiplier, relative to
 * the design baseline ([ReadingMeasure.DEFAULT_LINE_HEIGHT_MULTIPLIER]) so the
 * default setting renders exactly as before.
 *
 * [minLineHeight]/[maxLineHeight] are sp clamps for display type: the article
 * title must not collapse below its 40sp design height or balloon past 56sp.
 *
 * The explicit [LineHeightStyle] is load-bearing: without it the platform default
 * trims the extra leading, so a persisted multiplier barely moves the rendered
 * line spacing.
 */
