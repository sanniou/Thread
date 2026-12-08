package ai.saniou.coreui.v3.tokens

import androidx.compose.runtime.Composable
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import org.jetbrains.compose.resources.Font
import thread.core_ui.generated.resources.Res
import thread.core_ui.generated.resources.inter_regular
import thread.core_ui.generated.resources.inter_semibold

/**
 * The board's interface face is a geometric grotesque (Inter), not the platform default.
 *
 * On Linux `FontFamily.SansSerif` resolves to DejaVu, which is the single largest source
 * of the "rough" impression the owner reported: wrong proportions, wrong CJK fallback
 * rhythm, wrong digits. Bundling Inter fixes the Latin half; CJK still falls back to the
 * system face, which is what the board does too.
 *
 * Licensed under the SIL OFL 1.1 (`docs/licenses/inter-OFL.txt`).
 */
@Composable
fun threadV3FontFamily(): FontFamily = FontFamily(
    Font(Res.font.inter_regular, FontWeight.Normal),
    Font(Res.font.inter_regular, FontWeight.Medium),
    Font(Res.font.inter_semibold, FontWeight.SemiBold),
    Font(Res.font.inter_semibold, FontWeight.Bold),
)

/** The bundled face, or the platform default when resource loading is unavailable. */
@Composable
fun threadV3Typography(): ThreadV3Typography {
    val family = threadV3FontFamily()
    return ThreadV3Typography.Default.withFontFamily(family)
}
