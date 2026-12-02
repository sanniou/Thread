package ai.saniou.reader.workflow.articledetail

import ai.saniou.corecommon.compose.rememberParameterizedScreenModel
import ai.saniou.corecommon.utils.toRelativeTimeString
import ai.saniou.coreui.atoms.ThreadDivider
import ai.saniou.coreui.atoms.ThreadIconButton
import ai.saniou.coreui.atoms.ThreadIconButtonVariant
import ai.saniou.coreui.atoms.ThreadTag
import ai.saniou.coreui.foundation.spacing
import ai.saniou.coreui.interaction.rememberThreadClipboard
import ai.saniou.coreui.platform.LocalShareService
import ai.saniou.coreui.layout.LocalThreadWindowInfo
import ai.saniou.coreui.layout.ReadingCanvas
import ai.saniou.coreui.state.toAppError
import ai.saniou.coreui.theme.LocalThreadUiPreferences
import ai.saniou.coreui.widgets.NetworkImage
import ai.saniou.coreui.widgets.RichText
import ai.saniou.coreui.widgets.ThreadDetailScaffold
import ai.saniou.coreui.widgets.ThreadErrorState
import ai.saniou.coreui.widgets.RelatedContentSection
import ai.saniou.coreui.widgets.ActionItem
import ai.saniou.coreui.widgets.UnifiedActionBar
import ai.saniou.coreui.composition.LocalContentLinkHandler
import ai.saniou.coreui.theme.Dimens
import ai.saniou.coreui.widgets.ThreadLoadingState
import ai.saniou.thread.domain.model.content.RelatedContent
import ai.saniou.thread.domain.model.content.toThreadUrl
import ai.saniou.thread.domain.model.reader.Article
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import cafe.adriel.voyager.core.screen.Screen
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.currentOrThrow
import kotlinx.coroutines.launch
import androidx.paging.compose.LazyPagingItems
import androidx.paging.compose.collectAsLazyPagingItems
import org.jetbrains.compose.resources.stringResource
import thread.feature_reader.generated.resources.Res
import thread.feature_reader.generated.resources.s_0e9cfb13bf
import thread.feature_reader.generated.resources.share_via_system
import thread.feature_reader.generated.resources.s_1fae1943e6
import thread.feature_reader.generated.resources.s_29554f3cb1
import thread.feature_reader.generated.resources.label_bookmarked
import thread.feature_reader.generated.resources.s_3c731ff0a2
import thread.feature_reader.generated.resources.label_web_view
import thread.feature_reader.generated.resources.action_share
import thread.feature_reader.generated.resources.s_88d650dd4f
import thread.feature_reader.generated.resources.label_reading
import thread.feature_reader.generated.resources.reader_font_decrease
import thread.feature_reader.generated.resources.reader_font_increase
import thread.feature_reader.generated.resources.s_c578c37700
import thread.feature_reader.generated.resources.s_cee8bcba20
import thread.feature_reader.generated.resources.action_bookmark
import thread.feature_reader.generated.resources.s_dfd9994508
import thread.feature_reader.generated.resources.s_ea2ac35993

/** Test seam: the header bookmark action. */
internal const val ARTICLE_BOOKMARK_ACTION_TAG = "article-bookmark-action"

data class ArticleDetailPage(val articleId: String) : Screen {

    @OptIn(ExperimentalMaterial3Api::class)
    @Composable
    override fun Content() {
        val navigator = LocalNavigator.currentOrThrow
        val viewModel: ArticleDetailViewModel = rememberParameterizedScreenModel(
            tag = articleId,
        ) { articleId }
        val state by viewModel.state.collectAsState()
        val uriHandler = LocalUriHandler.current
        val clipboard = rememberThreadClipboard()
        val shareService = LocalShareService.current
        val scope = rememberCoroutineScope()
        val snackbar = remember { SnackbarHostState() }
        val sharedOkMsg = stringResource(Res.string.share_via_system)
        val sharedFallbackMsg = stringResource(Res.string.s_ea2ac35993)
        val rootLinkHandler = LocalContentLinkHandler.current
        val related = state.related.collectAsLazyPagingItems()

        LaunchedEffect(Unit) {
            viewModel.effect.collect { effect ->
                when (effect) {
                    ArticleDetailContract.Effect.NavigateBack -> navigator.pop()
                }
            }
        }

        ThreadDetailScaffold(
            title = state.feedSourceName ?: stringResource(Res.string.s_1fae1943e6),
            eyebrow = stringResource(Res.string.label_reading),
            subtitle = state.article?.title,
            onBack = { viewModel.onEvent(ArticleDetailContract.Event.OnClose) },
            actions = {
                ArticleDetailActions(
                    state = state,
                    onToggleBookmark = { viewModel.onEvent(ArticleDetailContract.Event.OnToggleBookmark) },
                    onShare = {
                        state.article?.let { article ->
                            val text = "${article.title}\n${article.link}"
                            val shared = shareService?.shareText(text, article.title) == true
                            if (!shared) clipboard.copyText(text)
                            scope.launch {
                                snackbar.showSnackbar(if (shared) sharedOkMsg else sharedFallbackMsg)
                            }
                        }
                    },
                    onOpenInBrowser = { state.article?.link?.let { uriHandler.openUri(it) } },
                    onShowWebView = { state.article?.id?.let { navigator.push(ArticleWebViewPage(it)) } },
                    onToggleMenu = { viewModel.onEvent(ArticleDetailContract.Event.OnToggleMenu(it)) },
                    onFontSizeChange = { viewModel.onEvent(ArticleDetailContract.Event.OnChangeFontSize(it)) },
                )
            },
            snackbarHost = { SnackbarHost(snackbar) },
            bottomBar = {
                val article = state.article
                UnifiedActionBar(
                    visible = article != null,
                    actions = listOf(
                        ActionItem(
                            label = if (article?.isBookmarked == true) stringResource(Res.string.label_bookmarked) else stringResource(Res.string.action_bookmark),
                            icon = if (article?.isBookmarked == true) Icons.Filled.Bookmark else Icons.Outlined.BookmarkBorder,
                            emphasized = article?.isBookmarked == true,
                            onClick = { viewModel.onEvent(ArticleDetailContract.Event.OnToggleBookmark) },
                        ),
                        ActionItem(
                            label = stringResource(Res.string.action_share),
                            icon = Icons.Default.Share,
                            onClick = {
                                article?.let {
                                    val text = "${it.title}\n${it.link}"
                                    val shared = shareService?.shareText(text, it.title) == true
                                    if (!shared) clipboard.copyText(text)
                                    scope.launch {
                                        snackbar.showSnackbar(if (shared) sharedOkMsg else sharedFallbackMsg)
                                    }
                                }
                            },
                        ),
                        ActionItem(
                            label = stringResource(Res.string.s_88d650dd4f),
                            icon = Icons.Default.Public,
                            onClick = { article?.link?.let { uriHandler.openUri(it) } },
                        ),
                    ),
                )
            },
        ) { padding ->
            Box(modifier = Modifier.padding(padding).fillMaxSize()) {
                when {
                    state.isLoading -> {
                        ThreadLoadingState(modifier = Modifier.fillMaxSize())
                    }
                    state.error != null -> {
                        ThreadErrorState(
                            error = state.error!!.toAppError(),
                            onRetry = { viewModel.onEvent(ArticleDetailContract.Event.OnRetry) },
                        )
                    }
                    state.article != null -> {
                        ArticleContent(
                            article = state.article!!,
                            fontSizeScale = state.fontSizeScale,
                            related = related,
                            onOpenRelated = { rootLinkHandler?.invoke(it.reference.toThreadUrl()) },
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ArticleDetailActions(
    state: ArticleDetailUiState,
    onToggleBookmark: () -> Unit,
    onShare: () -> Unit,
    onOpenInBrowser: () -> Unit,
    onShowWebView: () -> Unit,
    onToggleMenu: (Boolean) -> Unit,
    onFontSizeChange: (Float) -> Unit
) {
    state.article?.let { article ->
                ThreadIconButton(
                    icon = if (article.isBookmarked) Icons.Filled.Bookmark else Icons.Outlined.BookmarkBorder,
                    contentDescription = if (article.isBookmarked) {
                        stringResource(Res.string.label_bookmarked)
                    } else {
                        stringResource(Res.string.action_bookmark)
                    },
                    onClick = onToggleBookmark,
                    modifier = Modifier.testTag(ARTICLE_BOOKMARK_ACTION_TAG),
                    variant = if (article.isBookmarked) {
                        ThreadIconButtonVariant.Tonal
                    } else {
                        ThreadIconButtonVariant.Ghost
                    },
                )
                ThreadIconButton(
                    icon = Icons.Default.Share,
                    contentDescription = stringResource(Res.string.action_share),
                    onClick = onShare,
                    variant = ThreadIconButtonVariant.Ghost,
                )
                Box {
                    ThreadIconButton(
                        icon = Icons.Default.MoreVert,
                        contentDescription = stringResource(Res.string.s_dfd9994508),
                        onClick = { onToggleMenu(true) },
                        variant = ThreadIconButtonVariant.Ghost,
                    )
                    DropdownMenu(
                        expanded = state.isMenuExpanded,
                        onDismissRequest = { onToggleMenu(false) }
                    ) {
                        // 字体调整
                        DropdownMenuItem(
                            text = {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Default.FormatSize, null, modifier = Modifier.size(20.dp))
                                    Spacer(modifier = Modifier.width(MaterialTheme.spacing.md))
                                    Text(stringResource(Res.string.s_cee8bcba20))
                                }
                            },
                            onClick = { /* Keep menu open */ },
                            trailingIcon = {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    ThreadIconButton(
                                        icon = Icons.Default.Remove,
                                        contentDescription = stringResource(Res.string.reader_font_decrease),
                                        onClick = {
                                            onFontSizeChange((state.fontSizeScale - 0.1f).coerceAtLeast(0.8f))
                                        },
                                        variant = ThreadIconButtonVariant.Ghost,
                                    )
                                    Text("${(state.fontSizeScale * 100).toInt()}%")
                                    ThreadIconButton(
                                        icon = Icons.Default.Add,
                                        contentDescription = stringResource(Res.string.reader_font_increase),
                                        onClick = {
                                            onFontSizeChange((state.fontSizeScale + 0.1f).coerceAtMost(1.5f))
                                        },
                                        variant = ThreadIconButtonVariant.Ghost,
                                    )
                                }
                            }
                        )
                        ThreadDivider()

                        if (!article.rawContent.isNullOrBlank()) {
                            DropdownMenuItem(
                                text = { Text(stringResource(Res.string.label_web_view)) },
                                onClick = {
                                    onShowWebView()
                                    onToggleMenu(false)
                                },
                                leadingIcon = { Icon(Icons.Default.Web, contentDescription = null) }
                            )
                        }
                        DropdownMenuItem(
                            text = { Text(stringResource(Res.string.s_c578c37700)) },
                            onClick = {
                                onOpenInBrowser()
                                onToggleMenu(false)
                            },
                            leadingIcon = { Icon(Icons.Default.Public, contentDescription = null) }
                        )
                    }
                }
            }
}

@Composable
private fun ArticleContent(
    article: Article,
    fontSizeScale: Float,
    related: LazyPagingItems<RelatedContent>,
    onOpenRelated: (RelatedContent) -> Unit,
) {
    val windowInfo = LocalThreadWindowInfo.current
    val uiPreferences = LocalThreadUiPreferences.current
    val spacing = MaterialTheme.spacing
    ReadingCanvas {
        Column(
            modifier = Modifier.fillMaxHeight().fillMaxWidth().widthIn(max = uiPreferences.readerWidth)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = windowInfo.pageHorizontalPadding, vertical = spacing.xxl)
        ) {
            article.imageUrl?.takeIf { it.isNotBlank() }?.let { imageUrl ->
                NetworkImage(
                    imageUrl = imageUrl,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 220.dp, max = 360.dp)
                        .clip(MaterialTheme.shapes.extraLarge),
                )
                Spacer(Modifier.height(spacing.xxl))
            }

            SelectionContainer {
                Column(verticalArrangement = Arrangement.spacedBy(spacing.md)) {
                    Text(
                        text = stringResource(Res.string.s_0e9cfb13bf, article.publishDate.toRelativeTimeString()),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = article.title,
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        article.author?.takeIf { it.isNotBlank() }?.let { author ->
                            ThreadTag(text = author)
                        }
                        Text(
                            text = if (article.isBookmarked) stringResource(Res.string.s_3c731ff0a2) else stringResource(Res.string.s_29554f3cb1),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            ThreadDivider(modifier = Modifier.padding(vertical = spacing.xxl))

            SelectionContainer {
                val baseStyle = MaterialTheme.typography.bodyLarge
                val scaledStyle = baseStyle.copy(
                    fontSize = baseStyle.fontSize * fontSizeScale,
                    lineHeight = baseStyle.fontSize * fontSizeScale * uiPreferences.readerLineHeightMultiplier,
                    letterSpacing = baseStyle.letterSpacing,
                )
                RichText(
                    text = article.content,
                    style = scaledStyle,
                    modifier = Modifier.fillMaxWidth().padding(bottom = spacing.md),
                )
            }
            ThreadDivider(modifier = Modifier.padding(vertical = spacing.xxl))
            RelatedContentSection(items = related, onOpen = onOpenRelated)
            Spacer(modifier = Modifier.height(Dimens.size_120))
        }
    }
}
