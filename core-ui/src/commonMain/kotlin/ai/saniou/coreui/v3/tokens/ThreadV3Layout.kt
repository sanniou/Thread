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
}
