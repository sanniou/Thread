package ai.saniou.coreui.v3.tokens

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
     * Reader measure of contract §2: at most 68 characters of body text.
     *
     * The body step is 14sp; a CJK glyph is one em and a Latin glyph averages ~0.52em,
     * so 68 characters stop at 68 × 0.52 × 14sp ≈ 496dp. The measure is a ceiling, not a
     * width: a narrower pane keeps its own width and only the excess becomes whitespace.
     */
    val readingMeasure: Dp = 496.dp

    /** Shell breakpoints, measured on the window width (contract §1). */
    val breakpointTwoPane: Dp = 720.dp
    val breakpointThreePane: Dp = 1024.dp
    val breakpointWideRail: Dp = 1440.dp
}
