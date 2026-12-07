package ai.saniou.forum.workflow.post

import ai.saniou.thread.domain.model.forum.PostAttachment
import androidx.compose.runtime.staticCompositionLocalOf

/** Platform service boundary; posting state and upload stay common. */
fun interface AttachmentPicker {
    suspend fun pickImage(): PostAttachment?

    /**
     * Audio/video picker for sources that accept more than images.
     *
     * Defaults to the image picker so every existing platform implementation/SAM keeps
     * compiling; a picker that can offer real media overrides it with a wider file filter.
     * The composer only calls it where `SourceCapabilities.supportsMediaAttachments`.
     */
    suspend fun pickMedia(): PostAttachment? = pickImage()
}

val LocalAttachmentPicker = staticCompositionLocalOf<AttachmentPicker?> { null }
