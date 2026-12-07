package ai.saniou.thread.v2.wiring

import ai.saniou.thread.domain.model.forum.Channel
import ai.saniou.thread.domain.model.forum.PostDraftKey
import ai.saniou.thread.domain.model.forum.PostDraftTargetKind
import ai.saniou.thread.domain.repository.PostDraftRepository
import ai.saniou.thread.domain.repository.SourceRepository
import ai.saniou.thread.v2.compose.ComposeDraftRecordV2
import ai.saniou.thread.v2.compose.ComposeDraftV2
import ai.saniou.thread.v2.format.relativeTimeLabelV2
import kotlinx.coroutines.flow.first

/**
 * The draft manager's read and delete paths.
 *
 * Stored **channel** drafts only: a topic-keyed reply draft belongs to the thread's own
 * composer and resuming it here would create a second copy. Channel names come from the
 * source's cached catalog and fall back to the id when it is not loaded.
 */
internal suspend fun composeDraftRecordsV2(
    draftRepository: PostDraftRepository?,
    sourceRepository: SourceRepository,
    nowMs: () -> Long,
): List<ComposeDraftRecordV2> {
    val repository = draftRepository ?: return emptyList()
    val saved = runCatching { repository.observeAll().first() }.getOrDefault(emptyList())
    val channelNames = mutableMapOf<String, String>()
    return saved
        .filter { it.key.targetKind == PostDraftTargetKind.CHANNEL }
        .sortedByDescending { it.updatedAtEpochMillis }
        .map { draft ->
            val sourceId = draft.key.sourceId
            val source = runCatching { sourceRepository.getSource(sourceId) }.getOrNull()
            val channelId = draft.key.targetId
            val cacheKey = "$sourceId:$channelId"
            val channelName = channelNames.getOrPut(cacheKey) {
                val channels = runCatching {
                    source?.observeChannels()?.first()
                }.getOrNull().orEmpty()
                channels.flattenChannelsForDraftsV2()
                    .firstOrNull { it.id == channelId }
                    ?.let { it.displayName?.takeIf(String::isNotBlank) ?: it.name }
                    ?: channelId
            }
            ComposeDraftRecordV2(
                sourceId = sourceId,
                sourceName = source?.name ?: sourceId,
                channelId = channelId,
                channelName = channelName,
                draft = ComposeDraftV2(
                    title = draft.draft.title.orEmpty(),
                    body = draft.draft.content,
                    attachments = draft.draft.resolvedAttachments,
                    poll = draft.draft.poll,
                    water = draft.draft.water,
                    authorName = draft.draft.name.orEmpty(),
                ),
                updatedAtLabel = relativeTimeLabelV2(
                    nowEpochMs = nowMs(),
                    thenEpochMs = draft.updatedAtEpochMillis,
                ),
            )
        }
}

internal suspend fun deleteComposeDraftRecordV2(
    draftRepository: PostDraftRepository?,
    sourceId: String,
    channelId: String,
) {
    draftRepository?.discard(
        PostDraftKey(sourceId, PostDraftTargetKind.CHANNEL, channelId),
    )
}

private fun List<Channel>.flattenChannelsForDraftsV2(): List<Channel> =
    flatMap { channel -> listOf(channel) + channel.children.flattenChannelsForDraftsV2() }
