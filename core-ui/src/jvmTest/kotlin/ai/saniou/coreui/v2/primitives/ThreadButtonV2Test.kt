package ai.saniou.coreui.v2.primitives

import ai.saniou.coreui.v2.ThreadV2TestTheme
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasProgressBarRangeInfo
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class ThreadButtonV2Test {

    @Test
    fun everyVariantIsClickableAndKeepsA44dpTarget() = runComposeUiTest {
        var clicks = 0
        setContent {
            ThreadV2TestTheme {
                Column {
                    ThreadButtonVariant.entries.forEach { variant ->
                        ThreadButton(
                            onClick = { clicks++ },
                            text = "button-${variant.name}",
                            variant = variant,
                        )
                    }
                }
            }
        }

        ThreadButtonVariant.entries.forEach { variant ->
            onNodeWithText("button-${variant.name}")
                .assertHeightIsAtLeast(44.dp)
                .assertIsEnabled()
                .performClick()
        }

        assertEquals(ThreadButtonVariant.entries.size, clicks)
    }

    @Test
    fun disabledButtonDoesNotInvokeOnClick() = runComposeUiTest {
        var clicks = 0
        setContent {
            ThreadV2TestTheme {
                ThreadButton(onClick = { clicks++ }, text = "Save", enabled = false)
            }
        }

        onNodeWithText("Save")
            .assertIsNotEnabled()
            .performClick()

        assertEquals(0, clicks)
    }

    @Test
    fun loadingKeepsTheLabelDisablesClicksAndExposesProgress() = runComposeUiTest {
        var clicks = 0
        setContent {
            ThreadV2TestTheme {
                ThreadButton(onClick = { clicks++ }, text = "Save", loading = true)
            }
        }

        val button = onNodeWithText("Save")
        button.assertIsNotEnabled()
        button.assert(hasProgressBarRangeInfo(ProgressBarRangeInfo.Indeterminate))
        button.performClick()

        assertEquals(0, clicks)
    }

    @Test
    fun buttonCanTakeKeyboardFocus() = runComposeUiTest {
        setContent {
            ThreadV2TestTheme {
                ThreadButton(onClick = {}, text = "Focusable")
            }
        }

        onNodeWithText("Focusable")
            .requestFocus()
            .assertIsFocused()
    }

    @Test
    fun iconButtonRequiresContentDescriptionAndKeepsTarget() = runComposeUiTest {
        var clicks = 0
        setContent {
            ThreadV2TestTheme {
                ThreadIconButton(
                    contentDescription = "Bookmark",
                    onClick = { clicks++ },
                    icon = {
                        Box(
                            Modifier
                                .size(20.dp)
                                .background(Color.Black),
                        )
                    },
                )
            }
        }

        onNodeWithContentDescription("Bookmark")
            .assertHeightIsAtLeast(44.dp)
            .performClick()

        assertEquals(1, clicks)
    }

    @Test
    fun loadingIconButtonIsDisabledAndShowsProgress() = runComposeUiTest {
        setContent {
            ThreadV2TestTheme {
                ThreadIconButton(
                    contentDescription = "Refresh",
                    onClick = {},
                    loading = true,
                    icon = { Box(Modifier.size(20.dp)) },
                )
            }
        }

        onNodeWithContentDescription("Refresh")
            .assertIsNotEnabled()
            .assert(hasProgressBarRangeInfo(ProgressBarRangeInfo.Indeterminate))
    }

    @Test
    fun selectedIconButtonExposesSelection() = runComposeUiTest {
        var selected by mutableStateOf(true)
        setContent {
            ThreadV2TestTheme {
                ThreadIconButton(
                    contentDescription = "Pin",
                    onClick = { selected = !selected },
                    selected = selected,
                    icon = { Box(Modifier.size(20.dp)) },
                )
            }
        }

        onNodeWithContentDescription("Pin").performClick()
        assertEquals(false, selected)
    }
}
