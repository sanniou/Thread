package ai.saniou.thread.v2.article

import ai.saniou.coreui.v2.patterns.ThreadListRow
import ai.saniou.coreui.v2.primitives.ThreadBadgeDot
import ai.saniou.coreui.v2.primitives.ThreadBadgeTone
import ai.saniou.coreui.v2.primitives.ThreadButton
import ai.saniou.coreui.v2.primitives.ThreadButtonSize
import ai.saniou.coreui.v2.primitives.ThreadButtonVariant
import ai.saniou.coreui.v2.primitives.ThreadDivider
import ai.saniou.coreui.v2.primitives.ThreadEmptyReasonV2
import ai.saniou.coreui.v2.primitives.ThreadEmptyState
import ai.saniou.coreui.v2.primitives.ThreadErrorState
import ai.saniou.coreui.v2.primitives.ThreadIconButton
import ai.saniou.coreui.v2.primitives.ThreadIconButtonSizeV2
import ai.saniou.coreui.v2.primitives.ThreadSkeletonLine
import ai.saniou.coreui.v2.primitives.LocalThreadMediaViewerV2
import ai.saniou.coreui.v2.primitives.ThreadImageV2
import ai.saniou.coreui.v2.primitives.ThreadMediaViewerHostV2
import ai.saniou.coreui.v2.primitives.ThreadTag
import ai.saniou.coreui.v2.theme.LocalReadingMeasureV2
import ai.saniou.coreui.v2.theme.ReadingMeasureV2
import ai.saniou.coreui.v2.theme.ThreadFontStacksV2
import ai.saniou.coreui.v2.theme.ThreadThemeV2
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
import ai.saniou.coreui.v2.media.ThreadMediaSlotV2
import ai.saniou.coreui.v2.primitives.ThreadMediaItemV2
import ai.saniou.coreui.v2.primitives.ThreadImageViewerV2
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
internal fun ArticleBodyV2(
    state: ArticleStateV2,
    onEvent: (ArticleEventV2) -> Unit,
    onOpenRelated: (ArticleSummaryV2) -> Unit,
) {
    val article = state.article ?: return
    val spacing = ThreadThemeV2.spacing
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = spacing.s10),
    ) {
        item(key = "article-head") {
            ArticleHeadV2(article)
        }
        if (article.media.isNotEmpty()) {
            item(key = "article-media") {
                ArticleMediaV2(article)
            }
        }
        itemsIndexed(article.blocks, key = { index, _ -> "article-block-$index" }) { _, block ->
            ArticleBlockViewV2(block)
        }
        item(key = "article-actions") {
            ArticleActionsV2(state = state, onEvent = onEvent)
        }
        if (state.related.isNotEmpty()) {
            item(key = "article-related") {
                ArticleRelatedV2(items = state.related, onOpenRelated = onOpenRelated)
            }
        }
    }
}

@Composable
internal fun ArticleHeadV2(article: ArticleV2) {
    val colors = ThreadThemeV2.colors
    val spacing = ThreadThemeV2.spacing
    val typography = ThreadThemeV2.typography
    val measure = LocalReadingMeasureV2.current
    val titleStyle = typography.articleBody.copy(
        fontFamily = ThreadFontStacksV2.ui,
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
            ArticleHeroV2(article)
        }
        Spacer(Modifier.height(spacing.s7))
        ThreadDivider()
        Spacer(Modifier.height(spacing.s6))
    }
}

/**
 * Reserved hero box. There is no image loader in the v2 stack yet, so drawing a
 * grey 16:9 well plus an explicit caption is the honest rendering — never a fake
 * remote image or a stock photo.
 */
@Composable
internal fun ArticleHeroV2(article: ArticleV2) {
    val colors = ThreadThemeV2.colors
    val radii = ThreadThemeV2.radii
    val openViewer = LocalThreadMediaViewerV2.current
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(16f / 9f)
            .clip(radii.mdShape)
            .background(colors.surfaceSunken)
            .clickable(enabled = article.hasHero) {
                openViewer?.invoke(
                    listOf(
                        ThreadMediaItemV2(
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
        ThreadImageV2(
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
internal fun ArticleMediaV2(article: ArticleV2) {
    val spacing = ThreadThemeV2.spacing
    ReadingColumn {
        Spacer(Modifier.height(spacing.s4))
        article.media.forEach { clip ->
            ThreadMediaSlotV2(clip = clip)
            Spacer(Modifier.height(spacing.s2))
        }
    }
}

@Composable
internal fun ArticleBlockViewV2(block: ArticleBlockV2) {
    val colors = ThreadThemeV2.colors
    val spacing = ThreadThemeV2.spacing
    val typography = ThreadThemeV2.typography
    val bodyStyle = typography.articleBody.withReadingLineHeight(
        LocalReadingMeasureV2.current.lineHeightMultiplier,
    )

    ReadingColumn {
        when (block.kind) {
            ArticleBlockKindV2.Paragraph -> {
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

            ArticleBlockKindV2.Heading -> {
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

            ArticleBlockKindV2.Quote -> {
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

            ArticleBlockKindV2.Bullet, ArticleBlockKindV2.Numbered -> {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(spacing.s3),
                ) {
                    Text(
                        text = block.marker ?: if (block.kind == ArticleBlockKindV2.Bullet) "•" else "·",
                        style = bodyStyle.copy(color = colors.accent),
                    )
                    SelectionContainer(modifier = Modifier.weight(1f)) {
                        Text(text = block.text, style = bodyStyle, color = colors.ink)
                    }
                }
                Spacer(Modifier.height(spacing.s3))
            }

            ArticleBlockKindV2.Code -> {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(ThreadThemeV2.radii.smShape)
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
    val measure = LocalReadingMeasureV2.current
    val gutter = if (ThreadThemeV2.window.isPhone) {
        ThreadThemeV2.spacing.gutterPagePhone
    } else {
        ThreadThemeV2.spacing.gutterPageWide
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
 * the design baseline ([ReadingMeasureV2.DEFAULT_LINE_HEIGHT_MULTIPLIER]) so the
 * default setting renders exactly as before.
 *
 * [minLineHeight]/[maxLineHeight] are sp clamps for display type: the article
 * title must not collapse below its 40sp design height or balloon past 56sp.
 *
 * The explicit [LineHeightStyle] is load-bearing: without it the platform default
 * trims the extra leading, so a persisted multiplier barely moves the rendered
 * line spacing.
 */
