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

internal const val ARTICLE_PAGE_TAG = "v2-article-page"
internal const val ARTICLE_HERO_TAG = "v2-article-hero"

/**
 * Stateful article reader entry point: owns the store and the first read.
 * [onOpenRelated] is navigation and stays in the shell.
 */
@Composable
fun ArticleScreenV2(
    initialState: ArticleStateV2,
    dependencies: ArticleDependenciesV2,
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null,
    onOpenRelated: (ArticleSummaryV2) -> Unit = {},
) {
    val scope = rememberCoroutineScope()
    val store = remember(dependencies, initialState.articleId) {
        ArticleStoreV2(
            dependencies = dependencies,
            scope = scope,
            initialState = initialState,
        )
    }
    LaunchedEffect(store) { store.start() }
    val state by store.state.collectAsState()
    ThreadMediaViewerHostV2(modifier = modifier) {
        ArticlePageV2(
            state = state,
            onEvent = store::dispatch,
            onBack = onBack,
            onOpenRelated = onOpenRelated,
        )
    }
}

/**
 * Article reader (T4 reading route).
 *
 * The page owns its 56dp reading header (the shell hides its own for this route),
 * a centered reading measure (persisted `readerWidthDp`, 720dp by default), a
 * 32/40 serif title, 17sp serif body whose line height follows the persisted
 * `readerLineHeight`, and the bottom
 * action row. Images are honest: the hero is only a reserved 16:9 box when the
 * domain row carries an `imageUrl`; no loader exists in v2 yet.
 */
@Composable
fun ArticlePageV2(
    state: ArticleStateV2,
    onEvent: (ArticleEventV2) -> Unit,
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null,
    onOpenRelated: (ArticleSummaryV2) -> Unit = {},
) {
    val colors = ThreadThemeV2.colors
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(colors.canvas)
            .testTag(ARTICLE_PAGE_TAG),
    ) {
        Column(Modifier.fillMaxSize()) {
            ArticleHeaderV2(state = state, onBack = onBack)
            ThreadDivider()
            state.bannerMessage?.let { message -> ArticleBannerV2(message) }
            when (state.phase) {
                ArticlePhaseV2.Loading -> ArticleLoadingV2()
                ArticlePhaseV2.Error -> ArticleErrorV2(state = state, onEvent = onEvent)
                ArticlePhaseV2.Empty -> ArticleEmptyV2(
                    state = state,
                    onEvent = onEvent,
                    onBack = onBack,
                )
                ArticlePhaseV2.Ready -> ArticleBodyV2(
                    state = state,
                    onEvent = onEvent,
                    onOpenRelated = onOpenRelated,
                )
            }
        }
    }
}

@Composable
private fun ArticleHeaderV2(
    state: ArticleStateV2,
    onBack: (() -> Unit)?,
) {
    val colors = ThreadThemeV2.colors
    val spacing = ThreadThemeV2.spacing
    val typography = ThreadThemeV2.typography
    val article = state.article
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = ThreadThemeV2.window.panes.headerHeight)
            .padding(horizontal = spacing.s5),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.s2),
    ) {
        if (onBack != null) {
            ThreadIconButton(
                contentDescription = "返回",
                onClick = onBack,
                size = ThreadIconButtonSizeV2.Compact,
            ) { Text("‹", style = typography.sectionTitle, color = colors.ink) }
        }
        Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.s2),
        ) {
            ThreadBadgeDot(
                tone = ThreadBadgeTone.Source,
                source = article?.accent,
            )
            Text(
                text = article?.sourceName ?: "阅读",
                style = typography.meta,
                color = colors.inkSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun ArticleBannerV2(message: String) {
    val colors = ThreadThemeV2.colors
    val spacing = ThreadThemeV2.spacing
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(colors.warnSoft)
            .padding(horizontal = spacing.s5, vertical = spacing.s3),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = message,
            style = ThreadThemeV2.typography.uiBody,
            color = colors.warn,
        )
    }
}

@Composable
private fun ArticleLoadingV2() {
    val spacing = ThreadThemeV2.spacing
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(vertical = spacing.s8),
        verticalArrangement = Arrangement.spacedBy(spacing.s4),
    ) {
        ReadingColumn {
            ThreadSkeletonLine(widthFraction = 0.86f, height = 30.dp)
            Spacer(Modifier.height(spacing.s3))
            ThreadSkeletonLine(widthFraction = 0.42f, height = 12.dp)
            Spacer(Modifier.height(spacing.s8))
            repeat(6) { index ->
                ThreadSkeletonLine(
                    widthFraction = if (index % 3 == 2) 0.68f else 1f,
                    height = 14.dp,
                )
                Spacer(Modifier.height(spacing.s4))
            }
        }
    }
}

@Composable
private fun ArticleErrorV2(state: ArticleStateV2, onEvent: (ArticleEventV2) -> Unit) {
    ThreadErrorState(
        title = "文章加载失败",
        message = state.errorMessage,
        onRetry = { onEvent(ArticleEventV2.Retry) },
        modifier = Modifier.fillMaxWidth().padding(top = ThreadThemeV2.spacing.s10),
    )
}

@Composable
private fun ArticleEmptyV2(
    state: ArticleStateV2,
    onEvent: (ArticleEventV2) -> Unit,
    onBack: (() -> Unit)?,
) {
    ThreadEmptyState(
        reason = ThreadEmptyReasonV2.NoContent,
        title = "这篇文章没有正文",
        body = "订阅源只提供了标题或摘要，可打开原文查看完整内容。",
        modifier = Modifier.fillMaxWidth().padding(top = ThreadThemeV2.spacing.s10),
        primaryAction = if (state.canOpenOriginal) {
            {
                ThreadButton(
                    onClick = { onEvent(ArticleEventV2.OpenOriginal) },
                    text = "打开原文",
                    variant = ThreadButtonVariant.Secondary,
                )
            }
        } else {
            null
        },
        secondaryAction = onBack?.let { back ->
            { ThreadButton(onClick = back, text = "返回", variant = ThreadButtonVariant.Quiet) }
        },
    )
}

@Composable
private fun ArticleBodyV2(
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
private fun ArticleHeadV2(article: ArticleV2) {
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
private fun ArticleHeroV2(article: ArticleV2) {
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

@Composable
private fun ArticleBlockViewV2(block: ArticleBlockV2) {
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
private fun ArticleActionsV2(
    state: ArticleStateV2,
    onEvent: (ArticleEventV2) -> Unit,
) {
    val spacing = ThreadThemeV2.spacing
    ReadingColumn {
        Spacer(Modifier.height(spacing.s4))
        ThreadDivider()
        Spacer(Modifier.height(spacing.s5))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(spacing.s3),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ThreadButton(
                onClick = { onEvent(ArticleEventV2.ToggleBookmark) },
                text = if (state.bookmarked) "已收藏" else "收藏",
                variant = if (state.bookmarked) {
                    ThreadButtonVariant.Secondary
                } else {
                    ThreadButtonVariant.Quiet
                },
                size = ThreadButtonSize.Compact,
                loading = state.pendingBookmark != null,
            )
            ThreadButton(
                onClick = { onEvent(ArticleEventV2.Share) },
                text = "分享",
                variant = ThreadButtonVariant.Quiet,
                size = ThreadButtonSize.Compact,
                enabled = state.canShare,
            )
            ThreadButton(
                onClick = { onEvent(ArticleEventV2.OpenOriginal) },
                text = "打开原文",
                variant = ThreadButtonVariant.Quiet,
                size = ThreadButtonSize.Compact,
                enabled = state.canOpenOriginal,
            )
            ThreadButton(
                onClick = { onEvent(ArticleEventV2.CopyLink) },
                text = "复制链接",
                variant = ThreadButtonVariant.Quiet,
                size = ThreadButtonSize.Compact,
                enabled = state.canOpenOriginal,
            )
            ThreadButton(
                onClick = { onEvent(ArticleEventV2.MarkUnread) },
                text = "标记未读",
                variant = ThreadButtonVariant.Quiet,
                size = ThreadButtonSize.Compact,
                enabled = state.read,
            )
        }
    }
}

@Composable
private fun ArticleRelatedV2(
    items: List<ArticleSummaryV2>,
    onOpenRelated: (ArticleSummaryV2) -> Unit,
) {
    val colors = ThreadThemeV2.colors
    val spacing = ThreadThemeV2.spacing
    Column(Modifier.fillMaxWidth()) {
        ReadingColumn {
            Spacer(Modifier.height(spacing.s7))
            ThreadDivider()
            Spacer(Modifier.height(spacing.s6))
            Text(
                text = "相关阅读",
                style = ThreadThemeV2.typography.sectionTitle,
                color = colors.ink,
            )
        }
        items.forEach { item ->
            ThreadListRow(
                title = item.title,
                meta = item.meta,
                onClick = { onOpenRelated(item) },
                avatarName = item.sourceName,
                avatarSource = item.accent,
            )
        }
    }
}

/**
 * Centered reading measure from [LocalReadingMeasureV2]: persisted width, 16dp
 * phone / 24dp wide gutters.
 */
@Composable
private fun ReadingColumn(content: @Composable ColumnScope.() -> Unit) {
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
private fun TextStyle.withReadingLineHeight(
    multiplier: Float,
    minLineHeight: Float = 0f,
    maxLineHeight: Float = Float.MAX_VALUE,
): TextStyle {
    val scaled = lineHeight.value * multiplier / ReadingMeasureV2.DEFAULT_LINE_HEIGHT_MULTIPLIER
    return copy(
        lineHeight = scaled.coerceIn(minLineHeight, maxLineHeight).sp,
        lineHeightStyle = LineHeightStyle(
            alignment = LineHeightStyle.Alignment.Center,
            trim = LineHeightStyle.Trim.None,
        ),
    )
}
