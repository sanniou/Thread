package ai.saniou.thread.feature.wiring

import ai.saniou.coreui.platform.AttachmentPicker
import ai.saniou.thread.domain.model.forum.Channel
import ai.saniou.thread.domain.model.forum.PostAttachment
import ai.saniou.thread.domain.model.forum.PostDraft
import ai.saniou.thread.domain.model.forum.PostDraftKey
import ai.saniou.thread.domain.model.forum.PostDraftTargetKind
import ai.saniou.thread.domain.model.forum.PostPollDraft
import ai.saniou.thread.domain.model.forum.RemoteDraft
import ai.saniou.thread.domain.model.forum.RemoteDraftConflictException
import ai.saniou.thread.domain.model.forum.SavedPostDraft
import ai.saniou.thread.domain.model.search.ForumSearchRequest
import ai.saniou.thread.domain.model.search.SearchTypeFilter
import ai.saniou.thread.domain.model.forum.UploadProgress
import ai.saniou.thread.domain.repository.PostDraftRepository
import ai.saniou.thread.domain.repository.PostRepository
import ai.saniou.thread.domain.repository.Source
import ai.saniou.thread.domain.repository.SourceRepository
import ai.saniou.thread.domain.source.ConnectorRegistry
import ai.saniou.thread.domain.source.DraftConnector
import ai.saniou.thread.feature.compose.ComposeChannelGroup
import ai.saniou.thread.feature.compose.ComposeChannel
import ai.saniou.thread.feature.compose.ComposeDependencies
import ai.saniou.thread.feature.compose.ComposeDraft
import ai.saniou.thread.feature.compose.ComposeResult
import ai.saniou.thread.feature.compose.ComposeSource
import ai.saniou.thread.feature.compose.ComposerDirectory
import ai.saniou.thread.feature.compose.ComposerPerson
import ai.saniou.thread.feature.compose.ComposerPhraseLibrary
import ai.saniou.thread.feature.compose.ComposeDraftRecord
import ai.saniou.thread.feature.compose.ComposeDraftOrigin
import ai.saniou.thread.feature.compose.ComposeDraftSaveOutcome
import ai.saniou.thread.feature.compose.ComposeStoredDraft
import ai.saniou.thread.feature.compose.FileComposerPhraseStore
import ai.saniou.thread.feature.compose.MentionValidation
import ai.saniou.thread.feature.dialect.SourceIdentityTable
import ai.saniou.thread.feature.format.relativeTimeLabel
import kotlin.time.Clock
import kotlin.time.ExperimentalTime
import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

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
class DomainComposeDependencies(
    private val sourceRepository: SourceRepository,
    private val postRepository: PostRepository,
    private val requiresTitle: (Source) -> Boolean = { it.capabilities.supportsTopicWindow },
    private val maxSnapshotReads: Int = 2,
    private val draftRepository: PostDraftRepository? = null,
    private val attachmentPicker: AttachmentPicker? = null,
    private val nowMs: () -> Long = { currentTimeMillis() },
    /** Mention validation goes through the search connectors' `checkMentions`. */
    private val searchConnectorRegistry: ConnectorRegistry? = null,
    /** Server-draft connector lookup; absent leaves the composer local-only. */
    private val draftConnectorRegistry: ConnectorRegistry? = null,
    /** Local phrase file; the desktop port persists, mobile honestly keeps a session copy. */
    private val phraseStore: FileComposerPhraseStore = FileComposerPhraseStore(),
) : ComposeDependencies {

    override suspend fun sources(): List<ComposeSource> = sourceRepository
        .getAvailableSources()
        .filter { it.capabilities.supportsTopicCreation }
        .map { source ->
            ComposeSource(
                id = source.id,
                name = source.name,
                accent = SourceIdentityTable.accentFor(source.id),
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

    override suspend fun channels(sourceId: String): Result<List<ComposeChannelGroup>> {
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
            channels.toComposeChannelGroups()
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
    ): Result<ComposeResult> = submitInternal(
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
    ): Result<ComposeResult> = submitInternal(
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
    ): Result<ComposeResult> {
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
            ComposeResult(
                topicId = result.topicId?.takeIf { it.isNotBlank() },
                postId = result.postId?.takeIf { it.isNotBlank() },
                message = result.message,
                sourceId = result.sourceId.ifBlank { sourceId },
            )
        }
    }

    override suspend fun loadDraft(sourceId: String, channelId: String): ComposeDraft? {
        val repository = draftRepository ?: return null
        val saved = runCatching { repository.get(draftKey(sourceId, channelId)) }.getOrNull()
            ?: return null
        return saved.toComposeDraft()
    }

    /**
     * Merges the local draft with the source's own composer draft.
     *
     * The server copy wins only when its `updated_at` is newer than the local save (or when
     * the server does not publish a timestamp, in which case it is authoritative). A draft
     * that exists only locally stays usable; a draft that exists only on the server is
     * offered with its sequence so the next save advances instead of colliding. Attachments
     * and polls are client-only, so they survive a server takeover.
     */
    override suspend fun loadStoredDraft(
        sourceId: String,
        channelId: String,
    ): ComposeStoredDraft? {
        val repository = draftRepository
        val localSaved = repository?.let {
            runCatching { it.get(draftKey(sourceId, channelId)) }.getOrNull()
        }
        val localDraft = localSaved?.toComposeDraft()
        val connector = composeDraftConnector(sourceId)
        val key = connector?.composerDraftKey(PostDraftTargetKind.CHANNEL, channelId)
        if (connector == null || key == null) {
            return localDraft?.let { ComposeStoredDraft(draft = it) }
        }
        val remoteDoc = runCatching { connector.getDraft(key) }.getOrNull()?.getOrNull()
        val remoteDraft = remoteDoc?.let { decodeServerDraft(it) }?.takeIf { !it.isEmpty }
        if (remoteDraft == null) {
            return localDraft?.let { ComposeStoredDraft(draft = it) }
        }
        if (localDraft == null || localSaved == null) {
            return ComposeStoredDraft(
                draft = remoteDraft,
                remoteSequence = remoteDoc.sequence,
                baseDraft = remoteDraft,
                origin = ComposeDraftOrigin.Server,
            )
        }
        val remoteUpdatedAt = remoteUpdatedAt(connector, key)
        val serverNewer = remoteUpdatedAt == null ||
            remoteUpdatedAt > localSaved.updatedAtEpochMillis
        if (!serverNewer) {
            return ComposeStoredDraft(
                draft = localDraft,
                remoteSequence = remoteDoc.sequence,
                baseDraft = remoteDraft,
                origin = ComposeDraftOrigin.Local,
            )
        }
        val merged = remoteDraft.withClientOnlyFieldsFrom(localDraft)
        return ComposeStoredDraft(
            draft = merged,
            remoteSequence = remoteDoc.sequence,
            baseDraft = remoteDraft,
            origin = if (merged == remoteDraft) {
                ComposeDraftOrigin.Server
            } else {
                ComposeDraftOrigin.Merged
            },
        )
    }

    override suspend fun saveDraft(
        sourceId: String,
        channelId: String,
        draft: ComposeDraft,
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

    /**
     * Saves the local copy first, then the server draft for a source that serves one.
     *
     * A 409 is returned as a real choice instead of being retried with `force_save`; the
     * local copy is already durable, so cancelling the dialog loses nothing typed here.
     */
    override suspend fun saveStoredDraft(
        sourceId: String,
        channelId: String,
        draft: ComposeDraft,
        remoteSequence: Int?,
        baseDraft: ComposeDraft?,
        force: Boolean,
    ): ComposeDraftSaveOutcome {
        try {
            saveDraft(sourceId, channelId, draft)
        } catch (cancel: kotlinx.coroutines.CancellationException) {
            throw cancel
        } catch (failure: Throwable) {
            return ComposeDraftSaveOutcome.Failed(failure.message ?: "草稿保存失败")
        }
        val connector = composeDraftConnector(sourceId)
        val key = connector?.composerDraftKey(PostDraftTargetKind.CHANNEL, channelId)
        if (connector == null || key == null) {
            return ComposeDraftSaveOutcome.Saved()
        }
        val saved = try {
            connector.saveDraft(
                key = key,
                data = encodeServerDraft(draft, channelId),
                sequence = remoteSequence ?: 0,
                force = force,
            )
        } catch (cancel: kotlinx.coroutines.CancellationException) {
            throw cancel
        } catch (failure: Throwable) {
            return ComposeDraftSaveOutcome.Failed(failure.message ?: "服务器草稿保存失败")
        }
        return saved.fold(
            onSuccess = { ComposeDraftSaveOutcome.Saved(it.sequence) },
            onFailure = { failure ->
                if (failure !is RemoteDraftConflictException) {
                    return@fold ComposeDraftSaveOutcome.Failed(
                        failure.message ?: "服务器草稿保存失败",
                    )
                }
                val remoteDoc = try {
                    connector.getDraft(key).getOrNull()
                } catch (cancel: kotlinx.coroutines.CancellationException) {
                    throw cancel
                } catch (_: Throwable) {
                    null
                } ?: return@fold ComposeDraftSaveOutcome.Failed(
                    "服务器草稿已在别处更新，但读取服务器版本失败；本机内容已保存",
                )
                ComposeDraftSaveOutcome.Conflict(
                    base = baseDraft,
                    local = draft,
                    remote = remoteDoc.let(::decodeServerDraft),
                    remoteSequence = remoteDoc.sequence,
                    canForce = connector.supportsForceSave,
                )
            },
        )
    }

    override suspend fun discardStoredDraft(
        sourceId: String,
        channelId: String,
        remoteSequence: Int?,
    ) {
        runCatching { discardDraft(sourceId, channelId) }
        val connector = composeDraftConnector(sourceId) ?: return
        val key = connector.composerDraftKey(PostDraftTargetKind.CHANNEL, channelId) ?: return
        // Best-effort: sending or clearing already succeeded locally, and a stale server
        // copy is less harmful than turning a successful post into a failure dialog.
        runCatching { connector.deleteDraft(key, remoteSequence ?: 0) }
    }

    override suspend fun pickAttachment(): PostAttachment? = attachmentPicker?.pickImage()

    override suspend fun pickMedia(): PostAttachment? = attachmentPicker?.pickMedia()

    override suspend fun loadPhrases(): ComposerPhraseLibrary = phraseStore.load()

    override suspend fun savePhrases(library: ComposerPhraseLibrary) {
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
    override val directory: ComposerDirectory = object : ComposerDirectory {
        override suspend fun people(
            sourceId: String,
            query: String,
            limit: Int,
        ): Result<List<ComposerPerson>> {
            val connector = searchConnectorRegistry?.search(sourceId)
                ?: return Result.success(emptyList())
            if (query.isBlank()) return Result.success(emptyList())
            return connector.search(
                ForumSearchRequest(query = query, typeFilter = SearchTypeFilter.USER),
            ).map { result ->
                result.users
                    .map { ComposerPerson(username = it.name, displayName = null) }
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
    override suspend fun drafts(): List<ComposeDraftRecord> =
        composeDraftRecords(draftRepository, sourceRepository, nowMs)

    override suspend fun deleteDraftRecord(sourceId: String, channelId: String) {
        deleteComposeDraftRecord(draftRepository, sourceId, channelId)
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
    ): Result<MentionValidation> {
        val source = sourceRepository.getSource(sourceId)
            ?: return Result.success(MentionValidation())
        if (!source.capabilities.search.mentionValidation) {
            return Result.success(MentionValidation())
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
        if (names.isEmpty()) return Result.success(MentionValidation(supported = true))
        return connector.checkMentions(names).map { check ->
            MentionValidation(supported = true, invalid = check.invalid)
        }
    }

    private fun draftKey(sourceId: String, channelId: String): PostDraftKey =
        PostDraftKey(sourceId, PostDraftTargetKind.CHANNEL, channelId)

    /**
     * The server draft connector, only when the source declares the capability.
     *
     * A connector that exists while the source denies the capability is a wiring mismatch;
     * the composer must not write a draft the source says it cannot serve.
     */
    private fun composeDraftConnector(sourceId: String): DraftConnector? {
        val registry = draftConnectorRegistry ?: return null
        val source = runCatching { sourceRepository.getSource(sourceId) }.getOrNull() ?: return null
        if (!source.capabilities.supportsServerDrafts) return null
        return registry.drafts(sourceId)
    }

    private suspend fun remoteUpdatedAt(connector: DraftConnector, key: String): Long? =
        runCatching { connector.getDrafts(0, DRAFT_LOOKUP_LIMIT) }.getOrNull()?.getOrNull()
            ?.firstOrNull { it.key == key }
            ?.updatedAtEpochMillis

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
private fun currentTimeMillis(): Long = Clock.System.now().toEpochMilliseconds()

internal fun Channel.toComposeChannel(): ComposeChannel = ComposeChannel(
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
internal fun List<Channel>.toComposeChannelGroups(): List<ComposeChannelGroup> =
    flattenChannels()
        .groupBy { it.groupName.ifBlank { UNGROUPED_COMPOSE } }
        .map { (name, channels) ->
            ComposeChannelGroup(
                id = name,
                name = name,
                channels = channels.map { it.toComposeChannel() },
            )
        }

private fun List<Channel>.flattenChannels(): List<Channel> =
    flatMap { channel -> listOf(channel) + channel.children.flattenChannels() }

private const val UNGROUPED_COMPOSE = "未分组"

/** Maps a persisted local draft into the composer's payload (attachments included). */
private fun SavedPostDraft.toComposeDraft(): ComposeDraft = ComposeDraft(
    title = draft.title.orEmpty(),
    body = draft.content,
    attachments = draft.resolvedAttachments,
    poll = draft.poll,
    water = draft.water,
    original = draft.original,
    authorName = draft.name.orEmpty(),
)

/** Writer payload for the Discourse composer draft (`reply`/`title`/`categoryId`). */
private fun encodeServerDraft(draft: ComposeDraft, channelId: String): String =
    buildJsonObject {
        put("reply", draft.body)
        put("title", draft.title)
        put("action", "create_topic")
        channelId.toIntOrNull()?.let { put("categoryId", it) }
    }.toString()

/**
 * Reads only the fields the composer owns from a server payload.
 *
 * A source that stores a different JSON shape yields an empty draft instead of an
 * exception; the empty draft is then ignored and the local copy stays authoritative.
 */
private fun decodeServerDraft(remote: RemoteDraft): ComposeDraft {
    val body = runCatching { Json.parseToJsonElement(remote.data).jsonObject }.getOrNull()
        ?: return ComposeDraft()
    fun text(key: String): String =
        body[key]?.jsonPrimitive?.contentOrNull.orEmpty()
    return ComposeDraft(title = text("title"), body = text("reply"))
}

/** Server drafts cannot carry files, polls or author overrides; the local copy keeps them. */
private fun ComposeDraft.withClientOnlyFieldsFrom(local: ComposeDraft): ComposeDraft = copy(
    attachments = local.attachments,
    poll = local.poll,
    water = local.water,
    original = local.original,
    authorName = local.authorName,
)

private const val DRAFT_LOOKUP_LIMIT = 50
