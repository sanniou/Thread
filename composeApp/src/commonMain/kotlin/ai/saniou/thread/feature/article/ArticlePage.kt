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

internal const val ARTICLE_PAGE_TAG = "thread-article-page"
internal const val ARTICLE_HERO_TAG = "thread-article-hero"

/**
 * Stateful article reader entry point: owns the store and the first read.
 * [onOpenRelated] is navigation and stays in the shell.
 */
@Composable
fun ArticleScreen(
    initialState: ArticleState,
    dependencies: ArticleDependencies,
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null,
    onOpenRelated: (ArticleSummary) -> Unit = {},
) {
    val scope = rememberCoroutineScope()
    val store = remember(dependencies, initialState.articleId) {
        ArticleStore(
            dependencies = dependencies,
            scope = scope,
            initialState = initialState,
        )
    }
    LaunchedEffect(store) { store.start() }
    val state by store.state.collectAsState()
    ThreadMediaViewerHost(modifier = modifier) {
        ArticlePage(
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
 * domain row carries an `imageUrl`; no loader exists yet.
 */
@Composable
fun ArticlePage(
    state: ArticleState,
    onEvent: (ArticleEvent) -> Unit,
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null,
    onOpenRelated: (ArticleSummary) -> Unit = {},
) {
    val colors = ThreadTheme.colors
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(colors.canvas)
            .testTag(ARTICLE_PAGE_TAG),
    ) {
        Column(Modifier.fillMaxSize()) {
            ArticleHeader(state = state, onBack = onBack)
            ThreadDivider()
            state.bannerMessage?.let { message -> ArticleBanner(message) }
            when (state.phase) {
                ArticlePhase.Loading -> ArticleLoading()
                ArticlePhase.Error -> ArticleError(state = state, onEvent = onEvent)
                ArticlePhase.Empty -> ArticleEmpty(
                    state = state,
                    onEvent = onEvent,
                    onBack = onBack,
                )
                ArticlePhase.Ready -> ArticleBody(
                    state = state,
                    onEvent = onEvent,
                    onOpenRelated = onOpenRelated,
                )
            }
        }
    }
}

@Composable
private fun ArticleHeader(
    state: ArticleState,
    onBack: (() -> Unit)?,
) {
    val colors = ThreadTheme.colors
    val spacing = ThreadTheme.spacing
    val typography = ThreadTheme.typography
    val article = state.article
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = ThreadTheme.window.panes.headerHeight)
            .padding(horizontal = spacing.s5),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.s2),
    ) {
        if (onBack != null) {
            ThreadIconButton(
                contentDescription = "返回",
                onClick = onBack,
                size = ThreadIconButtonSize.Compact,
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
private fun ArticleBanner(message: String) {
    val colors = ThreadTheme.colors
    val spacing = ThreadTheme.spacing
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(colors.warnSoft)
            .padding(horizontal = spacing.s5, vertical = spacing.s3),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = message,
            style = ThreadTheme.typography.uiBody,
            color = colors.warn,
        )
    }
}

@Composable
private fun ArticleLoading() {
    val spacing = ThreadTheme.spacing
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
private fun ArticleError(state: ArticleState, onEvent: (ArticleEvent) -> Unit) {
    ThreadErrorState(
        title = "文章加载失败",
        message = state.errorMessage,
        onRetry = { onEvent(ArticleEvent.Retry) },
        modifier = Modifier.fillMaxWidth().padding(top = ThreadTheme.spacing.s10),
    )
}

@Composable
private fun ArticleEmpty(
    state: ArticleState,
    onEvent: (ArticleEvent) -> Unit,
    onBack: (() -> Unit)?,
) {
    ThreadEmptyState(
        reason = ThreadEmptyReason.NoContent,
        title = "这篇文章没有正文",
        body = "订阅源只提供了标题或摘要，可打开原文查看完整内容。",
        modifier = Modifier.fillMaxWidth().padding(top = ThreadTheme.spacing.s10),
        primaryAction = if (state.canOpenOriginal) {
            {
                ThreadButton(
                    onClick = { onEvent(ArticleEvent.OpenOriginal) },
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
internal fun ArticleActions(
    state: ArticleState,
    onEvent: (ArticleEvent) -> Unit,
) {
    val spacing = ThreadTheme.spacing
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
                onClick = { onEvent(ArticleEvent.ToggleBookmark) },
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
                onClick = { onEvent(ArticleEvent.Share) },
                text = "分享",
                variant = ThreadButtonVariant.Quiet,
                size = ThreadButtonSize.Compact,
                enabled = state.canShare,
            )
            ThreadButton(
                onClick = { onEvent(ArticleEvent.OpenOriginal) },
                text = "打开原文",
                variant = ThreadButtonVariant.Quiet,
                size = ThreadButtonSize.Compact,
                enabled = state.canOpenOriginal,
            )
            ThreadButton(
                onClick = { onEvent(ArticleEvent.CopyLink) },
                text = "复制链接",
                variant = ThreadButtonVariant.Quiet,
                size = ThreadButtonSize.Compact,
                enabled = state.canOpenOriginal,
            )
            ThreadButton(
                onClick = { onEvent(ArticleEvent.MarkUnread) },
                text = "标记未读",
                variant = ThreadButtonVariant.Quiet,
                size = ThreadButtonSize.Compact,
                enabled = state.read,
            )
        }
    }
}

@Composable
internal fun ArticleRelated(
    items: List<ArticleSummary>,
    onOpenRelated: (ArticleSummary) -> Unit,
) {
    val colors = ThreadTheme.colors
    val spacing = ThreadTheme.spacing
    Column(Modifier.fillMaxWidth()) {
        ReadingColumn {
            Spacer(Modifier.height(spacing.s7))
            ThreadDivider()
            Spacer(Modifier.height(spacing.s6))
            Text(
                text = "相关阅读",
                style = ThreadTheme.typography.sectionTitle,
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
 * Centered reading measure from [LocalReadingMeasure]: persisted width, 16dp
 * phone / 24dp wide gutters.
 */
internal fun TextStyle.withReadingLineHeight(
    multiplier: Float,
    minLineHeight: Float = 0f,
    maxLineHeight: Float = Float.MAX_VALUE,
): TextStyle {
    val scaled = lineHeight.value * multiplier / ReadingMeasure.DEFAULT_LINE_HEIGHT_MULTIPLIER
    return copy(
        lineHeight = scaled.coerceIn(minLineHeight, maxLineHeight).sp,
        lineHeightStyle = LineHeightStyle(
            alignment = LineHeightStyle.Alignment.Center,
            trim = LineHeightStyle.Trim.None,
        ),
    )
}
