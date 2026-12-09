package ai.saniou.thread.feature.chat

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * Executes composer attachment work for one conversation.
 *
 * The picker and the upload are separate steps so the composer can show the chip
 * while bytes are in flight; an upload that never produced a server id keeps the
 * chip failed and the send disabled. Progress is forwarded only when the connector
 * reports a measured fraction.
 */
internal class ChatAttachmentController(
    private val dependencies: ChatConversationDependencies,
    private val scope: CoroutineScope,
    private val state: () -> ChatConversationState,
    private val dispatch: (ChatConversationEvent) -> Unit,
) {
    private var pickJob: Job? = null
    private val uploadJobs = mutableMapOf<String, Job>()
    private var sequence = 0

    fun stop() {
        pickJob?.cancel()
        uploadJobs.values.forEach(Job::cancel)
        uploadJobs.clear()
        pickJob = null
    }

    fun pick() {
        if (state().channelId.isBlank()) return
        pickJob?.cancel()
        pickJob = scope.launch {
            val picked = runCatching { dependencies.pickAttachment() }.fold(
                onSuccess = { it },
                onFailure = { error ->
                    dispatch(
                        ChatConversationEvent.AttachmentPickFailed(
                            error.message ?: "无法打开文件选择器",
                        ),
                    )
                    null
                },
            ) ?: return@launch
            sequence += 1
            val localId = "attach:$sequence"
            dispatch(
                ChatConversationEvent.AttachmentChosen(
                    localId = localId,
                    fileName = picked.fileName.ifBlank { "附件" },
                    sizeBytes = picked.bytes.size.toLong(),
                ),
            )
            upload(
                ChatConversationEffect.UploadAttachment(
                    localId = localId,
                    attachment = picked,
                ),
            )
        }
    }

    fun upload(effect: ChatConversationEffect.UploadAttachment) {
        val channelId = state().channelId
        if (channelId.isBlank()) return
        uploadJobs[effect.localId]?.cancel()
        uploadJobs[effect.localId] = scope.launch {
            dependencies.uploadAttachment(
                channelId = channelId,
                attachment = effect.attachment,
                onProgress = { progress ->
                    dispatch(
                        ChatConversationEvent.AttachmentUploadProgress(
                            localId = effect.localId,
                            fraction = progress.fraction,
                        ),
                    )
                },
            ).fold(
                onSuccess = { upload ->
                    dispatch(
                        ChatConversationEvent.AttachmentUploaded(effect.localId, upload),
                    )
                },
                onFailure = { error ->
                    dispatch(
                        ChatConversationEvent.AttachmentUploadFailed(
                            localId = effect.localId,
                            message = error.message ?: "附件上传失败",
                        ),
                    )
                },
            )
            uploadJobs.remove(effect.localId)
        }
    }
}
