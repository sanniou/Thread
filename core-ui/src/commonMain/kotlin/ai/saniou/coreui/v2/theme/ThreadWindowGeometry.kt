package ai.saniou.coreui.v2.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Width classes from spec §3.1. Boundaries are inclusive lower bounds. */
enum class ThreadWidthClassV2 { Phone, Tablet, Desktop, Studio }

/**
 * Which chrome carries the five destinations.
 *
 * [Auto] keeps the width rule (rail from tablet up, bottom bar on phone); [Rail] and
 * [BottomBar] are explicit reader choices. Pane composition never follows this value:
 * the three-pane desktop stays three panes even with a bottom bar.
 */
enum class ThreadNavLayoutV2 { Auto, Rail, BottomBar }

/** Height classes from spec §3.1. [Short] hides the filter bar and sheet chrome. */
enum class ThreadHeightClassV2 { Short, Tall }

/**
 * Pane dimensions and overlay sizes for one width class (spec §3.2, §3.3).
 *
 * Split panes are the only consumers of these values; a single-pane phone still
 * reads them for sheet/dialog widths so nothing re-invents magic numbers.
 */
@Immutable
data class ThreadPaneGeometryV2(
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
data class ThreadWindowGeometryV2(
    val width: Dp,
    val height: Dp,
    val widthClass: ThreadWidthClassV2,
    val heightClass: ThreadHeightClassV2,
    val panes: ThreadPaneGeometryV2 = threadPaneGeometryV2(widthClass),
    /** Reader override for the navigation chrome; [ThreadNavLayoutV2.Auto] by default. */
    val navLayout: ThreadNavLayoutV2 = ThreadNavLayoutV2.Auto,
) {
    val isPhone: Boolean get() = widthClass == ThreadWidthClassV2.Phone
    val isTablet: Boolean get() = widthClass == ThreadWidthClassV2.Tablet
    val isDesktop: Boolean get() = widthClass == ThreadWidthClassV2.Desktop
    val isStudio: Boolean get() = widthClass == ThreadWidthClassV2.Studio
    val isShort: Boolean get() = heightClass == ThreadHeightClassV2.Short

    /** 1 phone, 2 tablet, 3 desktop, 4 studio. */
    val paneCount: Int get() = when (widthClass) {
        ThreadWidthClassV2.Phone -> 1
        ThreadWidthClassV2.Tablet -> 2
        ThreadWidthClassV2.Desktop -> 3
        ThreadWidthClassV2.Studio -> 4
    }

    val usesBottomBar: Boolean get() = showsBottomBar

    /** Rail chrome: automatic on tablet+, or the reader's explicit rail choice. */
    val showsRail: Boolean get() = when (navLayout) {
        ThreadNavLayoutV2.Auto -> !isPhone
        ThreadNavLayoutV2.Rail -> true
        ThreadNavLayoutV2.BottomBar -> false
    }

    /** Bottom-bar chrome: automatic on phone, or the reader's explicit choice. */
    val showsBottomBar: Boolean get() = when (navLayout) {
        ThreadNavLayoutV2.Auto -> isPhone
        ThreadNavLayoutV2.Rail -> false
        ThreadNavLayoutV2.BottomBar -> true
    }

    /** Rail labels only from desktop upward; a phone rail stays icon-only. */
    val showsRailLabels: Boolean
        get() = showsRail &&
            (widthClass == ThreadWidthClassV2.Desktop || isStudio)

    val showsSourceColumn: Boolean get() = isStudio

    /** List-detail exists on every class above phone. */
    val supportsListDetail: Boolean get() = !isPhone

    /** Phone sheets are bottom sheets; wider classes use dialogs/panels. */
    val sheetsAsDialogs: Boolean get() = !isPhone

    /** Large page title only on phone; wider classes use the 20/600 inline title. */
    val usesLargePageTitle: Boolean get() = isPhone

    /** Unread column revealed only from studio upward. */
    val showsUnreadColumn: Boolean get() = isStudio

    fun pageGutter(spacing: ThreadSpacingV2): Dp = spacing.pageGutter(this)

    /** Reading pane width available after the rail and list pane. */
    val readingPaneWidth: Dp
        get() = (width - (if (showsRailLabels) panes.railExpanded else {
            if (showsRail) panes.railCollapsed else 0.dp
        }) - panes.listDefault).coerceAtLeast(panes.readingMin)

    companion object {
        /** Preview/test default: the smallest desktop window. */
        val Default: ThreadWindowGeometryV2 = classifyThreadWindowV2(1280.dp, 800.dp)

        val Phone: ThreadWindowGeometryV2 = classifyThreadWindowV2(392.dp, 844.dp)
        val Tablet: ThreadWindowGeometryV2 = classifyThreadWindowV2(1024.dp, 768.dp)
        val Desktop: ThreadWindowGeometryV2 = Default
        val Studio: ThreadWindowGeometryV2 = classifyThreadWindowV2(1728.dp, 1080.dp)
    }
}

/** Classifies a width in dp; breakpoints are min-widths from spec §3.1. */
fun threadWidthClassV2(width: Dp): ThreadWidthClassV2 = when {
    width < 840.dp -> ThreadWidthClassV2.Phone
    width < 1280.dp -> ThreadWidthClassV2.Tablet
    width < 1680.dp -> ThreadWidthClassV2.Desktop
    else -> ThreadWidthClassV2.Studio
}

/** Short windows (< 560dp) hide the list filter bar and collapse large titles. */
fun threadHeightClassV2(height: Dp): ThreadHeightClassV2 =
    if (height < 560.dp) ThreadHeightClassV2.Short else ThreadHeightClassV2.Tall

fun threadPaneGeometryV2(widthClass: ThreadWidthClassV2): ThreadPaneGeometryV2 = when (widthClass) {
    ThreadWidthClassV2.Phone -> ThreadPaneGeometryV2(
        usesExpandedRail = false,
        listDefault = 0.dp,
    )

    ThreadWidthClassV2.Tablet -> ThreadPaneGeometryV2(
        usesExpandedRail = false,
        listDefault = 340.dp,
        dialogWidth = 560.dp,
        panelWidth = 420.dp,
    )

    ThreadWidthClassV2.Desktop -> ThreadPaneGeometryV2(
        usesExpandedRail = true,
        listDefault = 380.dp,
        dialogWidth = 640.dp,
        panelWidth = 440.dp,
    )

    ThreadWidthClassV2.Studio -> ThreadPaneGeometryV2(
        usesExpandedRail = true,
        listDefault = 380.dp,
        dialogWidth = 640.dp,
        panelWidth = 440.dp,
    )
}

fun classifyThreadWindowV2(
    width: Dp,
    height: Dp,
    navLayout: ThreadNavLayoutV2 = ThreadNavLayoutV2.Auto,
): ThreadWindowGeometryV2 {
    val widthClass = threadWidthClassV2(width)
    return ThreadWindowGeometryV2(
        width = width,
        height = height,
        widthClass = widthClass,
        heightClass = threadHeightClassV2(height),
        panes = threadPaneGeometryV2(widthClass),
        navLayout = navLayout,
    )
}

/**
 * The single window geometry local. The shell classifies the real constraints
 * once, **above** `ThreadThemeV2`, and provides this local; components read it
 * through [ThreadThemeV2.window]. Do not re-provide it inside a page.
 */
val LocalThreadWindowGeometry = staticCompositionLocalOf { ThreadWindowGeometryV2.Default }
