package ai.saniou.thread.v2.wiring

import ai.saniou.forum.workflow.post.AttachmentPicker
import ai.saniou.thread.domain.model.forum.Channel
import ai.saniou.thread.domain.model.forum.PostAttachment
import ai.saniou.thread.domain.model.forum.PostDraft
import ai.saniou.thread.domain.model.forum.PostDraftKey
import ai.saniou.thread.domain.model.forum.PostDraftTargetKind
import ai.saniou.thread.domain.model.forum.PostPollDraft
import ai.saniou.thread.domain.model.forum.SavedPostDraft
import ai.saniou.thread.domain.model.search.ForumSearchRequest
import ai.saniou.thread.domain.model.search.SearchTypeFilter
import ai.saniou.thread.domain.model.forum.UploadProgress
import ai.saniou.thread.domain.repository.PostDraftRepository
import ai.saniou.thread.domain.repository.PostRepository
import ai.saniou.thread.domain.repository.Source
import ai.saniou.thread.domain.repository.SourceRepository
import ai.saniou.thread.domain.source.ConnectorRegistry
import ai.saniou.thread.v2.compose.ComposeChannelGroupV2
import ai.saniou.thread.v2.compose.ComposeChannelV2
import ai.saniou.thread.v2.compose.ComposeDependenciesV2
import ai.saniou.thread.v2.compose.ComposeDraftV2
import ai.saniou.thread.v2.compose.ComposeResultV2
import ai.saniou.thread.v2.compose.ComposeSourceV2
import ai.saniou.thread.v2.compose.ComposerDirectoryV2
import ai.saniou.thread.v2.compose.ComposerPersonV2
import ai.saniou.thread.v2.compose.ComposerPhraseLibraryV2
import ai.saniou.thread.v2.compose.ComposeDraftRecordV2
import ai.saniou.thread.v2.compose.FileComposerPhraseStoreV2
import ai.saniou.thread.v2.compose.MentionValidationV2
import ai.saniou.thread.v2.dialect.SourceIdentityTableV2
import ai.saniou.thread.v2.format.relativeTimeLabelV2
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
    /** Mention validation goes through the search connectors' `checkMentions`. */
    private val searchConnectorRegistry: ConnectorRegistry? = null,
    /** Local phrase file; the desktop port persists, mobile honestly keeps a session copy. */
    private val phraseStore: FileComposerPhraseStoreV2 = FileComposerPhraseStoreV2(),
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
                supportsWatermark = source.capabilities.supportsWatermark,
                supportsAnonymousAuthor = source.capabilities.supportsAnonymousAuthor,
                supportsMedia = source.capabilities.supportsMediaAttachments,
                supportsDice = source.capabilities.supportsDice,
                supportsEmoticonTokens = source.capabilities.supportsEmoticonTokens,
                markup = source.capabilities.composerMarkup,
                supportsMentions = source.capabilities.search.remote &&
                    (
                        source.capabilities.search.mentionValidation ||
                            source.capabilities.search.userResults
                        ),
                supportsHashtags = source.capabilities.search.tagAutocomplete,
                requiresPostWarning = source.capabilities.requiresPostWarning,
                minPostLength = source.capabilities.minPostLength,
                maxPostLength = source.capabilities.maxPostLength,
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
        water: Boolean,
        original: Boolean,
        authorName: String,
    ): Result<ComposeResultV2> = submitInternal(
        sourceId = sourceId,
        channelId = channelId,
        title = title,
        body = body,
        attachments = attachments,
        poll = poll,
        water = water,
        original = original,
        authorName = authorName,
        onUploadProgress = null,
    )

    override suspend fun submitWithProgress(
        sourceId: String,
        channelId: String,
        title: String,
        body: String,
        attachments: List<PostAttachment>,
        poll: PostPollDraft?,
        water: Boolean,
        original: Boolean,
        authorName: String,
        onUploadProgress: (UploadProgress) -> Unit,
    ): Result<ComposeResultV2> = submitInternal(
        sourceId = sourceId,
        channelId = channelId,
        title = title,
        body = body,
        attachments = attachments,
        poll = poll,
        water = water,
        original = original,
        authorName = authorName,
        onUploadProgress = onUploadProgress,
    )

    private suspend fun submitInternal(
        sourceId: String,
        channelId: String,
        title: String,
        body: String,
        attachments: List<PostAttachment>,
        poll: PostPollDraft?,
        water: Boolean,
        original: Boolean,
        authorName: String,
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
            // The anonymous name exists only on a source that declares the field; a stale
            // value typed before a source switch must not leak into a source that has none.
            name = authorName.trim().takeIf {
                it.isNotBlank() && source.capabilities.supportsAnonymousAuthor
            },
            title = title.trim().takeIf { it.isNotBlank() },
            water = water && source.capabilities.supportsWatermark,
            // Same rule as the watermark: a stale toggle from another source must not reach a
            // wire that has no `saveOrigin`.
            original = original && source.capabilities.supportsOriginalImage,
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
            water = saved.draft.water,
            authorName = saved.draft.name.orEmpty(),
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
                    name = draft.authorName.ifBlank { null },
                    title = draft.title.ifBlank { null },
                    water = draft.water,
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

    override suspend fun pickMedia(): PostAttachment? = attachmentPicker?.pickMedia()

    override suspend fun loadPhrases(): ComposerPhraseLibraryV2 = phraseStore.load()

    override suspend fun savePhrases(library: ComposerPhraseLibraryV2) {
        phraseStore.save(library)
    }

    /**
     * `@`/`#` suggestions through the same search connector the Search page uses.
     *
     * People come from the grouped search's user rows (`type_filter=user`), tags from the
     * source's own autocomplete endpoint. A source without a connector answers an empty list
     * (the picker is not offered there); a transport error is returned so the composer can
     * say the lookup failed instead of rendering "no results".
     */
    override val directory: ComposerDirectoryV2 = object : ComposerDirectoryV2 {
        override suspend fun people(
            sourceId: String,
            query: String,
            limit: Int,
        ): Result<List<ComposerPersonV2>> {
            val connector = searchConnectorRegistry?.search(sourceId)
                ?: return Result.success(emptyList())
            if (query.isBlank()) return Result.success(emptyList())
            return connector.search(
                ForumSearchRequest(query = query, typeFilter = SearchTypeFilter.USER),
            ).map { result ->
                result.users
                    .map { ComposerPersonV2(username = it.name, displayName = null) }
                    .filter { it.username.isNotBlank() }
                    .distinctBy { it.username.lowercase() }
                    .take(limit)
            }
        }

        override suspend fun tags(
            sourceId: String,
            query: String,
            limit: Int,
        ): Result<List<String>> {
            val connector = searchConnectorRegistry?.search(sourceId)
                ?: return Result.success(emptyList())
            if (query.isBlank()) return Result.success(emptyList())
            return connector.searchTags(query = query, limit = limit).map { tags ->
                tags.filter(String::isNotBlank)
                    .distinctBy { it.lowercase() }
                    .take(limit)
            }
        }
    }

    /**
     * Stored **channel** drafts only.
     *
     * A topic-keyed reply draft belongs to the thread's own composer and resuming it here
     * would create a second copy; the manager lists what this page can reopen. Channel names
     * come from the source's cached catalog and fall back to the id when it is not loaded.
     */
    override suspend fun drafts(): List<ComposeDraftRecordV2> =
        composeDraftRecordsV2(draftRepository, sourceRepository, nowMs)

    override suspend fun deleteDraftRecord(sourceId: String, channelId: String) {
        deleteComposeDraftRecordV2(draftRepository, sourceId, channelId)
    }

    /**
     * Real `@mention` validation through the source's own endpoint.
     *
     * Only a source that declares `mentionValidation` is asked; anything else answers
     * `supported = false`, so the composer never shows a checked state it did not earn.
     * A source that declares the capability but has no connector is a wiring bug and is
     * reported as a failure instead of being silently treated as validated.
     */
    override suspend fun validateMentions(
        sourceId: String,
        body: String,
    ): Result<MentionValidationV2> {
        val source = sourceRepository.getSource(sourceId)
            ?: return Result.success(MentionValidationV2())
        if (!source.capabilities.search.mentionValidation) {
            return Result.success(MentionValidationV2())
        }
        val connector = searchConnectorRegistry?.search(sourceId)
            ?: return Result.failure(
                IllegalStateException("来源 '${source.name}' 声明了 @提及校验但没有搜索连接器"),
            )
        val names = MENTION_PATTERN.findAll(body)
            .map { it.groupValues[1] }
            .distinct()
            .take(MENTION_LIMIT)
            .toList()
        if (names.isEmpty()) return Result.success(MentionValidationV2(supported = true))
        return connector.checkMentions(names).map { check ->
            MentionValidationV2(supported = true, invalid = check.invalid)
        }
    }

    private fun draftKey(sourceId: String, channelId: String): PostDraftKey =
        PostDraftKey(sourceId, PostDraftTargetKind.CHANNEL, channelId)

    private companion object {
        /**
         * Discourse's handle grammar. Anything else is not a mention the endpoint would
         * accept, so extracting it would produce a false "unknown user" error.
         */
        val MENTION_PATTERN = Regex("@([A-Za-z0-9_.\\-]{1,40})")

        /** Bounded so a pasted wall of handles cannot become a giant request. */
        const val MENTION_LIMIT = 20
    }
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
