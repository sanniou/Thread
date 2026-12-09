package ai.saniou.thread.feature

import ai.saniou.coreui.components.theme.LocalThreadWindowGeometry
import ai.saniou.coreui.components.theme.ThreadDensity
import ai.saniou.coreui.components.theme.ThreadSource
import ai.saniou.coreui.components.theme.ThreadThemeMode
import ai.saniou.coreui.components.theme.ThreadTheme
import ai.saniou.coreui.components.theme.ThreadWindowGeometry
import ai.saniou.thread.feature.home.WorkbenchActivityItem
import ai.saniou.thread.feature.home.WorkbenchContinueItem
import ai.saniou.thread.feature.home.WorkbenchDiscoveryItem
import ai.saniou.thread.feature.home.WorkbenchHomeContent
import ai.saniou.thread.feature.home.WorkbenchHomeUiState
import ai.saniou.thread.feature.home.WorkbenchUnreadSourceItem
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider

/**
 * Deterministic Compose host for page tests: geometry is installed above the
 * theme (as [ai.saniou.thread.feature.shell.WorkbenchShell] does), reduced motion is on
 * so skeletons/spinners never schedule frames, and the palette is fixed.
 */
@Composable
fun WorkbenchTestTheme(
    window: ThreadWindowGeometry = ThreadWindowGeometry.Default,
    content: @Composable () -> Unit,
) {
    CompositionLocalProvider(LocalThreadWindowGeometry provides window) {
        ThreadTheme(
            mode = ThreadThemeMode.Paper,
            density = ThreadDensity.Comfortable,
            reducedMotion = true,
            content = content,
        )
    }
}

/** Small, ordered Home fixture: 2 continue rows, 2 source rows, 2 activity rows, 2 discoveries. */
fun testHomeState(): WorkbenchHomeUiState = WorkbenchHomeUiState(
    loading = false,
    content = WorkbenchHomeContent(
        continueReading = listOf(
            WorkbenchContinueItem(
                id = "c1",
                title = "继续阅读：第一篇",
                sourceId = "tieba",
                sourceName = "贴吧",
                source = ThreadSource.Tieba,
                progress = 0.5f,
                meta = "贴吧 · 3 小时前",
            ),
            WorkbenchContinueItem(
                id = "c2",
                title = "继续阅读：第二篇",
                sourceId = "feed",
                sourceName = "订阅",
                source = ThreadSource.Feed,
                progress = 0.25f,
                meta = "订阅 · 昨天",
            ),
        ),
        unreadSources = listOf(
            WorkbenchUnreadSourceItem("tieba", "贴吧", ThreadSource.Tieba, 12),
            WorkbenchUnreadSourceItem("nmb", "A岛", ThreadSource.Nmbxd, 3),
        ),
        activity = listOf(
            WorkbenchActivityItem("a1", "动态一", "贴吧 · 12 分钟前", ThreadSource.Tieba, unread = true),
            WorkbenchActivityItem("a2", "动态二", "A岛 · 1 小时前", ThreadSource.Nmbxd),
        ),
        discoveries = listOf(
            WorkbenchDiscoveryItem("tieba", "贴吧", "18 个板块", ThreadSource.Tieba, count = 18),
            WorkbenchDiscoveryItem("nmb", "A岛", "9 个版块", ThreadSource.Nmbxd, count = 9),
        ),
    ),
)

fun testEmptyHomeState(): WorkbenchHomeUiState = WorkbenchHomeUiState(loading = false)

fun testLoadingHomeState(): WorkbenchHomeUiState = WorkbenchHomeUiState(loading = true)
