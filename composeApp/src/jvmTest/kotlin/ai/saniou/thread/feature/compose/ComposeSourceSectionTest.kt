package ai.saniou.thread.feature.compose

import ai.saniou.thread.feature.TestTheme
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The source row is a control, not decoration: with one source the chip still emits a
 * real `SelectSource` (the reducer is idempotent), and with several the segmented tabs
 * emit the tapped id. A dead hit target is a defect even when the choice is forced.
 */
@OptIn(ExperimentalTestApi::class)
class ComposeSourceSectionTest {

    private val single = testComposeSources.filter { it.id == "tieba" }

    @Test
    fun aSingleSourceChipStillEmitsSelectSource() = runComposeUiTest {
        val events = mutableListOf<ComposeEvent>()
        val state = composeReadyWith(single, sourceId = "tieba", channelId = "1")
        setContent {
            TestTheme(width = 900.dp, height = 600.dp) {
                SourceSection(state = state, onEvent = { events += it })
            }
        }
        waitForIdle()

        onNodeWithText("贴吧").performClick()
        waitForIdle()

        assertEquals(listOf<ComposeEvent>(ComposeEvent.SelectSource("tieba")), events)
        // Re-selecting the current source must not restart the channel load.
        val after = ComposeReducer.reduce(state, events.single())
        assertTrue(after.effects.isEmpty(), "re-selecting the current source re-loaded channels")
        assertEquals(state.channelsPhase, after.state.channelsPhase)
    }

    @Test
    fun tappingAnotherSourceEmitsItsIdAndReloadsChannels() = runComposeUiTest {
        val events = mutableListOf<ComposeEvent>()
        val state = composeReadyWith(testComposeSources, sourceId = "tieba", channelId = "1")
        setContent {
            TestTheme(width = 900.dp, height = 600.dp) {
                SourceSection(state = state, onEvent = { events += it })
            }
        }
        waitForIdle()

        onNodeWithText("Linux.do").performClick()
        waitForIdle()

        assertEquals(listOf<ComposeEvent>(ComposeEvent.SelectSource("discourse")), events)
        val after = ComposeReducer.reduce(state, events.single())
        assertEquals(ComposeChannelsPhase.Loading, after.state.channelsPhase)
        assertTrue(
            after.effects.filterIsInstance<ComposeEffect.LoadChannels>().isNotEmpty(),
            "switching source must ask the new source for its channels",
        )
    }
}
