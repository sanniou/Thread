package ai.saniou.coreui.v2.primitives

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf

/**
 * How the **reading** surfaces (grid cell, inline thumbnail) fetch a remote image.
 *
 * - [Smart] — 智能省流: request the thumbnail when the payload carries one, the
 *   original otherwise. This is the default because it is the only mode that costs
 *   the reader neither fidelity on demand nor bytes on a phone tether.
 * - [Original] — 原图模式: request the original for every inline image. The viewer
 *   always asks for the original regardless, so this only changes the list.
 * - [Never] — 不自动加载: issue no request at all. The cell keeps its reserved box
 *   and stays clickable; opening the viewer is the explicit "load this one" action.
 *
 * The reference's fourth mode (TiebaLite `SETTINGS_SMART_LOAD`, "只在 Wi-Fi 下加载")
 * is deliberately absent: it gates on `NetworkUtil.isWifiConnected`
 * (`TiebaLite-4.0-dev/.../ui/widgets/compose/Images.kt:43-54`), a mobile-radio
 * signal desktop cannot observe. Offering the switch without that signal would be a
 * control that lies.
 */
enum class ThreadImageLoadPolicyV2 { Smart, Original, Never }

/**
 * Reader-level media display preferences.
 *
 * [nightDim] darkens inline thumbnails on a dark palette (`#99000000` in the
 * reference, `TiebaLite-4.0-dev/.../Images.kt:239-244`); it never dims the viewer,
 * because the reader already asked to look at that image at full size.
 */
@Immutable
data class ThreadImageDisplayV2(
    val loadPolicy: ThreadImageLoadPolicyV2 = ThreadImageLoadPolicyV2.Smart,
    val nightDim: Boolean = true,
) {
    /** 原图模式 is the [ThreadImageLoadPolicyV2.Original] arm, not a second switch. */
    val rawOriginal: Boolean get() = loadPolicy == ThreadImageLoadPolicyV2.Original

    /** Dim applies to a dark palette only; Paper would just look grey. */
    fun dimsAt(isDark: Boolean): Boolean = nightDim && isDark

    companion object {
        /** One shared default so an unprovoked read never allocates a new value. */
        val Default: ThreadImageDisplayV2 = ThreadImageDisplayV2()
    }
}

/**
 * Display preferences for every reading surface below the provider.
 *
 * The default is [ThreadImageDisplayV2.Default]: no provider is a valid state
 * (previews, tests, a surface with no media chrome) and must render like the
 * reader's first launch rather than crash or fall back to Material defaults.
 */
val LocalThreadImageDisplayV2 = compositionLocalOf { ThreadImageDisplayV2.Default }

/**
 * Writes the reader-level display preferences.
 *
 * A controller is provided by the media-viewer host that wraps a reading surface;
 * a surface without one shows no display affordance at all (see
 * [LocalThreadImageDisplayControllerV2]).
 */
interface ThreadImageDisplayControllerV2 {
    val display: ThreadImageDisplayV2

    fun setLoadPolicy(policy: ThreadImageLoadPolicyV2)

    fun setNightDim(enabled: Boolean)

    fun toggleNightDim() = setNightDim(!display.nightDim)
}

/**
 * Null when the current surface has no reader-scoped media preferences.
 *
 * The viewer's "图片显示" control is rendered from this: no controller means no
 * button, never a disabled one.
 */
val LocalThreadImageDisplayControllerV2 =
    staticCompositionLocalOf<ThreadImageDisplayControllerV2?> { null }

/** Remembers the reader's display preferences for as long as the host is composed. */
@Composable
fun rememberThreadImageDisplayControllerV2(
    initial: ThreadImageDisplayV2 = ThreadImageDisplayV2.Default,
): ThreadImageDisplayControllerV2 {
    var display by remember { mutableStateOf(initial) }
    return remember(display) {
        object : ThreadImageDisplayControllerV2 {
            override val display: ThreadImageDisplayV2 = display

            override fun setLoadPolicy(policy: ThreadImageLoadPolicyV2) {
                display = display.copy(loadPolicy = policy)
            }

            override fun setNightDim(enabled: Boolean) {
                display = display.copy(nightDim = enabled)
            }
        }
    }
}

/**
 * The URL an inline surface should request for [item], or `null` for "fetch nothing".
 *
 * The viewer never calls this: it is the one surface where the reader asked for the
 * bytes by name, so it resolves its own viewer-wide original/thumbnail mode.
 */
fun ThreadImageDisplayV2.listUrlFor(item: ThreadMediaItemV2): String? = when (loadPolicy) {
    ThreadImageLoadPolicyV2.Smart -> if (item.hasThumbnail) item.thumbnailUrl else item.url
    ThreadImageLoadPolicyV2.Original -> item.url
    ThreadImageLoadPolicyV2.Never -> null
}?.takeIf { it.isNotBlank() }
