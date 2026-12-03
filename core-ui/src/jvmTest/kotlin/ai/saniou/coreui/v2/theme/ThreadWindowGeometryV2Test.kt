package ai.saniou.coreui.v2.theme

import ai.saniou.coreui.v2.patterns.threadClampSplitRatio
import ai.saniou.coreui.v2.patterns.threadSplitRatioBounds
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Window classification and pane geometry invariants from spec §3.
 *
 * The layout contract only works if the smallest window of a class can actually
 * fit its panes; these assertions catch a breakpoint edit that would silently
 * collapse the reading pane.
 */
class ThreadWindowGeometryV2Test {

    @Test
    fun widthBreakpointsMatchSpec() {
        assertEquals(ThreadWidthClassV2.Phone, threadWidthClassV2(839.dp))
        assertEquals(ThreadWidthClassV2.Tablet, threadWidthClassV2(840.dp))
        assertEquals(ThreadWidthClassV2.Tablet, threadWidthClassV2(1279.dp))
        assertEquals(ThreadWidthClassV2.Desktop, threadWidthClassV2(1280.dp))
        assertEquals(ThreadWidthClassV2.Desktop, threadWidthClassV2(1679.dp))
        assertEquals(ThreadWidthClassV2.Studio, threadWidthClassV2(1680.dp))
    }

    @Test
    fun heightBreakpointsMatchSpec() {
        assertEquals(ThreadHeightClassV2.Short, threadHeightClassV2(559.dp))
        assertEquals(ThreadHeightClassV2.Tall, threadHeightClassV2(560.dp))
    }

    @Test
    fun geometryDerivesPaneCountAndAffordances() {
        val phone = classifyThreadWindowV2(392.dp, 844.dp)
        val tablet = classifyThreadWindowV2(1024.dp, 768.dp)
        val desktop = classifyThreadWindowV2(1280.dp, 800.dp)
        val studio = classifyThreadWindowV2(1728.dp, 1080.dp)

        assertEquals(listOf(1, 2, 3, 4), listOf(phone, tablet, desktop, studio).map { it.paneCount })
        assertTrue(phone.usesBottomBar)
        assertTrue(!phone.supportsListDetail)
        assertTrue(!phone.sheetsAsDialogs)
        assertTrue(tablet.supportsListDetail)
        assertTrue(desktop.showsRailLabels)
        assertTrue(!tablet.showsRailLabels)
        assertTrue(studio.showsSourceColumn)
        assertTrue(studio.showsUnreadColumn)
        assertTrue(phone.usesLargePageTitle)
        assertTrue(!desktop.usesLargePageTitle)
    }

    @Test
    fun desktopAndTabletMinimumsFitThePaneContract() {
        val tablet = threadPaneGeometryV2(ThreadWidthClassV2.Tablet)
        val desktop = threadPaneGeometryV2(ThreadWidthClassV2.Desktop)
        // Tablet: 68 rail + 320 list + 440 reading = 828 <= 840
        assertTrue(tablet.minTwoPaneWidth <= 840.dp)
        // Desktop: 236 rail + 320 list + 440 reading = 996 < 1280
        assertTrue(desktop.minThreePaneWidth < 1280.dp)
        assertTrue(desktop.listMin >= 320.dp)
        assertTrue(desktop.readingMin >= 440.dp)
        assertTrue(desktop.listDefault in desktop.listMin..desktop.listMax)
        assertTrue(desktop.sourceColumnDefault in desktop.sourceColumnMin..desktop.sourceColumnMax)
    }

    @Test
    fun splitRatioBoundsRespectBothMinimums() {
        val bounds = threadSplitRatioBounds(
            totalWidth = 900.dp,
            minFirst = 320.dp,
            minSecond = 440.dp,
            splitterWidth = 8.dp,
        )
        assertEquals(320f / 900f, bounds.start, absoluteTolerance = 0.0001f)
        assertEquals(1f - 448f / 900f, bounds.endInclusive, absoluteTolerance = 0.0001f)
        assertEquals(bounds.start, threadClampSplitRatio(0.01f, 900.dp, 320.dp, 440.dp, 8.dp))
        assertEquals(bounds.endInclusive, threadClampSplitRatio(0.99f, 900.dp, 320.dp, 440.dp, 8.dp))
        assertEquals(0.5f, threadClampSplitRatio(0.5f, 900.dp, 320.dp, 440.dp, 8.dp))
    }

    @Test
    fun impossibleSplitKeepsAFullRangeForTheShellToCollapse() {
        val bounds = threadSplitRatioBounds(
            totalWidth = 600.dp,
            minFirst = 320.dp,
            minSecond = 440.dp,
            splitterWidth = 8.dp,
        )
        assertEquals(0f, bounds.start)
        assertEquals(1f, bounds.endInclusive)
    }

    @Test
    fun shortWindowCollapsesChromeButKeepsPaneSizes() {
        val shortPhone = classifyThreadWindowV2(700.dp, 400.dp)
        assertTrue(shortPhone.isShort)
        assertEquals(ThreadWidthClassV2.Phone, shortPhone.widthClass)
        assertEquals(320.dp, shortPhone.panes.listMin)
    }
}
