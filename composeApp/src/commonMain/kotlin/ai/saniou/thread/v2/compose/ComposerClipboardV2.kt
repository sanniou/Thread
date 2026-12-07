package ai.saniou.thread.v2.compose

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString

/**
 * The composer's plain-text clipboard.
 *
 * Both methods return a [Result] on purpose: the composer cannot know whether the platform
 * clipboard accepted the text (a locked/headless desktop clipboard, a denied Android read),
 * and a 复制 button that claims success it did not achieve is the silent-failure class the
 * audit lists as a defect. The same convention the chat / inbox / feed ports already use.
 *
 * The production adapter is [rememberComposerClipboardV2]; tests inject a fake that refuses.
 */
interface ComposerClipboardV2 {
    fun copyText(text: String): Result<Unit>

    /** The clipboard's current text; a clipboard with no text is an empty success. */
    fun readText(): Result<String>

    /** Honest default: a host that wired nothing says so instead of pretending. */
    object Empty : ComposerClipboardV2 {
        override fun copyText(text: String): Result<Unit> = Result.failure(
            UnsupportedOperationException("当前平台没有可用的剪贴板"),
        )

        override fun readText(): Result<String> = Result.failure(
            UnsupportedOperationException("当前平台没有可用的剪贴板"),
        )
    }
}

/**
 * The platform clipboard, adapted to [ComposerClipboardV2].
 *
 * `LocalClipboardManager` is the one clipboard local this Compose version exposes on every
 * target for *text* (the non-deprecated `LocalClipboard` hands back a `ClipEntry` whose text
 * accessor is Android-only — see `ClipboardIntakeEffectV2.rememberClipboardReaderV2`). Both
 * directions are wrapped in `runCatching` so a platform refusal becomes a message, not a
 * crash and not a false 「已复制」.
 */
@Suppress("DEPRECATION")
@Composable
fun rememberComposerClipboardV2(): ComposerClipboardV2 {
    val manager = LocalClipboardManager.current
    return remember(manager) {
        object : ComposerClipboardV2 {
            override fun copyText(text: String): Result<Unit> = runCatching {
                manager.setText(AnnotatedString(text))
            }

            override fun readText(): Result<String> = runCatching {
                manager.getText()?.text.orEmpty()
            }
        }
    }
}
