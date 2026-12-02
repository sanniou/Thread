package ai.saniou.forum.workflow.topic

import ai.saniou.coreui.atoms.ThreadIconButton
import ai.saniou.coreui.atoms.ThreadIconButtonVariant
import ai.saniou.coreui.composition.LocalForumSourceId
import ai.saniou.coreui.interaction.ThreadShortcut
import ai.saniou.coreui.interaction.threadShortcutHost
import ai.saniou.coreui.state.UiStateWrapper
import ai.saniou.coreui.widgets.ContextHero
import ai.saniou.coreui.widgets.ThreadDetailScaffold
import ai.saniou.forum.ui.components.ForumRichText
import ai.saniou.forum.ui.components.ForumRulesDialog
import ai.saniou.forum.workflow.forumdetail.ForumDetailPage
import ai.saniou.forum.workflow.home.ListThreadPage
import ai.saniou.forum.workflow.search.SearchPage
import ai.saniou.forum.workflow.image.ImagePreviewPage
import ai.saniou.forum.workflow.image.ImagePreviewViewModelParams
import ai.saniou.forum.workflow.post.PostPage
import ai.saniou.forum.workflow.topic.components.SubForumList
import ai.saniou.forum.workflow.topicdetail.TopicDetailPage
import ai.saniou.forum.workflow.user.UserDetailPage
import ai.saniou.forum.workflow.user.UserPage
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Forum
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Info
import androidx.compose.foundation.layout.height
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberTopAppBarState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.paging.compose.collectAsLazyPagingItems
import cafe.adriel.voyager.core.model.rememberScreenModel
import cafe.adriel.voyager.core.screen.Screen
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.currentOrThrow
import org.kodein.di.compose.localDI
import org.kodein.di.direct
import org.kodein.di.factory
import kotlinx.coroutines.launch
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import org.jetbrains.compose.resources.stringResource
import thread.feature_forum.generated.resources.Res
import thread.feature_forum.generated.resources.*
import thread.feature_forum.generated.resources.topic_page_back
import thread.feature_forum.generated.resources.topic_page_interval
import thread.feature_forum.generated.resources.topic_page_menu
import thread.feature_forum.generated.resources.topic_page_post
import thread.feature_forum.generated.resources.topic_page_thread_count
import thread.feature_forum.generated.resources.topic_page_user_center
import thread.feature_forum.generated.resources.s_2dea05f2e9
import thread.feature_forum.generated.resources.s_934aa9569f
import thread.feature_forum.generated.resources.s_adbcf07716
import thread.feature_forum.generated.resources.label_topics_rules_subforums
import thread.feature_forum.generated.resources.s_c7ca62cbf8
import thread.feature_forum.generated.resources.topic_action_sign
import thread.feature_forum.generated.resources.topic_action_rules
import thread.feature_forum.generated.resources.topic_signing
import thread.feature_forum.generated.resources.topic_loading_rules

data class TopicPage(
    val forumId: String,
    val fgroupId: String,
    val sourceId: String? = null,
    val onMenuClick: (() -> Unit)? = null,
    val initialListIndex: Int = 0,
    val initialListOffset: Int = 0,
    val onListPositionChanged: ((index: Int, offset: Int) -> Unit)? = null,
) : Screen {
    @OptIn(ExperimentalMaterial3Api::class, FlowPreview::class)
    @Composable
    override fun Content() {
        val navigator = LocalNavigator.currentOrThrow
        val actualSourceId = sourceId ?: LocalForumSourceId.current

        val di = localDI()
        val viewModel: TopicViewModel = rememberScreenModel(
            tag = "${actualSourceId}_${fgroupId}_${forumId}",
        ) {
            di.direct.factory<Triple<String, String, String>, TopicViewModel>()(
                Triple(actualSourceId, forumId, fgroupId),
            )
        }
        val state by viewModel.state.collectAsStateWithLifecycle()
        val threads = viewModel.topics.collectAsLazyPagingItems()
        val snackbarHostState = remember { SnackbarHostState() }

        val lazyListState = rememberLazyListState(
            initialFirstVisibleItemIndex = initialListIndex.coerceAtLeast(0),
            initialFirstVisibleItemScrollOffset = initialListOffset.coerceAtLeast(0),
        )
        val coroutineScope = rememberCoroutineScope()
        val latestOnListPositionChanged by rememberUpdatedState(onListPositionChanged)
        var showQuickActionBar by remember { mutableStateOf(true) }

        LaunchedEffect(state.actionMessage) {
            state.actionMessage?.let { message ->
                snackbarHostState.showSnackbar(message)
                viewModel.onEvent(TopicContract.Event.ActionMessageShown)
            }
        }
        val fabNestedScrollConnection = remember {
            object : NestedScrollConnection {
                override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                    if (available.y < -15f) {
                        showQuickActionBar = false
                    } else if (available.y > 15f) {
                        showQuickActionBar = true
                    }
                    return Offset.Zero
                }
            }
        }

        LaunchedEffect(lazyListState.firstVisibleItemIndex) {
            if (lazyListState.firstVisibleItemIndex == 0) {
                showQuickActionBar = true
            }
        }
        LaunchedEffect(lazyListState) {
            if (latestOnListPositionChanged == null) return@LaunchedEffect
            snapshotFlow {
                lazyListState.firstVisibleItemIndex to lazyListState.firstVisibleItemScrollOffset
            }.distinctUntilChanged().debounce(450L).collect { (index, offset) ->
                latestOnListPositionChanged?.invoke(index, offset)
            }
        }

        LaunchedEffect(Unit) {
            viewModel.effect.collect { effect ->
                when (effect) {
                    TopicContract.Effect.ScrollToTop -> lazyListState.animateScrollToItem(0)
                }
            }
        }

        val canRefresh by remember {
            derivedStateOf {
                lazyListState.firstVisibleItemIndex == 0 && lazyListState.firstVisibleItemScrollOffset == 0
            }
        }

        val channelDetail = (state.channelDetail as? UiStateWrapper.Success)?.value
        ThreadDetailScaffold(
            title = state.channelName.ifBlank { stringResource(Res.string.s_2dea05f2e9) },
            eyebrow = stringResource(Res.string.eyebrow_forum_channel),
            subtitle = channelDetail?.let { detail ->
                buildString {
                    detail.topicCount?.let { append(stringResource(Res.string.s_adbcf07716, it)) }
                    detail.interval?.let {
                        if (isNotEmpty()) append(" · ")
                        append(stringResource(Res.string.s_c7ca62cbf8, it))
                    }
                }.ifBlank { stringResource(Res.string.label_topics_rules_subforums) }
            } ?: stringResource(Res.string.label_topics_rules_subforums),
            onBack = navigator::pop,
            modifier = Modifier
                .nestedScroll(fabNestedScrollConnection)
                .threadShortcutHost(
                    ThreadShortcut(Key.R) { threads.refresh() },
                    ThreadShortcut(Key.MoveHome) {
                        coroutineScope.launch { lazyListState.animateScrollToItem(0) }
                    },
                ),
            navigationIcon = {
                if (onMenuClick != null) {
                    ThreadIconButton(
                        icon = Icons.Default.Menu,
                        contentDescription = stringResource(Res.string.topic_page_menu),
                        onClick = onMenuClick,
                        variant = ThreadIconButtonVariant.Ghost,
                    )
                } else {
                    ThreadIconButton(
                        icon = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = stringResource(Res.string.topic_page_back),
                        onClick = navigator::pop,
                        variant = ThreadIconButtonVariant.Ghost,
                    )
                }
            },
            actions = {
                        if (state.capabilities.supportsChannelSign) {
                            ThreadIconButton(
                                icon = Icons.Default.CheckCircle,
                                contentDescription = stringResource(
                                    if (state.isSigning) Res.string.topic_signing else Res.string.topic_action_sign,
                                ),
                                onClick = { viewModel.onEvent(TopicContract.Event.SignChannel) },
                                variant = ThreadIconButtonVariant.Ghost,
                                enabled = !state.isSigning,
                            )
                        }
                        if (state.capabilities.supportsForumRules) {
                            ThreadIconButton(
                                icon = Icons.Default.Info,
                                contentDescription = stringResource(
                                    if (state.isLoadingRules) Res.string.topic_loading_rules else Res.string.topic_action_rules,
                                ),
                                onClick = { viewModel.onEvent(TopicContract.Event.LoadForumRules) },
                                variant = ThreadIconButtonVariant.Ghost,
                                enabled = !state.isLoadingRules,
                            )
                        }
                        if (state.capabilities.supportsSearch) {
                            ThreadIconButton(
                                icon = Icons.Default.Search,
                                contentDescription = stringResource(Res.string.topic_action_search),
                                onClick = {
                                    navigator.push(
                                        SearchPage(
                                            sourceId = actualSourceId,
                                            channelId = forumId,
                                            channelName = state.channelName,
                                        )
                                    )
                                },
                                variant = ThreadIconButtonVariant.Ghost,
                            )
                        }
                        ThreadIconButton(
                            icon = Icons.Default.AccountCircle,
                            contentDescription = stringResource(Res.string.topic_page_user_center),
                            onClick = { navigator.push(UserPage()) },
                            variant = ThreadIconButtonVariant.Ghost,
                        )
            },
            snackbarHost = {
                SnackbarHost(hostState = snackbarHostState)
            },
            bottomBar = {
                ai.saniou.coreui.widgets.UnifiedActionBar(
                    visible = showQuickActionBar,
                    actions = buildList {
                        if (state.capabilities.supportsTopicCreation) {
                            add(
                                ai.saniou.coreui.widgets.ActionItem(
                                    label = stringResource(Res.string.topic_page_post),
                                    icon = Icons.Default.Add,
                                    emphasized = true,
                                    onClick = {
                                        navigator.push(
                                            PostPage(
                                                sourceId = actualSourceId,
                                                channelId = forumId,
                                                forumName = state.channelName
                                            )
                                        )
                                    }
                                )
                            )
                        }
                        if (state.capabilities.supportsChannelSign) {
                            add(
                                ai.saniou.coreui.widgets.ActionItem(
                                    label = stringResource(
                                        if (state.isSigning) Res.string.topic_signing else Res.string.topic_action_sign,
                                    ),
                                    icon = Icons.Default.CheckCircle,
                                    onClick = {
                                        if (!state.isSigning) {
                                            viewModel.onEvent(TopicContract.Event.SignChannel)
                                        }
                                    },
                                )
                            )
                        }
                        if (state.capabilities.supportsForumRules) {
                            add(
                                ai.saniou.coreui.widgets.ActionItem(
                                    label = stringResource(
                                        if (state.isLoadingRules) Res.string.topic_loading_rules else Res.string.topic_action_rules,
                                    ),
                                    icon = Icons.Default.Info,
                                    onClick = {
                                        if (!state.isLoadingRules) {
                                            viewModel.onEvent(TopicContract.Event.LoadForumRules)
                                        }
                                    },
                                )
                            )
                        }
                        if (state.capabilities.supportsSearch) {
                            add(
                                ai.saniou.coreui.widgets.ActionItem(
                                    label = stringResource(Res.string.topic_action_search),
                                    icon = Icons.Default.Search,
                                    onClick = {
                                        navigator.push(
                                            SearchPage(
                                                sourceId = actualSourceId,
                                                channelId = forumId,
                                                channelName = state.channelName,
                                            )
                                        )
                                    },
                                )
                            )
                        }
                        if (state.capabilities.supportsForumDetail) {
                            add(
                                ai.saniou.coreui.widgets.ActionItem(
                                    label = stringResource(Res.string.forum_detail_title),
                                    icon = Icons.Default.Groups,
                                    onClick = {
                                        navigator.push(
                                            ForumDetailPage(
                                                sourceId = actualSourceId,
                                                channelId = forumId,
                                                forumName = state.channelName,
                                            ),
                                        )
                                    },
                                )
                            )
                        }
                        add(
                            ai.saniou.coreui.widgets.ActionItem(
                                label = stringResource(Res.string.refresh),
                                icon = Icons.Default.Refresh,
                                onClick = {
                                    if (canRefresh) {
                                        threads.refresh()
                                    } else {
                                        coroutineScope.launch {
                                            lazyListState.animateScrollToItem(0)
                                        }
                                    }
                                }
                            )
                        )
                        add(
                            ai.saniou.coreui.widgets.ActionItem(
                                label = stringResource(Res.string.topic_page_user_center),
                                icon = Icons.Default.AccountCircle,
                                onClick = { navigator.push(UserPage()) }
                            )
                        )
                    }
                )
            }
        ) { innerPadding ->
            Column(modifier = Modifier.padding(innerPadding)) {
                ListThreadPage(
                    state = lazyListState,
                    threadFlow = viewModel.topics,
                    onThreadClicked = { threadId -> navigator.push(TopicDetailPage(threadId)) },
                    onImageClick = { _, image ->
                        navigator.push(
                            ImagePreviewPage(
                                ImagePreviewViewModelParams(
                                    initialImages = listOf(image),
                                )
                            )
                        )
                    },
                    onUserClick = { userHash -> navigator.push(UserDetailPage(actualSourceId, userHash)) },
                    modifier = Modifier.weight(1f),
                    showChannelBadge = false,
                    onShowCache = { viewModel.onEvent(TopicContract.Event.ShowCache) },
                    headerContent = {
                        val detailState = state.channelDetail
                        if (detailState is ai.saniou.coreui.state.UiStateWrapper.Success) {
                            val detail = detailState.value
                            ContextHero(
                                icon = Icons.Default.Forum,
                                title = state.channelName,
                                subtitle = detail.description.replace(Regex("<[^>]*>"), "").trim()
                                    .ifBlank { stringResource(Res.string.s_934aa9569f) },
                                metric = "${detail.topicCount ?: threads.itemCount} THREADS",
                            )

                            if (detail.children.isNotEmpty()) {
                                Spacer(modifier = Modifier.height(12.dp))
                                SubForumList(
                                    subForums = detail.children,
                                    listViewStyle = detail.listViewStyle,
                                    onForumClick = { child ->
                                        navigator.push(
                                            TopicPage(
                                                sourceId = actualSourceId,
                                                forumId = child.id,
                                                fgroupId = child.groupId
                                            )
                                        )
                                    }
                                )
                            }
                        }
                    }
                )
            }
        }

        if (state.showRulesDialog) {
            ForumRulesDialog(
                rules = state.forumRules,
                isLoading = state.isLoadingRules,
                onDismiss = {
                    viewModel.onEvent(TopicContract.Event.ToggleRulesDialog(false))
                },
            )
        }
    }
}