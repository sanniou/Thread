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
 */
val LocalThreadMediaViewerV2 = staticCompositionLocalOf<
    ((List<ThreadMediaItemV2>, Int) -> Unit)?,
    > { null }

@Composable
fun ThreadMediaViewerHostV2(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    var request by remember { mutableStateOf<ThreadMediaViewerRequestV2?>(null) }
    CompositionLocalProvider(
        LocalThreadMediaViewerV2 provides { items, index ->
            if (items.isNotEmpty()) {
                request = ThreadMediaViewerRequestV2(items, index.coerceIn(0, items.lastIndex))
            }
        },
    ) {
        content()
    }
    request?.let { current ->
        ThreadImageViewerV2(
            items = current.items,
            initialIndex = current.initialIndex,
            onDismiss = { request = null },
            modifier = modifier,
        )
    }
}
