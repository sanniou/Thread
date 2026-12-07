package ai.saniou.thread

import ai.saniou.forum.workflow.post.AttachmentPicker
import ai.saniou.thread.domain.model.forum.PostAttachment
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.awt.EventQueue
import java.awt.FileDialog
import java.awt.Frame
import java.io.File
import kotlin.coroutines.resume
import org.jetbrains.compose.resources.getString
import thread.composeapp.generated.resources.Res
import thread.composeapp.generated.resources.s_18104edf89
import thread.composeapp.generated.resources.s_da42d5b856

class DesktopAttachmentPicker : AttachmentPicker {
    override suspend fun pickImage(): PostAttachment? = pick(IMAGE_EXTENSIONS)

    /**
     * Same dialog with the media extensions; the composer calls this only for a source that
     * declares `supportsMediaAttachments`, so the upload lands with a real content type and
     * the connector embeds it with its own video/audio marker.
     */
    override suspend fun pickMedia(): PostAttachment? = pick(MEDIA_EXTENSIONS)

    private suspend fun pick(extensions: Set<String>): PostAttachment? {
        val file = chooseFile(extensions) ?: return null
        val tooLarge = getString(Res.string.s_da42d5b856)
        return withContext(Dispatchers.IO) {
            require(file.length() <= MAX_ATTACHMENT_BYTES) { tooLarge }
            PostAttachment(
                fileName = file.name,
                bytes = file.readBytes(),
                contentType = file.extension.toContentType(),
            )
        }
    }

    private suspend fun chooseFile(extensions: Set<String>): File? {
        val title = getString(Res.string.s_18104edf89)
        return suspendCancellableCoroutine { continuation ->
            EventQueue.invokeLater {
                if (!continuation.isActive) return@invokeLater
                val dialog = FileDialog(null as Frame?, title, FileDialog.LOAD).apply {
                    filenameFilter = java.io.FilenameFilter { _, name ->
                        name.substringAfterLast('.', "").lowercase() in extensions
                    }
                    isMultipleMode = false
                    isVisible = true
                }
                val selected = dialog.file?.let { name -> File(dialog.directory, name) }
                dialog.dispose()
                if (continuation.isActive) continuation.resume(selected)
            }
        }
    }

    private fun String.toContentType() = when (lowercase()) {
        "jpg", "jpeg" -> "image/jpeg"
        "png" -> "image/png"
        "gif" -> "image/gif"
        "webp" -> "image/webp"
        "mp4", "m4v" -> "video/mp4"
        "webm" -> "video/webm"
        "mov" -> "video/quicktime"
        "mp3" -> "audio/mpeg"
        "m4a" -> "audio/mp4"
        "ogg", "opus" -> "audio/ogg"
        "wav" -> "audio/wav"
        else -> "application/octet-stream"
    }

    private companion object {
        const val MAX_ATTACHMENT_BYTES = 20L * 1024L * 1024L
        val IMAGE_EXTENSIONS = setOf("jpg", "jpeg", "png", "gif", "webp")
        val MEDIA_EXTENSIONS = IMAGE_EXTENSIONS + setOf(
            "mp4", "m4v", "webm", "mov", "mp3", "m4a", "ogg", "opus", "wav",
        )
    }
}
