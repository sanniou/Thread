package ai.saniou.thread.ui.pages.home

import ai.saniou.coreui.design.primitives.LocalThreadRemoteImageLoad
import ai.saniou.coreui.design.primitives.ThreadImageFailedTestTag
import ai.saniou.coreui.design.primitives.ThreadImagePhase
import ai.saniou.coreui.design.primitives.ThreadImageRetryTestTag
import ai.saniou.coreui.design.primitives.ThreadRemoteImageLoad
import ai.saniou.coreui.design.tokens.ThreadTheme
import ai.saniou.coreui.design.tokens.ThreadThemeMode
import ai.saniou.thread.domain.model.forum.Image
import ai.saniou.thread.domain.model.history.HistoryItem
import ai.saniou.thread.domain.model.history.HistoryPost
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertTrue
import kotlin.time.Instant

/**
 * The 继续阅读 tile's two cover outcomes, driven through the documented
 * [LocalThreadRemoteImageLoad] seam rather than through the network.
 *
 * `ThreadHomeSections.kt:98-138` removes the image slot once the loader reports
 * [ThreadImagePhase.Failed], so a cover that cannot be painted becomes a title-only row —
 * never a 4:3 `surfaceSunken` box with nothing in it, and never the generic broken-image
 * body with a 重试 that a grid cell cannot use. The control case pins [ThreadImagePhase.Loading]
 * to prove the geometry assertion can tell the two apart: while the request is in flight the
 * 4:3 box really is there.
 *
 * The cover URLs are loopback ports nothing listens on: the composed `AsyncImage` fails
 * instantly instead of reaching the internet, and the probe — not the loader's own painter
 * state — is what the tile reads.
 */
@OptIn(ExperimentalTestApi::class)
class ContinueTileFailedCoverTest {

    /** Four stored posts whose covers cannot be fetched; the grid's own 4-up row. */
    private fun uncoveredItems(): List<HistoryItem> = (1..4).map { index ->
        HistoryPost(
            post = parityTopic("p$index", "有封面的帖子 $index").copy(
                images = listOf(
                    Image(
                        originalUrl = "http://127.0.0.1:1/missing-$index.png",
                        thumbnailUrl = "http://127.0.0.1:1/missing-$index.png",
                    ),
                ),
            ),
            accessTime = Instant.fromEpochMilliseconds(1_700_000_000_000),
        )
    }

    private fun gridWith(phase: ThreadImagePhase, block: ComposeUiTest.() -> Unit) =
        runDesktopComposeUiTest(width = 960, height = 640) {
            setContent {
                ThreadTheme(mode = ThreadThemeMode.Paper, reducedMotion = true) {
                    CompositionLocalProvider(
                        LocalThreadRemoteImageLoad provides { _ -> ThreadRemoteImageLoad(phase) {} },
                    ) {
                        Box(Modifier.fillMaxSize().padding(24.dp)) {
                            ContinueReadingGrid(items = uncoveredItems(), onOpen = {})
                        }
                    }
                }
            }
            waitForIdle()
            block()
        }

    @Test
    fun aFailedCoverBecomesATitleOnlyTileWithNoFourByThreeBox() = gridWith(ThreadImagePhase.Failed) {
        // Every row still gets its tile: the failure removes the picture, not the record.
        (1..4).forEach { index ->
            onNodeWithText("有封面的帖子 $index").assertExists()
        }
        // No empty cover box, and no generic broken-image body (its 重试 is not usable here).
        onAllNodesWithTag(ThreadImageFailedTestTag, useUnmergedTree = true).assertCountEquals(0)
        onAllNodesWithTag(ThreadImageRetryTestTag, useUnmergedTree = true).assertCountEquals(0)

        // The clickable tile merges its title/meta into one semantics node, so its bounds are
        // the tile's. A 4:3 cover alone is 0.75× the tile width; the title-only row is shorter
        // than half of it, which no 4:3 box can be.
        val bounds = onNodeWithText("有封面的帖子 1").getBoundsInRoot()
        val width = bounds.right.value - bounds.left.value
        val height = bounds.bottom.value - bounds.top.value
        assertTrue(width > 0f && height > 0f, "the tile must be laid out, was $width×$height")
        println("failed-cover tile: ${width}dp × ${height}dp (height/width = ${height / width})")
        assertTrue(
            height < width * 0.5f,
            "a failed cover must leave a title-only tile, but it measured ${height}dp tall " +
                "for ${width}dp wide — a 4:3 empty box is 0.75× the width",
        )
    }

    @Test
    fun aLoadingCoverKeepsItsFourByThreeBox() = gridWith(ThreadImagePhase.Loading) {
        val bounds = onNodeWithText("有封面的帖子 1").getBoundsInRoot()
        val width = bounds.right.value - bounds.left.value
        val height = bounds.bottom.value - bounds.top.value
        println("loading-cover tile: ${width}dp × ${height}dp (height/width = ${height / width})")
        assertTrue(
            height > width * 0.75f,
            "while the request is in flight the tile still holds its 4:3 cover, but it " +
                "measured ${height}dp tall for ${width}dp wide",
        )
    }
}
