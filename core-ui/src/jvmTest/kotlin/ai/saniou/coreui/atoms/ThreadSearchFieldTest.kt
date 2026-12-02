package ai.saniou.coreui.atoms

import ai.saniou.coreui.ThreadTestTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.text.input.ImeAction
import kotlin.test.Test
import kotlin.test.assertEquals
import org.jetbrains.compose.resources.stringResource
import thread.core_ui.generated.resources.Res
import thread.core_ui.generated.resources.s_84fcd70d42

@OptIn(ExperimentalTestApi::class)
class ThreadSearchFieldTest {

    @Test
    fun placeholderRendersForEmptyQuery() = runComposeUiTest {
        setContent {
            ThreadTestTheme {
                ThreadSearchField(value = "", onValueChange = {}, placeholder = "Search topics")
            }
        }

        onNodeWithText("Search topics").assertIsDisplayed()
    }

    @Test
    fun clearAffordanceAppearsOnlyWhenQueryIsNotEmpty() = runComposeUiTest {
        var cleared = 0
        var clearLabel = ""
        setContent {
            ThreadTestTheme {
                clearLabel = stringResource(Res.string.s_84fcd70d42)
                ThreadSearchField(
                    value = "threads",
                    onValueChange = {
                        cleared++
                        assertEquals("", it)
                    },
                )
            }
        }
        waitForIdle()

        onNodeWithContentDescription(clearLabel)
            .assertIsDisplayed()
            .performClick()

        assertEquals(1, cleared)
    }

    @Test
    fun emptyQueryHidesClearAffordance() = runComposeUiTest {
        var clearLabel = ""
        setContent {
            ThreadTestTheme {
                clearLabel = stringResource(Res.string.s_84fcd70d42)
                ThreadSearchField(value = "", onValueChange = {})
            }
        }
        waitForIdle()

        onNodeWithContentDescription(clearLabel).assertDoesNotExist()
    }

    @Test
    fun typingForwardsEachCommittedQuery() = runComposeUiTest {
        val seen = mutableListOf<String>()
        setContent {
            ThreadTestTheme {
                ThreadSearchField(
                    value = "",
                    onValueChange = { seen.add(it) },
                    placeholder = "Search",
                )
            }
        }

        onNodeWithText("Search").assertIsDisplayed()
        onNodeWithText("Search").performTextInput("abc")

        assertEquals(listOf("abc"), seen)
    }

    // ---- IME wiring ------------------------------------------------------------------
    // `onSearch` is only reachable when the field advertises ImeAction.Search; with the
    // default (ImeAction.Default) the IME never dispatches onSearch and the callback is dead.

    @Test
    fun imeActionIsSearch() = runComposeUiTest {
        setContent {
            ThreadTestTheme {
                ThreadSearchField(value = "threads", onValueChange = {}, onSearch = {})
            }
        }
        waitForIdle()

        val field = onAllNodes(hasSetTextAction())[0].fetchSemanticsNode()
        assertEquals(ImeAction.Search, field.config[SemanticsProperties.ImeAction])
    }

    @Test
    fun imeSearchActionDispatchesOnSearch() = runComposeUiTest {
        var searches = 0
        setContent {
            ThreadTestTheme {
                ThreadSearchField(
                    value = "compose",
                    onValueChange = {},
                    onSearch = { searches++ },
                )
            }
        }
        waitForIdle()

        onAllNodes(hasSetTextAction())[0].performImeAction()
        waitForIdle()

        assertEquals(1, searches)
    }

    @Test
    fun imeSearchActionWithoutCallbackDoesNotThrow() = runComposeUiTest {
        setContent {
            ThreadTestTheme {
                ThreadSearchField(value = "compose", onValueChange = {})
            }
        }
        waitForIdle()

        onAllNodes(hasSetTextAction())[0].performImeAction()
        waitForIdle()
    }

    @Test
    fun imeSearchActionKeepsTheQueryAndClearStillResetsIt() = runComposeUiTest {
        var searches = 0
        var clearLabel = ""
        var latest = "compose"
        setContent {
            ThreadTestTheme {
                clearLabel = stringResource(Res.string.s_84fcd70d42)
                var value by remember { mutableStateOf("compose") }
                ThreadSearchField(
                    value = value,
                    onValueChange = {
                        latest = it
                        value = it
                    },
                    onSearch = { searches++ },
                )
            }
        }
        waitForIdle()

        onAllNodes(hasSetTextAction())[0].performImeAction()
        waitForIdle()

        // Searching submits; it must not mutate or clear the query.
        assertEquals(1, searches)
        assertEquals("compose", latest)
        onNodeWithText("compose").assertIsDisplayed()

        onNodeWithContentDescription(clearLabel).performClick()
        waitForIdle()

        assertEquals("", latest)
        onNodeWithContentDescription(clearLabel).assertDoesNotExist()
    }

    @Test
    fun disabledFieldNeverSearches() = runComposeUiTest {
        var searches = 0
        setContent {
            ThreadTestTheme {
                ThreadSearchField(
                    value = "compose",
                    onValueChange = {},
                    enabled = false,
                    onSearch = { searches++ },
                )
            }
        }
        waitForIdle()

        // A disabled field drops the SetText action, so no IME action can be performed on it.
        onAllNodes(hasSetTextAction()).assertCountEquals(0)
        assertEquals(0, searches)
    }

    @Test
    fun disabledFieldHidesTheClearAffordance() = runComposeUiTest {
        var clearLabel = ""
        setContent {
            ThreadTestTheme {
                clearLabel = stringResource(Res.string.s_84fcd70d42)
                ThreadSearchField(value = "threads", onValueChange = {}, enabled = false)
            }
        }
        waitForIdle()

        onNodeWithContentDescription(clearLabel).assertDoesNotExist()
    }
}
