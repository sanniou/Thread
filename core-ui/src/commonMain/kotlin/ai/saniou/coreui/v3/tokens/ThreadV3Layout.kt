package ai.saniou.coreui.v3.tokens

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Fixed geometry from the contract (§1–§4). Kept beside the tokens so components
 * never carry their own `56.dp` / `560.dp` literals; the static no-magic-number
 * guard can then treat `v3/primitives` as literal-free.
 */
object ThreadV3Layout {
    /** Every interactive control keeps a 44×44 hit target (contract §3). */
    val minTouchTarget: Dp = 44.dp

    /** Page/section toolbar; title shrinks from `title` to `heading` on scroll. */
    val toolbarHeight: Dp = 56.dp

    /** Desktop sheet is 560 wide at most, bottom sheet full width (contract §4). */
    val sheetMaxWidth: Dp = 560.dp

    /** Dialog is 480 wide at most (contract §4). */
    val dialogMaxWidth: Dp = 480.dp

    /** Empty/error copy stops at 480 so a display headline never runs full width. */
    val emptyMaxWidth: Dp = 480.dp

    /** Multiline field starts at two comfortable rows. */
    val multilineFieldMin: Dp = 88.dp

    /** Icon size for the 20dp line icon set (contract §3). */
    val icon: Dp = 20.dp

    /** Unread dot; 8dp is a graphic, its row carries the hit target. */
    val unreadDot: Dp = 8.dp

    /** Member/notification avatar inside a row. */
    val rowAvatar: Dp = 32.dp

    /** Compact avatar of a topic row and a reader byline. */
    val avatarSmall: Dp = 28.dp

    /** Right-edge floor rail: 16dp hit strip around a 2dp track (contract §8.3). */
    val floorRailWidth: Dp = 16.dp
    val floorRailTrack: Dp = 2.dp
    val floorRailTick: Dp = 10.dp

    /** Vertical travel of the 180ms reader topic swap (contract §5). */
    val readerSwapShift: Dp = 6.dp

    /** Skeleton block that matches a two-line list row. */
    val skeletonBlock: Dp = 88.dp

    /** Single soft shadow layer under a sheet/dialog (contract §3). */
    val overlayShadow: Dp = 1.dp

    /** Bottom sheets cover at most this fraction of a narrow window. */
    const val bottomSheetHeightFraction: Float = 0.92f

    // ---- shell geometry (contract §1 / §8) -------------------------------------------------

    /** Our own window chrome: a 44dp drag strip that also hosts the window controls. */
    val titleBarHeight: Dp = 44.dp

    /** Left rail: labelled at ≥1440, icon-only below (contract §1). */
    val railWide: Dp = 236.dp
    val railCompact: Dp = 72.dp

    /** Channels workspace columns: directory 236, topic list 300 / 320 on wide screens. */
    val channelDirectoryWidth: Dp = 236.dp
    val topicListWidth: Dp = 300.dp
    val topicListWidthWide: Dp = 320.dp

    /**
     * Feed workspace columns: the list flexes with the window but stops growing at 720, so a
     * wide screen gives the extra width to the reader instead of a 1200dp row of text.
     */
    val feedListMaxWidth: Dp = 720.dp

    /** Below this a feed row can no longer hold two lines of title plus its meta line. */
    val feedListMinWidth: Dp = 320.dp

    /** Shell breakpoints, measured on the window width (contract §1). */
    val breakpointTwoPane: Dp = 720.dp
    val breakpointThreePane: Dp = 1024.dp
    val breakpointWideRail: Dp = 1440.dp
}

/**
 * Reader measure of contract §2: at most 68 characters of body text.
 *
 * The ceiling is derived from the *body step itself* instead of a frozen dp literal: a
 * Latin glyph averages ~0.52em, so 68 characters stop at 68 × 0.52 × fontSize. At the
 * default 14sp body that is ≈496dp, and a theme that grows the body step widens the
 * measure with it. It is a ceiling, not a width — a narrower pane keeps its own width
 * and only the excess becomes whitespace.
 */
@Composable
fun v3ReadingMeasure(
    characters: Int = 68,
    style: TextStyle = ThreadV3Theme.typography.body,
): Dp {
    val density = LocalDensity.current
    return remember(style.fontSize, characters, density) {
        with(density) { (style.fontSize * (characters * V3_AVERAGE_LATIN_EM)).toDp() }
    }
}

private const val V3_AVERAGE_LATIN_EM = 0.52f
