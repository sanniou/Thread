package ai.saniou.thread.v2.reader

import ai.saniou.thread.v2.V2TestTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * JVM render proof for the JSON/HTML selector editor: rows are real inputs, the
 * submitted map matches what the user typed, and an edit keeps every untouched
 * pair.
 */
@OptIn(ExperimentalTestApi::class)
class ReaderSelectorEditorV2SmokeTest {

    private class Holder(initial: ReaderStateV2) {
        var state by mutableStateOf(initial)

        fun dispatch(event: ReaderEventV2) {
            state = ReaderReducerV2.reduce(state, event).state
        }
    }

    @Composable
    private fun Host(
        holder: Holder,
        width: Dp = 1280.dp,
        height: Dp = 800.dp,
    ) {
        V2TestTheme(width = width, height = height) {
            ReaderPageV2(state = holder.state, onEvent = holder::dispatch, onBack = {})
        }
    }

    private fun emptyReader(): ReaderStateV2 = ReaderStateV2(
        sourcesLoaded = true,
        phase = ReaderPhaseV2.Ready,
    )

    @Test
    fun jsonSourceCanBeCreatedFromSelectorRows() = runComposeUiTest {
        val holder = Holder(emptyReader())
        setContent { Host(holder) }
        waitForIdle()

        onNodeWithText("添加订阅源").performClick()
        waitForIdle()
        onNodeWithText("JSON").performClick()
        waitForIdle()

        onNodeWithText("选择器（JSON）").assertExists()
        onNodeWithText("添加选择器").assertExists()

        onNodeWithContentDescription("订阅源名称").performTextInput("JSON 源")
        onNodeWithContentDescription("订阅地址").performTextInput("https://json.example/feed")
        onNodeWithText("添加选择器").performClick()
        waitForIdle()
        onNodeWithContentDescription("第 1 行选择器键").performTextInput("itemsPath")
        onNodeWithContentDescription("第 1 行选择器值").performTextInput("$.items")
        waitForIdle()

        onNodeWithText("添加").performClick()
        waitForIdle()

        val dialog = assertNotNull(holder.state.sourceDialog)
        assertTrue(dialog.saving)
        assertEquals(ReaderFeedTypeV2.Json, dialog.type)
        assertEquals(mapOf("itemsPath" to "$.items"), dialog.selectorConfig)
    }

    @Test
    fun htmlTypeShowsTheCssSelectorHints() = runComposeUiTest {
        val holder = Holder(emptyReader())
        setContent { Host(holder) }
        waitForIdle()

        onNodeWithText("添加订阅源").performClick()
        waitForIdle()
        onNodeWithText("HTML").performClick()
        waitForIdle()

        onNodeWithText("选择器（HTML）").assertExists()
        onNodeWithText("常用键：container、item、title、link、content").assertExists()
    }

    @Test
    fun rssSourceHidesTheSelectorEditor() = runComposeUiTest {
        val holder = Holder(emptyReader())
        setContent { Host(holder) }
        waitForIdle()

        onNodeWithText("添加订阅源").performClick()
        waitForIdle()

        onNodeWithText("添加选择器").assertDoesNotExist()
    }

    @Test
    fun anIncompleteRowIsRejectedInsideTheSheet() = runComposeUiTest {
        val holder = Holder(emptyReader())
        setContent { Host(holder) }
        waitForIdle()

        onNodeWithText("添加订阅源").performClick()
        waitForIdle()
        onNodeWithText("JSON").performClick()
        waitForIdle()
        onNodeWithContentDescription("订阅源名称").performTextInput("JSON 源")
        onNodeWithContentDescription("订阅地址").performTextInput("https://json.example/feed")
        onNodeWithText("添加选择器").performClick()
        waitForIdle()
        onNodeWithContentDescription("第 1 行选择器键").performTextInput("itemsPath")
        waitForIdle()

        onNodeWithText("添加").performClick()
        waitForIdle()

        onNodeWithText("第 1 行选择器需要同时填写键和值").assertExists()
        val dialog = assertNotNull(holder.state.sourceDialog)
        assertEquals("第 1 行选择器需要同时填写键和值", dialog.error)
        assertFalse(dialog.saving)
    }

    @Test
    fun editingAnHtmlSourceKeepsUntouchedRowsAndSubmitsTheEdit() = runComposeUiTest {
        val htmlSource = readerSource(
            id = "src-html",
            name = "HTML 源",
            type = ReaderFeedTypeV2.Html,
            selectorConfig = mapOf("item" to ".card", "title" to "h2"),
        )
        val loaded = ReaderReducerV2.reduce(
            ReaderStateV2(
                sources = listOf(htmlSource),
                sourcesLoaded = true,
                phase = ReaderPhaseV2.Ready,
            ),
            ReaderEventV2.ShowEditSource("src-html"),
        ).state
        val holder = Holder(loaded)
        setContent { Host(holder) }
        waitForIdle()

        onNodeWithText("编辑订阅源").assertExists()
        onNodeWithText("item").assertExists()
        onNodeWithText(".card").assertExists()

        onNodeWithContentDescription("第 1 行选择器值").performTextReplacement(".card-2")
        waitForIdle()
        onNodeWithText("保存").performClick()
        waitForIdle()

        val dialog = assertNotNull(holder.state.sourceDialog)
        assertEquals(
            mapOf("item" to ".card-2", "title" to "h2"),
            dialog.selectorConfig,
        )
        assertTrue(dialog.saving)
    }
}