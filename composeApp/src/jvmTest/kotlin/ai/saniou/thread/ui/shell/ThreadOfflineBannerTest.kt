package ai.saniou.thread.ui.shell

import ai.saniou.coreui.design.tokens.ThreadTheme
import ai.saniou.coreui.design.tokens.ThreadThemeMode
import ai.saniou.thread.domain.model.connectivity.ConnectivityState
import ai.saniou.thread.domain.model.connectivity.ConnectivityStatus
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class ThreadOfflineBannerTest {

    @Test
    fun bannerNamesTheOfflineStateAndRetryCallsTheRealProbe() = runDesktopComposeUiTest(width = 900, height = 300) {
        var retries = 0
        setContent {
            ThreadTheme(mode = ThreadThemeMode.Paper, reducedMotion = true) {
                ThreadOfflineBanner(onRetry = { retries += 1 })
            }
        }
        waitForIdle()

        onNodeWithText("当前离线：已缓存内容仍可阅读，网络操作会明确提示").assertExists()
        onNodeWithTag(ThreadOfflineBannerTestTags.Banner).assertExists()
        onNodeWithTag(ThreadOfflineBannerTestTags.Retry).performClick()
        waitForIdle()

        assertEquals(1, retries)
    }
}
