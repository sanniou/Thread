package ai.saniou.thread.feature.desktop

import ai.saniou.thread.feature.TestTheme
import ai.saniou.thread.feature.WorkbenchPreviewHost
import ai.saniou.thread.feature.preview.previewThreadState
import ai.saniou.thread.feature.thread.ThreadPage
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * Hover must change something the reader can see, not just record a flag:
 * rail items take `surfaceSunken`, and the reaction "+" opens its palette after
 * the reference's 300ms dwell (CFluxDo `post_action_bar.dart:220-243`).
 */
@OptIn(ExperimentalTestApi::class)
class DesktopHoverTest {

    @Test
    fun hoverPaintsTheRailItem() = runDesktopComposeUiTest(width = 1280, height = 800) {
        setContent { WorkbenchPreviewHost(width = 1280.dp, height = 800.dp) }
        waitForIdle()

        // Feed is not the selected destination, so only hover can change its fill.
        val item = onNodeWithTag("rail-item-feed")
        val before = item.captureToImage().toPixelMap()
        item.performMouseInput { moveTo(center) }
        waitForIdle()
        val after = item.captureToImage().toPixelMap()

        var changed = 0
        for (x in 0 until minOf(before.width, after.width)) {
            for (y in 0 until minOf(before.height, after.height)) {
                if (before[x, y] != after[x, y]) changed += 1
            }
        }
        assertTrue(changed > 0, "hovering a rail item must repaint it")
    }

    @Test
    fun hoveringTheReactionButtonOpensThePaletteAfterTheDwell() =
        runComposeUiTest {
            val state = previewThreadState().copy(
                availableReactions = listOf("heart", "+1"),
            )
            val post = state.posts.first()
            setContent {
                TestTheme(width = 1280.dp, height = 800.dp) {
                    ThreadPage(state = state, onEvent = {})
                }
            }
            mainClock.advanceTimeBy(1_000)

            val palette = onNodeWithTag("reaction-palette-${post.id}")
            // The OP is taller than the viewport; the reaction bar sits below the fold.
            palette.performScrollTo()
            waitForIdle()
            mainClock.autoAdvance = false
            palette.performMouseInput { moveTo(Offset(1f, 1f)) }
            mainClock.advanceTimeByFrame()
            palette.performMouseInput { moveTo(center) }
            mainClock.advanceTimeByFrame()
            mainClock.advanceTimeBy(350)
            mainClock.advanceTimeByFrame()

            onAllNodesWithText("喜欢", substring = true).assertCountEquals(1)
            // The post already has a "赞" chip, so match the palette row's glyph form.
            onAllNodesWithText("👍  赞", substring = true).assertCountEquals(1)
        }
}
