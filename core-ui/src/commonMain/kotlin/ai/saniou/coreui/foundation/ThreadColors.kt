package ai.saniou.coreui.foundation

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/**
 * Semantic colors layered on top of the Material 3 scheme.
 *
 * Material 3 has no role for success, warning, info, focus or skeletons; pages
 * previously used teal/green literals for those. Read them from
 * `MaterialTheme.threadColors` instead of hardcoding.
 */
@Immutable
data class ThreadColors(
    val success: Color,
    val onSuccess: Color,
    val successContainer: Color,
    val onSuccessContainer: Color,
    val warning: Color,
    val onWarning: Color,
    val warningContainer: Color,
    val onWarningContainer: Color,
    val info: Color,
    val onInfo: Color,
    val infoContainer: Color,
    val link: Color,
    val focusRing: Color,
    val selection: Color,
    val overlayScrim: Color,
    val skeleton: Color,
    val readingSurface: Color,
) {
    companion object {
        val Light = ThreadColors(
            success = Color(0xFF0F766E),
            onSuccess = Color.White,
            successContainer = Color(0xFFCCFBF1),
            onSuccessContainer = Color(0xFF042F2E),
            warning = Color(0xFFB45309),
            onWarning = Color.White,
            warningContainer = Color(0xFFFEF3C7),
            onWarningContainer = Color(0xFF78350F),
            info = Color(0xFF1D4ED8),
            onInfo = Color.White,
            infoContainer = Color(0xFFDBEAFE),
            link = Color(0xFF4338CA),
            focusRing = Color(0xFF4F46E5),
            selection = Color(0x334F46E5),
            overlayScrim = Color(0x66000000),
            skeleton = Color(0xFFE7E9F0),
            readingSurface = Color(0xFFFBFCFF),
        )

        val Dark = ThreadColors(
            success = Color(0xFF5EEAD4),
            onSuccess = Color(0xFF042F2E),
            successContainer = Color(0xFF115E59),
            onSuccessContainer = Color(0xFFCCFBF1),
            warning = Color(0xFFFBBF24),
            onWarning = Color(0xFF422006),
            warningContainer = Color(0xFF78350F),
            onWarningContainer = Color(0xFFFEF3C7),
            info = Color(0xFF93C5FD),
            onInfo = Color(0xFF0B1220),
            infoContainer = Color(0xFF1E3A8A),
            link = Color(0xFFA5B4FC),
            focusRing = Color(0xFFA5B4FC),
            selection = Color(0x40A5B4FC),
            overlayScrim = Color(0x99000000),
            skeleton = Color(0xFF232A38),
            readingSurface = Color(0xFF141924),
        )
    }
}

/** Provides the active [ThreadColors]; always installed by `ThreadTheme`. */
val LocalThreadColors = staticCompositionLocalOf { ThreadColors.Light }

/** Current semantic colors: `MaterialTheme.threadColors.success`. */
val MaterialTheme.threadColors: ThreadColors
    @Composable
    @ReadOnlyComposable
    get() = LocalThreadColors.current
