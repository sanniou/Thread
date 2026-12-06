package ai.saniou.thread.v2.search

import ai.saniou.thread.v2.V2TestTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class SearchPageV2SmokeTest {

    @Composable
    private fun StatefulHost(
        width: Dp,
        height: Dp,
        effects: MutableList<SearchEffectV2>,
    ) {
        var state by remember { mutableStateOf(previewSearchState()) }
        V2TestTheme(width = width, height = height) {
            SearchPageV2(
                state = state,
                onEvent = { event ->
                    val reduction = SearchReducerV2.reduce(state, event)
                    state = reduction.state
                    effects += reduction.effects
                },
            )
        }
    }

    @Test
    fun desktopShowsGroupedResultsTabsAndCounts() = runComposeUiTest {
        setContent { StatefulHost(1280.dp, 800.dp, mutableListOf()) }
        waitForIdle()

        onNodeWithTag("v2-search-page").assertExists()
        onNodeWithText("全部 11").assertExists()
        onNodeWithText("主题 3").assertExists()
        onNodeWithText("回复 2").assertExists()
        onNodeWithText("用户 2").assertExists()
        onNodeWithText("标签 3").assertExists()

        onNodeWithText("Compose 布局怎么选").assertExists()
        onNodeWithText("窗口 1280 时列表栏保持 320dp").assertExists()
        onNodeWithText("阿角").assertExists()

        // The footer must be reachable inside the tabs/list column, not below the
        // window because the list asked for the full page height.
        onNodeWithTag("v2-search-results").performScrollToNode(hasText("加载更多"))
        onNodeWithText("加载更多").assertExists()
    }

    @Test
    fun selectingThePostsTabHidesOtherFamilies() = runComposeUiTest {
        setContent { StatefulHost(1280.dp, 800.dp, mutableListOf()) }
        waitForIdle()

        onNodeWithText("回复 2").performClick()
        waitForIdle()

        onNodeWithText("窗口 1280 时列表栏保持 320dp").assertExists()
        onNodeWithText("Compose 布局怎么选").assertDoesNotExist()
        onNodeWithText("阿角").assertDoesNotExist()
    }

    @Test
    fun clickingATopicEmitsTheThreadOpen() = runComposeUiTest {
        val effects = mutableListOf<SearchEffectV2>()
        setContent { StatefulHost(1280.dp, 800.dp, effects) }
        waitForIdle()

        onNodeWithText("Compose 布局怎么选").performClick()
        waitForIdle()

        assertEquals(listOf<SearchEffectV2>(SearchEffectV2.OpenThread("nmb", "1")), effects)
    }

    @Test
    fun clickingATagStartsARealTagSearch() = runComposeUiTest {
        val effects = mutableListOf<SearchEffectV2>()
        setContent { StatefulHost(1280.dp, 800.dp, effects) }
        waitForIdle()

        onNodeWithText("标签 3").performClick()
        waitForIdle()
        onNodeWithText("compose").performClick()
        waitForIdle()

        assertEquals(
            listOf<SearchEffectV2>(
                SearchEffectV2.Load(
                    request = SearchRequestV2(
                        sourceId = null,
                        query = "compose",
                        // A tag is a search term: the results belong to the All tab.
                        tab = SearchTabV2.All,
                    ),
                    append = false,
                ),
            ),
            effects,
        )
    }

    @Test
    fun keyboardDownAndEnterOpenTheSelectedRow() = runComposeUiTest {
        val effects = mutableListOf<SearchEffectV2>()
        setContent { StatefulHost(1280.dp, 800.dp, effects) }
        waitForIdle()

        onNode(hasSetTextAction()).requestFocus()
        onNode(hasSetTextAction()).performKeyInput { pressKey(Key.DirectionDown) }
        waitForIdle()

        onNode(hasSetTextAction()).performKeyInput { pressKey(Key.Enter) }
        waitForIdle()

        assertTrue(effects.any { it is SearchEffectV2.OpenThread })
    }

    @Test
    fun escapeClearsTheQueryBeforeLeaving() = runComposeUiTest {
        setContent { StatefulHost(1280.dp, 800.dp, mutableListOf()) }
        waitForIdle()
        onNodeWithText("Compose 布局怎么选").assertExists()

        onNode(hasSetTextAction()).requestFocus()
        onNode(hasSetTextAction()).performKeyInput { pressKey(Key.Escape) }
        waitForIdle()

        // First Esc clears the draft/results and shows the idle pane; it does not
        // leave the route (the page asks the host to go back on a second Esc).
        onNodeWithText("Compose 布局怎么选").assertDoesNotExist()
        onNodeWithText("最近").assertExists()
        onNodeWithTag("v2-search-page").assertExists()
    }

    @Test
    fun aServerHighlightedSnippetRendersAsTheRowTitleWithoutLiteralTags() = runComposeUiTest {
        val state = previewSearchState(tab = SearchTabV2.Posts).copy(
            posts = listOf(
                searchPost(
                    "p9",
                    topicId = "9",
                    sourceId = "discourse",
                    sourceName = "Discourse",
                    excerpt = "…kotlin 协程…",
                    authorName = "sam",
                    excerptMarkup = "…<span class=\"search-highlight\">kotlin</span> 协程…",
                ),
            ),
        )
        setContent {
            V2TestTheme(width = 1280.dp, height = 800.dp) {
                SearchPageV2(state = state, onEvent = {})
            }
        }
        waitForIdle()

        // The snippet is the row title and the parser stripped the span wrapper; a literal
        // `<span …>` in the semantics would mean the row fell back to raw markup.
        onNodeWithText("…kotlin 协程…").assertExists()
        onNodeWithText("…<span class=\"search-highlight\">kotlin</span> 协程…").assertDoesNotExist()
    }

    @Test
    fun phoneRendersTheSearchSurface() = runComposeUiTest {
        setContent { StatefulHost(390.dp, 844.dp, mutableListOf()) }
        waitForIdle()

        onNodeWithTag("v2-search-page").assertExists()
        onNodeWithText("全部 11").assertExists()
        onNodeWithText("Compose 布局怎么选").assertExists()
    }

    @Test
    fun aNumericQueryOffersTheJumpChipAndActivatingItNavigates() = runComposeUiTest {
        val effects = mutableListOf<SearchEffectV2>()
        setContent {
            var state by remember {
                // The offer is reducer state, not a page rule: typing a number is what
                // creates it, so the test starts from the same transition the UI uses.
                mutableStateOf(
                    SearchReducerV2.reduce(
                        previewSearchState(query = "").copy(
                            sources = listOf(
                                SearchSourceV2(
                                    "tieba",
                                    "贴吧",
                                    ai.saniou.coreui.v2.theme.ThreadSourceV2.Tieba,
                                    canJump = true,
                                ),
                            ),
                            selectedSourceId = "tieba",
                            submittedQuery = "",
                        ),
                        SearchEventV2.QueryChanged("123"),
                    ).state,
                )
            }
            V2TestTheme(width = 1280.dp, height = 800.dp) {
                SearchPageV2(
                    state = state,
                    onEvent = { event ->
                        val reduction = SearchReducerV2.reduce(state, event)
                        state = reduction.state
                        effects += reduction.effects
                    },
                )
            }
        }
        waitForIdle()

        onNodeWithText("跳转到 No.123").performClick()
        waitForIdle()

        assertEquals(1, effects.size)
        val opened = effects.single() as SearchEffectV2.OpenThread
        assertEquals("tieba", opened.sourceId)
        assertEquals("123", opened.topicId)
    }

    @Test
    fun theSortAndFilterControlsOnlyShowWhatTheSourceDeclares() = runComposeUiTest {
        setContent {
            var state by remember {
                mutableStateOf(
                    previewSearchState().copy(
                        sources = listOf(
                            SearchSourceV2(
                                "discourse",
                                "Discourse",
                                ai.saniou.coreui.v2.theme.ThreadSourceV2.Discourse,
                                sorts = listOf(
                                    ai.saniou.thread.domain.model.search.SearchSort.Relevance,
                                    ai.saniou.thread.domain.model.search.SearchSort.Latest,
                                ),
                                hasAdvancedFilters = true,
                                supportsAuthorFilter = true,
                            ),
                        ),
                        selectedSourceId = "discourse",
                    ),
                )
            }
            V2TestTheme(width = 1280.dp, height = 800.dp) {
                SearchPageV2(
                    state = state,
                    onEvent = { event -> state = SearchReducerV2.reduce(state, event).state },
                )
            }
        }
        waitForIdle()

        onNodeWithTag("v2-search-controls").assertExists()
        onNodeWithText("相关度").assertExists()
        onNodeWithText("最新").assertExists()
        // Discourse has no "oldest" ordering, so the chip must not be offered at all.
        onNodeWithText("最早").assertDoesNotExist()
        onNodeWithText("筛选").assertExists()
    }

    @Test
    fun aLocalOnlyScopeIsLabelledInTheScopeChip() = runComposeUiTest {
        setContent {
            val state = previewSearchState().copy(
                sources = listOf(
                    SearchSourceV2(
                        "nmb",
                        "A岛",
                        ai.saniou.coreui.v2.theme.ThreadSourceV2.Nmbxd,
                        localOnly = true,
                    ),
                ),
                selectedSourceId = "nmb",
                topics = listOf(searchTopic("1").copy(isLocal = true)),
                posts = emptyList(),
                users = emptyList(),
                channels = emptyList(),
                tags = emptyList(),
            )
            V2TestTheme(width = 1280.dp, height = 800.dp) {
                SearchPageV2(state = state, onEvent = {})
            }
        }
        waitForIdle()

        onNodeWithText("A岛·本地").assertExists()
        // A cache hit must say so; it must never look like a fresh server result.
        onNodeWithText("本地缓存").assertExists()
    }
}
