package ai.saniou.thread.v2.app

import ai.saniou.coreui.v2.theme.ThreadWidthClassV2
import ai.saniou.thread.v2.SocialScreenV2
import ai.saniou.thread.v2.ChannelScreenV2
import ai.saniou.thread.v2.account.AccountStateV2
import ai.saniou.thread.v2.article.ArticleDependenciesV2
import ai.saniou.thread.v2.compose.ComposeBackGuardV2
import ai.saniou.thread.v2.compose.ComposeDependenciesV2
import ai.saniou.thread.v2.compose.ComposeResultV2
import ai.saniou.thread.v2.compose.ComposeScreenV2
import ai.saniou.thread.v2.library.LibrarySectionReadingHintV2
import ai.saniou.thread.v2.library.LibrarySectionV2
import ai.saniou.thread.v2.invites.InvitesDependenciesV2
import ai.saniou.thread.v2.reader.ReaderScreenV2
import ai.saniou.thread.v2.shell.WorkbenchAction
import ai.saniou.thread.v2.shell.WorkbenchNavState
import ai.saniou.thread.v2.shell.WorkbenchRoutes
import ai.saniou.thread.v2.browser.BrowserPageV2
import ai.saniou.thread.v2.settings.SettingsDependenciesV2
import ai.saniou.thread.v2.settings.SettingsScreenV2
import ai.saniou.thread.v2.search.SearchScreenV2
import ai.saniou.thread.v2.settings.SettingsStoreV2
import ai.saniou.thread.v2.shell.WorkbenchStrings
import ai.saniou.thread.v2.thread.ThreadDependenciesV2
import ai.saniou.thread.v2.miniapp.MiniAppRoutePaneV2
import ai.saniou.thread.v2.store.StoreRoutePaneV2
import ai.saniou.thread.v2.topichub.TopicHubDependenciesV2
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/**
 * The reading pane's content per route: the `when (nav.topRoute.name)` dispatch.
 *
 * A route that is not migrated yet renders [V2PendingPage]; Library tabs say they
 * live in the list pane instead of showing a pending page.
 */

@Composable
internal fun ThreadV2ReadingSlot(
    nav: WorkbenchNavState,
    sources: List<ThreadV2Source>,
    strings: WorkbenchStrings,
    dispatch: (WorkbenchAction) -> Unit,
    firstSourceId: String?,
    widthClass: ThreadWidthClassV2,
    openExternal: (String) -> Unit,
    librarySection: LibrarySectionV2,
    composeBackGuard: ComposeBackGuardV2,
    finishCompose: (ComposeResultV2?) -> Unit,
    accountState: AccountStateV2?,
    updateDependencies: ai.saniou.thread.v2.update.UpdateDependenciesV2?,
    threadDependencies: ThreadDependenciesV2,
    topicHubDependencies: TopicHubDependenciesV2,
    composeDependencies: ComposeDependenciesV2,
    articleDependencies: ArticleDependenciesV2,
    invitesDependencies: InvitesDependenciesV2?,
    settingsDependencies: SettingsDependenciesV2?,
    settingsStore: SettingsStoreV2?,
    wiring: ThreadV2ShellWiring,
) {
    val route = nav.topRoute
    when (route.name) {
        WorkbenchRoutes.SocialPost -> SocialPostRoutePane(
            route = route,
            dependencies = wiring.wiredSocial,
            interactionBus = wiring.socialInteractionBus,
            onBack = { dispatch(WorkbenchAction.Back) },
        )

        // Phone geometry hides the list pane behind the reading slot, so
        // the timeline itself is the reading content for that route.
        WorkbenchRoutes.Social -> if (widthClass == ThreadWidthClassV2.Phone) {
            SocialScreenV2(
                dependencies = wiring.wiredSocial,
                interactionBus = wiring.socialInteractionBus,
                onBack = { dispatch(WorkbenchAction.Back) },
            )
        } else {
            SocialReadingEmpty()
        }

        WorkbenchRoutes.Thread -> ThreadRoutePane(
            route = route,
            sources = sources,
            dependencies = threadDependencies,
            onBack = { dispatch(WorkbenchAction.Back) },
            onOpenAuthor = { sourceId, authorId ->
                if (authorId.isNotBlank()) {
                    dispatch(
                        WorkbenchAction.OpenRoute(
                            WorkbenchRoutes.user(sourceId, authorId),
                        ),
                    )
                }
            },
            onOpenTopic = { sourceId, topicId ->
                if (topicId.isNotBlank()) {
                    dispatch(
                        WorkbenchAction.OpenRoute(
                            WorkbenchRoutes.thread(sourceId, topicId),
                        ),
                    )
                }
            },
            onOpenChannel = { sourceId, channelId ->
                if (channelId.isNotBlank()) {
                    dispatch(
                        WorkbenchAction.OpenRoute(
                            WorkbenchRoutes.channel(sourceId, channelId),
                        ),
                    )
                }
            },
        )

        WorkbenchRoutes.Settings -> if (settingsDependencies != null) {
            SettingsScreenV2(
                dependencies = settingsDependencies,
                store = settingsStore,
                // Invites are a self-account feature: only offer the
                // entry when this source has a signed-in account.
                invites = invitesDependencies,
                update = updateDependencies,
                inviteSourceId = nav.sourceId.takeIf { id ->
                    id.isNotBlank() &&
                    accountState?.currentAccounts?.any { it.sourceId == id } == true
                },
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            V2PendingPage(strings.settingsTitle)
        }
        WorkbenchRoutes.Compose -> ComposeScreenV2(
            dependencies = composeDependencies,
            modifier = Modifier.fillMaxSize(),
            initialSourceId = nav.sourceId.takeIf { it.isNotBlank() },
            initialChannelId = route.arguments["channel"],
            backGuard = composeBackGuard,
            onClose = finishCompose,
        )
        // A channel link opens the board itself; the list pane already
        // shows the catalog, so the pane renders the topic list only.
        WorkbenchRoutes.Channel -> ChannelScreenV2(
            dependencies = wiring.wiredChannels,
            sourceId = route.arguments["source"]?.takeIf { it.isNotBlank() }
                ?: nav.sourceId.takeIf { it.isNotBlank() }
                ?: firstSourceId,
            initialChannelId = route.arguments["channel"],
            onBack = { dispatch(WorkbenchAction.Back) },
            topicsOnly = true,
        )
        WorkbenchRoutes.TopicHub -> TopicHubRoutePane(
            route = route,
            dependencies = topicHubDependencies,
            onBack = { dispatch(WorkbenchAction.Back) },
        )
        WorkbenchRoutes.Chat -> ChatConversationRoutePane(
            route = route,
            source = wiring.chatSource,
            dependencies = wiring.chatPorts.conversation,
            onBack = { dispatch(WorkbenchAction.Back) },
        )
        WorkbenchRoutes.User -> ProfileRoutePane(
            route = route,
            dependencies = wiring.wiredProfile,
            onBack = { dispatch(WorkbenchAction.Back) },
        )
        WorkbenchRoutes.Search -> SearchScreenV2(
            dependencies = wiring.wiredSearch,
            modifier = Modifier.fillMaxSize(),
            initialQuery = route.arguments["q"].orEmpty(),
            onBack = { dispatch(WorkbenchAction.Back) },
        )

        WorkbenchRoutes.Article -> ArticleRoutePane(
            route = route,
            dependencies = articleDependencies,
            onBack = { dispatch(WorkbenchAction.Back) },
            onOpenRelated = { summary ->
                dispatch(
                    WorkbenchAction.OpenRoute(
                        WorkbenchRoutes.article(summary.sourceId, summary.id),
                    ),
                )
            },
        )

        // 应用广场 / 单个应用。之前只有命令面板入口与可恢复的路由，
        // 阅读窗格里却落到 `V2PendingPage` —— 一个打开后什么都不做的入口。
        WorkbenchRoutes.MiniApps, WorkbenchRoutes.MiniApp ->
            MiniAppRoutePaneV2(
                sourceId = route.arguments["source"]
                    ?.takeIf { it.isNotBlank() }
                    ?: nav.sourceId.takeIf { it.isNotBlank() }
                    ?: firstSourceId.orEmpty(),
                appId = route.arguments["app"],
                dependencies = wiring.wiredMiniApps,
                modifier = Modifier.fillMaxSize(),
                onBack = { dispatch(WorkbenchAction.Back) },
            )

        // 商城：首页与商品详情共用一个宿主，因为它们是同一份数据的两种视图；
        // 拆开会让"返回"落在一个不存在的中转页上。入口在命令面板与⋯菜单里，
        // 但路由本身可被恢复，所以这里必须能直接渲染它。
        WorkbenchRoutes.Store, WorkbenchRoutes.StoreProduct ->
            StoreRoutePaneV2(
                sourceId = route.arguments["source"]
                    ?.takeIf { it.isNotBlank() }
                    ?: nav.sourceId.takeIf { it.isNotBlank() }
                    ?: firstSourceId.orEmpty(),
                productId = route.arguments[WorkbenchRoutes.PRODUCT_ARG],
                dependencies = wiring.wiredStore,
                onBack = { dispatch(WorkbenchAction.Back) },
                onOpenProduct = { productId ->
                    wiring.openStoreProduct.value(
                        route.arguments["source"]
                            ?.takeIf { it.isNotBlank() }
                            ?: nav.sourceId,
                        productId,
                    )
                },
            )

        WorkbenchRoutes.Reader -> ReaderScreenV2(
            dependencies = wiring.wiredReader,
            modifier = Modifier.fillMaxSize(),
            onBack = { dispatch(WorkbenchAction.Back) },
        )

        // The in-app browser is a real destination: Back returns to
        // what the user was reading, and its URL survives a restart
        // (see WorkbenchNavCodecV2's restorable arguments).
        WorkbenchRoutes.Browser -> BrowserPageV2(
            initialUrl = route.arguments[WorkbenchRoutes.URL_ARG].orEmpty(),
            onOpenExternal = { url -> openExternal(url) },
            modifier = Modifier.fillMaxSize(),
        )

        // Library tabs live in the list pane; the reading pane has no
        // target of its own and says so instead of a pending page.
        WorkbenchRoutes.History, WorkbenchRoutes.ReadLater ->
            LibrarySectionReadingHintV2(librarySection)

        else -> V2PendingPage(strings.readingEmptyTitle)
    }
}
