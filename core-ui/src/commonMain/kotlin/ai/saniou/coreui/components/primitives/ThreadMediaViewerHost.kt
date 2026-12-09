package ai.saniou.coreui.components.primitives

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier

/** One viewer request raised by a thumbnail anywhere inside a host. */
data class ThreadMediaViewerRequest(
    val items: List<ThreadMediaItem>,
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
val LocalThreadMediaViewer = staticCompositionLocalOf<
    ((List<ThreadMediaItem>, Int) -> Unit)?,
    > { null }

@Composable
fun ThreadMediaViewerHost(
    modifier: Modifier = Modifier,
    initialDisplay: ThreadImageDisplay = ThreadImageDisplay.Default,
    content: @Composable () -> Unit,
) {
    var request by remember { mutableStateOf<ThreadMediaViewerRequest?>(null) }
    val display = rememberThreadImageDisplayController(initialDisplay)
    CompositionLocalProvider(
        LocalThreadMediaViewer provides { items, index ->
            if (items.isNotEmpty()) {
                request = ThreadMediaViewerRequest(items, index.coerceIn(0, items.lastIndex))
            }
        },
        LocalThreadImageDisplay provides display.display,
        LocalThreadImageDisplayController provides display,
    ) {
        content()
        // Inside the provider so the viewer reads the same display preferences and can
        // write them back; it is still drawn after the page, i.e. above it.
        request?.let { current ->
            ThreadImageViewer(
                items = current.items,
                initialIndex = current.initialIndex,
                onDismiss = { request = null },
                modifier = modifier,
            )
        }
    }
}
