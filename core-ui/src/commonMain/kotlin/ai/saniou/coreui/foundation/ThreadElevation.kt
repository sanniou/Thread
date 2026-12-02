package ai.saniou.coreui.foundation

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Shadow elevation scale.
 *
 * The product is deliberately flat: desktop surfaces use [none] plus a hairline
 * border, [low] is reserved for raised cards, and [medium]/[high] for overlays.
 */
@Immutable
data class ThreadElevation(
    val none: Dp = 0.dp,
    val low: Dp = 1.dp,
    val medium: Dp = 3.dp,
    val high: Dp = 6.dp,
)

/** Provides the active [ThreadElevation]; always installed by `ThreadTheme`. */
val LocalThreadElevation = staticCompositionLocalOf { ThreadElevation() }

/** Current elevation tokens: `MaterialTheme.threadElevation.low`. */
val MaterialTheme.threadElevation: ThreadElevation
    @Composable
    @ReadOnlyComposable
    get() = LocalThreadElevation.current
