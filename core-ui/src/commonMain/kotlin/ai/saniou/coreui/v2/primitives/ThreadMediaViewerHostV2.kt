package ai.saniou.coreui.v2.primitives

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier

/** One viewer request raised by a thumbnail anywhere inside a host. */
data class ThreadMediaViewerRequestV2(
    val items: List<ThreadMediaItemV2>,
    val initialIndex: Int,
)

/**
 * Lets a media cell open the full-screen viewer without threading callbacks
 * through every row/composable. The host must sit above the page content (not
 * inside a lazy item), otherwise the viewer would be clipped to that item.
 *
 * The host also owns the reader-level media display preferences, so every inline
 * image below it and the viewer above it read the same value. The preferences live
 * for as long as the reading surface is composed; persisting them across app starts
 * needs a Settings row and a store, neither of which belongs to this primitive. The
 * reference resets 原图模式 on every opened thread and its own inventory files that
 * as a defect (`feature-matrix.md:954`), so session scope here is a stopgap, not a
 * goal.
 */
val LocalThreadMediaViewerV2 = staticCompositionLocalOf<
    ((List<ThreadMediaItemV2>, Int) -> Unit)?,
    > { null }

@Composable
fun ThreadMediaViewerHostV2(
    modifier: Modifier = Modifier,
    initialDisplay: ThreadImageDisplayV2 = ThreadImageDisplayV2.Default,
    content: @Composable () -> Unit,
) {
    var request by remember { mutableStateOf<ThreadMediaViewerRequestV2?>(null) }
    val display = rememberThreadImageDisplayControllerV2(initialDisplay)
    CompositionLocalProvider(
        LocalThreadMediaViewerV2 provides { items, index ->
            if (items.isNotEmpty()) {
                request = ThreadMediaViewerRequestV2(items, index.coerceIn(0, items.lastIndex))
            }
        },
        LocalThreadImageDisplayV2 provides display.display,
        LocalThreadImageDisplayControllerV2 provides display,
    ) {
        content()
        // Inside the provider so the viewer reads the same display preferences and can
        // write them back; it is still drawn after the page, i.e. above it.
        request?.let { current ->
            ThreadImageViewerV2(
                items = current.items,
                initialIndex = current.initialIndex,
                onDismiss = { request = null },
                modifier = modifier,
            )
        }
    }
}
