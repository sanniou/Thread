package ai.saniou.thread.feature.compose

import ai.saniou.thread.domain.model.forum.PostAttachment
import ai.saniou.thread.domain.model.forum.UploadProgress
import ai.saniou.thread.feature.TestTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toAwtImage
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import java.io.File
import javax.imageio.ImageIO
import kotlinx.coroutines.CompletableDeferred
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * Render smoke for the Compose surface at the two required sizes. PNGs land in
 * `build/reports/screenshots/`; assertions check real content and a non-flat
 * bitmap, not pixel goldens.
 */
@OptIn(ExperimentalTestApi::class)
class ComposePageSmokeTest {

    @Composable
    private fun Host(
        width: Int,
        height: Int,
        sourceId: String,
        dependencies: FakeComposeDependencies? = null,
    ) {
        val resolved = dependencies ?: remember { FakeComposeDependencies() }
        TestTheme(width = width.dp, height = height.dp) {
            ComposeScreen(
                dependencies = resolved,
                initialSourceId = sourceId,
                initialChannelId = "2",
            )
        }
    }

    @Test
    fun desktopComposeRendersTheRealFormAndScreenshots() = runComposeUiTest {
        setContent { Host(width = 1280, height = 800, sourceId = "discourse") }
        waitForIdle()

        onNodeWithTag("feature-thread-compose-page").assertExists()
        onNodeWithText("Linux.do").assertExists()
        onNodeWithText("技术版").assertExists()
        // Discourse-style source: the title field is part of the form.
        onNodeWithText("标题").assertExists()
        onNodeWithText("发布").assertExists()

        onNodeWithTag(COMPOSE_BODY_FIELD_TAG).performTextInput("这是要发布的正文。")
        waitForIdle()
        onNodeWithText("9 字").assertExists()

        writePng(onNodeWithTag("feature-thread-compose-page").captureToImage(), "compose-desktop.png")
    }

    @Test
    fun phoneComposeHidesTheTitleForFloorSourcesAndScreenshots() = runComposeUiTest {
        setContent { Host(width = 390, height = 844, sourceId = "tieba") }
        waitForIdle()

        onNodeWithTag("feature-thread-compose-page").assertExists()
        onNodeWithText("贴吧").assertExists()
        onNodeWithText("技术版").assertExists()
        // Tieba prepends an optional title into the body; the field must not exist.
        onNodeWithText("标题").assertDoesNotExist()
        // Tieba cannot create polls; the builder entry must be absent.
        onNodeWithText("添加投票").assertDoesNotExist()
        onNodeWithText("发布").assertExists()

        onNodeWithTag(COMPOSE_BODY_FIELD_TAG).performTextInput("手机上写的一小段。")
        waitForIdle()

        writePng(onNodeWithTag("feature-thread-compose-page").captureToImage(), "compose-phone.png")
    }

    @Test
    fun previewRendersTheSharedBodyMarkupAndOffersNoSubmit() = runComposeUiTest {
        setContent { Host(width = 1280, height = 800, sourceId = "discourse") }
        waitForIdle()

        onNodeWithTag(COMPOSE_TITLE_FIELD_TAG).performTextInput("预览标题")
        onNodeWithTag(COMPOSE_BODY_FIELD_TAG)
            .performTextInput("**加粗** 和 [链接](https://example.com)")
        waitForIdle()

        onNodeWithText("预览").performScrollTo().performClick()
        waitForIdle()

        onNodeWithTag(COMPOSE_PREVIEW_TAG).assertExists()
        onNodeWithText("预览标题").assertExists()
        // The markup is parsed, not echoed: no asterisks/brackets, link text stays.
        onNodeWithText("加粗 和 链接").assertExists()
        // Preview is not an editor and cannot publish.
        onNodeWithTag(COMPOSE_BODY_FIELD_TAG).assertDoesNotExist()
        onNodeWithText("发布").assertDoesNotExist()
        onNodeWithText("预览模式 · 不会发布 · Esc 取消").assertExists()

        writePng(onNodeWithTag("feature-thread-compose-page").captureToImage(), "compose-preview-desktop.png")

        onNodeWithText("返回编辑").performClick()
        waitForIdle()
        onNodeWithTag(COMPOSE_BODY_FIELD_TAG).assertExists()
        onNodeWithText("发布").assertExists()
    }

    @Test
    fun uploadingShowsRealProgressAndDisablesSubmit() = runComposeUiTest {
        val gate = CompletableDeferred<Unit>()
        val dependencies = FakeComposeDependencies().apply {
            pickerResult = PostAttachment("photo.png", ByteArray(100) { 1 }, "image/png")
            submitGate = gate
            uploadProgress = listOf(
                UploadProgress(uploadedBytes = 0, totalBytes = 100),
                UploadProgress(uploadedBytes = 50, totalBytes = 100),
            )
        }
        setContent {
            Host(width = 1280, height = 800, sourceId = "tieba", dependencies = dependencies)
        }
        waitForIdle()

        onNodeWithTag(COMPOSE_BODY_FIELD_TAG).performTextInput("带附件的正文")
        onNodeWithText("添加附件").performClick()
        waitForIdle()
        onNodeWithTag(COMPOSE_ATTACHMENT_TAG).assertExists()

        onNodeWithText("发布").performClick()
        waitForIdle()

        onNodeWithTag(COMPOSE_UPLOAD_TAG).assertExists()
        onNodeWithText("上传中 50%").assertExists()
        onNodeWithText("发布").assertIsNotEnabled()

        writePng(onNodeWithTag("feature-thread-compose-page").captureToImage(), "compose-uploading.png")

        gate.complete(Unit)
        waitForIdle()
        onNodeWithTag(COMPOSE_UPLOAD_TAG).assertDoesNotExist()
    }

    @Test
    fun multipleAttachmentChipsRenderWithPerFileStatusAndRemove() = runComposeUiTest {
        val first = PostAttachment("a.png", ByteArray(2048) { 1 }, "image/png")
        val second = PostAttachment("b.pdf", ByteArray(4096) { 2 }, "application/pdf")
        val dependencies = FakeComposeDependencies().apply {
            pickerQueue += listOf(first, second)
        }
        setContent { Host(width = 1280, height = 800, sourceId = "discourse", dependencies = dependencies) }
        waitForIdle()

        onNodeWithText("添加附件").performClick()
        waitForIdle()
        onNodeWithText("继续添加（1/10）").performClick()
        waitForIdle()

        onNodeWithTag(composeAttachmentTag(0)).assertExists()
        onNodeWithTag(composeAttachmentTag(1)).assertExists()
        onNodeWithText("a.png · 2 KB").assertExists()
        onNodeWithText("b.pdf · 4 KB").assertExists()
        onNodeWithText("附件已达上限（2/10）").assertDoesNotExist()

        onNodeWithContentDescription("移除附件 b.pdf").performClick()
        waitForIdle()
        onNodeWithTag(composeAttachmentTag(1)).assertDoesNotExist()
        onNodeWithTag(composeAttachmentTag(0)).assertExists()

        writePng(onNodeWithTag("feature-thread-compose-page").captureToImage(), "compose-attachments.png")
    }

    @Test
    fun aStoredDraftIsOfferedAsAPromptAndRestoresOnDemand() = runComposeUiTest {
        val dependencies = FakeComposeDependencies().apply {
            drafts["discourse:2"] = ComposeDraft(body = "上次写了一半")
        }
        setContent { Host(width = 1280, height = 800, sourceId = "discourse", dependencies = dependencies) }
        waitForIdle()

        onNodeWithTag(COMPOSE_DRAFT_PROMPT_TAG).assertExists()
        onNodeWithText("发现未发布的草稿").assertExists()
        onNodeWithText("上次写了一半").assertExists()

        onNodeWithText("恢复").performClick()
        waitForIdle()

        onNodeWithTag(COMPOSE_DRAFT_PROMPT_TAG).assertDoesNotExist()
        onNodeWithText("上次写了一半").assertExists()
    }

    @Test
    fun pollBuilderRendersForCapableSourcesAndScreenshots() = runComposeUiTest {
        setContent { Host(width = 1280, height = 900, sourceId = "discourse") }
        waitForIdle()

        onNodeWithText("添加投票").performClick()
        waitForIdle()

        onNodeWithTag(COMPOSE_POLL_TAG).assertExists()
        onNodeWithTag(COMPOSE_POLL_QUESTION_TAG).performTextInput("先做哪个功能？")
        onNodeWithTag(composePollOptionTag(0)).performTextInput("预览")
        onNodeWithTag(composePollOptionTag(1)).performTextInput("投票")
        onNodeWithText("多选").performClick()
        onNodeWithTag(COMPOSE_POLL_DURATION_TAG).performTextInput("7")
        waitForIdle()

        onNodeWithText("添加选项").assertExists()
        onNodeWithText("多选").assertExists()

        writePng(onNodeWithTag("feature-thread-compose-page").captureToImage(), "compose-poll.png")
    }

    @Test
    fun aPersistedPollOnAnIncapableSourceShowsTheHonestUnsupportedNotice() = runComposeUiTest {
        val state = ComposeState(
            sources = testComposeSources,
            selectedSourceId = "tieba",
            channelGroups = testComposeChannelGroups,
            selectedChannelId = "1",
            body = "正文",
            poll = ComposePoll(question = "Q", options = listOf("A", "B")),
        )
        setContent {
            TestTheme(width = 900.dp, height = 800.dp) {
                ComposePage(state = state, onEvent = {})
            }
        }
        waitForIdle()

        onNodeWithTag(COMPOSE_POLL_TAG).assertDoesNotExist()
        onNodeWithText("当前来源不支持创建投票，发布前请移除投票。").assertExists()
    }

    private fun writePng(image: ImageBitmap, name: String) {
        val pixels = image.toPixelMap()
        val colors = HashSet<Int>()
        var opaque = 0
        for (y in 0 until pixels.height) {
            for (x in 0 until pixels.width) {
                val argb = pixels[x, y].toArgb()
                colors += argb
                if (argb ushr 24 != 0) opaque++
            }
        }
        assertTrue(opaque > 0, "$name is fully transparent")
        assertTrue(colors.size > 1, "$name is a flat fill; the page did not render")

        val directory = File("build/reports/screenshots")
        directory.mkdirs()
        val file = File(directory, name)
        ImageIO.write(image.toAwtImage(), "png", file)
        assertTrue(file.length() > 0, "$name was not written")
    }
}
