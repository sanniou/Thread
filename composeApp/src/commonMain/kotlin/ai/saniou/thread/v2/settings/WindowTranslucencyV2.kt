package ai.saniou.thread.v2.settings

import androidx.compose.runtime.staticCompositionLocalOf

/**
 * The host's real window, as far as Settings -> 外观 -> 窗口不透明度 needs it.
 *
 * [apply] returns true only when the native window really became translucent
 * (read back from the window, not assumed). A false answer means the platform /
 * window manager refused; the app then keeps the window opaque and blends the
 * content toward the window background instead ([windowOpacityAlphaV2]).
 *
 * [supported] is a composition-observed flag: a host that fails an apply flips it
 * to false, the settings row switches to the honest fallback copy, and the content
 * layer takes over. A null local means "this host has no desktop window" (previews,
 * tests, mobile), so the row is not rendered at all rather than writing a value
 * nothing can apply.
 */
interface WindowTranslucencyV2 {
    val supported: Boolean

    fun apply(opacity: Float): Boolean
}

val LocalWindowTranslucencyV2 = staticCompositionLocalOf<WindowTranslucencyV2?> { null }

/**
 * Alpha the content layer paints with. When the native window is translucent it
 * composites everything (alpha 1 here); when it refused, the content blends toward
 * the opaque window background by the reader's opacity, which is still a real,
 * reversible visual change.
 */
fun windowOpacityAlphaV2(opacity: Float, nativeSupported: Boolean): Float {
    val clamped = opacity.coerceIn(0.7f, 1f)
    return if (nativeSupported) 1f else clamped
}
