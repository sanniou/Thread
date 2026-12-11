package ai.saniou.thread.ui.pages.library

import ai.saniou.coreui.design.tokens.ThreadTheme
import ai.saniou.coreui.design.tokens.ThreadThemeMode
import ai.saniou.thread.domain.model.readlater.ReadLaterItem
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import kotlin.test.Test
import kotlin.time.Instant

/** Old read-later rows may still store the NMB title sentinel; the shelf must not print it. */
@OptIn(ExperimentalTestApi::class)
class NmbReadLaterRowTest {

    @Test
    fun anNmbReadLaterRowHidesTheUntitledSentinel() = runDesktopComposeUiTest {
        val item = ReadLaterItem(
            id = "nmb.Topic.1001",
            sourceId = "nmb",
            sourceType = "Topic",
            targetId = "1001",
            title = "无标题",
            createdAt = Instant.fromEpochMilliseconds(0),
        )
        setContent {
            ThreadTheme(mode = ThreadThemeMode.Paper, reducedMotion = true) {
                ReadLaterLibraryRow(item = item, sourceLabel = { "A岛" }, nowMs = 0)
            }
        }
        waitForIdle()

        onNodeWithText("无标题").assertDoesNotExist()
        onNodeWithText("（无标题）").assertExists()
        onNodeWithText("A岛").assertExists()
    }
}
