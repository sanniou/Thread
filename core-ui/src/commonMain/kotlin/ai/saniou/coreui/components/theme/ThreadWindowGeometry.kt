package ai.saniou.coreui.components.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Width classes from spec §3.1. Boundaries are inclusive lower bounds. */
enum class ThreadWidthClass { Phone, Tablet, Desktop, Studio }

/**
 * Which chrome carries the five destinations.
 *
 * [Auto] keeps the width rule (rail from tablet up, bottom bar on phone); [Rail] and
 * [BottomBar] are explicit reader choices. Pane composition never follows this value:
 * the three-pane desktop stays three panes even with a bottom bar.
 */
enum class ThreadNavLayout { Auto, Rail, BottomBar }

/** Height classes from spec §3.1. [Short] hides the filter bar and sheet chrome. */
enum class ThreadHeightClass { Short, Tall }

/**
 * Pane dimensions and overlay sizes for one width class (spec §3.2, §3.3).
 *
 * Split panes are the only consumers of these values; a single-pane phone still
 * reads them for sheet/dialog widths so nothing re-invents magic numbers.
 */
@Immutable
data class ThreadPaneGeometry(
    // 72 rather than 68: a 44dp touch target centred in the rail needs 14dp of breathing
    // room on each side, and the extra 4dp is what makes the icon column read as a rail
    // instead of a cramped strip.
    val railCollapsed: Dp = 72.dp,
    val railExpanded: Dp = 236.dp,
    val usesExpandedRail: Boolean = false,
    val sourceColumnMin: Dp = 220.dp,
    val sourceColumnDefault: Dp = 260.dp,
    val sourceColumnMax: Dp = 300.dp,
    val listMin: Dp = 320.dp,
    val listDefault: Dp = 340.dp,
    val listMax: Dp = 520.dp,
    val readingMin: Dp = 440.dp,
    val readingContentMax: Dp = 720.dp,
    val readingPaneMax: Dp = 804.dp,
    val splitterLine: Dp = 1.dp,
    val splitterHit: Dp = 8.dp,
    val headerHeight: Dp = 56.dp,
    val filterBarHeight: Dp = 40.dp,
    val bottomBarHeight: Dp = 56.dp,
    val composerCollapsed: Dp = 64.dp,
    val composerExpanded: Dp = 220.dp,
    val composerMaxHeightFraction: Float = 0.6f,
    val sheetMaxHeightFraction: Float = 0.92f,
    val dialogWidth: Dp = 560.dp,
    val panelWidth: Dp = 420.dp,
    val commandPaletteWidth: Dp = 640.dp,
    val commandPaletteMaxHeight: Dp = 560.dp,
) {
    /** Minimum width that fits rail + list + reading without collapsing a pane. */
    val minThreePaneWidth: Dp
        get() = railExpanded + listMin + readingMin

    /** Minimum width that fits the collapsed rail + list + reading. */
    val minTwoPaneWidth: Dp
        get() = railCollapsed + listMin + readingMin
}

/**
 * One immutable window classification, computed once above theme installation
 * and provided through [LocalThreadWindowGeometry].
 *
 * This intentionally replaces the old two-stage `ThreadAdaptiveWindow` flow that
 * re-provided spacing after `ThreadTheme` had already baked in default values.
 */
@Immutable
data class ThreadWindowGeometry(
    val width: Dp,
    val height: Dp,
    val widthClass: ThreadWidthClass,
    val heightClass: ThreadHeightClass,
    val panes: ThreadPaneGeometry = threadPaneGeometry(widthClass),
    /** Reader override for the navigation chrome; [ThreadNavLayout.Auto] by default. */
    val navLayout: ThreadNavLayout = ThreadNavLayout.Auto,
) {
    val isPhone: Boolean get() = widthClass == ThreadWidthClass.Phone
    val isTablet: Boolean get() = widthClass == ThreadWidthClass.Tablet
    val isDesktop: Boolean get() = widthClass == ThreadWidthClass.Desktop
    val isStudio: Boolean get() = widthClass == ThreadWidthClass.Studio
    val isShort: Boolean get() = heightClass == ThreadHeightClass.Short

    /** 1 phone, 2 tablet, 3 desktop, 4 studio. */
    val paneCount: Int get() = when (widthClass) {
        ThreadWidthClass.Phone -> 1
        ThreadWidthClass.Tablet -> 2
        ThreadWidthClass.Desktop -> 3
        ThreadWidthClass.Studio -> 4
    }

    val usesBottomBar: Boolean get() = showsBottomBar

    /** Rail chrome: automatic on tablet+, or the reader's explicit rail choice. */
    val showsRail: Boolean get() = when (navLayout) {
        ThreadNavLayout.Auto -> !isPhone
        ThreadNavLayout.Rail -> true
        ThreadNavLayout.BottomBar -> false
    }

    /** Bottom-bar chrome: automatic on phone, or the reader's explicit choice. */
    val showsBottomBar: Boolean get() = when (navLayout) {
        ThreadNavLayout.Auto -> isPhone
        ThreadNavLayout.Rail -> false
        ThreadNavLayout.BottomBar -> true
    }

    /** Rail labels only from desktop upward; a phone rail stays icon-only. */
    val showsRailLabels: Boolean
        get() = showsRail &&
            (widthClass == ThreadWidthClass.Desktop || isStudio)

    val showsSourceColumn: Boolean get() = isStudio

    /** List-detail exists on every class above phone. */
    val supportsListDetail: Boolean get() = !isPhone

    /** Phone sheets are bottom sheets; wider classes use dialogs/panels. */
    val sheetsAsDialogs: Boolean get() = !isPhone

    /** Large page title only on phone; wider classes use the 20/600 inline title. */
    val usesLargePageTitle: Boolean get() = isPhone

    /** Unread column revealed only from studio upward. */
    val showsUnreadColumn: Boolean get() = isStudio

    fun pageGutter(spacing: ThreadSpacing): Dp = spacing.pageGutter(this)

    /** Reading pane width available after the rail and list pane. */
    val readingPaneWidth: Dp
        get() = (width - (if (showsRailLabels) panes.railExpanded else {
            if (showsRail) panes.railCollapsed else 0.dp
        }) - panes.listDefault).coerceAtLeast(panes.readingMin)

    companion object {
        /** Preview/test default: the smallest desktop window. */
        val Default: ThreadWindowGeometry = classifyThreadWindow(1280.dp, 800.dp)

        val Phone: ThreadWindowGeometry = classifyThreadWindow(392.dp, 844.dp)
        val Tablet: ThreadWindowGeometry = classifyThreadWindow(1024.dp, 768.dp)
        val Desktop: ThreadWindowGeometry = Default
        val Studio: ThreadWindowGeometry = classifyThreadWindow(1728.dp, 1080.dp)
    }
}

/** Classifies a width in dp; breakpoints are min-widths from spec §3.1. */
fun threadWidthClass(width: Dp): ThreadWidthClass = when {
    width < 840.dp -> ThreadWidthClass.Phone
    width < 1280.dp -> ThreadWidthClass.Tablet
    width < 1680.dp -> ThreadWidthClass.Desktop
    else -> ThreadWidthClass.Studio
}

/** Short windows (< 560dp) hide the list filter bar and collapse large titles. */
fun threadHeightClass(height: Dp): ThreadHeightClass =
    if (height < 560.dp) ThreadHeightClass.Short else ThreadHeightClass.Tall

fun threadPaneGeometry(widthClass: ThreadWidthClass): ThreadPaneGeometry = when (widthClass) {
    ThreadWidthClass.Phone -> ThreadPaneGeometry(
        usesExpandedRail = false,
        listDefault = 0.dp,
    )

    ThreadWidthClass.Tablet -> ThreadPaneGeometry(
        usesExpandedRail = false,
        listDefault = 340.dp,
        dialogWidth = 560.dp,
        panelWidth = 420.dp,
    )

    ThreadWidthClass.Desktop -> ThreadPaneGeometry(
        usesExpandedRail = true,
        listDefault = 380.dp,
        dialogWidth = 640.dp,
        panelWidth = 440.dp,
    )

    ThreadWidthClass.Studio -> ThreadPaneGeometry(
        usesExpandedRail = true,
        listDefault = 380.dp,
        dialogWidth = 640.dp,
        panelWidth = 440.dp,
    )
}

fun classifyThreadWindow(
    width: Dp,
    height: Dp,
    navLayout: ThreadNavLayout = ThreadNavLayout.Auto,
): ThreadWindowGeometry {
    val widthClass = threadWidthClass(width)
    return ThreadWindowGeometry(
        width = width,
        height = height,
        widthClass = widthClass,
        heightClass = threadHeightClass(height),
        panes = threadPaneGeometry(widthClass),
        navLayout = navLayout,
    )
}

/**
 * The single window geometry local. The shell classifies the real constraints
 * once, **above** `ThreadTheme`, and provides this local; components read it
 * through [ThreadTheme.window]. Do not re-provide it inside a page.
 */
val LocalThreadWindowGeometry = staticCompositionLocalOf { ThreadWindowGeometry.Default }
