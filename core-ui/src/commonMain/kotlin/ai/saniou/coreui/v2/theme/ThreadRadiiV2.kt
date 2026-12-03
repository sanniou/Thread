package ai.saniou.coreui.v2.theme

import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * The five radii from spec §2.7. No 18/20/24/28 and no `RoundedCornerShape(50)`.
 *
 * - [xs] 4 — badges, kbd
 * - [sm] 8 — inputs, buttons, media thumbs, popovers
 * - [md] 12 — the one surviving card (FeaturedTopic)
 * - [lg] 16 — sheets and dialogs
 * - [full] 999 — pills and avatars
 */
@Immutable
data class ThreadRadiiV2(
    val xs: Dp = 4.dp,
    val sm: Dp = 8.dp,
    val md: Dp = 12.dp,
    val lg: Dp = 16.dp,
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

/** Provides the active radii; installed exactly once by [ThreadThemeV2]. */
val LocalThreadRadiiV2 = staticCompositionLocalOf { ThreadRadiiV2() }
