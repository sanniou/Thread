package ai.saniou.thread.feature

import ai.saniou.coreui.v2.theme.LocalThreadWindowGeometry
import ai.saniou.coreui.v2.theme.ThreadDensityV2
import ai.saniou.coreui.v2.theme.ThreadSourceV2
import ai.saniou.coreui.v2.theme.ThreadThemeModeV2
import ai.saniou.coreui.v2.theme.ThreadThemeV2
import ai.saniou.coreui.v2.theme.ThreadWindowGeometryV2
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
    window: ThreadWindowGeometryV2 = ThreadWindowGeometryV2.Default,
    content: @Composable () -> Unit,
) {
    CompositionLocalProvider(LocalThreadWindowGeometry provides window) {
        ThreadThemeV2(
            mode = ThreadThemeModeV2.Paper,
            density = ThreadDensityV2.Comfortable,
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
                source = ThreadSourceV2.Tieba,
                progress = 0.5f,
                meta = "贴吧 · 3 小时前",
            ),
            WorkbenchContinueItem(
                id = "c2",
                title = "继续阅读：第二篇",
                sourceId = "feed",
                sourceName = "订阅",
                source = ThreadSourceV2.Feed,
                progress = 0.25f,
                meta = "订阅 · 昨天",
            ),
        ),
        unreadSources = listOf(
            WorkbenchUnreadSourceItem("tieba", "贴吧", ThreadSourceV2.Tieba, 12),
            WorkbenchUnreadSourceItem("nmb", "A岛", ThreadSourceV2.Nmbxd, 3),
        ),
        activity = listOf(
            WorkbenchActivityItem("a1", "动态一", "贴吧 · 12 分钟前", ThreadSourceV2.Tieba, unread = true),
            WorkbenchActivityItem("a2", "动态二", "A岛 · 1 小时前", ThreadSourceV2.Nmbxd),
        ),
        discoveries = listOf(
            WorkbenchDiscoveryItem("tieba", "贴吧", "18 个板块", ThreadSourceV2.Tieba, count = 18),
            WorkbenchDiscoveryItem("nmb", "A岛", "9 个版块", ThreadSourceV2.Nmbxd, count = 9),
        ),
    ),
)

fun testEmptyHomeState(): WorkbenchHomeUiState = WorkbenchHomeUiState(loading = false)

fun testLoadingHomeState(): WorkbenchHomeUiState = WorkbenchHomeUiState(loading = true)
