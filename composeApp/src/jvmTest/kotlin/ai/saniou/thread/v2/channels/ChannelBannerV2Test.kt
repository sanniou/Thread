package ai.saniou.thread.v2.channels

import ai.saniou.thread.v2.V2TestTheme
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * D1: the pin/sort write failure must be *visible*, not merely stored in state.
 *
 * These assert the rendered copy, because the defect this fixes was a message that never
 * reached a surface. The precedence case matters too: the failure arrives while a topic
 * reload is clearing `bannerMessage`, and the stored-state message must win.
 */
@OptIn(ExperimentalTestApi::class)
class ChannelBannerV2Test {

    @Test
    fun aFailedPreferenceWriteIsRenderedAndDismissable() = runComposeUiTest {
        val events = mutableListOf<ChannelEventV2>()
        setContent {
            V2TestTheme(width = 900.dp, height = 600.dp) {
                ChannelBannerV2(
                    state = ChannelStateV2(preferencesError = "置顶未保存：当前宿主没有设置存储"),
                    onEvent = { events += it },
                )
            }
        }

        onNodeWithText("置顶未保存：当前宿主没有设置存储", substring = true).assertExists()
        onNodeWithTag("channel-banner-dismiss").performClick()
        assertEquals(listOf<ChannelEventV2>(ChannelForumEventV2.DismissPreferencesError), events.toList())
    }

    /** The stored-state message outranks a read banner that the same reload clears. */
    @Test
    fun aPreferenceFailureOutranksAReadBanner() = runComposeUiTest {
        setContent {
            V2TestTheme(width = 900.dp, height = 600.dp) {
                ChannelBannerV2(
                    state = ChannelStateV2(
                        bannerMessage = "分页已过期，正在从第一页重新加载",
                        preferencesError = "排序未保存：磁盘只读",
                    ),
                    onEvent = {},
                )
            }
        }

        onNodeWithText("排序未保存：磁盘只读", substring = true).assertExists()
        onNodeWithText("分页已过期", substring = true).assertDoesNotExist()
    }

    @Test
    fun aPlainReadBannerStillDismissesThroughThePageEvent() = runComposeUiTest {
        val events = mutableListOf<ChannelEventV2>()
        setContent {
            V2TestTheme(width = 900.dp, height = 600.dp) {
                ChannelBannerV2(
                    state = ChannelStateV2(bannerMessage = "该板块暂时无法置顶"),
                    onEvent = { events += it },
                )
            }
        }

        onNodeWithText("该板块暂时无法置顶").assertExists()
        onNodeWithTag("channel-banner-dismiss").performClick()
        assertEquals(listOf<ChannelEventV2>(ChannelEventV2.DismissBanner), events.toList())
    }
}
