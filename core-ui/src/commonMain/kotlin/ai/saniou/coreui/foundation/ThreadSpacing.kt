package ai.saniou.coreui.foundation

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Spacing scale for the whole product.
 *
 * Two layers are exposed:
 * - a numeric scale ([xxs] … [huge]) used for micro alignment;
 * - semantic values ([pageHorizontal], [pageVertical], [section], [cardPadding],
 *   [listGap]) that pages and patterns must use instead of inventing their own.
 *
 * Pick a variant with [compact], [comfortable] or [spacious]; `Theme.kt` maps the
 * user's interface density onto them. Do not construct ad-hoc copies in feature code.
 */
@Immutable
data class ThreadSpacing(
    val xxs: Dp = 2.dp,
    val xs: Dp = 4.dp,
    val sm: Dp = 8.dp,
    val md: Dp = 12.dp,
    val lg: Dp = 16.dp,
    val xl: Dp = 24.dp,
    val xxl: Dp = 32.dp,
    val huge: Dp = 40.dp,
    val pageHorizontal: Dp = 20.dp,
    val pageVertical: Dp = 18.dp,
    val section: Dp = 20.dp,
    val cardPadding: Dp = 16.dp,
    val listGap: Dp = 10.dp,
) {
    companion object {
        /** Tighter rhythm for compact interface density. */
        fun compact(): ThreadSpacing = ThreadSpacing(
            pageHorizontal = 12.dp,
            pageVertical = 12.dp,
            section = 12.dp,
            cardPadding = 12.dp,
            listGap = 6.dp,
        )

        /** Default rhythm; matches the comfortable interface density. */
        fun comfortable(): ThreadSpacing = ThreadSpacing()

        /** Airier rhythm for spacious interface density and wide reading surfaces. */
        fun spacious(): ThreadSpacing = ThreadSpacing(
            pageHorizontal = 28.dp,
            pageVertical = 24.dp,
            section = 28.dp,
            cardPadding = 20.dp,
            listGap = 16.dp,
        )
    }
}

/** Provides the active [ThreadSpacing]; always installed by `ThreadTheme`. */
val LocalThreadSpacing = staticCompositionLocalOf { ThreadSpacing.comfortable() }

/** Current spacing tokens: `MaterialTheme.spacing.lg`. */
val MaterialTheme.spacing: ThreadSpacing
    @Composable
    @ReadOnlyComposable
    get() = LocalThreadSpacing.current
