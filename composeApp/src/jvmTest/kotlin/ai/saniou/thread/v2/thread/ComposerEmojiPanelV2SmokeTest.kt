package ai.saniou.thread.v2.thread

import ai.saniou.coreui.v2.content.ThreadEmoticonDataV2
import ai.saniou.thread.domain.model.SourceCapabilities
import ai.saniou.thread.domain.paging.JumpAccuracy
import ai.saniou.thread.domain.paging.JumpCapability
import ai.saniou.thread.domain.paging.JumpTarget
import ai.saniou.thread.v2.V2TestTheme
import ai.saniou.thread.v2.dialect.threadDialectV2
import ai.saniou.thread.v2.preview.PreviewTiebaCapabilities
import ai.saniou.thread.v2.preview.previewHeader
import ai.saniou.thread.v2.preview.previewPosts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * C40 EmojiPicker and the 编辑 entry, at the composition level.
 *
 * The reducer tests prove the transitions; these prove the two dead ends are actually
 * reachable from the screen: 表情 opens a panel whose kaomoji tap lands in the draft, and a
 * source without `supportsPostEditing` never shows 编辑.
 */
@OptIn(ExperimentalTestApi::class)
class ComposerEmojiPanelV2SmokeTest {

    /**
     * The toolbar (and therefore the 表情 button) only exists while the dock is expanded, so
     * the harness starts with an open composer rather than relying on a tap.
     */
    private class Harness(
        capabilities: SourceCapabilities = PreviewTiebaCapabilities,
        posts: List<ThreadPostV2> = previewPosts(),
    ) {
        var state by mutableStateOf(
            ThreadStateV2(
                header = previewHeader(capabilities),
                dialect = threadDialectV2(capabilities),
                posts = posts,
                phase = ThreadPhaseV2.Ready,
                pageIndex = 1,
                totalPages = 1,
                jumpCapability = JumpCapability(
                    JumpTarget.POST_NUMBER,
                    JumpAccuracy.NEAREST_PAGE,
                ),
                composer = ComposerStateV2(expanded = true),
            ),
        )
        val onEvent: (ThreadEventV2) -> Unit = { event ->
            state = ThreadReducerV2.reduce(state, event).state
        }
    }

    @Composable
    private fun Dock(harness: Harness) {
        V2TestTheme(width = 720.dp, height = 900.dp) {
            ComposerDockV2(state = harness.state, onEvent = harness.onEvent)
        }
    }

    @Test
    fun theEmojiButtonOpensAPanelAndAKaomojiTapAppendsToTheDraft() = runComposeUiTest {
        val harness = Harness()
        setContent { Dock(harness) }
        waitForIdle()

        // Nothing is inserted while the panel is closed.
        assertEquals("", harness.state.composer.text)

        onNodeWithContentDescription("表情").performClick()
        waitForIdle()
        assertTrue(harness.state.composer.emojiOpen, "表情 must open the picker")

        val kaomoji = ThreadEmoticonDataV2.kaomoji.first()
        onNodeWithContentDescription("插入颜文字 $kaomoji").performClick()
        waitForIdle()

        assertEquals(kaomoji, harness.state.composer.text)
        // The insertion is an ordinary draft change, so the store's save path sees it.
        assertEquals(DraftStatusV2.Saving, harness.state.composer.draftStatus)

        // A second tap appends rather than replacing: `ThreadTextField` has no caret API.
        onNodeWithContentDescription("插入颜文字 $kaomoji").performClick()
        waitForIdle()
        assertEquals(kaomoji + kaomoji, harness.state.composer.text)

        onNodeWithContentDescription("收起表情").performClick()
        waitForIdle()
        assertEquals(false, harness.state.composer.emojiOpen)
    }

    @Test
    fun theTiebaTokenTabIsAbsentWithoutTheEmoticonCapability() = runComposeUiTest {
        val harness = Harness(
            capabilities = SourceCapabilities(supportsReplies = true, supportsPagination = true),
        )
        setContent { Dock(harness) }
        waitForIdle()

        onNodeWithContentDescription("表情").performClick()
        waitForIdle()

        // 颜文字 stays available (plain text); the Tieba `#(name)` tab does not exist.
        onNodeWithContentDescription(
            "插入颜文字 ${ThreadEmoticonDataV2.kaomoji.first()}",
        ).assertIsDisplayed()
        // The 表情 tab and its `#(name)` chips are the Tieba grammar; neither is offered here.
        assertEquals(0, onAllNodesWithText("表情").fetchSemanticsNodes().size)
        assertEquals(
            0,
            onAllNodesWithText(ThreadEmoticonDataV2.tiebaEmoticons.first())
                .fetchSemanticsNodes().size,
        )
    }

    @Test
    fun editIsAbsentForASourceWithoutPostEditing() = runComposeUiTest {
        val capabilities = SourceCapabilities(supportsReplies = true, supportsPagination = true)
        // `canEdit` is what the row menu reads; a source without `supportsPostEditing`
        // presents every post with canEdit = false (ThreadPresentationMappingV2).
        val post = previewPosts()[1].copy(canEdit = false)
        val harness = Harness(capabilities = capabilities, posts = listOf(post))
        setContent {
            V2TestTheme(width = 720.dp, height = 900.dp) {
                ThreadPageV2(state = harness.state, onEvent = harness.onEvent)
            }
        }
        waitForIdle()

        onAllNodesWithContentDescription("更多操作")[0].performClick()
        waitForIdle()

        onNodeWithText("编辑").assertDoesNotExist()
    }
}
