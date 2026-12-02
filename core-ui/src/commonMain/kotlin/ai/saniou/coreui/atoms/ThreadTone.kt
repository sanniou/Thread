package ai.saniou.coreui.atoms

import ai.saniou.coreui.foundation.ThreadColors
import ai.saniou.coreui.foundation.threadColors
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color

/** Semantic tone shared by badges, tags, chips and status dots. */
enum class ThreadTone { Neutral, Brand, Success, Warning, Danger }

/** Container/content color pair for a [ThreadTone]. */
@Immutable
data class ThreadToneColors(val container: Color, val content: Color)

/** Resolves tone colors against the current theme; success/warning/info come from [ThreadColors]. */
@Composable
fun threadToneColors(tone: ThreadTone): ThreadToneColors {
    val scheme = MaterialTheme.colorScheme
    val thread = MaterialTheme.threadColors
    return when (tone) {
        ThreadTone.Neutral -> ThreadToneColors(
            container = scheme.surfaceContainerHigh,
            content = scheme.onSurfaceVariant,
        )

        ThreadTone.Brand -> ThreadToneColors(
            container = scheme.primaryContainer,
            content = scheme.onPrimaryContainer,
        )

        ThreadTone.Success -> ThreadToneColors(
            container = thread.successContainer,
            content = thread.onSuccessContainer,
        )

        ThreadTone.Warning -> ThreadToneColors(
            container = thread.warningContainer,
            content = thread.onWarningContainer,
        )

        ThreadTone.Danger -> ThreadToneColors(
            container = scheme.errorContainer,
            content = scheme.onErrorContainer,
        )
    }
}
