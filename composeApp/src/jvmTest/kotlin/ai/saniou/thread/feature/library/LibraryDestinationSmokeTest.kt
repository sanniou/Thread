package ai.saniou.thread.feature.library

import ai.saniou.thread.domain.model.readlater.ReadLaterItem
import ai.saniou.thread.feature.TestTheme
import ai.saniou.thread.feature.readlater.ReadLaterPage
import ai.saniou.thread.feature.readlater.ReadLaterPhase
import ai.saniou.thread.feature.readlater.ReadLaterRow
import ai.saniou.thread.feature.readlater.ReadLaterState
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Instant

/**
 * The Library destination's tab strip: 收藏 / 历史 / 稍后读.
 *
 * The sections are slots, so the test injects three labelled placeholders and
 * asserts that selecting a tab swaps the body — plus one real 稍后读 list to prove
 * the tab renders persisted rows rather than a placeholder.
 */
@OptIn(ExperimentalTestApi::class)
class LibraryDestinationSmokeTest {

    @Test
    fun tabStripSwapsTheSectionBody() = runComposeUiTest {
        var selected by mutableStateOf(LibrarySection.Saved)
        setContent {
            TestTheme(width = 1280.dp, height = 800.dp) {
                LibraryDestination(
                    section = selected,
                    onSelectSection = { selected = it },
                    modifier = Modifier.fillMaxSize(),
                    saved = { PlaceholderBody("收藏正文") },
                    history = { PlaceholderBody("历史正文") },
                    readLater = { PlaceholderBody("稍后读正文") },
                )
            }
        }
        waitForIdle()
        onNodeWithTag(LIBRARY_SECTIONS_TAG).assertExists()
        onNodeWithText("收藏正文").assertExists()

        onAllNodesWithText("历史")[0].performClick()
        waitForIdle()
        assertEquals(LibrarySection.History, selected)
        onNodeWithText("历史正文").assertExists()
        onNodeWithText("收藏正文").assertDoesNotExist()

        onAllNodesWithText("稍后读")[0].performClick()
        waitForIdle()
        assertEquals(LibrarySection.ReadLater, selected)
        onNodeWithText("稍后读正文").assertExists()
    }

    @Test
    fun unwiredSectionSaysSoInsteadOfShowingAnEmptyList() = runComposeUiTest {
        setContent {
            TestTheme(width = 1280.dp, height = 800.dp) {
                LibraryDestination(
                    section = LibrarySection.History,
                    onSelectSection = {},
                    saved = { PlaceholderBody("收藏正文") },
                )
            }
        }
        waitForIdle()
        onNodeWithText("历史尚未接入").assertExists()
        onNodeWithText("收藏正文").assertDoesNotExist()
    }

    @Test
    fun readLaterSectionRendersPersistedRows() = runComposeUiTest {
        val rows = listOf(
            readLaterRow("稍后读的帖子一"),
            readLaterRow("稍后读的帖子二"),
        )
        setContent {
            var state by remember {
                mutableStateOf(
                    ReadLaterState(
                        items = rows,
                        phase = ReadLaterPhase.Ready,
                        totalItems = rows.size,
                    ),
                )
            }
            TestTheme(width = 1280.dp, height = 800.dp) {
                LibraryDestination(
                    section = LibrarySection.ReadLater,
                    onSelectSection = {},
                    saved = { PlaceholderBody("收藏正文") },
                    readLater = {
                        ReadLaterPage(state = state, onEvent = { state = state })
                    },
                )
            }
        }
        waitForIdle()
        onAllNodesWithText("稍后读的帖子一")[0].assertExists()
        onAllNodesWithText("稍后读的帖子二")[0].assertExists()
    }

    @Test
    fun routeNamesMapToTheRightSection() {
        assertEquals(
            LibrarySection.Saved,
            LibrarySection.fromRouteName("library"),
        )
        assertEquals(
            LibrarySection.History,
            LibrarySection.fromRouteName("history"),
        )
        assertEquals(
            LibrarySection.ReadLater,
            LibrarySection.fromRouteName("read-later"),
        )
        // An unknown or detail route falls back to the destination root tab.
        assertEquals(LibrarySection.Saved, LibrarySection.fromRouteName("thread"))
        assertEquals(LibrarySection.Saved, LibrarySection.fromRouteName(null))
    }

    @androidx.compose.runtime.Composable
    private fun PlaceholderBody(label: String) {
        androidx.compose.foundation.layout.Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = androidx.compose.ui.Alignment.Center,
        ) {
            androidx.compose.material3.Text(label)
        }
    }

    private fun readLaterRow(title: String): ReadLaterRow = ReadLaterRow(
        item = ReadLaterItem(
            id = "nmb.Topic.$title",
            sourceId = "nmb",
            sourceType = "Topic",
            targetId = title,
            title = title,
            excerpt = "摘要",
            url = null,
            createdAt = Instant.fromEpochMilliseconds(1_000),
        ),
        sourceName = "nmb",
        relativeLabel = "1 小时前",
        absoluteLabel = "2026-12-05 10:00",
    )
}
