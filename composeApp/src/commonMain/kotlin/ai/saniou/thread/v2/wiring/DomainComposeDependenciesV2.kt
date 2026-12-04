package ai.saniou.thread.v2.wiring

import ai.saniou.forum.workflow.post.AttachmentPicker
import ai.saniou.thread.domain.model.forum.Channel
import ai.saniou.thread.domain.model.forum.PostAttachment
import ai.saniou.thread.domain.model.forum.PostDraft
import ai.saniou.thread.domain.model.forum.PostDraftKey
import ai.saniou.thread.domain.model.forum.PostDraftTargetKind
import ai.saniou.thread.domain.model.forum.PostPollDraft
import ai.saniou.thread.domain.model.forum.SavedPostDraft
import ai.saniou.thread.domain.model.forum.UploadProgress
import ai.saniou.thread.domain.repository.PostDraftRepository
import ai.saniou.thread.domain.repository.PostRepository
import ai.saniou.thread.domain.repository.Source
import ai.saniou.thread.domain.repository.SourceRepository
import ai.saniou.thread.v2.compose.ComposeChannelGroupV2
import ai.saniou.thread.v2.compose.ComposeChannelV2
import ai.saniou.thread.v2.compose.ComposeDependenciesV2
import ai.saniou.thread.v2.compose.ComposeDraftV2
import ai.saniou.thread.v2.compose.ComposeResultV2
import ai.saniou.thread.v2.compose.ComposeSourceV2
import ai.saniou.thread.v2.dialect.SourceIdentityTableV2
import kotlin.time.Clock
import kotlin.time.ExperimentalTime
import kotlinx.coroutines.flow.first

/**
 * Production adapter from `SourceRepository`/`PostRepository` to the Compose port.
 *
 * - [sources] exposes only connectors that declare `supportsTopicCreation`, so a
 *   read-only source can never be selected and submitted to.
 * - [channels] is a snapshot of the real channel catalog; an empty cache triggers one
 *   `fetchChannels()` like the Channels page does, instead of showing a fake list.
 * - [submit] calls the real `PostRepository.createThread`; exceptions from a connector
 *   become a failed `Result` and the page keeps the typed text. The files picked
 *   through [attachmentPicker] travel in `PostDraft.resolvedAttachments` (each is uploaded by
 *   the connector; a single-file source rejects a longer list).
 * - [loadDraft]/[saveDraft]/[discardDraft] use the real `PostDraftRepository` under a
 *   `CHANNEL` key; without one they stay honest no-ops.
 *
 * [requiresTitle] is a wiring-time policy, not a page rule. Today only the
 * Discourse-style connectors model a topic title (`supportsTopicWindow`); Tieba and
 * NMB take an optional title and prepend it into the body. Callers may override the
 * policy if a future connector disagrees.
 */
class DomainComposeDependenciesV2(
    private val sourceRepository: SourceRepository,
    private val postRepository: PostRepository,
    private val requiresTitle: (Source) -> Boolean = { it.capabilities.supportsTopicWindow },
    private val maxSnapshotReads: Int = 2,
    private val draftRepository: PostDraftRepository? = null,
    private val attachmentPicker: AttachmentPicker? = null,
    private val nowMs: () -> Long = { currentTimeMillisV2() },
) : ComposeDependenciesV2 {

    override suspend fun sources(): List<ComposeSourceV2> = sourceRepository
        .getAvailableSources()
        .filter { it.capabilities.supportsTopicCreation }
        .map { source ->
            ComposeSourceV2(
                id = source.id,
                name = source.name,
                accent = SourceIdentityTableV2.accentFor(source.id),
                supportsTopicCreation = source.capabilities.supportsTopicCreation,
                requiresTitle = requiresTitle(source),
                supportsAttachments = source.capabilities.supportsAttachments,
                maxAttachments = source.capabilities.attachmentLimit.takeIf { it > 0 } ?: 1,
                supportsPollCreation = source.capabilities.supportsPollCreation,
            )
        }

    override suspend fun channels(sourceId: String): Result<List<ComposeChannelGroupV2>> {
        val source = sourceRepository.getSource(sourceId)
            ?: return Result.failure(IllegalArgumentException("未知来源：$sourceId"))
        return runCatching {
            var channels = source.observeChannels().first()
            var reads = 1
            if (channels.isEmpty() && maxSnapshotReads > reads) {
                // The catalog may not be cached yet; one real refresh is cheaper than a
                // dead compose surface. A failed refresh keeps the empty snapshot.
                source.fetchChannels()
                channels = source.observeChannels().first()
                reads += 1
            }
            channels.toComposeChannelGroupsV2()
        }
    }

    override suspend fun refreshChannels(sourceId: String): Result<Unit> {
        val source = sourceRepository.getSource(sourceId)
            ?: return Result.failure(IllegalArgumentException("未知来源：$sourceId"))
        return source.fetchChannels()
    }

    override suspend fun submit(
        sourceId: String,
        channelId: String,
        title: String,
        body: String,
        attachments: List<PostAttachment>,
        poll: PostPollDraft?,
    ): Result<ComposeResultV2> = submitInternal(
        sourceId = sourceId,
        channelId = channelId,
        title = title,
        body = body,
        attachments = attachments,
        poll = poll,
        onUploadProgress = null,
    )

    override suspend fun submitWithProgress(
        sourceId: String,
        channelId: String,
        title: String,
        body: String,
        attachments: List<PostAttachment>,
        poll: PostPollDraft?,
        onUploadProgress: (UploadProgress) -> Unit,
    ): Result<ComposeResultV2> = submitInternal(
        sourceId = sourceId,
        channelId = channelId,
        title = title,
        body = body,
        attachments = attachments,
        poll = poll,
        onUploadProgress = onUploadProgress,
    )

    private suspend fun submitInternal(
        sourceId: String,
        channelId: String,
        title: String,
        body: String,
        attachments: List<PostAttachment>,
        poll: PostPollDraft?,
        onUploadProgress: ((UploadProgress) -> Unit)?,
    ): Result<ComposeResultV2> {
        val source = sourceRepository.getSource(sourceId)
            ?: return Result.failure(IllegalArgumentException("未知来源：$sourceId"))
        if (!source.capabilities.supportsTopicCreation) {
            return Result.failure(
                UnsupportedOperationException("来源 '$sourceId' 不支持发帖"),
            )
        }
        if (channelId.isBlank()) {
            return Result.failure(IllegalArgumentException("缺少版块"))
        }
        if (poll != null) {
            if (!source.capabilities.supportsPollCreation) {
                return Result.failure(
                    UnsupportedOperationException("来源 '$sourceId' 不支持创建投票"),
                )
            }
            if (!poll.isValid) {
                return Result.failure(IllegalArgumentException("投票内容不完整"))
            }
        }
        // The connector decides whether a title is meaningful; never send a blank one.
        // The single field mirrors the only file so a legacy single-attachment reader keeps
        // seeing it; connectors upload `resolvedAttachments`, which dedupes the two fields.
        val draft = PostDraft(
            content = body.trim(),
            title = title.trim().takeIf { it.isNotBlank() },
            attachment = attachments.singleOrNull(),
            attachments = attachments,
            poll = poll,
        )
        return runCatching {
            if (onUploadProgress == null) {
                postRepository.createThread(sourceId, channelId, draft)
            } else {
                postRepository.createThread(sourceId, channelId, draft, onUploadProgress)
            }
        }.map { result ->
            ComposeResultV2(
                topicId = result.topicId?.takeIf { it.isNotBlank() },
                postId = result.postId?.takeIf { it.isNotBlank() },
                message = result.message,
                sourceId = result.sourceId.ifBlank { sourceId },
            )
        }
    }

    override suspend fun loadDraft(sourceId: String, channelId: String): ComposeDraftV2? {
        val repository = draftRepository ?: return null
        val saved = runCatching { repository.get(draftKey(sourceId, channelId)) }.getOrNull()
            ?: return null
        return ComposeDraftV2(
            title = saved.draft.title.orEmpty(),
            body = saved.draft.content,
            attachments = saved.draft.resolvedAttachments,
            poll = saved.draft.poll,
        )
    }

    override suspend fun saveDraft(
        sourceId: String,
        channelId: String,
        draft: ComposeDraftV2,
    ) {
        val repository = draftRepository ?: return
        repository.save(
            SavedPostDraft(
                key = draftKey(sourceId, channelId),
                draft = PostDraft(
                    content = draft.body,
                    title = draft.title.ifBlank { null },
                    attachment = draft.attachments.singleOrNull(),
                    attachments = draft.attachments,
                    poll = draft.poll,
                ),
                updatedAtEpochMillis = nowMs(),
            ),
        )
    }

    override suspend fun discardDraft(sourceId: String, channelId: String) {
        draftRepository?.discard(draftKey(sourceId, channelId))
    }

    override suspend fun pickAttachment(): PostAttachment? = attachmentPicker?.pickImage()

    private fun draftKey(sourceId: String, channelId: String): PostDraftKey =
        PostDraftKey(sourceId, PostDraftTargetKind.CHANNEL, channelId)
}

@OptIn(ExperimentalTime::class)
private fun currentTimeMillisV2(): Long = Clock.System.now().toEpochMilliseconds()

internal fun Channel.toComposeChannelV2(): ComposeChannelV2 = ComposeChannelV2(
    id = id,
    name = displayName?.takeIf { it.isNotBlank() } ?: name,
    groupId = groupId,
    groupName = groupName,
    canCreateTopic = canCreateTopic,
)

/**
 * Flattens the connector tree into selectable rows while keeping the real group name.
 * Sub-channels are selectable too; the composer has no expand/collapse affordance and
 * hiding a creatable sub-channel would be a silent capability loss.
 */
internal fun List<Channel>.toComposeChannelGroupsV2(): List<ComposeChannelGroupV2> =
    flattenChannelsV2()
        .groupBy { it.groupName.ifBlank { UNGROUPED_COMPOSE_V2 } }
        .map { (name, channels) ->
            ComposeChannelGroupV2(
                id = name,
                name = name,
                channels = channels.map { it.toComposeChannelV2() },
            )
        }

private fun List<Channel>.flattenChannelsV2(): List<Channel> =
    flatMap { channel -> listOf(channel) + channel.children.flattenChannelsV2() }

private const val UNGROUPED_COMPOSE_V2 = "未分组"
