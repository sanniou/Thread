package ai.saniou.coreui.foundation

import ai.saniou.coreui.theme.Typography as ThreadBaselineTypography
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/**
 * Semantic text roles derived from the Material 3 [Typography] scale.
 *
 * Nothing is re-declared: every style is a `copy` of a Material role, so font
 * family, line height and letter spacing stay owned by `theme/Type.kt`.
 */
@Immutable
data class ThreadTextStyles(
    val pageTitle: TextStyle,
    val sectionTitle: TextStyle,
    val cardTitle: TextStyle,
    val body: TextStyle,
    val bodyStrong: TextStyle,
    val meta: TextStyle,
    val caption: TextStyle,
    val code: TextStyle,
    val quote: TextStyle,
    val metric: TextStyle,
    val label: TextStyle,
) {
    companion object {
        /** Derives the semantic roles from a Material 3 typography set. */
        fun from(typography: Typography): ThreadTextStyles = ThreadTextStyles(
            pageTitle = typography.headlineMedium,
            sectionTitle = typography.titleLarge,
            cardTitle = typography.titleMedium,
            body = typography.bodyLarge,
            bodyStrong = typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold),
            meta = typography.bodySmall,
            caption = typography.labelSmall,
            code = typography.bodyMedium.copy(
                fontFamily = FontFamily.Monospace,
                fontSize = 13.sp,
                lineHeight = 20.sp,
            ),
            quote = typography.bodyLarge.copy(fontStyle = FontStyle.Italic),
            metric = typography.headlineSmall,
            label = typography.labelMedium,
        )

        /** Roles derived from the product's own typography scale. */
        val Default: ThreadTextStyles = from(ThreadBaselineTypography)
    }
}

/** Provides the active [ThreadTextStyles]; always installed by `ThreadTheme`. */
val LocalThreadTextStyles = staticCompositionLocalOf { ThreadTextStyles.Default }

/** Current semantic text roles: `MaterialTheme.threadTextStyles.cardTitle`. */
val MaterialTheme.threadTextStyles: ThreadTextStyles
    @Composable
    @ReadOnlyComposable
    get() = LocalThreadTextStyles.current
