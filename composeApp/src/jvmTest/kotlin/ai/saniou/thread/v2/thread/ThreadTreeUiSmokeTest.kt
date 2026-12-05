package ai.saniou.thread.v2.thread

import ai.saniou.thread.v2.V2TestTheme
import ai.saniou.thread.v2.preview.PreviewDiscourseCapabilities
import ai.saniou.thread.v2.preview.PreviewTiebaCapabilities
import ai.saniou.thread.v2.preview.previewThreadState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * 平铺/树形控件与话题内搜索的可见性由能力决定，不由来源 id 决定：
 * 没装插件的来源（贴吧）一个控件都不出现，装了插件的 Discourse 两个都有。
 *
 * 另外覆盖树形渲染的三条诚实规则：未知子回复数不带数字、服务端截断的祖先链先声明、
 * 展开只加载该节点的子回复并显示自己的加载行。
 */
@OptIn(ExperimentalTestApi::class)
class ThreadTreeUiSmokeTest {

    private class Harness(initial: ThreadStateV2) {
        var state by mutableStateOf(initial)
        val events = mutableListOf<ThreadEventV2>()
        val onEvent: (ThreadEventV2) -> Unit = { event ->
            events += event
            state = ThreadReducerV2.reduce(state, event).state
        }
    }

    @Composable
    private fun Host(harness: Harness) {
        V2TestTheme(width = 1280.dp, height = 1400.dp) {
            ThreadPageV2(state = harness.state, onEvent = harness.onEvent)
        }
    }

    private fun node(
        postId: String,
        postNumber: Long,
        childCount: Int? = null,
        parent: Long? = 1,
        body: String = "树节点 $postId",
    ) = NestedNodeV2(
        postId = postId,
        postNumber = postNumber,
        depth = if (parent == null) 0 else 1,
        authorName = "user-$postId",
        timeLabel = "1 小时前",
        body = body,
        childCount = childCount,
        parentPostNumber = parent,
    )

    private fun treeState(
        roots: List<NestedNodeV2>,
        expanded: Set<String> = emptySet(),
        children: Map<String, NestedChildrenStateV2> = emptyMap(),
        context: NestedContextV2? = null,
        loading: Boolean = false,
    ): ThreadStateV2 = previewThreadState(PreviewDiscourseCapabilities).copy(
        viewMode = ThreadViewModeV2.Tree,
        nestedTree = NestedTreeStateV2(
            roots = roots,
            expanded = expanded,
            children = children,
            context = context,
            loading = loading,
        ),
    )

    @Test
    fun aSourceWithoutThePluginShowsNeitherTheSwitchNorTopicSearch() = runComposeUiTest {
        val harness = Harness(previewThreadState(PreviewTiebaCapabilities))
        setContent { Host(harness) }
        waitForIdle()

        onNodeWithText("平铺").assertDoesNotExist()
        onNodeWithText("树形").assertDoesNotExist()
        onNodeWithText("本主题内搜索").assertDoesNotExist()
        onNodeWithText("搜索").assertDoesNotExist()
    }

    @Test
    fun discourseShowsTheSwitchAndTheInTopicSearchField() = runComposeUiTest {
        val harness = Harness(previewThreadState(PreviewDiscourseCapabilities))
        setContent { Host(harness) }
        waitForIdle()

        onNodeWithText("平铺").assertIsDisplayed()
        onNodeWithText("树形").assertIsDisplayed()
        onNodeWithText("本主题内搜索").assertIsDisplayed()
    }

    @Test
    fun switchingToTreeRequestsTheRoots() = runComposeUiTest {
        val harness = Harness(previewThreadState(PreviewDiscourseCapabilities))
        setContent { Host(harness) }
        waitForIdle()

        onNodeWithText("树形").performClick()
        waitForIdle()

        assertEquals(ThreadViewModeV2.Tree, harness.state.viewMode)
        assertEquals(
            listOf<ThreadEventV2>(ThreadEventV2.SetViewMode(ThreadViewModeV2.Tree)),
            harness.events,
        )
        onNodeWithText("加载树形回复…").assertIsDisplayed()
        // 倒序/跳楼只作用于平铺楼层流：树形下隐藏，而不是留一个点了没反应的控件。
        onNodeWithText("倒序").assertDoesNotExist()
        onNodeWithText("平铺").assertIsDisplayed()
    }

    @Test
    fun anUnknownChildCountRendersExpandWithoutANumber() = runComposeUiTest {
        val harness = Harness(
            treeState(roots = listOf(node("n1", 2, childCount = null, body = "未知数量节点"))),
        )
        setContent { Host(harness) }
        waitForIdle()

        onNodeWithText("展开").assertIsDisplayed()
        onNodeWithText("展开 0 条").assertDoesNotExist()
        onNodeWithText("展开 1 条").assertDoesNotExist()
        onNodeWithText("未知数量节点", substring = true).assertIsDisplayed()
    }

    @Test
    fun aZeroChildCountHasNoExpandAffordanceAtAll() = runComposeUiTest {
        val harness = Harness(
            treeState(roots = listOf(node("n1", 2, childCount = 0, body = "已确认没有子回复"))),
        )
        setContent { Host(harness) }
        waitForIdle()

        onNodeWithText("展开").assertDoesNotExist()
        onNodeWithText("展开 0 条").assertDoesNotExist()
    }

    @Test
    fun aTruncatedAncestorChainIsAnnouncedAboveTheChain() = runComposeUiTest {
        val harness = Harness(
            treeState(
                roots = listOf(node("n1", 2)),
                context = NestedContextV2(
                    ancestors = listOf(node("a1", 1, parent = null, body = "根祖先")),
                    target = node("n1", 2),
                    ancestorsTruncated = true,
                ),
            ),
        )
        setContent { Host(harness) }
        waitForIdle()

        onNodeWithText("上方祖先未全部显示").assertIsDisplayed()
        onNodeWithText("根祖先", substring = true).assertIsDisplayed()
    }

    @Test
    fun expandingANodeShowsThatNodesOwnLoadingRow() = runComposeUiTest {
        val harness = Harness(treeState(roots = listOf(node("n1", 2, childCount = 2))))
        setContent { Host(harness) }
        waitForIdle()

        onNodeWithText("展开 2 条").performClick()
        waitForIdle()

        assertEquals(
            listOf<ThreadEventV2>(ThreadEventV2.ExpandNestedNode("n1")),
            harness.events,
        )
        assertTrue("n1" in harness.state.nestedTree.expanded)
        onNodeWithText("加载子回复…").assertIsDisplayed()
        onNodeWithText("收起").assertIsDisplayed()
    }

    @Test
    fun clickingASearchHitEmitsTheOpenEvent() = runComposeUiTest {
        val hit = TopicSearchHitV2(
            postNumber = 7,
            postId = "p7",
            blurb = "命中摘要在这里",
            authorName = "bob",
        )
        val harness = Harness(
            previewThreadState(PreviewDiscourseCapabilities).copy(
                topicSearch = TopicSearchStateV2(
                    query = "命中",
                    submittedTerm = "命中",
                    hits = listOf(hit),
                ),
            ),
        )
        setContent { Host(harness) }
        waitForIdle()

        onNodeWithText("#7").assertIsDisplayed()
        onNodeWithText("bob").assertIsDisplayed()
        onNodeWithTag(topicSearchHitTagV2("p7")).performClick()
        waitForIdle()

        assertEquals(listOf<ThreadEventV2>(ThreadEventV2.OpenTopicSearchHit(hit)), harness.events)
    }

    @Test
    fun anEmptyResultSaysThereIsNoMatchInThisTopic() = runComposeUiTest {
        val harness = Harness(
            previewThreadState(PreviewDiscourseCapabilities).copy(
                topicSearch = TopicSearchStateV2(query = "不存在的词", submittedTerm = "不存在的词"),
            ),
        )
        setContent { Host(harness) }
        waitForIdle()

        onNodeWithText("本主题内没有匹配").assertIsDisplayed()
    }

    @Test
    fun theSearchButtonSubmitsOnlyTheCurrentTopicsTerm() = runComposeUiTest {
        val harness = Harness(previewThreadState(PreviewDiscourseCapabilities))
        setContent { Host(harness) }
        waitForIdle()

        onNodeWithTag(TOPIC_SEARCH_FIELD_TAG).performTextInput("阅读宽度")
        waitForIdle()
        onNodeWithText("搜索").performClick()
        waitForIdle()

        assertEquals("阅读宽度", harness.state.topicSearch.shownTerm)
        assertTrue(harness.state.topicSearch.loading)
        assertTrue(harness.events.any { it is ThreadEventV2.SubmitTopicSearch })
        onNodeWithText("在本主题内搜索「阅读宽度」").assertIsDisplayed()
    }
}