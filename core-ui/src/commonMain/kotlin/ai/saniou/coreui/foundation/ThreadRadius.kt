package ai.saniou.coreui.foundation

import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Corner radius scale.
 *
 * Defaults are fixed product decisions: cards use [lg], inputs use [md],
 * chips use [full].
 */
@Immutable
data class ThreadRadius(
    val xs: Dp = 6.dp,
    val sm: Dp = 10.dp,
    val md: Dp = 14.dp,
    val lg: Dp = 18.dp,
    val xl: Dp = 24.dp,
    val full: Dp = 999.dp,
) {
    /** Shape for cards and grouped surfaces. */
    fun cardShape(): Shape = RoundedCornerShape(lg)

    /** Shape for text fields and other framed inputs. */
    fun inputShape(): Shape = RoundedCornerShape(md)

    /** Shape for chips, badges and tags. */
    fun chipShape(): Shape = CircleShape

    /** Shape for sheets and dialogs. */
    fun sheetShape(): Shape = RoundedCornerShape(xl)
}

/** Provides the active [ThreadRadius]; always installed by `ThreadTheme`. */
val LocalThreadRadius = staticCompositionLocalOf { ThreadRadius() }

/** Current radius tokens: `MaterialTheme.threadRadius.cardShape()`. */
val MaterialTheme.threadRadius: ThreadRadius
    @Composable
    @ReadOnlyComposable
    get() = LocalThreadRadius.current
