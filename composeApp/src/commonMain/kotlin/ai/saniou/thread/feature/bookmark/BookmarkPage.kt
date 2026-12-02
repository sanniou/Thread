package ai.saniou.thread.feature.bookmark

import ai.saniou.coreui.atoms.ThreadButton
import ai.saniou.coreui.atoms.ThreadButtonVariant
import ai.saniou.coreui.atoms.ThreadCard
import ai.saniou.coreui.atoms.ThreadChip
import ai.saniou.coreui.atoms.ThreadIconButton
import ai.saniou.coreui.atoms.ThreadIconButtonVariant
import ai.saniou.coreui.atoms.ThreadSearchField
import ai.saniou.coreui.atoms.ThreadTag
import ai.saniou.coreui.foundation.spacing
import ai.saniou.coreui.patterns.ThreadConfirmDialog
import ai.saniou.coreui.patterns.ThreadEmptyReason
import ai.saniou.coreui.patterns.ThreadFilterBar
import ai.saniou.coreui.patterns.ThreadFilterItem
import ai.saniou.coreui.patterns.ThreadInlineError
import ai.saniou.coreui.patterns.ThreadScreenScaffold
import ai.saniou.coreui.patterns.ThreadStateHost
import ai.saniou.coreui.state.PagingAppendState
import ai.saniou.coreui.theme.threadAnimateItem
import ai.saniou.coreui.widgets.NetworkImage
import ai.saniou.forum.workflow.topicdetail.TopicDetailPage
import ai.saniou.reader.workflow.articledetail.ArticleDetailPage
import ai.saniou.thread.domain.model.Tag
import ai.saniou.thread.domain.model.bookmark.Bookmark
import ai.saniou.thread.feature.common.toThreadUiState
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.paging.LoadState
import androidx.paging.compose.collectAsLazyPagingItems
import androidx.paging.compose.itemKey
import cafe.adriel.voyager.core.screen.Screen
import cafe.adriel.voyager.kodein.rememberScreenModel
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.currentOrThrow
import org.jetbrains.compose.resources.stringResource
import thread.composeapp.generated.resources.Res
import thread.composeapp.generated.resources.action_edit
import thread.composeapp.generated.resources.bookmark_delete_confirm_message
import thread.composeapp.generated.resources.label_article
import thread.composeapp.generated.resources.label_post
import thread.composeapp.generated.resources.s_2b69b675e4
import thread.composeapp.generated.resources.s_2fe8f7cd43
import thread.composeapp.generated.resources.s_5d071a7a42
import thread.composeapp.generated.resources.s_61d0e95680
import thread.composeapp.generated.resources.s_7459b11af2
import thread.composeapp.generated.resources.s_9ebd38aa1b
import thread.composeapp.generated.resources.s_d01a73e67b
import thread.composeapp.generated.resources.s_d4dcb361a4
import thread.composeapp.generated.resources.s_e23ed7cf28
import thread.composeapp.generated.resources.s_e6f497d8b4

object BookmarkPage : Screen {

    @Composable
    override fun Content() {
        val navigator = LocalNavigator.currentOrThrow
        val viewModel: BookmarkViewModel = rememberScreenModel()
        val state by viewModel.state.collectAsState()
        val lazyPagingItems = state.bookmarksPagingData.collectAsLazyPagingItems()
        val snackbarHostState = remember { SnackbarHostState() }
        var confirmBulkDelete by remember { mutableStateOf(false) }

        LaunchedEffect(viewModel) {
            viewModel.effects.collect { effect ->
                when (effect) {
                    is BookmarkContract.Effect.ShowSnackbar -> snackbarHostState.showSnackbar(effect.message)
                }
            }
        }

        val spacing = MaterialTheme.spacing
        val pagingState = lazyPagingItems.toThreadUiState(
            emptyReason = if (state.searchQuery.isBlank() && state.selectedTags.isEmpty()) {
                ThreadEmptyReason.NoData
            } else {
                ThreadEmptyReason.Filtered
            },
            fallbackErrorMessage = stringResource(Res.string.s_d01a73e67b),
        )
        val tagFilterItems = state.allTags.map { tag ->
            ThreadFilterItem(
                id = tag.id,
                label = tag.name,
                selected = tag in state.selectedTags,
            )
        }

        Box(modifier = Modifier.fillMaxSize()) {
            ThreadScreenScaffold(
                title = if (state.isSelectionMode) {
                    stringResource(Res.string.s_61d0e95680, state.selectedBookmarks.size)
                } else {
                    stringResource(Res.string.s_e6f497d8b4)
                },
                subtitle = if (state.isSelectionMode) {
                    stringResource(Res.string.s_d4dcb361a4)
                } else {
                    stringResource(Res.string.s_2b69b675e4)
                },
                actions = {
                    if (state.isSelectionMode) {
                        ThreadIconButton(
                            icon = Icons.Default.Delete,
                            contentDescription = stringResource(Res.string.s_5d071a7a42),
                            onClick = { confirmBulkDelete = true },
                            variant = ThreadIconButtonVariant.Tonal,
                            enabled = state.selectedBookmarks.isNotEmpty(),
                        )
                        ThreadIconButton(
                            icon = Icons.Default.Close,
                            contentDescription = stringResource(Res.string.s_e23ed7cf28),
                            onClick = { viewModel.onEvent(BookmarkContract.Event.ToggleSelectionMode) },
                            variant = ThreadIconButtonVariant.Ghost,
                        )
                    } else {
                        ThreadButton(
                            onClick = { viewModel.onEvent(BookmarkContract.Event.ToggleSelectionMode) },
                            text = stringResource(Res.string.action_edit),
                            variant = ThreadButtonVariant.Ghost,
                        )
                    }
                },
            ) { pagePadding ->
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(pagePadding),
                    verticalArrangement = Arrangement.spacedBy(spacing.md),
                ) {
                    ThreadSearchField(
                        value = state.searchQuery,
                        onValueChange = { viewModel.onEvent(BookmarkContract.Event.OnSearchQueryChanged(it)) },
                        placeholder = stringResource(Res.string.s_2fe8f7cd43),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if (tagFilterItems.isNotEmpty()) {
                        ThreadFilterBar(
                            items = tagFilterItems,
                            onSelect = { item ->
                                val tag = state.allTags.first { it.id == item.id }
                                viewModel.onEvent(
                                    if (tag in state.selectedTags) {
                                        BookmarkContract.Event.OnTagDeselected(tag)
                                    } else {
                                        BookmarkContract.Event.OnTagSelected(tag)
                                    },
                                )
                            },
                        )
                    }
                    ThreadStateHost(
                        state = pagingState,
                        modifier = Modifier.fillMaxSize(),
                        content = { _, _ ->
                            Column(modifier = Modifier.fillMaxSize()) {
                                (lazyPagingItems.loadState.refresh as? LoadState.Error)?.let { refresh ->
                                    ThreadInlineError(
                                        message = refresh.error.message
                                            ?: stringResource(Res.string.s_d01a73e67b),
                                        onRetry = lazyPagingItems::retry,
                                    )
                                }
                                LazyColumn(
                                    modifier = Modifier.fillMaxSize(),
                                    contentPadding = PaddingValues(bottom = spacing.pageVertical),
                                    verticalArrangement = Arrangement.spacedBy(spacing.listGap),
                                ) {
                                    items(
                                        count = lazyPagingItems.itemCount,
                                        key = lazyPagingItems.itemKey { it.id },
                                    ) { index ->
                                        val bookmark = lazyPagingItems[index]
                                        if (bookmark != null) {
                                            val isSelected = state.selectedBookmarks.contains(bookmark.id)
                                            BookmarkItem(
                                                modifier = threadAnimateItem(),
                                                bookmark = bookmark,
                                                isSelectionMode = state.isSelectionMode,
                                                isSelected = isSelected,
                                                onBookmarkClick = {
                                                    if (state.isSelectionMode) {
                                                        viewModel.onEvent(
                                                            BookmarkContract.Event.ToggleBookmarkSelection(bookmark.id),
                                                        )
                                                    } else {
                                                        when (it) {
                                                            is Bookmark.Quote -> {
                                                                if (it.sourceType == "article") {
                                                                    navigator.push(ArticleDetailPage(it.sourceId))
                                                                } else {
                                                                    navigator.push(TopicDetailPage(it.sourceId))
                                                                }
                                                            }

                                                            is Bookmark.Link -> Unit
                                                            else -> Unit
                                                        }
                                                    }
                                                },
                                                onLongClick = {
                                                    if (!state.isSelectionMode) {
                                                        viewModel.onEvent(BookmarkContract.Event.ToggleSelectionMode)
                                                        viewModel.onEvent(
                                                            BookmarkContract.Event.ToggleBookmarkSelection(bookmark.id),
                                                        )
                                                    }
                                                },
                                                selectedTagIds = state.selectedTags.mapTo(mutableSetOf()) { it.id },
                                                onTagClick = { tag ->
                                                    viewModel.onEvent(
                                                        if (tag in state.selectedTags) {
                                                            BookmarkContract.Event.OnTagDeselected(tag)
                                                        } else {
                                                            BookmarkContract.Event.OnTagSelected(tag)
                                                        },
                                                    )
                                                },
                                            )
                                        }
                                    }
                                    item { PagingAppendState(lazyPagingItems) }
                                }
                            }
                        },
                    )
                }
            }
            SnackbarHost(snackbarHostState, Modifier.align(Alignment.BottomCenter))
        }

        if (confirmBulkDelete) {
            ThreadConfirmDialog(
                title = stringResource(Res.string.s_5d071a7a42),
                message = stringResource(Res.string.bookmark_delete_confirm_message),
                confirmLabel = stringResource(Res.string.s_5d071a7a42),
                onConfirm = {
                    confirmBulkDelete = false
                    viewModel.onEvent(BookmarkContract.Event.DeleteSelectedBookmarks)
                },
                onDismiss = { confirmBulkDelete = false },
                danger = true,
                confirmEnabled = state.selectedBookmarks.isNotEmpty(),
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BookmarkItem(
    modifier: Modifier = Modifier,
    bookmark: Bookmark,
    isSelectionMode: Boolean,
    isSelected: Boolean,
    onBookmarkClick: (Bookmark) -> Unit,
    onLongClick: () -> Unit,
    selectedTagIds: Set<String>,
    onTagClick: (Tag) -> Unit,
) {
    val spacing = MaterialTheme.spacing
    ThreadCard(
        modifier = modifier
            .fillMaxWidth()
            .combinedClickable(
                onClick = { onBookmarkClick(bookmark) },
                onLongClick = onLongClick,
                role = Role.Button,
            )
            .semantics { this.selected = isSelected },
        selected = isSelected,
    ) {
        Row {
            if (isSelectionMode) {
                Icon(
                    imageVector = if (isSelected) Icons.Default.CheckCircle else Icons.Default.RadioButtonUnchecked,
                    contentDescription = null,
                    tint = if (isSelected) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.outline
                    },
                    modifier = Modifier
                        .align(Alignment.CenterVertically)
                        .padding(end = spacing.lg),
                )
            }

            Column(modifier = Modifier.weight(1f)) {
                when (bookmark) {
                    is Bookmark.Text -> {
                        Text(text = bookmark.content, style = MaterialTheme.typography.bodyLarge)
                    }

                    is Bookmark.Quote -> {
                        val label = if (bookmark.sourceType == "article") {
                            stringResource(Res.string.label_article)
                        } else {
                            stringResource(Res.string.label_post)
                        }
                        Text(
                            text = bookmark.content,
                            maxLines = 5,
                            overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.bodyLarge,
                        )
                        Spacer(modifier = Modifier.height(spacing.sm))
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                        ) {
                            ThreadTag(text = label)
                            Text(
                                text = bookmark.sourceType,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }

                    is Bookmark.Link -> {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            bookmark.favicon?.takeIf(String::isNotBlank)?.let { favicon ->
                                NetworkImage(
                                    favicon,
                                    contentDescription = null,
                                    modifier = Modifier.size(24.dp),
                                )
                                Spacer(modifier = Modifier.width(spacing.sm))
                            }
                            Text(
                                text = bookmark.title ?: bookmark.url,
                                style = MaterialTheme.typography.titleMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        if (bookmark.description != null) {
                            Spacer(modifier = Modifier.height(spacing.xs))
                            Text(
                                text = bookmark.description ?: "",
                                style = MaterialTheme.typography.bodyMedium,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }

                    is Bookmark.Image -> {
                        NetworkImage(
                            imageUrl = bookmark.url,
                            contentDescription = stringResource(Res.string.s_7459b11af2),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(180.dp),
                            contentScale = ContentScale.Crop,
                        )
                    }

                    is Bookmark.Media -> {
                        Text(
                            text = stringResource(Res.string.s_9ebd38aa1b, bookmark.url),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                }
                if (bookmark.tags.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(spacing.sm))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(spacing.xs),
                        verticalArrangement = Arrangement.spacedBy(spacing.xxs),
                    ) {
                        bookmark.tags.forEach { tag ->
                            ThreadChip(
                                label = tag.name,
                                onClick = { onTagClick(tag) },
                                selected = tag.id in selectedTagIds,
                            )
                        }
                    }
                }
            }
        }
    }
}
