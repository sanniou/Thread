package ai.saniou.thread.ui.pages.compose

import ai.saniou.coreui.design.tokens.ThreadTheme
import ai.saniou.coreui.design.tokens.ThreadThemeMode
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * E8c composer tags: the pure add/remove rules, the capability gate, the chip row's real
 * Enter/remove/max behaviour, the autosaved payload and the published submission.
 */
@OptIn(ExperimentalTestApi::class)
class ComposeTagsTest {

    @Test
    fun addRulesTrimRejectBlankDuplicatesAndTheSixthTag() {
        assertEquals(ComposeTagUpdate(listOf("Kotlin")), addComposeTag(emptyList(), "  Kotlin  "))
        assertEquals(ComposeTagUpdate(listOf("中文标签")), addComposeTag(emptyList(), "中文标签"))

        val blank = addComposeTag(listOf("Kotlin"), "   ")
        assertEquals(listOf("Kotlin"), blank.tags)
        assertEquals("标签不能为空", blank.error)

        val duplicate = addComposeTag(listOf("Kotlin"), " kotlin ")
        assertEquals(listOf("Kotlin"), duplicate.tags)
        assertEquals("标签已存在", duplicate.error)

        val full = listOf("a", "b", "c", "d", "e")
        val sixth = addComposeTag(full, "f")
        assertEquals(full, sixth.tags)
        assertEquals("最多添加 5 个标签", sixth.error)

        val long = addComposeTag(emptyList(), "x".repeat(COMPOSE_MAX_TAG_LENGTH + 1))
        assertEquals(emptyList(), long.tags)
        assertEquals("标签最多 50 字", long.error)
    }

    @Test
    fun removeDropsOnlyTheNamedChipAndIgnoresABadIndex() {
        val tags = listOf("Kotlin", "中文", "android")
        assertEquals(listOf("Kotlin", "android"), removeComposeTag(tags, 1))
        assertEquals(tags, removeComposeTag(tags, -1))
        assertEquals(tags, removeComposeTag(tags, 3))
    }

    @Test
    fun capabilityGateHidesTheWholeRow() = runDesktopComposeUiTest(width = 1000, height = 800) {
        setContent {
            ThreadTheme(mode = ThreadThemeMode.Paper, reducedMotion = true) {
                ThreadComposePage(dependencies = dependencies(supportsTags = false))
            }
        }
        waitForIdle()

        onNodeWithTag(ThreadComposeTestTags.Tags).assertDoesNotExist()
        onNodeWithText("添加标签").assertDoesNotExist()
    }

    @Test
    fun enterAddsChipsBlankIsExplainedAndRemoveRestoresTheButton() =
        runDesktopComposeUiTest(width = 1000, height = 800) {
            setContent {
                ThreadTheme(mode = ThreadThemeMode.Paper, reducedMotion = true) {
                    ThreadComposePage(dependencies = dependencies(supportsTags = true))
                }
            }
            waitForIdle()

            onNodeWithTag(ThreadComposeTestTags.TagAdd).performClick()
            onNodeWithTag(ThreadComposeTestTags.TagField).assertExists()

            val field = onNodeWithContentDescription("标签")
            field.performTextInput("   ")
            field.performKeyInput { pressKey(Key.Enter) }
            waitForIdle()
            onNodeWithTag(ThreadComposeTestTags.TagError).assertExists()
            onNodeWithTag(ThreadComposeTestTags.tag(0)).assertDoesNotExist()

            field.performTextInput("Kotlin")
            field.performKeyInput { pressKey(Key.Enter) }
            waitForIdle()
            onNodeWithTag(ThreadComposeTestTags.tag(0)).assertExists()
            onNodeWithText("#Kotlin").assertExists()

            field.performTextInput("中文标签")
            field.performKeyInput { pressKey(Key.Enter) }
            waitForIdle()
            onNodeWithTag(ThreadComposeTestTags.tag(1)).assertExists()
            onNodeWithText("#中文标签").assertExists()

            onNodeWithContentDescription("移除标签 中文标签").performClick()
            waitForIdle()
            onNodeWithTag(ThreadComposeTestTags.tag(1)).assertDoesNotExist()
            // The input stays open for the next tag; only the count changed.
            onNodeWithTag(ThreadComposeTestTags.TagField).assertExists()
        }

    @Test
    fun theSixthTagCannotBeEntered() = runDesktopComposeUiTest(width = 1000, height = 800) {
        setContent {
            ThreadTheme(mode = ThreadThemeMode.Paper, reducedMotion = true) {
                ThreadComposePage(
                    dependencies = dependencies(
                        supportsTags = true,
                        initialDraft = ComposeDraftState(
                            sourceId = "forum",
                            channelId = "5",
                            channelName = "综合版",
                            title = "标题",
                            body = "正文",
                            tags = listOf("a", "b", "c", "d", "e"),
                        ),
                    ),
                )
            }
        }
        waitForIdle()

        onNodeWithTag(ThreadComposeTestTags.tag(4)).assertExists()
        onNodeWithTag(ThreadComposeTestTags.TagAdd).assertDoesNotExist()
        onNodeWithTag(ThreadComposeTestTags.TagField).assertDoesNotExist()
    }

    @Test
    fun restoredDraftShowsItsTagsAndPublishSendsThem() =
        runDesktopComposeUiTest(width = 1000, height = 800) {
            val submitted = mutableListOf<ComposeSubmission>()
            val saved = mutableListOf<ComposeDraftState>()
            setContent {
                ThreadTheme(mode = ThreadThemeMode.Paper, reducedMotion = true) {
                    ThreadComposePage(
                        dependencies = dependencies(
                            supportsTags = true,
                            initialDraft = ComposeDraftState(
                                sourceId = "forum",
                                channelId = "5",
                                channelName = "综合版",
                                title = "标题",
                                body = "正文",
                                tags = listOf("Kotlin", "中文"),
                            ),
                            onSubmit = { submitted += it },
                            onSaveDraft = { saved += it },
                        ),
                    )
                }
            }
            waitForIdle()

            // Restored tags are chips, not a hidden payload.
            onNodeWithTag(ThreadComposeTestTags.tag(0)).assertExists()
            onNodeWithText("#Kotlin").assertExists()

            onNodeWithContentDescription("移除标签 Kotlin").performClick()
            waitForIdle()
            onNodeWithTag(ThreadComposeTestTags.tag(1)).assertDoesNotExist()

            // The autosave after removing the chip carries the same list (800 ms debounce);
            // a real store round-trip is covered by PostDraftRepositoryTagsTest.
            mainClock.advanceTimeBy(900)
            waitForIdle()
            assertEquals(listOf("中文"), saved.last().tags)

            onNodeWithTag(ThreadComposeTestTags.Publish).performClick()
            waitForIdle()
            waitUntil(timeoutMillis = 5_000) { submitted.isNotEmpty() }
            assertEquals(listOf("中文"), submitted.single().tags)
        }

    private fun dependencies(
        supportsTags: Boolean,
        initialDraft: ComposeDraftState? = null,
        onSubmit: suspend (ComposeSubmission) -> Unit = {},
        onSaveDraft: suspend (ComposeDraftState) -> Unit = {},
    ) = ThreadComposeDependencies(
        sourceId = "forum",
        channelId = "5",
        channelName = "综合版",
        supportsPoll = true,
        supportsTags = supportsTags,
        onSubmit = { submission -> onSubmit(submission); Result.success(Unit) },
        onSaveDraft = { state -> onSaveDraft(state) },
        onDiscardDraft = {},
        onCancel = {},
        initialDraft = initialDraft,
    )
}