package ai.saniou.coreui.components.theme

import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * The five radii of the design board ladder (6 / 10 / 12 / 14 / 999).
 *
 * The names are the component contract; the values are the board's, so a button or a
 * sheet paints the same corner inside the reader and inside a legacy page
 * (`ThreadTokenConvergenceTest` asserts the parity with `design.tokens.ThreadRadius`).
 * No 18/20/24/28 and no `RoundedCornerShape(50)`.
 *
 * - [xs] 6 — badges, kbd (the board's smallest rung)
 * - [sm] 10 — inputs, buttons, media thumbs, popovers
 * - [md] 12 — cards and in-pane panels
 * - [lg] 14 — sheets, dialogs and the window plate
 * - [full] 999 — pills and avatars
 */
@Immutable
data class ThreadRadii(
    val xs: Dp = 6.dp,
    val sm: Dp = 10.dp,
    val md: Dp = 12.dp,
    val lg: Dp = 14.dp,
    val full: Dp = 999.dp,
) {
    /** 2dp focus ring offset expands the radius by 2. */
    fun focusRadius(base: Dp): Dp = base + 2.dp

    val xsShape: Shape get() = RoundedCornerShape(xs)
    val smShape: Shape get() = RoundedCornerShape(sm)
    val mdShape: Shape get() = RoundedCornerShape(md)
    val lgShape: Shape get() = RoundedCornerShape(lg)
    val fullShape: Shape get() = CircleShape
}

/** Provides the active radii; installed exactly once by [ThreadTheme]. */
val LocalThreadRadii = staticCompositionLocalOf { ThreadRadii() }
