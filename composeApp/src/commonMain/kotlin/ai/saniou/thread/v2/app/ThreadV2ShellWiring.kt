package ai.saniou.thread.v2.app

import ai.saniou.coreui.v2.theme.ThreadSourceV2
import ai.saniou.thread.v2.channels.ChannelDependenciesV2
import ai.saniou.thread.v2.channels.ChannelTopicHubV2
import ai.saniou.thread.v2.channels.ChannelTopicV2
import ai.saniou.thread.v2.chat.ChatChannelV2
import ai.saniou.thread.v2.chat.ChatListDependenciesV2
import ai.saniou.thread.v2.chat.ChatListStateV2
import ai.saniou.thread.v2.chat.ChatPortsV2
import ai.saniou.thread.v2.chat.ChatPrivateMessageV2
import ai.saniou.thread.v2.feed.FeedDependenciesV2
import ai.saniou.thread.v2.feed.FeedItemV2
import ai.saniou.thread.v2.inbox.InboxDependenciesV2
import ai.saniou.thread.v2.inbox.InboxItemV2
import ai.saniou.thread.v2.library.LibraryDependenciesV2
import ai.saniou.thread.v2.library.LibraryItemV2
import ai.saniou.thread.v2.history.HistoryChannelV2
import ai.saniou.thread.v2.history.HistoryDependenciesV2
import ai.saniou.thread.v2.history.HistoryRowV2
import ai.saniou.thread.v2.history.historyRoute
import ai.saniou.thread.v2.readlater.ReadLaterDependenciesV2
import ai.saniou.thread.v2.readlater.ReadLaterRowV2
import ai.saniou.thread.v2.readlater.readLaterRoute
import ai.saniou.thread.v2.profile.ProfileDependenciesV2
import ai.saniou.thread.v2.reader.ReaderDependenciesV2
import ai.saniou.thread.v2.shell.WorkbenchAction
import ai.saniou.thread.v2.shell.WorkbenchDestination
import ai.saniou.thread.v2.shell.WorkbenchNavState
import ai.saniou.thread.v2.shell.WorkbenchRoutes
import ai.saniou.thread.v2.search.SearchDependenciesV2
import ai.saniou.thread.v2.social.SocialDependenciesV2
import ai.saniou.thread.v2.social.SocialInteractionBusV2
import ai.saniou.thread.v2.social.SocialPostV2
import ai.saniou.thread.v2.miniapp.MiniAppDependenciesV2
import ai.saniou.thread.v2.store.StoreDependenciesV2
import ai.saniou.thread.v2.store.StoreEntryV2
import ai.saniou.thread.v2.store.rememberStoreEntryV2
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import org.kodein.di.instance
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.State

/**
 * The shell host's port wiring: every adapter the pages need, wrapped so a row click
 * becomes a real route.
 *
 * The host owns the route grammar, so the pages only report ids; this file turns
 * those ids into [WorkbenchRoutes] calls. The `remember` keys are the ones the shell
 * host used before the split, and the `rememberUpdatedState` hops keep a stale
 * lambda from capturing an old `dispatch`.
 */

internal class ThreadV2ShellWiring(
    val wiredFeed: FeedDependenciesV2,
    val wiredSocial: SocialDependenciesV2,
    val socialInteractionBus: SocialInteractionBusV2,
    val wiredChannels: ChannelDependenciesV2,
    val wiredMiniApps: MiniAppDependenciesV2,
    val storeEntry: StoreEntryV2,
    val wiredStore: StoreDependenciesV2,
    val wiredLibrary: LibraryDependenciesV2,
    val wiredHistory: HistoryDependenciesV2?,
    val wiredReadLater: ReadLaterDependenciesV2?,
    val wiredReader: ReaderDependenciesV2,
    val wiredInbox: InboxDependenciesV2,
    val chatSource: ThreadV2Source?,
    val chatPorts: ChatPortsV2,
    val chatInitialState: ChatListStateV2,
    val chatSupported: Boolean,
    val wiredChatList: ChatListDependenciesV2,
    val wiredSearch: SearchDependenciesV2,
    val wiredProfile: ProfileDependenciesV2,
    val openStoreProduct: State<(String, String) -> Unit>,
)

@Composable
internal fun rememberThreadV2ShellWiring(
    nav: WorkbenchNavState,
    sources: List<ThreadV2Source>,
    dispatch: (WorkbenchAction) -> Unit,
    firstSourceId: String?,
    feedDependencies: FeedDependenciesV2,
    socialDependencies: SocialDependenciesV2,
    channelDependencies: ChannelDependenciesV2,
    miniAppDependencies: MiniAppDependenciesV2,
    storeDependencies: StoreDependenciesV2,
    libraryDependencies: LibraryDependenciesV2,
    historyDependencies: HistoryDependenciesV2?,
    readLaterDependencies: ReadLaterDependenciesV2?,
    inboxDependencies: InboxDependenciesV2,
    readerDependencies: ReaderDependenciesV2,
    searchDependencies: SearchDependenciesV2,
    profileDependencies: ProfileDependenciesV2,
    chatPortsFor: (String) -> ChatPortsV2,
    onDispatch: (WorkbenchAction) -> Unit,
): ThreadV2ShellWiring {
    // Feed rows only carry presentation data. Intercept the port so the host can
            // translate a row into a thread route while keeping FeedPageV2 untouched.
            val openFeedItem = rememberUpdatedState<(FeedItemV2) -> Unit> { item ->
                dispatch(
                    WorkbenchAction.OpenRoute(
                        WorkbenchRoutes.thread(item.sourceId, item.threadId()),
                    ),
                )
            }
            val wiredFeed = remember(feedDependencies, openFeedItem) {
                object : FeedDependenciesV2 by feedDependencies {
                    override fun openItem(item: FeedItemV2) {
                        openFeedItem.value(item)
                    }

                    // A row's 版面 chip opens that board through the same route the channel
                    // page uses; the feed page never imports the shell to do it.
                    override val supportsChannelNavigation: Boolean get() = true

                    override fun openChannel(sourceId: String, channelId: String) {
                        dispatch(
                            WorkbenchAction.OpenRoute(
                                WorkbenchRoutes.channel(sourceId, channelId),
                            ),
                        )
                    }
                }
            }

            // Social rows open the real post route (`social/{source}/{id}`) in the Feed
            // destination; the canonical link travels so an uncached post can still be
            // opened in the browser instead of dead-ending.
            val openSocialPost = rememberUpdatedState<(SocialPostV2) -> Unit> { item ->
                dispatch(
                    WorkbenchAction.OpenRoute(
                        WorkbenchRoutes.socialPost(item.sourceId, item.id, item.canonicalUrl),
                    ),
                )
            }
            val wiredSocial = remember(socialDependencies, openSocialPost) {
                object : SocialDependenciesV2 by socialDependencies {
                    override fun openItem(item: SocialPostV2) {
                        openSocialPost.value(item)
                    }
                }
            }
            // One bus for the timeline and the reading pane: a like/bookmark made in
            // either surface reaches the other, and the host owns the instance so both
            // stores live exactly as long as this workbench does.
            val socialInteractionBus = remember { SocialInteractionBusV2() }

            // Channel topics open in the current destination stack as a thread route;
            // the channel browser itself never fabricates a thread id.
            val openChannelTopic = rememberUpdatedState<(ChannelTopicV2) -> Unit> { topic ->
                dispatch(
                    WorkbenchAction.OpenRoute(
                        WorkbenchRoutes.thread(topic.feed.sourceId, topic.topicId),
                    ),
                )
            }
            val openChannelTopicHub = rememberUpdatedState<(ChannelTopicHubV2) -> Unit> { hub ->
                dispatch(
                    WorkbenchAction.OpenRoute(
                        WorkbenchRoutes.topicHub(
                            sourceId = nav.sourceId.takeIf { it.isNotBlank() }
                                ?: firstSourceId.orEmpty(),
                            topicId = hub.id,
                            topicName = hub.name,
                        ),
                    ),
                )
            }
            val wiredChannels = remember(
                channelDependencies,
                openChannelTopic,
                openChannelTopicHub,
            ) {
                object : ChannelDependenciesV2 by channelDependencies {
                    override fun openThread(topic: ChannelTopicV2) {
                        openChannelTopic.value(topic)
                    }

                    override fun openTopicHub(hub: ChannelTopicHubV2) {
                        openChannelTopicHub.value(hub)
                    }
                }
            }

            // 广场行 → 应用详情路由。`app` 参数就是服务端返回的 appId，页面不再拼路径。
            val openMiniApp = rememberUpdatedState<(String, String) -> Unit> { sourceId, appId ->
                dispatch(WorkbenchAction.OpenRoute(WorkbenchRoutes.miniApp(sourceId, appId)))
            }
            val wiredMiniApps = remember(miniAppDependencies, openMiniApp) {
                object : MiniAppDependenciesV2 by miniAppDependencies {
                    override fun openApp(sourceId: String, appId: String) {
                        openMiniApp.value(sourceId, appId)
                    }
                }
            }

            // 商城：入口由探测驱动（能力位 + 连接器 + probe）。`Open` 与 `Retry` 都能进
            // 页面，`Retry` 的页面自己会再探测并给出重试；`Hidden` 则完全不出现入口。
            val storeEntry = rememberStoreEntryV2(nav.sourceId, storeDependencies)
            // 商城行 → 商品详情路由。`product` 参数就是服务端返回的商品 id，页面不拼路径。
            val openStoreProduct = rememberUpdatedState<(String, String) -> Unit> { sourceId, productId ->
                dispatch(
                    WorkbenchAction.OpenRoute(
                        WorkbenchRoutes.storeProduct(sourceId, productId),
                        WorkbenchDestination.Feed,
                    ),
                )
            }
            val wiredStore = remember(storeDependencies) {
                object : StoreDependenciesV2 by storeDependencies {}
            }

            val openLibraryItem = rememberUpdatedState<(LibraryItemV2) -> Unit> { item ->
                // Only a quote/article row has a real reading destination; a note or
                // link is fully described by its detail sheet (the link opens externally).
                libraryRoute(item)?.let { route -> dispatch(WorkbenchAction.OpenRoute(route)) }
            }
            val wiredLibrary = remember(libraryDependencies, openLibraryItem) {
                object : LibraryDependenciesV2 by libraryDependencies {
                    override fun openItem(item: LibraryItemV2) {
                        openLibraryItem.value(item)
                    }
                }
            }

            // Library tab rows store an identity, not a route; the host owns the route
            // grammar so a history row and a 稍后读 row open the same thread/article.
            val openHistoryRow = rememberUpdatedState<(HistoryRowV2) -> Unit> { row ->
                historyRoute(row)?.let { route -> dispatch(WorkbenchAction.OpenRoute(route)) }
            }
            val openHistoryChannel = rememberUpdatedState<(HistoryChannelV2) -> Unit> { channel ->
                dispatch(
                    WorkbenchAction.OpenRoute(
                        WorkbenchRoutes.channel(channel.sourceId, channel.channelId),
                    ),
                )
            }
            val wiredHistory = remember(historyDependencies, openHistoryRow, openHistoryChannel) {
                historyDependencies?.let { base ->
                    object : HistoryDependenciesV2 by base {
                        override fun openRow(row: HistoryRowV2) {
                            openHistoryRow.value(row)
                        }

                        override fun openChannel(channel: HistoryChannelV2) {
                            openHistoryChannel.value(channel)
                        }
                    }
                }
            }
            val openReadLaterRow = rememberUpdatedState<(ReadLaterRowV2) -> Unit> { row ->
                readLaterRoute(row)?.let { route -> dispatch(WorkbenchAction.OpenRoute(route)) }
            }
            val wiredReadLater = remember(readLaterDependencies, openReadLaterRow) {
                readLaterDependencies?.let { base ->
                    object : ReadLaterDependenciesV2 by base {
                        override fun openRow(row: ReadLaterRowV2) {
                            openReadLaterRow.value(row)
                        }
                    }
                }
            }

            // Reader rows only name an article; the host owns the article route and
            // always uses the `feed` source id the article pane expects.
            val openReaderArticle = rememberUpdatedState<(String) -> Unit> { articleId ->
                dispatch(WorkbenchAction.OpenRoute(WorkbenchRoutes.article("feed", articleId)))
            }
            val wiredReader = remember(readerDependencies, openReaderArticle) {
                object : ReaderDependenciesV2 by readerDependencies {
                    override fun openArticle(articleId: String) {
                        openReaderArticle.value(articleId)
                    }
                }
            }

            val openInboxItem = rememberUpdatedState<(InboxItemV2) -> Unit> { item ->
                val route = inboxRoute(item)
                if (route != null) {
                    dispatch(WorkbenchAction.OpenRoute(route))
                } else {
                    // No routable reference: the real Inbox detail sheet is the
                    // destination. Never synthesize `article(sourceId, notificationId)`.
                    dispatch(WorkbenchAction.SelectItem(item.id))
                    dispatch(WorkbenchAction.SelectDestination(WorkbenchDestination.Inbox))
                }
            }
            val wiredInbox = remember(inboxDependencies, openInboxItem) {
                object : InboxDependenciesV2 by inboxDependencies {
                    override fun openItem(item: InboxItemV2) {
                        openInboxItem.value(item)
                    }
                }
            }

            // Chat ports are resolved for the selected source. The list row only names
            // a channel/PM topic; the host owns the route grammar.
            val chatSourceId = nav.sourceId.takeIf { it.isNotBlank() } ?: firstSourceId.orEmpty()
            val chatSource = sources.firstOrNull { it.id == chatSourceId }
            val chatPorts = remember(chatSourceId, chatPortsFor) { chatPortsFor(chatSourceId) }
            val chatInitialState = remember(chatSourceId, chatSource) {
                ChatListStateV2(
                    sourceId = chatSourceId,
                    sourceName = chatSource?.name.orEmpty(),
                    accent = chatSource?.accent ?: ThreadSourceV2.Discourse,
                    privateMessagesSupported =
                        chatSource?.capabilities?.supportsPrivateMessages == true,
                )
            }
            val chatSupported = chatSource?.capabilities?.supportsChat == true

            // Leaving Chat via the source switcher must not strand the user on a
            // destination the new source does not advertise.
            LaunchedEffect(chatSupported, nav.destination, chatSource?.id) {
                if (chatSource != null &&
                    !chatSupported &&
                    nav.destination == WorkbenchDestination.Chat
                ) {
                    onDispatch(WorkbenchAction.SelectDestination(WorkbenchDestination.Home))
                }
            }

            val openChatChannel = rememberUpdatedState<(ChatChannelV2) -> Unit> { channel ->
                dispatch(WorkbenchAction.OpenRoute(WorkbenchRoutes.chat(channel.id)))
            }
            val openChatPrivateMessage = rememberUpdatedState<(ChatPrivateMessageV2) -> Unit> { message ->
                dispatch(
                    WorkbenchAction.OpenRoute(
                        WorkbenchRoutes.privateMessageThread(message.sourceId, message.topicId),
                    ),
                )
            }
            val wiredChatList = remember(
                chatPorts.list,
                openChatChannel,
                openChatPrivateMessage,
            ) {
                object : ChatListDependenciesV2 by chatPorts.list {
                    override fun openChannel(channel: ChatChannelV2) {
                        openChatChannel.value(channel)
                    }

                    override fun openPrivateMessage(message: ChatPrivateMessageV2) {
                        openChatPrivateMessage.value(message)
                    }
                }
            }

            // Search hits only carry ids; the host owns the route grammar. Thread post
            // authors use the same user route once their click callback is wired below.
            val wiredSearch = remember(searchDependencies) {
                object : SearchDependenciesV2 by searchDependencies {
                    override fun openThread(sourceId: String, topicId: String) {
                        dispatch(WorkbenchAction.OpenRoute(WorkbenchRoutes.thread(sourceId, topicId)))
                    }

                    override fun openUser(sourceId: String, userId: String) {
                        dispatch(WorkbenchAction.OpenRoute(WorkbenchRoutes.user(sourceId, userId)))
                    }

                    override fun openChannel(sourceId: String, channelId: String) {
                        dispatch(
                            WorkbenchAction.OpenRoute(WorkbenchRoutes.channel(sourceId, channelId)),
                        )
                    }

                    /**
                     * 「跳转到 No.x」 uses the same thread route and `floor` argument the
                     * thread page already honours, so the landing precision is whatever the
                     * source declared in its `JumpCapability` — never a client-side guess.
                     */
                    override fun openFloor(sourceId: String, topicId: String, floor: Long) {
                        dispatch(
                            WorkbenchAction.OpenRoute(
                                WorkbenchRoutes.thread(sourceId, topicId, floor = floor),
                            ),
                        )
                    }
                }
            }

            // Profile topic/action rows only carry ids; the host owns the thread route.
            val openProfileTopic = rememberUpdatedState<(String, String) -> Unit> { sourceId, topicId ->
                dispatch(WorkbenchAction.OpenRoute(WorkbenchRoutes.thread(sourceId, topicId)))
            }
            // Follower/following rows open another profile through the same route grammar.
            val openProfileUser = rememberUpdatedState<(String, String) -> Unit> { sourceId, userId ->
                dispatch(WorkbenchAction.OpenRoute(WorkbenchRoutes.user(sourceId, userId)))
            }
            val wiredProfile = remember(profileDependencies, openProfileTopic, openProfileUser) {
                object : ProfileDependenciesV2 by profileDependencies {
                    override fun openThread(sourceId: String, topicId: String) {
                        openProfileTopic.value(sourceId, topicId)
                    }

                    override fun openUser(sourceId: String, userId: String) {
                        openProfileUser.value(sourceId, userId)
                    }
                }
            }

    return ThreadV2ShellWiring(
        wiredFeed = wiredFeed,
        wiredSocial = wiredSocial,
        socialInteractionBus = socialInteractionBus,
        wiredChannels = wiredChannels,
        wiredMiniApps = wiredMiniApps,
        storeEntry = storeEntry,
        wiredStore = wiredStore,
        wiredLibrary = wiredLibrary,
        wiredHistory = wiredHistory,
        wiredReadLater = wiredReadLater,
        wiredReader = wiredReader,
        wiredInbox = wiredInbox,
        chatSource = chatSource,
        chatPorts = chatPorts,
        chatInitialState = chatInitialState,
        chatSupported = chatSupported,
        wiredChatList = wiredChatList,
        wiredSearch = wiredSearch,
        wiredProfile = wiredProfile,
        openStoreProduct = openStoreProduct,
    )
}
