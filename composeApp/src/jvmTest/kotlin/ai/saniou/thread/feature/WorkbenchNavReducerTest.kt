package ai.saniou.thread.feature

import ai.saniou.coreui.v2.theme.ThreadWidthClassV2
import ai.saniou.thread.feature.shell.WorkbenchAction
import ai.saniou.thread.feature.shell.WorkbenchDestination
import ai.saniou.thread.feature.shell.WorkbenchNavState
import ai.saniou.thread.feature.shell.WorkbenchPaneState
import ai.saniou.thread.feature.shell.WorkbenchRoute
import ai.saniou.thread.feature.shell.WorkbenchRoutes
import ai.saniou.thread.feature.shell.WorkbenchScrollAnchor
import ai.saniou.thread.feature.shell.reduceWorkbenchNav
import ai.saniou.thread.feature.shell.workbenchSourceColumnBounds
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * NavState is the contract behind "switching destinations never destroys a
 * stack". These tests are pure (no Compose, no coroutines) so a regression is
 * caught without a UI test.
 */
class WorkbenchNavReducerTest {

    private val desktop = ThreadWidthClassV2.Desktop
    private val phone = ThreadWidthClassV2.Phone

    private fun reduce(
        state: WorkbenchNavState,
        action: WorkbenchAction,
        widthClass: ThreadWidthClassV2 = desktop,
    ): WorkbenchNavState = reduceWorkbenchNav(state, action, widthClass)

    @Test
    fun everyDestinationStartsWithExactlyOneRootRoute() {
        val state = WorkbenchNavState()
        WorkbenchDestination.entries.forEach { destination ->
            val stack = state.stackFor(destination)
            assertEquals(1, stack.size, "stack for ${destination.id}")
            assertEquals(destination.id, stack.single().key)
        }
        assertEquals(WorkbenchDestination.Home, state.destination)
    }

    @Test
    fun switchingDestinationsPreservesEachStack() {
        var state = reduce(
            WorkbenchNavState(),
            WorkbenchAction.OpenRoute(WorkbenchRoutes.thread("tieba", "1024")),
        )
        assertEquals(2, state.stackFor(WorkbenchDestination.Home).size)

        state = reduce(state, WorkbenchAction.SelectDestination(WorkbenchDestination.Feed))
        state = reduce(
            state,
            WorkbenchAction.OpenRoute(WorkbenchRoutes.channel("nmb", "9")),
        )
        assertEquals(2, state.stackFor(WorkbenchDestination.Feed).size)

        state = reduce(state, WorkbenchAction.SelectDestination(WorkbenchDestination.Home))
        assertEquals(WorkbenchRoutes.thread("tieba", "1024").key, state.topRoute.key)

        state = reduce(state, WorkbenchAction.SelectDestination(WorkbenchDestination.Feed))
        assertEquals(WorkbenchRoutes.channel("nmb", "9").key, state.topRoute.key)
        // Opening a destination root is only a destination change, never a stack reset.
        assertEquals(2, state.stackFor(WorkbenchDestination.Feed).size)
    }

    @Test
    fun backPopsOnlyTheCurrentDestinationAndFeedsForward() {
        var state = reduce(
            WorkbenchNavState(destination = WorkbenchDestination.Feed),
            WorkbenchAction.OpenRoute(WorkbenchRoutes.thread("tieba", "42")),
        )
        state = reduce(state, WorkbenchAction.Back)

        assertEquals(WorkbenchDestination.Feed, state.destination)
        assertEquals(WorkbenchRoutes.Feed, state.topRoute.key)
        assertEquals(
            listOf(WorkbenchRoutes.thread("tieba", "42").key),
            state.forwardStacks[WorkbenchDestination.Feed]?.map { it.key },
        )

        state = reduce(state, WorkbenchAction.Forward)
        assertEquals(WorkbenchRoutes.thread("tieba", "42").key, state.topRoute.key)
        assertTrue(state.canGoBack)
    }

    @Test
    fun pushingAfterBackClearsForward() {
        var state = reduce(
            WorkbenchNavState(),
            WorkbenchAction.OpenRoute(WorkbenchRoutes.thread("tieba", "1")),
        )
        state = reduce(state, WorkbenchAction.Back)
        state = reduce(state, WorkbenchAction.OpenRoute(WorkbenchRoutes.thread("tieba", "2")))

        assertNull(state.forwardStacks[WorkbenchDestination.Home])
    }

    @Test
    fun backAtRootIsNoOpOnDesktopButReturnsToHomeOnPhone() {
        val desktopState = reduce(
            WorkbenchNavState(destination = WorkbenchDestination.Library),
            WorkbenchAction.Back,
            desktop,
        )
        assertEquals(WorkbenchDestination.Library, desktopState.destination)

        val phoneState = reduce(
            WorkbenchNavState(destination = WorkbenchDestination.Library),
            WorkbenchAction.Back,
            phone,
        )
        assertEquals(WorkbenchDestination.Home, phoneState.destination)
    }

    @Test
    fun backNeverPopsADestinationRoot() {
        val state = reduce(WorkbenchNavState(), WorkbenchAction.Back, phone)
        assertEquals(WorkbenchDestination.Home, state.destination)
        assertEquals(1, state.currentStack.size)
    }

    @Test
    fun deepLinkCreatesAndSelectsTheTargetDestinationStack() {
        val route = WorkbenchRoutes.thread("linuxdo", "777")
        val state = reduce(
            WorkbenchNavState(destination = WorkbenchDestination.Home),
            WorkbenchAction.DeepLink(route, WorkbenchDestination.Channels),
        )

        assertEquals(WorkbenchDestination.Channels, state.destination)
        assertEquals(route.key, state.topRoute.key)
        assertEquals(2, state.stackFor(WorkbenchDestination.Channels).size)
        assertEquals(1, state.stackFor(WorkbenchDestination.Home).size)
    }

    @Test
    fun deepLinkWithReplaceStackDropsUnrelatedDetailRoutes() {
        var state = reduce(
            WorkbenchNavState(destination = WorkbenchDestination.Channels),
            WorkbenchAction.OpenRoute(WorkbenchRoutes.thread("tieba", "1")),
        )
        assertEquals(2, state.stackFor(WorkbenchDestination.Channels).size)

        state = reduce(
            state,
            WorkbenchAction.DeepLink(
                route = WorkbenchRoutes.thread("nmb", "2"),
                destination = WorkbenchDestination.Channels,
                replaceStack = true,
            ),
        )
        assertEquals(2, state.stackFor(WorkbenchDestination.Channels).size)
        assertEquals(
            WorkbenchRoutes.thread("nmb", "2").key,
            state.topRoute.key,
        )
        assertEquals(
            WorkbenchRoutes.Channels,
            state.stackFor(WorkbenchDestination.Channels).first().name,
        )

        // A destination-root entry keeps exactly the root, not root + old detail.
        state = reduce(
            state,
            WorkbenchAction.DeepLink(
                route = WorkbenchRoutes.root(WorkbenchDestination.Inbox),
                destination = WorkbenchDestination.Inbox,
                replaceStack = true,
            ),
        )
        assertEquals(1, state.stackFor(WorkbenchDestination.Inbox).size)
        assertEquals(WorkbenchDestination.Inbox, state.destination)
    }

    @Test
    fun selectionAndScrollAreKeptPerDestinationAndRoute() {
        var state = reduce(
            WorkbenchNavState(),
            WorkbenchAction.OpenRoute(WorkbenchRoutes.thread("tieba", "1")),
        )
        state = reduce(state, WorkbenchAction.SelectItem("thread:tieba:1"))
        state = reduce(
            state,
            WorkbenchAction.RestoreScroll(
                WorkbenchRoutes.thread("tieba", "1").key,
                WorkbenchScrollAnchor("post-12", 240),
            ),
        )
        state = reduce(state, WorkbenchAction.SelectDestination(WorkbenchDestination.Inbox))
        state = reduce(state, WorkbenchAction.SelectItem("notice-4"))

        assertEquals("notice-4", state.selection[WorkbenchDestination.Inbox])
        assertEquals(
            "thread:tieba:1",
            state.selection[WorkbenchDestination.Home],
        )
        assertEquals(
            240,
            state.scroll[WorkbenchRoutes.thread("tieba", "1").key]?.offset,
        )
    }

    @Test
    fun listWidthClampsTo320And520AndPersistsPerWidthClass() {
        var state = reduce(
            WorkbenchNavState(),
            WorkbenchAction.SetListWidth(desktop, 900.dp),
        )
        assertEquals(520.dp, state.panes.listWidthFor(desktop))

        state = reduce(state, WorkbenchAction.SetListWidth(desktop, 200.dp))
        assertEquals(320.dp, state.panes.listWidthFor(desktop))

        state = reduce(state, WorkbenchAction.SetListWidth(desktop, 420.dp))
        state = reduce(state, WorkbenchAction.SetListWidth(ThreadWidthClassV2.Tablet, 340.dp))
        assertEquals(420.dp, state.panes.listWidthFor(desktop))
        assertEquals(340.dp, state.panes.listWidthFor(ThreadWidthClassV2.Tablet))
        assertEquals(380.dp, state.panes.listWidthFor(ThreadWidthClassV2.Studio))

        state = reduce(state, WorkbenchAction.ResetListWidth(desktop))
        assertEquals(380.dp, state.panes.listWidthFor(desktop))
    }

    @Test
    fun sourceColumnWidthClampsTo220And300AndResetsPerWidthClass() {
        var state = reduce(
            WorkbenchNavState(),
            WorkbenchAction.SetSourceColumnWidth(ThreadWidthClassV2.Studio, 999.dp),
        )
        assertEquals(300.dp, state.panes.sourceColumnWidthFor(ThreadWidthClassV2.Studio))

        state = reduce(
            state,
            WorkbenchAction.SetSourceColumnWidth(ThreadWidthClassV2.Studio, 10.dp),
        )
        assertEquals(220.dp, state.panes.sourceColumnWidthFor(ThreadWidthClassV2.Studio))

        state = reduce(
            state,
            WorkbenchAction.SetSourceColumnWidth(ThreadWidthClassV2.Studio, 280.dp),
        )
        state = reduce(
            state,
            WorkbenchAction.SetSourceColumnWidth(ThreadWidthClassV2.Desktop, 240.dp),
        )
        assertEquals(280.dp, state.panes.sourceColumnWidthFor(ThreadWidthClassV2.Studio))
        assertEquals(240.dp, state.panes.sourceColumnWidthFor(ThreadWidthClassV2.Desktop))
        // A class the user never dragged keeps the class default.
        assertEquals(260.dp, state.panes.sourceColumnWidthFor(ThreadWidthClassV2.Tablet))

        state = reduce(state, WorkbenchAction.ResetSourceColumnWidth(ThreadWidthClassV2.Studio))
        assertEquals(260.dp, state.panes.sourceColumnWidthFor(ThreadWidthClassV2.Studio))
        assertEquals(240.dp, state.panes.sourceColumnWidthFor(ThreadWidthClassV2.Desktop))
    }

    @Test
    fun sourceColumnBoundsKeepRoomForListAndReading() {
        val bounds = workbenchSourceColumnBounds(
            availableWidth = 1444.dp,
            min = 220.dp,
            max = 300.dp,
            minSplitWidth = 768.dp,
            handleWidth = 8.dp,
        )
        assertEquals(220.dp, bounds.start)
        assertEquals(300.dp, bounds.endInclusive)

        // At the studio minimum the column still has to leave the split intact,
        // so the upper bound shrinks below the 300dp maximum.
        val tight = workbenchSourceColumnBounds(
            availableWidth = 1000.dp,
            min = 220.dp,
            max = 300.dp,
            minSplitWidth = 768.dp,
            handleWidth = 8.dp,
        )
        assertEquals(224.dp, tight.endInclusive)
        // The exact fit: 220 + 8 + 768 = 996dp, so the split keeps both minimums.
        val exact = workbenchSourceColumnBounds(
            availableWidth = 996.dp,
            min = 220.dp,
            max = 300.dp,
            minSplitWidth = 768.dp,
            handleWidth = 8.dp,
        )
        assertEquals(220.dp, exact.start)
        assertEquals(220.dp, exact.endInclusive)
        // A window narrower than the minimum keeps the minimum and lets the split
        // clamp itself; the handle never reports a range that overflows the row.
        val tooNarrow = workbenchSourceColumnBounds(
            availableWidth = 200.dp,
            min = 220.dp,
            max = 300.dp,
            minSplitWidth = 768.dp,
            handleWidth = 8.dp,
        )
        assertEquals(200.dp, tooNarrow.start)
        assertEquals(200.dp, tooNarrow.endInclusive)
    }

    @Test
    fun listRatioUsesThePaneContentWidth() {
        val panes = WorkbenchPaneState()
        val ratio = panes.listRatioFor(ThreadWidthClassV2.Desktop, 1044.dp)
        assertEquals(380f / 1044f, ratio, 0.0001f)
        assertEquals(0.5f, panes.listRatioFor(ThreadWidthClassV2.Desktop, 0.dp))
    }

    @Test
    fun railAndSourceColumnToggleIndependently() {
        var state = reduce(WorkbenchNavState(), WorkbenchAction.ToggleRail)
        assertFalse(state.panes.railExpanded)
        state = reduce(state, WorkbenchAction.ToggleRail)
        assertTrue(state.panes.railExpanded)

        state = reduce(state, WorkbenchAction.ToggleSourceColumn)
        assertFalse(state.panes.sourceColumnVisible)
    }

    @Test
    fun sourceSelectionIsShellState() {
        val state = reduce(WorkbenchNavState(), WorkbenchAction.SelectSource("nmb"))
        assertEquals("nmb", state.sourceId)
    }

    @Test
    fun searchLadderClearsTheQueryBeforeClosing() {
        var state = reduce(WorkbenchNavState(), WorkbenchAction.OpenSearch)
        state = reduce(state, WorkbenchAction.UpdateSearchQuery("compose"))
        assertEquals("compose", state.search?.query)

        state = reduce(state, WorkbenchAction.Back)
        assertEquals("", state.search?.query)

        state = reduce(state, WorkbenchAction.Back)
        assertNull(state.search)
    }

    @Test
    fun paletteOpensAboveSearchAndBackClosesOnlyThePaletteFirst() {
        var state = reduce(WorkbenchNavState(), WorkbenchAction.OpenSearch)
        state = reduce(state, WorkbenchAction.OpenPalette)
        assertNull(state.search)
        assertEquals("", state.palette?.query)

        state = reduce(state, WorkbenchAction.UpdatePaletteQuery("设置"))
        state = reduce(state, WorkbenchAction.Back)
        assertNull(state.palette)
    }

    @Test
    fun openingARouteClosesOverlays() {
        var state = reduce(WorkbenchNavState(), WorkbenchAction.OpenPalette)
        state = reduce(state, WorkbenchAction.OpenRoute(WorkbenchRoutes.settings))
        assertNull(state.palette)
        assertEquals(WorkbenchRoutes.Settings, state.topRoute.name)
    }

    @Test
    fun breadcrumbNavigationPopsToTheClickedSegment() {
        var state = reduce(
            WorkbenchNavState(destination = WorkbenchDestination.Channels),
            WorkbenchAction.OpenRoute(WorkbenchRoutes.channel("tieba", "42")),
        )
        state = reduce(state, WorkbenchAction.OpenRoute(WorkbenchRoutes.thread("tieba", "9")))
        assertEquals(3, state.currentStack.size)

        state = reduce(state, WorkbenchAction.NavigateBreadcrumb(1))
        assertEquals(2, state.currentStack.size)
        assertEquals(WorkbenchRoutes.Channel, state.topRoute.name)

        state = reduce(state, WorkbenchAction.NavigateBreadcrumb(0))
        assertEquals(1, state.currentStack.size)
        assertEquals(WorkbenchRoutes.Channels, state.topRoute.key)
    }

    @Test
    fun routeKeysAreSemanticAndDeterministic() {
        val a = WorkbenchRoute("thread", mapOf("source" to "tieba", "thread" to "1"))
        val b = WorkbenchRoute("thread", mapOf("thread" to "1", "source" to "tieba"))
        assertEquals(a.key, b.key)
        assertEquals("thread:source=tieba:thread=1", a.key)
        assertEquals("home", WorkbenchRoutes.root(WorkbenchDestination.Home).key)
        assertFalse(a.key.contains("s_"))
    }

    @Test
    fun duplicateOpenOfTheTopRouteIsIgnored() {
        val route = WorkbenchRoutes.thread("tieba", "1")
        var state = reduce(WorkbenchNavState(), WorkbenchAction.OpenRoute(route))
        state = reduce(state, WorkbenchAction.OpenRoute(route))
        assertEquals(2, state.currentStack.size)
    }
}
