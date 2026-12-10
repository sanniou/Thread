package ai.saniou.thread.feature

import ai.saniou.coreui.components.patterns.ThreadBreadcrumbSegment
import ai.saniou.coreui.components.primitives.ThreadEmptyReason
import ai.saniou.coreui.components.primitives.ThreadEmptyState
import ai.saniou.coreui.components.theme.ThreadDensity
import ai.saniou.coreui.components.theme.ThreadSource
import ai.saniou.coreui.components.theme.ThreadThemeMode
import ai.saniou.coreui.components.theme.ThreadTheme
import ai.saniou.thread.feature.home.WorkbenchActivityItem
import ai.saniou.thread.feature.home.WorkbenchContinueItem
import ai.saniou.thread.feature.home.WorkbenchDiscoveryItem
import ai.saniou.thread.feature.home.WorkbenchHomeContent
import ai.saniou.thread.feature.home.WorkbenchHomeFeed
import ai.saniou.thread.feature.home.WorkbenchHomePage
import ai.saniou.thread.feature.home.WorkbenchHomeUiState
import ai.saniou.thread.feature.home.WorkbenchUnreadSourceItem
import ai.saniou.thread.feature.shell.WorkbenchAccount
import ai.saniou.thread.feature.shell.WorkbenchAction
import ai.saniou.thread.feature.shell.WorkbenchChrome
import ai.saniou.thread.feature.shell.WorkbenchDestination
import ai.saniou.thread.feature.shell.WorkbenchNavState
import ai.saniou.thread.feature.shell.WorkbenchRoutes
import ai.saniou.thread.feature.shell.WorkbenchShell
import ai.saniou.thread.feature.shell.WorkbenchSource
import ai.saniou.thread.feature.shell.WorkbenchStatus
import ai.saniou.thread.feature.shell.WorkbenchStatusKind
import ai.saniou.thread.feature.shell.WorkbenchStrings
import ai.saniou.thread.feature.shell.reduceWorkbenchNav
import ai.saniou.thread.feature.shell.workbenchWidthClass
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import androidx.compose.ui.tooling.preview.Preview

/**
 * Stable preview/test entry for the workbench: a real [WorkbenchShell] with a
 * real [WorkbenchHomePage], fake content supplied by [previewHomeState] and a
 * [reduceWorkbenchNav] reducer. `App.kt` is deliberately not switched to this.
 *
 * Tests drive the same entry at phone/tablet/desktop/studio sizes, so what they
 * assert is exactly what a preview (or a future app entry) renders.
 */
@Composable
fun WorkbenchPreviewHost(
    width: Dp = 1280.dp,
    height: Dp = 800.dp,
    mode: ThreadThemeMode = ThreadThemeMode.Paper,
    density: ThreadDensity = ThreadDensity.Comfortable,
    initialNavState: WorkbenchNavState = previewNavState(),
    homeState: WorkbenchHomeUiState = previewHomeState(),
    strings: WorkbenchStrings = WorkbenchStrings.Default,
    navLayout: ai.saniou.coreui.components.theme.ThreadNavLayout =
        ai.saniou.coreui.components.theme.ThreadNavLayout.Auto,
    navOrder: List<String> = emptyList(),
    shortcutOverrides: Map<String, String> = emptyMap(),
) {
    var nav by remember(initialNavState) { mutableStateOf(initialNavState) }
    // The preview owns its own palette, so ⌘T (切换主题) really repaints the shell here
    // instead of being a chord the preview swallows.
    var theme by remember(mode) { mutableStateOf(mode) }
    val widthClass = workbenchWidthClass(width)
    Box(modifier = Modifier.size(width, height)) {
        WorkbenchShell(
            state = nav,
            chrome = previewChrome(nav, strings),
            strings = strings,
            navLayout = navLayout,
            navOrder = navOrder,
            shortcutOverrides = shortcutOverrides,
            themeMode = theme,
            density = density,
            // The preview's own three-palette enum, walked in the board's order:
            // Paper → Graphite → AMOLED → Paper.
            onCycleTheme = {
                theme = when (theme) {
                    ThreadThemeMode.Paper -> ThreadThemeMode.Graphite
                    ThreadThemeMode.Graphite -> ThreadThemeMode.Amoled
                    ThreadThemeMode.Amoled -> ThreadThemeMode.Paper
                }
            },
            onAction = { action -> nav = reduceWorkbenchNav(nav, action, widthClass) },
            onRefresh = {},
            onCompose = {
                nav = reduceWorkbenchNav(
                    nav,
                    WorkbenchAction.OpenRoute(WorkbenchRoutes.compose()),
                    widthClass,
                )
            },
            onSearchSubmit = {},
            onAccount = {},
            list = {
                if (nav.destination == WorkbenchDestination.Home) {
                    WorkbenchHomePage(
                        state = homeState,
                        strings = strings,
                        onContinue = { item ->
                            nav = reduceWorkbenchNav(
                                nav,
                                WorkbenchAction.OpenRoute(
                                    WorkbenchRoutes.thread(item.sourceId, item.id),
                                ),
                                widthClass,
                            )
                        },
                        onUnreadSource = { item ->
                            nav = reduceWorkbenchNav(
                                nav,
                                WorkbenchAction.SelectSource(item.sourceId),
                                widthClass,
                            )
                            nav = reduceWorkbenchNav(
                                nav,
                                WorkbenchAction.OpenRoute(
                                    WorkbenchRoutes.channel(item.sourceId, "all"),
                                ),
                                widthClass,
                            )
                        },
                        onActivity = { item ->
                            nav = reduceWorkbenchNav(
                                nav,
                                WorkbenchAction.OpenRoute(WorkbenchRoutes.thread("feed", item.id)),
                                widthClass,
                            )
                        },
                        onDiscover = { item ->
                            nav = reduceWorkbenchNav(
                                nav,
                                WorkbenchAction.SelectSource(item.id),
                                widthClass,
                            )
                        },
                        onCompose = {
                            nav = reduceWorkbenchNav(
                                nav,
                                WorkbenchAction.OpenRoute(WorkbenchRoutes.compose()),
                                widthClass,
                            )
                        },
                        onAddSource = {
                            nav = reduceWorkbenchNav(
                                nav,
                                WorkbenchAction.OpenRoute(WorkbenchRoutes.settings),
                                widthClass,
                            )
                        },
                        onRefresh = {},
                    )
                } else {
                    PreviewDestinationPage(destination = nav.destination, strings = strings)
                }
            },
            reading = {
                PreviewReadingPage(nav = nav, strings = strings)
            },
        )
    }
}

@Composable
private fun PreviewDestinationPage(
    destination: WorkbenchDestination,
    strings: WorkbenchStrings,
) {
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        ThreadEmptyState(
            reason = ThreadEmptyReason.NoContent,
            title = strings.label(destination),
            body = when (destination) {
                WorkbenchDestination.Channels -> strings.channelPlaceholder
                WorkbenchDestination.Chat -> strings.threadPlaceholder
                else -> strings.threadPlaceholder
            },
            modifier = Modifier.padding(top = ThreadTheme.spacing.s9),
        )
    }
}

@Composable
private fun PreviewReadingPage(
    nav: WorkbenchNavState,
    strings: WorkbenchStrings,
) {
    val colors = ThreadTheme.colors
    val spacing = ThreadTheme.spacing
    val title = nav.chromeTitle(strings)
    Column(
        modifier = Modifier
            .fillMaxSize()
            .testTag("workbench-preview-reading")
            .padding(horizontal = spacing.s7, vertical = spacing.s6),
    ) {
        Text(
            text = title,
            style = ThreadTheme.typography.threadTitle,
            color = colors.ink,
        )
        Text(
            text = nav.topRoute.arguments.entries.joinToString(" · ") { (key, value) -> "$key: $value" },
            style = ThreadTheme.typography.meta,
            color = colors.inkMuted,
            modifier = Modifier.padding(top = spacing.s2),
        )
        Text(
            text = strings.threadPlaceholder,
            style = ThreadTheme.typography.postBody,
            color = colors.inkSecondary,
            modifier = Modifier.padding(top = spacing.s5),
        )
    }
}

private fun WorkbenchNavState.chromeTitle(strings: WorkbenchStrings): String = when (topRoute.name) {
    WorkbenchRoutes.Thread -> "帖子 · " + (topRoute.arguments["thread"] ?: "")
    WorkbenchRoutes.Article -> "文章 · " + (topRoute.arguments["article"] ?: "")
    WorkbenchRoutes.Channel -> "板块 · " + (topRoute.arguments["channel"] ?: "")
    WorkbenchRoutes.Compose -> strings.composeHint
    WorkbenchRoutes.Settings -> strings.settingsTitle
    else -> strings.label(destination)
}

/* ------------------------------------------------------------------------- */
/* Fake data (preview/tests only; never referenced from production screens)   */
/* ------------------------------------------------------------------------- */

val previewSources: List<WorkbenchSource> = listOf(
    WorkbenchSource("tieba", "贴吧", ThreadSource.Tieba, unread = 12, channelCount = 18),
    WorkbenchSource("nmb", "A岛", ThreadSource.Nmbxd, unread = 3, channelCount = 9),
    WorkbenchSource("linuxdo", "Linux.do", ThreadSource.Discourse, unread = 7, channelCount = 24),
    WorkbenchSource("feed", "订阅", ThreadSource.Feed, unread = 1, channelCount = 6),
)

fun previewNavState(destination: WorkbenchDestination = WorkbenchDestination.Home): WorkbenchNavState =
    WorkbenchNavState(
        destination = destination,
        sourceId = "tieba",
    )

fun previewChrome(
    nav: WorkbenchNavState,
    strings: WorkbenchStrings = WorkbenchStrings.Default,
): WorkbenchChrome {
    val source = previewSources.firstOrNull { it.id == nav.sourceId } ?: previewSources.first()
    val threadBreadcrumb = when (nav.topRoute.name) {
        WorkbenchRoutes.Thread, WorkbenchRoutes.Article, WorkbenchRoutes.Channel -> listOf(
            ThreadBreadcrumbSegment(source.name, source = source.kind),
            ThreadBreadcrumbSegment("综合版", source = null),
            ThreadBreadcrumbSegment(
                when (nav.topRoute.name) {
                    WorkbenchRoutes.Thread -> "关于 Thread 2.0 的界面重构"
                    WorkbenchRoutes.Article -> "长文阅读的排版实验"
                    else -> "综合版"
                },
            ),
        )

        WorkbenchRoutes.Settings -> listOf(
            ThreadBreadcrumbSegment(source.name, source = source.kind),
            ThreadBreadcrumbSegment(strings.settingsTitle),
        )

        WorkbenchRoutes.Compose -> listOf(
            ThreadBreadcrumbSegment(source.name, source = source.kind),
            ThreadBreadcrumbSegment(strings.composeHint),
        )

        else -> emptyList()
    }
    val listTitle = when (nav.destination) {
        WorkbenchDestination.Home -> strings.home
        WorkbenchDestination.Channels -> strings.channels
        WorkbenchDestination.Feed -> strings.feed
        WorkbenchDestination.Library -> strings.library
        WorkbenchDestination.Inbox -> strings.inbox
        WorkbenchDestination.Chat -> strings.chat
    }
    return WorkbenchChrome(
        sourceId = source.id,
        sourceName = source.name,
        sourceKind = source.kind,
        sources = previewSources,
        account = WorkbenchAccount(name = "Jichang", detail = "贴吧 · 已登录"),
        status = WorkbenchStatus(WorkbenchStatusKind.Stale, detail = "12m"),
        chatSupported = true,
        listTitle = listTitle,
        listCount = when (nav.destination) {
            WorkbenchDestination.Home -> null
            WorkbenchDestination.Feed -> "324"
            WorkbenchDestination.Inbox -> "4"
            else -> null
        },
        breadcrumb = threadBreadcrumb,
        unreadCounts = mapOf(
            WorkbenchDestination.Home to 0,
            WorkbenchDestination.Channels to 12,
            WorkbenchDestination.Feed to 7,
            WorkbenchDestination.Library to 0,
            WorkbenchDestination.Inbox to 4,
            WorkbenchDestination.Chat to 1,
        ),
        searchRecents = listOf("Compose 布局", "Tieba 登录", "Reader 排版"),
    )
}

fun previewHomeState(): WorkbenchHomeUiState = WorkbenchHomeUiState(
    loading = false,
    content = WorkbenchHomeContent(
        continueReading = listOf(
            WorkbenchContinueItem(
                id = "1024",
                title = "把三栏工作台做成真正的内容优先，而不是卡片墙",
                sourceId = "tieba",
                sourceName = "贴吧",
                source = ThreadSource.Tieba,
                progress = 0.62f,
                meta = "楼主 · 42 回复 · 3 小时前",
            ),
            WorkbenchContinueItem(
                id = "2048",
                title = "Reader 的 42em 阅读宽度和滚动锚点",
                sourceId = "feed",
                sourceName = "订阅",
                source = ThreadSource.Feed,
                progress = 0.28f,
                meta = "长文 · 8 分钟阅读",
            ),
            WorkbenchContinueItem(
                id = "4096",
                title = "Discourse 主题流的键盘导航笔记",
                sourceId = "linuxdo",
                sourceName = "Linux.do",
                source = ThreadSource.Discourse,
                progress = 0.85f,
                meta = "已读 85% · 昨天",
            ),
        ),
        unreadSources = listOf(
            WorkbenchUnreadSourceItem("tieba", "贴吧", ThreadSource.Tieba, 12),
            WorkbenchUnreadSourceItem("linuxdo", "Linux.do", ThreadSource.Discourse, 7),
            WorkbenchUnreadSourceItem("nmb", "A岛", ThreadSource.Nmbxd, 3),
            WorkbenchUnreadSourceItem("feed", "订阅", ThreadSource.Feed, 1),
        ),
        activity = listOf(
            WorkbenchActivityItem(
                id = "a1",
                title = "有人在「界面重构」里回复了你",
                meta = "贴吧 · 12 分钟前",
                source = ThreadSource.Tieba,
                unread = true,
            ),
            WorkbenchActivityItem(
                id = "a2",
                title = "Linux.do 新主题：Compose 1.13 的多平台渲染",
                meta = "Linux.do · 1 小时前",
                source = ThreadSource.Discourse,
            ),
            WorkbenchActivityItem(
                id = "a3",
                title = "A岛版块公告：本周维护时间",
                meta = "A岛 · 昨天",
                source = ThreadSource.Nmbxd,
            ),
            WorkbenchActivityItem(
                id = "a4",
                title = "订阅更新：设计系统周报 #42",
                meta = "订阅 · 昨天",
                source = ThreadSource.Feed,
            ),
        ),
        discoveries = listOf(
            WorkbenchDiscoveryItem("tieba", "贴吧", "18 个板块", ThreadSource.Tieba, count = 18),
            WorkbenchDiscoveryItem("linuxdo", "Linux.do", "24 个分类", ThreadSource.Discourse, count = 24),
            WorkbenchDiscoveryItem("nmb", "A岛", "9 个版块", ThreadSource.Nmbxd, count = 9),
            WorkbenchDiscoveryItem("feed", "订阅", "6 个订阅", ThreadSource.Feed, count = 6),
        ),
    ),
)

/** Deterministic fake feed for [ai.saniou.thread.feature.home.WorkbenchHomeStateHolder] tests/previews. */
class PreviewWorkbenchHomeFeed(
    private val content: WorkbenchHomeContent = previewHomeState().content,
    private val failRefresh: Boolean = false,
) : WorkbenchHomeFeed {
    var refreshCount: Int = 0
        private set

    override fun observeContinueReading(): Flow<List<WorkbenchContinueItem>> =
        flowOf(content.continueReading)

    override fun observeUnreadSources(): Flow<List<WorkbenchUnreadSourceItem>> =
        flowOf(content.unreadSources)

    override fun observeActivity(): Flow<List<WorkbenchActivityItem>> =
        flowOf(content.activity)

    override fun observeDiscoveries(): Flow<List<WorkbenchDiscoveryItem>> =
        flowOf(content.discoveries)

    override suspend fun refresh() {
        refreshCount++
        if (failRefresh) error("preview refresh failure")
    }
}

@Preview(widthDp = 1280, heightDp = 800)
@Composable
private fun WorkbenchHomeDesktopPreview() {
    WorkbenchPreviewHost(width = 1280.dp, height = 800.dp)
}

@Preview(widthDp = 390, heightDp = 844)
@Composable
private fun WorkbenchHomePhonePreview() {
    WorkbenchPreviewHost(width = 390.dp, height = 844.dp)
}

@Preview(widthDp = 1024, heightDp = 768)
@Composable
private fun WorkbenchHomeTabletPreview() {
    WorkbenchPreviewHost(width = 1024.dp, height = 768.dp)
}

@Preview(widthDp = 1728, heightDp = 1080)
@Composable
private fun WorkbenchStudioPreview() {
    WorkbenchPreviewHost(width = 1728.dp, height = 1080.dp)
}
