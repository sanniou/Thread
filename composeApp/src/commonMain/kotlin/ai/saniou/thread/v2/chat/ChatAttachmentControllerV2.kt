package ai.saniou.thread.v2.chat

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
internal class ChatAttachmentControllerV2(
    private val dependencies: ChatConversationDependenciesV2,
    private val scope: CoroutineScope,
    private val state: () -> ChatConversationStateV2,
    private val dispatch: (ChatConversationEventV2) -> Unit,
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
                        ChatConversationEventV2.AttachmentPickFailed(
                            error.message ?: "无法打开文件选择器",
                        ),
                    )
                    null
                },
            ) ?: return@launch
            sequence += 1
            val localId = "attach:$sequence"
            dispatch(
                ChatConversationEventV2.AttachmentChosen(
                    localId = localId,
                    fileName = picked.fileName.ifBlank { "附件" },
                    sizeBytes = picked.bytes.size.toLong(),
                ),
            )
            upload(
                ChatConversationEffectV2.UploadAttachment(
                    localId = localId,
                    attachment = picked,
                ),
            )
        }
    }

    fun upload(effect: ChatConversationEffectV2.UploadAttachment) {
        val channelId = state().channelId
        if (channelId.isBlank()) return
        uploadJobs[effect.localId]?.cancel()
        uploadJobs[effect.localId] = scope.launch {
            dependencies.uploadAttachment(
                channelId = channelId,
                attachment = effect.attachment,
                onProgress = { progress ->
                    dispatch(
                        ChatConversationEventV2.AttachmentUploadProgress(
                            localId = effect.localId,
                            fraction = progress.fraction,
                        ),
                    )
                },
            ).fold(
                onSuccess = { upload ->
                    dispatch(
                        ChatConversationEventV2.AttachmentUploaded(effect.localId, upload),
                    )
                },
                onFailure = { error ->
                    dispatch(
                        ChatConversationEventV2.AttachmentUploadFailed(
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
