package ai.saniou.coreui.v2.primitives

import ai.saniou.coreui.v2.ThreadV2TestTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.test.v2.runSkikoComposeUiTest
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Hold-to-peek: press and hold an inline image to see the original full-screen,
 * release to spring back, tap to keep the old behaviour (open the viewer).
 *
 * The press is driven with the test clock because the gesture's long-press budget is
 * a coroutine timeout, not a frame; `performTouchInput { down() }` keeps the pointer
 * down across the advance, which is exactly the state a reader holds with the mouse.
 */
@OptIn(ExperimentalTestApi::class)
class ThreadImagePeekV2Test {

    private val item = ThreadMediaItemV2(
        url = "https://invalid.invalid/full/peek.png",
        thumbnailUrl = "https://invalid.invalid/thumb/peek.png",
        description = "Peek me",
    )

    @Test
    fun holdingShowsTheOriginalAndReleasingHidesIt() {
        runSkikoComposeUiTest(size = Size(800f, 600f)) {
            setContent {
                ThreadV2TestTheme {
                    Box(Modifier.requiredSize(800.dp, 600.dp)) {
                        ThreadImageThumbV2(
                            item = item,
                            onClick = {},
                            modifier = Modifier.requiredSize(240.dp),
                        )
                    }
                }
            }
            waitForIdle()

            mainClock.autoAdvance = false
            onNodeWithContentDescription("Peek me").performTouchInput { down(center) }
            mainClock.advanceTimeBy(900)

            onNodeWithTag(ThreadImagePeekTestTagV2).assertIsDisplayed()
            onNodeWithTag(ThreadImagePeekHintTestTagV2).assertIsDisplayed()
            // The peek is the full-screen surface, not the 240dp cell.
            val peekSize = onNodeWithTag(ThreadImagePeekTestTagV2)
                .fetchSemanticsNode().size
            assertTrue(
                peekSize.width >= 700 && peekSize.height >= 500,
                "peek overlay must cover the reading surface, was ${peekSize.width}x${peekSize.height}",
            )

            onNodeWithContentDescription("Peek me").performTouchInput { up() }
            mainClock.autoAdvance = true
            waitForIdle()

            onNodeWithTag(ThreadImagePeekTestTagV2).assertDoesNotExist()
        }
    }

    @Test
    fun aShortPressStillOpensTheViewer() {
        var opens = 0
        runSkikoComposeUiTest(size = Size(800f, 600f)) {
            setContent {
                ThreadV2TestTheme {
                    ThreadImageThumbV2(
                        item = item,
                        onClick = { opens++ },
                        modifier = Modifier.requiredSize(240.dp),
                    )
                }
            }
            waitForIdle()

            onNodeWithContentDescription("Peek me").performClick()
            waitForIdle()

            onNodeWithTag(ThreadImagePeekTestTagV2).assertDoesNotExist()
        }
        assertEquals(1, opens)
    }

    @Test
    fun peekShowsTheOriginalEvenWhenTheCellDrawsAThumbnail() {
        val requested = mutableListOf<String>()
        runSkikoComposeUiTest(size = Size(800f, 600f)) {
            setContent {
                ThreadV2TestTheme {
                    CompositionLocalProvider(
                        LocalThreadImageUrlTransformer provides { url ->
                            requested += url
                            url
                        },
                    ) {
                        ThreadImageThumbV2(
                            item = item,
                            onClick = {},
                            modifier = Modifier.requiredSize(240.dp),
                        )
                    }
                }
            }
            waitForIdle()
            // The cell itself draws the thumbnail under Smart policy.
            assertTrue(
                requested.contains("https://invalid.invalid/thumb/peek.png"),
                "the inline cell must draw the thumbnail first: $requested",
            )

            mainClock.autoAdvance = false
            onNodeWithContentDescription("Peek me").performTouchInput { down(center) }
            mainClock.advanceTimeBy(900)
            onNodeWithTag(ThreadImagePeekTestTagV2).assertIsDisplayed()
            mainClock.autoAdvance = true
            waitForIdle()
            // The reference always peeks the original (`previewable_image.dart:240`).
            assertTrue(
                requested.contains("https://invalid.invalid/full/peek.png"),
                "peek must request the original, requests were: $requested",
            )

            onNodeWithContentDescription("Peek me").performTouchInput { up() }
            waitForIdle()
            onNodeWithTag(ThreadImagePeekTestTagV2).assertDoesNotExist()
        }
    }

    @Test
    fun aKeyboardActivationStillOpensTheViewer() {
        var opens = 0
        runSkikoComposeUiTest(size = Size(800f, 600f)) {
            setContent {
                ThreadV2TestTheme {
                    ThreadImageThumbV2(
                        item = item,
                        onClick = { opens++ },
                        modifier = Modifier.requiredSize(240.dp),
                    )
                }
            }
            waitForIdle()

            // The custom press detector replaces `clickable`, so Enter must still work.
            onNodeWithContentDescription("Peek me").requestFocus()
            onNodeWithContentDescription("Peek me")
                .performKeyInput { pressKey(Key.Enter) }
            waitForIdle()
        }
        assertEquals(1, opens)
    }

    @Test
    fun anImagewithoutASourceNeverPeeks() {
        runSkikoComposeUiTest(size = Size(800f, 600f)) {
            setContent {
                ThreadV2TestTheme {
                    ThreadImageThumbV2(
                        item = ThreadMediaItemV2(url = ""),
                        onClick = {},
                        modifier = Modifier.requiredSize(240.dp),
                        contentDescription = "Empty",
                    )
                }
            }
            waitForIdle()

            mainClock.autoAdvance = false
            onNodeWithContentDescription("Empty").performTouchInput { down(center) }
            mainClock.advanceTimeBy(900)
            onNodeWithTag(ThreadImagePeekTestTagV2).assertDoesNotExist()
            onNodeWithContentDescription("Empty").performTouchInput { up() }
            mainClock.autoAdvance = true
            waitForIdle()
        }
    }
}
