package ai.saniou.thread.feature.wiring

import ai.saniou.thread.domain.model.forum.Channel
import ai.saniou.thread.domain.model.forum.PostDraftKey
import ai.saniou.thread.domain.model.forum.PostDraftTargetKind
import ai.saniou.thread.domain.repository.PostDraftRepository
import ai.saniou.thread.domain.repository.SourceRepository
import ai.saniou.thread.feature.compose.ComposeDraftRecord
import ai.saniou.thread.feature.compose.ComposeDraft
import ai.saniou.thread.feature.format.relativeTimeLabel
import kotlinx.coroutines.flow.first

/**
 * The draft manager's read and delete paths.
 *
 * Stored **channel** drafts only: a topic-keyed reply draft belongs to the thread's own
 * composer and resuming it here would create a second copy. Channel names come from the
 * source's cached catalog and fall back to the id when it is not loaded.
 */
internal suspend fun composeDraftRecords(
    draftRepository: PostDraftRepository?,
    sourceRepository: SourceRepository,
    nowMs: () -> Long,
): List<ComposeDraftRecord> {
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
                channels.flattenChannelsForDrafts()
                    .firstOrNull { it.id == channelId }
                    ?.let { it.displayName?.takeIf(String::isNotBlank) ?: it.name }
                    ?: channelId
            }
            ComposeDraftRecord(
                sourceId = sourceId,
                sourceName = source?.name ?: sourceId,
                channelId = channelId,
                channelName = channelName,
                draft = ComposeDraft(
                    title = draft.draft.title.orEmpty(),
                    body = draft.draft.content,
                    attachments = draft.draft.resolvedAttachments,
                    poll = draft.draft.poll,
                    water = draft.draft.water,
                    authorName = draft.draft.name.orEmpty(),
                ),
                updatedAtLabel = relativeTimeLabel(
                    nowEpochMs = nowMs(),
                    thenEpochMs = draft.updatedAtEpochMillis,
                ),
            )
        }
}

internal suspend fun deleteComposeDraftRecord(
    draftRepository: PostDraftRepository?,
    sourceId: String,
    channelId: String,
) {
    draftRepository?.discard(
        PostDraftKey(sourceId, PostDraftTargetKind.CHANNEL, channelId),
    )
}

private fun List<Channel>.flattenChannelsForDrafts(): List<Channel> =
    flatMap { channel -> listOf(channel) + channel.children.flattenChannelsForDrafts() }
