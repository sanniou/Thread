package ai.saniou.thread.v2.compose

import ai.saniou.thread.v2.V2TestTheme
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
class ComposeSourceSectionV2Test {

    private val single = testComposeSources.filter { it.id == "tieba" }

    @Test
    fun aSingleSourceChipStillEmitsSelectSource() = runComposeUiTest {
        val events = mutableListOf<ComposeEventV2>()
        val state = composeReadyWith(single, sourceId = "tieba", channelId = "1")
        setContent {
            V2TestTheme(width = 900.dp, height = 600.dp) {
                SourceSectionV2(state = state, onEvent = { events += it })
            }
        }
        waitForIdle()

        onNodeWithText("贴吧").performClick()
        waitForIdle()

        assertEquals(listOf<ComposeEventV2>(ComposeEventV2.SelectSource("tieba")), events)
        // Re-selecting the current source must not restart the channel load.
        val after = ComposeReducerV2.reduce(state, events.single())
        assertTrue(after.effects.isEmpty(), "re-selecting the current source re-loaded channels")
        assertEquals(state.channelsPhase, after.state.channelsPhase)
    }

    @Test
    fun tappingAnotherSourceEmitsItsIdAndReloadsChannels() = runComposeUiTest {
        val events = mutableListOf<ComposeEventV2>()
        val state = composeReadyWith(testComposeSources, sourceId = "tieba", channelId = "1")
        setContent {
            V2TestTheme(width = 900.dp, height = 600.dp) {
                SourceSectionV2(state = state, onEvent = { events += it })
            }
        }
        waitForIdle()

        onNodeWithText("Linux.do").performClick()
        waitForIdle()

        assertEquals(listOf<ComposeEventV2>(ComposeEventV2.SelectSource("discourse")), events)
        val after = ComposeReducerV2.reduce(state, events.single())
        assertEquals(ComposeChannelsPhaseV2.Loading, after.state.channelsPhase)
        assertTrue(
            after.effects.filterIsInstance<ComposeEffectV2.LoadChannels>().isNotEmpty(),
            "switching source must ask the new source for its channels",
        )
    }
}
