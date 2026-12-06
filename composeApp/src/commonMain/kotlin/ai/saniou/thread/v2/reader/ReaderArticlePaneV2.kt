package ai.saniou.thread.v2.reader

import ai.saniou.coreui.v2.patterns.ThreadPopoverEntryV2
import ai.saniou.coreui.v2.patterns.ThreadPopoverMenu
import ai.saniou.coreui.v2.patterns.threadPointerActionsV2
import ai.saniou.coreui.v2.primitives.ThreadDivider
import ai.saniou.coreui.v2.primitives.ThreadErrorState
import ai.saniou.coreui.v2.primitives.ThreadFilterChip
import ai.saniou.coreui.v2.primitives.ThreadIconButton
import ai.saniou.coreui.v2.primitives.ThreadIconButtonSizeV2
import ai.saniou.coreui.v2.primitives.ThreadTextField
import ai.saniou.coreui.v2.primitives.ThreadTextFieldAppearanceV2
import ai.saniou.coreui.v2.theme.ThreadThemeV2
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

@Composable
internal fun ReaderArticlePaneV2(
    state: ReaderStateV2,
    onEvent: (ReaderEventV2) -> Unit,
    modifier: Modifier = Modifier,
    showDesktopHeader: Boolean,
) {
    Column(modifier.fillMaxSize()) {
        if (showDesktopHeader) {
            ReaderArticleHeaderV2(state = state, onEvent = onEvent)
            ReaderFilterRowV2(state = state, onEvent = onEvent)
            ThreadDivider()
        } else {
            ReaderSearchRowV2(state = state, onEvent = onEvent)
            ThreadDivider()
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            when {
                state.isInitialLoading -> ReaderSkeletonV2()
                state.phase == ReaderPhaseV2.Error -> ThreadErrorState(
                    title = "加载订阅文章失败",
                    message = state.errorMessage,
                    onRetry = { onEvent(ReaderEventV2.Retry) },
                    modifier = Modifier.align(Alignment.TopCenter),
                )

                state.articles.isEmpty() -> ReaderEmptyV2(state = state, onEvent = onEvent)
                else -> ReaderArticleListV2(state = state, onEvent = onEvent)
            }
        }
    }
}

@Composable
private fun ReaderArticleHeaderV2(
    state: ReaderStateV2,
    onEvent: (ReaderEventV2) -> Unit,
) {
    val colors = ThreadThemeV2.colors
    val spacing = ThreadThemeV2.spacing
    val typography = ThreadThemeV2.typography
    val selected = state.selectedSource
    val title = selected?.name ?: "全部文章"

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 44.dp)
            .padding(start = spacing.s5, end = spacing.s3),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.s3),
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                text = title,
                style = typography.sectionTitle,
                color = colors.ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = when {
                    state.appliedSearch.isNotBlank() ->
                        "${state.totalCount} 篇 · 搜索「${state.appliedSearch}」"

                    state.filter != ReaderFilterV2.All ->
                        "${state.totalCount} 篇 · 全部 ${state.counts.all} 篇"

                    else -> "${state.totalCount} 篇 · ${state.counts.unread} 未读"
                },
                style = typography.micro,
                color = colors.inkMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (selected != null) {
            ThreadIconButton(
                contentDescription = "刷新此订阅源",
                onClick = { onEvent(ReaderEventV2.RefreshSource(selected.id)) },
                loading = selected.id in state.refreshingSourceIds,
                enabled = !state.refreshingAll && selected.id !in state.refreshingSourceIds,
                size = ThreadIconButtonSizeV2.Compact,
            ) {
                Icon(Icons.Outlined.Refresh, contentDescription = null)
            }
        } else {
            ThreadIconButton(
                contentDescription = "刷新全部订阅",
                onClick = { onEvent(ReaderEventV2.RefreshAll) },
                loading = state.refreshingAll,
                enabled = state.sources.isNotEmpty() && !state.refreshingAll,
                size = ThreadIconButtonSizeV2.Compact,
            ) {
                Icon(Icons.Outlined.Refresh, contentDescription = null)
            }
        }
    }
}

@Composable
private fun ReaderFilterRowV2(
    state: ReaderStateV2,
    onEvent: (ReaderEventV2) -> Unit,
) {
    val spacing = ThreadThemeV2.spacing
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 44.dp)
            .padding(horizontal = spacing.s5),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.s3),
    ) {
        Row(
            modifier = Modifier
                .weight(1f)
                .horizontalScroll(rememberScrollState()),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.s3),
        ) {
            ReaderFilterV2.entries.forEach { filter ->
                ThreadFilterChip(
                    label = filter.label,
                    selected = state.filter == filter,
                    onClick = { onEvent(ReaderEventV2.SelectFilter(filter)) },
                    count = state.filterCount(filter),
                )
            }
        }
        ReaderSearchFieldV2(
            state = state,
            onEvent = onEvent,
            modifier = Modifier
                .weight(0.65f)
                .widthIn(max = 220.dp),
        )
    }
}

@Composable
private fun ReaderSearchRowV2(
    state: ReaderStateV2,
    onEvent: (ReaderEventV2) -> Unit,
) {
    val spacing = ThreadThemeV2.spacing
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 44.dp)
            .padding(horizontal = spacing.s5),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ReaderSearchFieldV2(state = state, onEvent = onEvent, modifier = Modifier.weight(1f))
    }
}

@Composable
private fun ReaderSearchFieldV2(
    state: ReaderStateV2,
    onEvent: (ReaderEventV2) -> Unit,
    modifier: Modifier = Modifier,
) {
    ThreadTextField(
        value = state.searchInput,
        onValueChange = { onEvent(ReaderEventV2.SearchChanged(it)) },
        placeholder = "搜索标题或正文",
        appearance = ThreadTextFieldAppearanceV2.Search,
        singleLine = true,
        modifier = modifier,
        contentDescription = "搜索文章",
        trailingIcon = if (state.searchInput.isNotBlank()) {
            {
                ThreadIconButton(
                    contentDescription = "清除搜索",
                    onClick = { onEvent(ReaderEventV2.SearchChanged("")) },
                    size = ThreadIconButtonSizeV2.Compact,
                ) {
                    Text("×", style = ThreadThemeV2.typography.label)
                }
            }
        } else {
            null
        },
    )
}

@Composable
private fun ReaderArticleListV2(
    state: ReaderStateV2,
    onEvent: (ReaderEventV2) -> Unit,
) {
    val spacing = ThreadThemeV2.spacing
    var menuArticleId by remember { mutableStateOf<String?>(null) }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag(READER_ARTICLE_LIST_TAG),
        contentPadding = PaddingValues(bottom = spacing.s5),
    ) {
        items(state.articles, key = { it.id }) { article ->
            ThreadPopoverMenu(
                expanded = menuArticleId == article.id,
                onDismissRequest = { menuArticleId = null },
                modifier = Modifier.threadPointerActionsV2(
                    onSecondaryClick = { menuArticleId = article.id },
                ),
                items = listOf(
                    ThreadPopoverEntryV2.Item(
                        label = "打开",
                        onClick = {
                            menuArticleId = null
                            onEvent(ReaderEventV2.ArticleClicked(article.id))
                        },
                    ),
                    ThreadPopoverEntryV2.Divider,
                    ThreadPopoverEntryV2.Item(
                        label = "复制链接",
                        onClick = {
                            menuArticleId = null
                            onEvent(ReaderEventV2.CopyArticleLink(article.id))
                        },
                        enabled = article.link.isNotBlank(),
                    ),
                    ThreadPopoverEntryV2.Item(
                        label = "分享",
                        onClick = {
                            menuArticleId = null
                            onEvent(ReaderEventV2.ShareArticle(article.id))
                        },
                    ),
                ),
                anchor = {
                    ReaderArticleRowV2(
                        article = article,
                        onClick = { onEvent(ReaderEventV2.ArticleClicked(article.id)) },
                        onMenu = { menuArticleId = article.id },
                        highlighted = article.id == state.focusedArticleId,
                    )
                },
            )
        }
        item(key = "article-footer") {
            ReaderListFooterV2(state = state, onEvent = onEvent)
        }
    }
}

