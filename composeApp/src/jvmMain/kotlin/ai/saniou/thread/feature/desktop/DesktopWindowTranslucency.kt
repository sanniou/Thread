package ai.saniou.thread.feature.desktop

import ai.saniou.thread.feature.settings.WindowTranslucency
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.awt.Color
import java.awt.Window as AwtWindow

/**
 * Real AWT window opacity for 外观 -> 窗口不透明度.
 *
 * `Window.setOpacity` is only guaranteed for an undecorated window, and several
 * window managers silently ignore it for a decorated one. The port therefore
 * **reads the value back** after setting it: only a real change reports true. A
 * refusal flips [supported] to false (observed by the composition), and the app
 * keeps the window opaque and blends the content toward a black backing instead
 * — the honest fallback, still controlled by the same persisted percentage.
 *
 * The frame background is black so the fallback dims consistently in both
 * palettes; when native translucency is supported the desktop shows through the
 * window instead.
 */
class DesktopWindowTranslucency : WindowTranslucency {

    private var window: AwtWindow? = null
    private var pendingOpacity: Float = 1f

    override var supported: Boolean by mutableStateOf(true)
        private set

    fun attach(target: AwtWindow) {
        window = target
        runCatching { target.background = Color(0, 0, 0) }
        if (pendingOpacity < 0.999f) apply(pendingOpacity)
    }

    fun detach() {
        window = null
    }

    override fun apply(opacity: Float): Boolean {
        val clamped = opacity.coerceIn(0.7f, 1f)
        pendingOpacity = clamped
        val target = window ?: return true
        if (clamped >= 0.999f) {
            runCatching { target.opacity = 1f }
            supported = true
            return true
        }
        val applied = runCatching {
            target.opacity = clamped
            kotlin.math.abs(target.opacity - clamped) < 0.01f
        }.getOrDefault(false)
        supported = applied
        return applied
    }
}
