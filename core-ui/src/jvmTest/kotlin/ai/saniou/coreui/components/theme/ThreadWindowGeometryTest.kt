package ai.saniou.coreui.components.theme

import ai.saniou.coreui.components.patterns.threadClampSplitRatio
import ai.saniou.coreui.components.patterns.threadSplitRatioBounds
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
class ThreadWindowGeometryTest {

    @Test
    fun widthBreakpointsMatchSpec() {
        assertEquals(ThreadWidthClass.Phone, threadWidthClass(839.dp))
        assertEquals(ThreadWidthClass.Tablet, threadWidthClass(840.dp))
        assertEquals(ThreadWidthClass.Tablet, threadWidthClass(1279.dp))
        assertEquals(ThreadWidthClass.Desktop, threadWidthClass(1280.dp))
        assertEquals(ThreadWidthClass.Desktop, threadWidthClass(1679.dp))
        assertEquals(ThreadWidthClass.Studio, threadWidthClass(1680.dp))
    }

    @Test
    fun heightBreakpointsMatchSpec() {
        assertEquals(ThreadHeightClass.Short, threadHeightClass(559.dp))
        assertEquals(ThreadHeightClass.Tall, threadHeightClass(560.dp))
    }

    @Test
    fun geometryDerivesPaneCountAndAffordances() {
        val phone = classifyThreadWindow(392.dp, 844.dp)
        val tablet = classifyThreadWindow(1024.dp, 768.dp)
        val desktop = classifyThreadWindow(1280.dp, 800.dp)
        val studio = classifyThreadWindow(1728.dp, 1080.dp)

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
        val tablet = threadPaneGeometry(ThreadWidthClass.Tablet)
        val desktop = threadPaneGeometry(ThreadWidthClass.Desktop)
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
        val shortPhone = classifyThreadWindow(700.dp, 400.dp)
        assertTrue(shortPhone.isShort)
        assertEquals(ThreadWidthClass.Phone, shortPhone.widthClass)
        assertEquals(320.dp, shortPhone.panes.listMin)
    }
}
