package ai.saniou.thread.feature

import ai.saniou.coreui.design.primitives.ThreadToastSink

/** One recorded toast message emitted by a store during a test. */
data class RecordedToast(
    val message: String,
    val actionLabel: String? = null,
)

/**
 * Test-only [ThreadToastSink]: records the one-line notifications stores emit, so tests
 * assert what the workspace would show without mounting a toast host.
 */
class RecordingToastSink : ThreadToastSink {
    val toasts: MutableList<RecordedToast> = mutableListOf()

    override fun show(message: String) {
        toasts += RecordedToast(message)
    }

    override fun show(message: String, actionLabel: String?, onAction: (() -> Unit)?) {
        toasts += RecordedToast(message, actionLabel)
    }
}
