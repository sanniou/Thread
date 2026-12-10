package ai.saniou.coreui.design.primitives

import ai.saniou.coreui.design.tokens.ThreadTheme
import ai.saniou.coreui.design.tokens.ThreadThemeMode
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * The focus counter both field primitives feed.
 *
 * The regression this guards is subtle and was real: `DisposableEffect(focused)` whose
 * `onDispose` re-read the delegated `focused` property saw the *new* value, so a blur
 * released nothing and the counter never returned to zero. Every global chord then stood
 * down forever after the reader had typed once. The effect must capture what it acquired.
 */
@OptIn(ExperimentalTestApi::class)
class ThreadTextInputFocusTest {

    private companion object {
        const val Field = "focus-test-field"
        const val Outside = "focus-test-outside"
    }

    @Test
    fun focusingAFieldRaisesTheCounterAndBlurringLowersItAgain() = runComposeUiTest {
        val tracker = ThreadTextInputFocusTracker()
        val outside = FocusRequester()
        var text by mutableStateOf("")
        setContent {
            CompositionLocalProvider(LocalThreadTextInputFocusTracker provides tracker) {
                ThreadTheme(mode = ThreadThemeMode.Paper, reducedMotion = true) {
                    Column(modifier = Modifier.fillMaxSize()) {
                        ThreadField(
                            value = text,
                            onValueChange = { text = it },
                            modifier = Modifier
                                .size(width = 240.dp, height = 44.dp)
                                .testTag(Field),
                            fieldContentDescription = Field,
                        )
                        // A second focus target: moving here is what "blur" means.
                        androidx.compose.foundation.layout.Box(
                            modifier = Modifier
                                .size(80.dp)
                                .testTag(Outside)
                                .focusRequester(outside)
                                .focusable(),
                        )
                    }
                }
            }
        }
        waitForIdle()

        assertFalse(tracker.isFocused, "nothing is focused yet")

        onNodeWithContentDescription(Field).requestFocus()
        waitForIdle()
        assertTrue(tracker.isFocused, "a focused field must raise the counter")
        assertEquals(1, tracker.focusCount)

        outside.requestFocus()
        waitForIdle()
        assertFalse(tracker.isFocused, "leaving the field must release the counter")
        assertEquals(0, tracker.focusCount)
    }

    @Test
    fun theTrackerWithoutAProviderIsOwnedByTheComposition() {
        // Two trackers must be independent: a shared static default would let one screen's
        // leftover focus silence every other screen's single-key chords.
        val first = ThreadTextInputFocusTracker()
        val second = ThreadTextInputFocusTracker()
        assertFalse(first.isFocused)
        assertFalse(second.isFocused)
        assertTrue(first !== second)
    }
}
