package ai.saniou.forum.workflow.home

import ai.saniou.coreui.layout.AdaptiveSidebarScaffold
import ai.saniou.coreui.layout.LocalThreadWindowInfo
import ai.saniou.forum.workflow.home.ChannelContract.Event
import ai.saniou.forum.workflow.init.SourceInitScreen
import ai.saniou.forum.workflow.search.SearchPage
import ai.saniou.forum.workflow.subscription.SubscriptionPage
import ai.saniou.forum.workflow.source.SourceManagerPage
import ai.saniou.forum.workflow.topic.TopicPage
import ai.saniou.forum.workflow.topicdetail.TopicDetailPage
import ai.saniou.forum.workflow.trend.TrendPage
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.DrawerState
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import cafe.adriel.voyager.core.screen.Screen
import cafe.adriel.voyager.kodein.rememberScreenModel
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.currentOrThrow
import kotlinx.coroutines.launch

data class ChannelPage(
    val drawerState: DrawerState? = null,
) : Screen {

    companion object {
        /** Test seam: the workspace empty state shown when no source is configured. */
        internal const val EMPTY_STATE_TAG = "channel-empty-state"

        /** Test seam: the empty-state add-source shortcut that opens the source manager. */
        internal const val ADD_SOURCE_ACTION_TAG = "channel-empty-add-source"
    }

    @Composable
    override fun Content() {
        val viewModel: ChannelViewModel = rememberScreenModel()
        val state by viewModel.state.collectAsStateWithLifecycle()

        val navigator = LocalNavigator.currentOrThrow
        val scope = rememberCoroutineScope()
        val snackbarHostState = remember { SnackbarHostState() }

        val actualDrawerState = drawerState ?: rememberDrawerState(DrawerValue.Closed)

        LaunchedEffect(state.toastMessage) {
            state.toastMessage?.let { message ->
                snackbarHostState.showSnackbar(message)
                viewModel.onEvent(Event.ToastShown)
            }
        }

        val windowInfo = LocalThreadWindowInfo.current
        Box(Modifier.fillMaxSize()) {

            val closeDrawer = {
                if (!windowInfo.hasPermanentFeatureSidebar) {
                    scope.launch { actualDrawerState.close() }
                }
            }

            val drawerContent = @Composable {
                ChannelDrawerContent(
                    state = state,
                    onSelectSource = { sourceId -> viewModel.onEvent(Event.SelectSource(sourceId)) },
                    onSelectHome = { viewModel.onEvent(Event.SelectHome) },
                    onOpenSubscription = {
                        navigator.push(SubscriptionPage { threadId -> navigator.push(TopicDetailPage(threadId)) })
                    },
                    onOpenSearch = { navigator.push(SearchPage(state.currentSourceId)) },
                    onSignFavorites = { viewModel.onEvent(Event.SignFavorites) },
                    onOpenSourceManager = { navigator.push(SourceManagerPage()) },
                    onLoadCategories = { viewModel.onEvent(Event.LoadCategories) },
                    onToggleCategory = { groupId -> viewModel.onEvent(Event.ToggleCategory(groupId)) },
                    onSelectChannel = { channel -> viewModel.onEvent(Event.SelectChannel(channel)) },
                    onToggleFavorite = { channel -> viewModel.onEvent(Event.ToggleFavorite(channel)) },
                    onCloseDrawer = closeDrawer,
                )
            }

            AdaptiveSidebarScaffold(
                drawerState = actualDrawerState,
                coroutineScope = scope,
                sidebar = drawerContent,
            ) { showMenu, openSidebar ->
                MainContent(state, if (showMenu) openSidebar else null)
            }
            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier.align(Alignment.BottomCenter),
            )
        }
    }

    @Composable
    private fun MainContent(
        state: ChannelUiState,
        onMenuClick: (() -> Unit)?
    ) {
        val viewModel: ChannelViewModel = rememberScreenModel()
        val navigator = LocalNavigator.currentOrThrow

        if (state.availableSources.isEmpty()) {
            ChannelWorkspaceEmptyState(
                onAddSource = { navigator.push(SourceManagerPage()) },
                onImport = { viewModel.onEvent(Event.OpenImport) },
            )
            return
        }

        if (!state.isCurrentSourceInitialized) {
            SourceInitScreen(
                sourceId = state.currentSourceId,
                onInitialized = {
                    // Initialization handled by ViewModel observing flow
                }
            ).Content()
            return
        }

        Column(modifier = Modifier.fillMaxSize()) {
            ChannelCacheStatusBanner(
                state = state,
                onRetry = { viewModel.onEvent(Event.LoadCategories) },
                onViewHealth = { viewModel.onEvent(Event.OpenHealth) },
            )

            state.notice?.let { notice ->
                ChannelNoticeDisplay(
                    notice = notice,
                    onDismiss = { viewModel.onEvent(Event.MarkNoticeRead) }
                )
            }

            state.currentChannel?.let { forum ->
                TopicPage(
                    sourceId = state.currentSourceId,
                    forumId = forum.id,
                    fgroupId = forum.groupId,
                    onMenuClick = onMenuClick,
                    initialListIndex = state.listAnchor
                        ?.takeIf { it.contextKey == "${state.currentSourceId}:${forum.id}" }
                        ?.index ?: 0,
                    initialListOffset = state.listAnchor
                        ?.takeIf { it.contextKey == "${state.currentSourceId}:${forum.id}" }
                        ?.offset ?: 0,
                    onListPositionChanged = { index, offset ->
                        viewModel.onEvent(
                            Event.ListPositionChanged("${state.currentSourceId}:${forum.id}", index, offset)
                        )
                    },
                ).Content()
            } ?: run {
                TrendPage(
                    onMenuClick = onMenuClick
                ).Content()
            }
        }
    }
}
