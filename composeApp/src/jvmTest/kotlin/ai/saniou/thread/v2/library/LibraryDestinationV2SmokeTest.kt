package ai.saniou.thread.v2.library

import ai.saniou.thread.domain.model.readlater.ReadLaterItem
import ai.saniou.thread.v2.V2TestTheme
import ai.saniou.thread.v2.readlater.ReadLaterPageV2
import ai.saniou.thread.v2.readlater.ReadLaterPhaseV2
import ai.saniou.thread.v2.readlater.ReadLaterRowV2
import ai.saniou.thread.v2.readlater.ReadLaterStateV2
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
class LibraryDestinationV2SmokeTest {

    @Test
    fun tabStripSwapsTheSectionBody() = runComposeUiTest {
        var selected by mutableStateOf(LibrarySectionV2.Saved)
        setContent {
            V2TestTheme(width = 1280.dp, height = 800.dp) {
                LibraryDestinationV2(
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
        assertEquals(LibrarySectionV2.History, selected)
        onNodeWithText("历史正文").assertExists()
        onNodeWithText("收藏正文").assertDoesNotExist()

        onAllNodesWithText("稍后读")[0].performClick()
        waitForIdle()
        assertEquals(LibrarySectionV2.ReadLater, selected)
        onNodeWithText("稍后读正文").assertExists()
    }

    @Test
    fun unwiredSectionSaysSoInsteadOfShowingAnEmptyList() = runComposeUiTest {
        setContent {
            V2TestTheme(width = 1280.dp, height = 800.dp) {
                LibraryDestinationV2(
                    section = LibrarySectionV2.History,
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
                    ReadLaterStateV2(
                        items = rows,
                        phase = ReadLaterPhaseV2.Ready,
                        totalItems = rows.size,
                    ),
                )
            }
            V2TestTheme(width = 1280.dp, height = 800.dp) {
                LibraryDestinationV2(
                    section = LibrarySectionV2.ReadLater,
                    onSelectSection = {},
                    saved = { PlaceholderBody("收藏正文") },
                    readLater = {
                        ReadLaterPageV2(state = state, onEvent = { state = state })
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
            LibrarySectionV2.Saved,
            LibrarySectionV2.fromRouteName("library"),
        )
        assertEquals(
            LibrarySectionV2.History,
            LibrarySectionV2.fromRouteName("history"),
        )
        assertEquals(
            LibrarySectionV2.ReadLater,
            LibrarySectionV2.fromRouteName("read-later"),
        )
        // An unknown or detail route falls back to the destination root tab.
        assertEquals(LibrarySectionV2.Saved, LibrarySectionV2.fromRouteName("thread"))
        assertEquals(LibrarySectionV2.Saved, LibrarySectionV2.fromRouteName(null))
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

    private fun readLaterRow(title: String): ReadLaterRowV2 = ReadLaterRowV2(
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
