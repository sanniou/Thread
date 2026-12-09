package ai.saniou.thread.feature

import ai.saniou.coreui.v2.theme.ThreadWidthClassV2
import ai.saniou.thread.feature.shell.WorkbenchAction
import ai.saniou.thread.feature.shell.WorkbenchDestination
import ai.saniou.thread.feature.shell.WorkbenchNavCodec
import ai.saniou.thread.feature.shell.WorkbenchNavState
import ai.saniou.thread.feature.shell.WorkbenchPaneState
import ai.saniou.thread.feature.shell.WorkbenchRoute
import ai.saniou.thread.feature.shell.WorkbenchRoutes
import ai.saniou.thread.feature.shell.reduceWorkbenchNav
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The persisted nav document is a compatibility surface: an older or corrupted
 * file must never crash the shell and must never restore a page the user cannot
 * escape from. These tests pin both halves.
 */
class WorkbenchNavCodecTest {

    private fun roundTrip(state: WorkbenchNavState): WorkbenchNavState =
        WorkbenchNavCodec.decode(WorkbenchNavCodec.encode(state))

    @Test
    fun roundTripKeepsDestinationStacksAndSource() {
        var state = reduceWorkbenchNav(
            WorkbenchNavState(),
            WorkbenchAction.SelectSource("tieba"),
        )
        state = reduceWorkbenchNav(
            state,
            WorkbenchAction.OpenRoute(WorkbenchRoutes.thread("tieba", "1024")),
        )
        state = reduceWorkbenchNav(state, WorkbenchAction.SelectDestination(WorkbenchDestination.Feed))
        state = reduceWorkbenchNav(
            state,
            WorkbenchAction.OpenRoute(WorkbenchRoutes.channel("nmb", "9")),
        )

        val restored = roundTrip(state)

        assertEquals(WorkbenchDestination.Feed, restored.destination)
        assertEquals("tieba", restored.sourceId)
        assertEquals(
            listOf("home", "thread:source=tieba:thread=1024"),
            restored.stackFor(WorkbenchDestination.Home).map { it.key },
        )
        assertEquals(
            listOf("feed", "channel:channel=9:source=nmb"),
            restored.stackFor(WorkbenchDestination.Feed).map { it.key },
        )
        assertEquals(
            WorkbenchNavState.defaultStacks().getValue(WorkbenchDestination.Inbox),
            restored.stackFor(WorkbenchDestination.Inbox),
        )
    }

    @Test
    fun roundTripKeepsPmAndTopicHubArguments() {
        var state = reduceWorkbenchNav(
            WorkbenchNavState(),
            WorkbenchAction.OpenRoute(WorkbenchRoutes.privateMessageThread("discourse", "77")),
        )
        state = reduceWorkbenchNav(
            state,
            WorkbenchAction.OpenRoute(
                WorkbenchRoutes.topicHub("tieba", "10", "编程"),
            ),
        )

        val restored = roundTrip(state)

        assertEquals(
            listOf(
                "home",
                "thread:pm=1:source=discourse:thread=77",
                "topic-hub:name=编程:source=tieba:topic=10",
            ),
            restored.stackFor(WorkbenchDestination.Home).map { it.key },
        )
    }

    @Test
    fun roundTripKeepsTheSocialTimelineAndOnePost() {
        var state = reduceWorkbenchNav(
            WorkbenchNavState(),
            WorkbenchAction.OpenRoute(
                WorkbenchRoutes.social,
                WorkbenchDestination.Feed,
            ),
        )
        state = reduceWorkbenchNav(
            state,
            WorkbenchAction.OpenRoute(
                WorkbenchRoutes.socialPost(
                    "mastodon",
                    "abc",
                    "https://social.example/@jia/abc",
                ),
            ),
        )

        val restored = roundTrip(state)

        assertEquals(
            listOf(
                "feed",
                "social",
                "social-post:link=https://social.example/@jia/abc:post=abc:source=mastodon",
            ),
            restored.stackFor(WorkbenchDestination.Feed).map { it.key },
        )
    }

    @Test
    fun roundTripKeepsTheStoreAndOneProduct() {
        var state = reduceWorkbenchNav(
            WorkbenchNavState(),
            WorkbenchAction.OpenRoute(
                WorkbenchRoutes.store("discourse"),
                WorkbenchDestination.Feed,
            ),
        )
        state = reduceWorkbenchNav(
            state,
            WorkbenchAction.OpenRoute(
                WorkbenchRoutes.storeProduct("discourse", "cc40d614-87fe-44a7-935f-b69eb732dea7"),
            ),
        )

        val restored = roundTrip(state)

        assertEquals(
            listOf(
                "feed",
                "store:source=discourse",
                "store-product:product=cc40d614-87fe-44a7-935f-b69eb732dea7:source=discourse",
            ),
            restored.stackFor(WorkbenchDestination.Feed).map { it.key },
        )
    }

    @Test
    fun aStoreProductRouteWithoutItsIdIsDropped() {
        val restored = WorkbenchNavCodec.decode(
            """
            {"version":1,"destination":"feed","stacks":{
              "feed":[
                {"name":"feed"},
                {"name":"store","arguments":{"source":"discourse"}},
                {"name":"store-product","arguments":{"source":"discourse"}}
              ]
            }}
            """.trimIndent(),
        )

        // 商品路由没有 id 就打不开：它结束可恢复的前缀，而不是恢复一个空详情页。
        assertEquals(
            listOf("feed", "store:source=discourse"),
            restored.stackFor(WorkbenchDestination.Feed).map { it.key },
        )
    }

    @Test
    fun theStoreRouteWithoutASourceFallsBackToTheCurrentSource() {
        val restored = WorkbenchNavCodec.decode(
            """
            {"version":1,"destination":"feed","sourceId":"discourse","stacks":{
              "feed":[{"name":"feed"},{"name":"store"}]
            }}
            """.trimIndent(),
        )

        // 无参数的商城路由是合法状态：页面沿用当前来源。
        assertEquals(
            listOf("feed", "store"),
            restored.stackFor(WorkbenchDestination.Feed).map { it.key },
        )
        assertEquals("discourse", restored.sourceId)
    }

    @Test
    fun paneWidthsRoundTripPerWidthClassAndStayClamped() {
        var panes = WorkbenchPaneState()
        panes = panes.withListWidth(ThreadWidthClassV2.Desktop, 420.dp)
        panes = panes.withListWidth(ThreadWidthClassV2.Studio, 500.dp)
        panes = panes.withListWidth(ThreadWidthClassV2.Tablet, 9999.dp)
        panes = panes.copy(railExpanded = false, sourceColumnVisible = false)
        val state = WorkbenchNavState(panes = panes)

        val restored = roundTrip(state).panes

        assertEquals(420.dp, restored.listWidthFor(ThreadWidthClassV2.Desktop))
        assertEquals(500.dp, restored.listWidthFor(ThreadWidthClassV2.Studio))
        assertEquals(520.dp, restored.listWidthFor(ThreadWidthClassV2.Tablet))
        // Phone has no list pane (class default 0dp), so it clamps to the minimum.
        assertEquals(320.dp, restored.listWidthFor(ThreadWidthClassV2.Phone))
        assertFalse(restored.railExpanded)
        assertFalse(restored.sourceColumnVisible)
    }

    @Test
    fun sourceColumnWidthsRoundTripPerWidthClassAndStayClamped() {
        val panes = WorkbenchPaneState()
            .withSourceColumnWidth(ThreadWidthClassV2.Studio, 280.dp)
            .withSourceColumnWidth(ThreadWidthClassV2.Desktop, 900.dp)
        val state = WorkbenchNavState(panes = panes)

        val restored = roundTrip(state).panes

        assertEquals(280.dp, restored.sourceColumnWidthFor(ThreadWidthClassV2.Studio))
        assertEquals(300.dp, restored.sourceColumnWidthFor(ThreadWidthClassV2.Desktop))
        // Untouched classes use the spec default, not a zero width.
        assertEquals(260.dp, restored.sourceColumnWidthFor(ThreadWidthClassV2.Tablet))
    }

    @Test
    fun legacyDocumentWithoutSourceColumnWidthsKeepsTheDefault() {
        val restored = WorkbenchNavCodec.decode(
            """{"version":1,"destination":"home","stacks":{"home":[{"name":"home"}]},
             "panes":{"listWidths":{"Studio":440},"railExpanded":true,"sourceColumnVisible":true}}""".trimIndent(),
        )
        assertEquals(440.dp, restored.panes.listWidthFor(ThreadWidthClassV2.Studio))
        assertEquals(260.dp, restored.panes.sourceColumnWidthFor(ThreadWidthClassV2.Studio))
        assertTrue(restored.panes.sourceColumnWidths.isEmpty())
    }

    @Test
    fun corruptSourceColumnWidthsAreIgnoredInsteadOfFailingTheDocument() {
        val restored = WorkbenchNavCodec.decode(
            """{"version":1,"destination":"library","stacks":{"library":[{"name":"library"}]},
             "panes":{"sourceColumnWidths":{"Studio":-5,"Desktop":0,"Tablet":"wide","Nope":250}}}""".trimIndent(),
        )
        assertEquals(WorkbenchDestination.Library, restored.destination)
        assertEquals(emptyMap(), restored.panes.sourceColumnWidths)
        assertEquals(260.dp, restored.panes.sourceColumnWidthFor(ThreadWidthClassV2.Studio))
    }

    @Test
    fun corruptDocumentFallsBackToDefaults() {
        listOf(
            "",
            "   ",
            "not json at all",
            "[]",
            "{}",
            """{"version":2,"destination":"feed","stacks":{}}""",
            """{"version":"1","destination":"feed","stacks":{}}""",
        ).forEach { raw ->
            val restored = WorkbenchNavCodec.decode(raw)
            assertEquals(WorkbenchNavState(), restored, "raw=$raw")
        }
        assertEquals(WorkbenchNavState(), WorkbenchNavCodec.decode(null))
    }

    @Test
    fun missingStackDocumentFallsBackToHome() {
        val restored = WorkbenchNavCodec.decode(
            """{"version":1,"destination":"channels","sourceId":"tieba"}""",
        )
        assertEquals(WorkbenchNavState(), restored)
    }

    @Test
    fun unknownDestinationFallsBackToHomeAndKeepsStacks() {
        val restored = WorkbenchNavCodec.decode(
            """{"version":1,"destination":"nope","sourceId":"nmb","stacks":{}}""",
        )
        assertEquals(WorkbenchDestination.Home, restored.destination)
        assertEquals("nmb", restored.sourceId)
        assertEquals(WorkbenchNavState.defaultStacks(), restored.stacks)
    }

    @Test
    fun staleRouteWithoutRequiredArgumentsIsDropped() {
        val restored = WorkbenchNavCodec.decode(
            """
            {"version":1,"destination":"home","sourceId":"tieba","stacks":{
              "home":[
                {"name":"home"},
                {"name":"thread","arguments":{"source":"tieba","thread":"5"}},
                {"name":"thread","arguments":{"source":"tieba"}},
                {"name":"article","arguments":{"source":"feed","article":"9"}}
              ]
            }}
            """.trimIndent(),
        )
        // The thread route without a thread id ends the restorable prefix: the
        // article after it cannot be reached by Back, so it is not restored.
        assertEquals(
            listOf("home", "thread:source=tieba:thread=5"),
            restored.stackFor(WorkbenchDestination.Home).map { it.key },
        )
    }

    @Test
    fun stackThatDoesNotStartAtItsRootIsReplacedByTheRoot() {
        val restored = WorkbenchNavCodec.decode(
            """
            {"version":1,"destination":"feed","stacks":{
              "feed":[{"name":"thread","arguments":{"source":"tieba","thread":"5"}}],
              "inbox":[]
            }}
            """.trimIndent(),
        )
        assertEquals(
            listOf(WorkbenchRoute(WorkbenchRoutes.Feed)),
            restored.stackFor(WorkbenchDestination.Feed),
        )
        assertEquals(
            listOf(WorkbenchRoute(WorkbenchRoutes.Inbox)),
            restored.stackFor(WorkbenchDestination.Inbox),
        )
    }

    @Test
    fun transientRoutesAndArgumentsAreNeverRestored() {
        val restored = WorkbenchNavCodec.decode(
            """
            {"version":1,"destination":"channels","stacks":{
              "channels":[
                {"name":"channels"},
                {"name":"thread","arguments":{"source":"tieba","thread":"5","q":"secret"}},
                {"name":"search","arguments":{"q":"secret"}},
                {"name":"compose","arguments":{"channel":"3"}}
              ]
            }}
            """.trimIndent(),
        )
        val stack = restored.stackFor(WorkbenchDestination.Channels)
        assertEquals(listOf("channels", "thread:source=tieba:thread=5"), stack.map { it.key })
        assertNull(stack.flatMap { it.arguments.values }.firstOrNull { it == "secret" })
        assertNull(restored.search)
        assertNull(restored.palette)
        assertTrue(restored.forwardStacks.isEmpty())
    }

    @Test
    fun corruptPaneWidthsAreIgnoredInsteadOfFailingTheDocument() {
        val restored = WorkbenchNavCodec.decode(
            """
            {"version":1,"destination":"library","stacks":{"library":[{"name":"library"}]},
             "panes":{"listWidths":{"Desktop":-10,"Studio":0,"Tablet":"wide","Nope":400}}}
            """.trimIndent(),
        )
        assertEquals(WorkbenchDestination.Library, restored.destination)
        assertEquals(emptyMap(), restored.panes.listWidths)
        assertEquals(380.dp, restored.panes.listWidthFor(ThreadWidthClassV2.Desktop))
    }

    @Test
    fun outOfRangePersistedWidthIsClampedToTheListBounds() {
        val restored = WorkbenchNavCodec.decode(
            """{"version":1,"destination":"home","stacks":{"home":[{"name":"home"}]},
             "panes":{"listWidths":{"Desktop":9000,"Studio":7}}}""".trimIndent(),
        )
        assertEquals(520.dp, restored.panes.listWidthFor(ThreadWidthClassV2.Desktop))
        assertEquals(320.dp, restored.panes.listWidthFor(ThreadWidthClassV2.Studio))
    }

    @Test
    fun deeplyNestedStackIsTruncated() {
        val routes = buildString {
            append("""{"version":1,"destination":"home","stacks":{"home":[""")
            append("""{"name":"home"}""")
            repeat(WorkbenchNavCodec.MaxStackDepth + 5) { index ->
                append(""",{"name":"channel","arguments":{"source":"tieba","channel":"$index"}}""")
            }
            append("]}}")
        }
        val restored = WorkbenchNavCodec.decode(routes)
        assertEquals(
            WorkbenchNavCodec.MaxStackDepth,
            restored.stackFor(WorkbenchDestination.Home).size,
        )
    }

    @Test
    fun splitterReducerWidensThenClampsThePersistedWidth() {
        var state = WorkbenchNavState()
        state = reduceWorkbenchNav(
            state,
            WorkbenchAction.SetListWidth(ThreadWidthClassV2.Studio, 480.dp),
        )
        val restored = roundTrip(state)
        assertEquals(480.dp, restored.panes.listWidthFor(ThreadWidthClassV2.Studio))

        // Double-click reset drops the override; the class default comes back.
        val reset = reduceWorkbenchNav(
            restored,
            WorkbenchAction.ResetListWidth(ThreadWidthClassV2.Studio),
        )
        assertEquals(
            380.dp,
            roundTrip(reset).panes.listWidthFor(ThreadWidthClassV2.Studio),
        )
    }
}
