package ai.saniou.thread.v2.app

import ai.saniou.thread.domain.repository.ProductActionExecutor
import ai.saniou.thread.v2.FeedScreenV2
import ai.saniou.thread.v2.SocialScreenV2
import ai.saniou.thread.v2.ChannelScreenV2
import ai.saniou.thread.v2.chat.ChatListScreenV2
import ai.saniou.thread.v2.chat.ChatListStateV2
import ai.saniou.thread.v2.home.WorkbenchHomePage
import ai.saniou.thread.v2.home.WorkbenchHomeUiState
import ai.saniou.thread.v2.library.LibraryDestinationV2
import ai.saniou.thread.v2.library.LibrarySectionV2
import ai.saniou.thread.v2.history.HistoryPaneV2
import ai.saniou.thread.v2.readlater.ReadLaterPaneV2
import ai.saniou.thread.v2.shell.WorkbenchAction
import ai.saniou.thread.v2.shell.WorkbenchDestination
import ai.saniou.thread.v2.shell.WorkbenchNavState
import ai.saniou.thread.v2.shell.WorkbenchRoutes
import ai.saniou.thread.v2.shell.WorkbenchStrings
import androidx.compose.runtime.Composable
import kotlinx.coroutines.launch
import kotlinx.coroutines.CoroutineScope
import ai.saniou.coreui.v2.primitives.ThreadToastHostState

/**
 * The list pane's content per destination. Kept in its own file because it is one
 * `when` over the destination stack with a page per branch; the shell host only
 * decides whether the pane is shown.
 */

@Composable
internal fun ThreadV2ListSlot(
    nav: WorkbenchNavState,
    strings: WorkbenchStrings,
    dispatch: (WorkbenchAction) -> Unit,
    firstSourceId: String?,
    homeState: WorkbenchHomeUiState,
    onHomeRefresh: () -> Unit,
    productActionExecutor: ProductActionExecutor?,
    clearCompletedActivities: (suspend () -> Unit)?,
    shellScope: CoroutineScope,
    toastHost: ThreadToastHostState,
    librarySection: LibrarySectionV2,
    socialScope: Boolean,
    chatInitialState: ChatListStateV2,
    openCompose: () -> Unit,
    wiring: ThreadV2ShellWiring,
) {
    when (nav.destination) {
        WorkbenchDestination.Home -> WorkbenchHomePage(
            state = homeState,
            strings = strings,
            onContinue = { item ->
                dispatch(
                    WorkbenchAction.OpenRoute(
                        WorkbenchRoutes.thread(item.sourceId, item.id),
                    ),
                )
            },
            onUnreadSource = { item ->
                dispatch(WorkbenchAction.SelectSource(item.sourceId))
                dispatch(WorkbenchAction.SelectDestination(WorkbenchDestination.Channels))
            },
            onActivity = { item -> openActivityDeepLink(item, dispatch) },
            onActivityAction = { request ->
                if (productActionExecutor == null) {
                    toastHost.show("当前配置不支持执行该操作")
                } else {
                    shellScope.launch {
                        productActionExecutor.execute(request).onFailure { error ->
                            toastHost.show(error.message ?: "操作失败")
                        }
                    }
                }
            },
            onClearCompletedActivities = {
                val clear = clearCompletedActivities
                if (clear == null) {
                    toastHost.show("当前配置没有活动中心")
                } else {
                    shellScope.launch {
                        runCatching { clear() }
                        .onFailure { toastHost.show(it.message ?: "清理失败") }
                    }
                }
            },
            onDiscover = { item ->
                dispatch(WorkbenchAction.SelectSource(item.id))
                dispatch(WorkbenchAction.SelectDestination(WorkbenchDestination.Channels))
            },
            onCompose = openCompose,
            onAddSource = { dispatch(WorkbenchAction.OpenRoute(WorkbenchRoutes.settings)) },
            onRefresh = onHomeRefresh,
        )

        WorkbenchDestination.Channels -> ChannelScreenV2(
            dependencies = wiring.wiredChannels,
            sourceId = nav.sourceId.takeIf { it.isNotBlank() } ?: firstSourceId,
        )

        WorkbenchDestination.Feed -> if (socialScope) {
            SocialScreenV2(
                dependencies = wiring.wiredSocial,
                interactionBus = wiring.socialInteractionBus,
                onBack = { dispatch(WorkbenchAction.Back) },
            )
        } else {
            FeedScreenV2(
                dependencies = wiring.wiredFeed,
                onOpenSocial = {
                    dispatch(
                        WorkbenchAction.OpenRoute(WorkbenchRoutes.social),
                    )
                },
            )
        }

        // The Library destination renders its own tab strip; the shell
        // top route names the tab (`library` = 收藏, `history`, `read-later`).
        WorkbenchDestination.Library -> LibraryDestinationV2(
            section = librarySection,
            onSelectSection = { section ->
                dispatch(
                    WorkbenchAction.OpenRoute(
                        route = when (section) {
                            LibrarySectionV2.Saved -> WorkbenchRoutes.root(
                                WorkbenchDestination.Library,
                            )

                            LibrarySectionV2.History -> WorkbenchRoutes.history
                            LibrarySectionV2.ReadLater -> WorkbenchRoutes.readLater
                        },
                        destination = WorkbenchDestination.Library,
                    ),
                )
            },
            saved = {
                LibraryPaneV2(
                    dependencies = wiring.wiredLibrary,
                    refreshToken = nav.topRoute,
                    onOpenReader = {
                        dispatch(WorkbenchAction.OpenRoute(WorkbenchRoutes.reader))
                    },
                )
            },
            history = wiring.wiredHistory?.let { dependencies ->
                {
                    HistoryPaneV2(
                        dependencies = dependencies,
                        refreshToken = nav.topRoute,
                    )
                }
            },
            readLater = wiring.wiredReadLater?.let { dependencies ->
                {
                    ReadLaterPaneV2(
                        dependencies = dependencies,
                        refreshToken = nav.topRoute,
                    )
                }
            },
        )
        WorkbenchDestination.Inbox -> InboxPaneV2(
            dependencies = wiring.wiredInbox,
            refreshToken = nav.topRoute,
            // A quick-panel row without a routable reference asks the
            // Inbox to open its real detail sheet instead of a fabricated
            // article route.
            selectedItemId = nav.selectedForDestination,
            onSelectionConsumed = {
                dispatch(WorkbenchAction.SelectItem(null))
            },
            toastHost = toastHost,
        )
        WorkbenchDestination.Chat -> ChatListScreenV2(
            dependencies = wiring.wiredChatList,
            initialState = wiring.chatInitialState,
        )
    }
}
