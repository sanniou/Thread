package ai.saniou.thread.v2.intake

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalWindowInfo
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

/**
 * Reads the system clipboard and reports the first http(s) link it contains.
 *
 * Split from the host so a test can drive it with a fake reader: [read] is a
 * suspend lambda, and on desktop the real implementation is
 * [rememberClipboardReaderV2].
 *
 * Two triggers, both real:
 * - once when the surface enters composition (cold start from "copy link, then
 *   open Thread"), and
 * - every time the window regains focus (the "copy in the browser, switch back"
 *   case), which is what the reference clients hook to `AppLifecycleState.resumed`.
 *
 * A focus regain is debounced by [FocusDebounceMillis] so alt-tabbing through a
 * window does not read the clipboard several times per second.
 */
@Composable
fun ClipboardIntakeEffectV2(
    enabled: Boolean,
    onLink: (String) -> Unit,
    read: suspend () -> String?,
) {
    val currentRead = rememberUpdatedState(read)
    val currentOnLink = rememberUpdatedState(onLink)
    val windowInfo = LocalWindowInfo.current
    var focused by remember { mutableStateOf(windowInfo.isWindowFocused) }

    // Cold start: one read as soon as the effect is enabled (never while disabled,
    // so the switch really controls clipboard access).
    LaunchedEffect(enabled) {
        if (!enabled) return@LaunchedEffect
        val text = runCatching { currentRead.value() }.getOrNull() ?: return@LaunchedEffect
        extractClipboardLinkV2(text)?.let { currentOnLink.value(it) }
    }

    // Focus regain: the same read, debounced.
    LaunchedEffect(enabled, windowInfo) {
        if (!enabled) return@LaunchedEffect
        while (isActive) {
            val now = windowInfo.isWindowFocused
            if (now && !focused) {
                delay(FocusDebounceMillis)
                if (windowInfo.isWindowFocused) {
                    val text = runCatching { currentRead.value() }.getOrNull()
                    extractClipboardLinkV2(text.orEmpty())?.let { currentOnLink.value(it) }
                }
            }
            focused = now
            delay(FocusPollMillis)
        }
    }
}

/** How often the focused state is sampled; cheap, and small enough to feel instant. */
private const val FocusPollMillis: Long = 250L

/** Ignore a focus flicker shorter than this. */
private const val FocusDebounceMillis: Long = 400L

/**
 * Desktop clipboard read as a suspend lambda.
 *
 * `LocalClipboardManager.current.getText()` is the one clipboard API this Compose
 * version exposes on every target, and it returns the platform text. It is called
 * off the composition (inside a coroutine) and wrapped by the caller, so a locked
 * or unavailable clipboard is a skipped offer, not a crash.
 *
 * `LocalClipboard` (the non-deprecated local) hands back a `ClipEntry`, whose text
 * accessor only exists on Android; on desktop the entry is an AWT `Transferable`
 * and reading it needs `getAsAwtTransferable`, which commonMain cannot name. So the
 * deprecated local is the only cross-target text read available here, and the
 * platform-specific alternative is not better — it is unnameable in shared code.
 */
@Suppress("DEPRECATION")
@Composable
fun rememberClipboardReaderV2(): suspend () -> String? {
    val manager = LocalClipboardManager.current
    return remember(manager) {
        {
            runCatching { manager.getText()?.text }.getOrNull()
        }
    }
}
