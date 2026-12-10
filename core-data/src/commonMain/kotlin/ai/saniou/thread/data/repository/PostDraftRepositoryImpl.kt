package ai.saniou.thread.data.repository

import ai.saniou.thread.domain.model.forum.PostAttachment
import ai.saniou.thread.domain.model.forum.PostDraft
import ai.saniou.thread.domain.model.forum.PostDraftKey
import ai.saniou.thread.domain.model.forum.PostDraftTargetKind
import ai.saniou.thread.domain.model.forum.SavedPostDraft
import ai.saniou.thread.domain.repository.PostDraftRepository
import ai.saniou.thread.domain.repository.SettingsRepository
import ai.saniou.thread.domain.repository.getValue
import ai.saniou.thread.domain.repository.observeValue
import ai.saniou.thread.domain.repository.saveValue
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@OptIn(ExperimentalCoroutinesApi::class)
class PostDraftRepositoryImpl(
    private val settings: SettingsRepository,
) : PostDraftRepository {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val mutex = Mutex()

    override fun observeAll(): Flow<List<SavedPostDraft>> =
        settings.observeValue<String>(INDEX_KEY).mapLatest { raw ->
            decodeIndex(raw).mapNotNull { entry -> get(entry.toDomain()) }
                .sortedByDescending(SavedPostDraft::updatedAtEpochMillis)
        }

    override suspend fun get(key: PostDraftKey): SavedPostDraft? {
        val raw = settings.getValue<String>(storageKey(key)) ?: return null
        return runCatching { json.decodeFromString<PersistedPostDraft>(raw).toDomain(key) }.getOrNull()
    }

    override suspend fun save(draft: SavedPostDraft) {
        if (draft.draft.isEmpty()) {
            discard(draft.key)
            return
        }
        val files = draft.draft.resolvedAttachments
        require(files.size <= MAX_ATTACHMENT_COUNT) {
            "草稿最多保存 $MAX_ATTACHMENT_COUNT 个附件"
        }
        files.forEach { file ->
            require(file.bytes.size <= MAX_ATTACHMENT_FILE_BYTES) {
                "草稿附件「${file.fileName}」不能超过 10 MiB"
            }
        }
        require(files.sumOf { it.bytes.size.toLong() } <= MAX_ATTACHMENT_TOTAL_BYTES) {
            "草稿附件总大小不能超过 30 MiB"
        }
        mutex.withLock {
            "草稿附件不能超过 10 MiB"
        }
        mutex.withLock {
            settings.saveValue(storageKey(draft.key), json.encodeToString(PersistedPostDraft.fromDomain(draft)))
            val index = readIndex().associateByTo(linkedMapOf(), PersistedDraftIndexEntry::stableKey)
            index[draft.key.stableKey] = PersistedDraftIndexEntry.fromDomain(draft)
            val retained = index.values.sortedByDescending(PersistedDraftIndexEntry::updatedAtEpochMillis)
                .take(MAX_DRAFT_COUNT)
            writeIndex(retained)
            val retainedKeys = retained.mapTo(mutableSetOf(), PersistedDraftIndexEntry::stableKey)
            index.values.filter { it.stableKey !in retainedKeys }.forEach { evicted ->
                settings.saveValue<String>(storageKey(evicted.toDomain()), null)
            }
        }
    }

    override suspend fun discard(key: PostDraftKey) {
        mutex.withLock {
            val index = readIndex().filterNot { it.stableKey == key.stableKey }
            writeIndex(index)
            settings.saveValue<String>(storageKey(key), null)
        }
    }

    private suspend fun readIndex(): List<PersistedDraftIndexEntry> =
        decodeIndex(settings.getValue<String>(INDEX_KEY))

    private fun decodeIndex(raw: String?): List<PersistedDraftIndexEntry> = raw?.let {
        runCatching { json.decodeFromString<List<PersistedDraftIndexEntry>>(it) }.getOrDefault(emptyList())
    }.orEmpty()

    private suspend fun writeIndex(entries: List<PersistedDraftIndexEntry>) {
        settings.saveValue(
            INDEX_KEY,
            entries.sortedByDescending(PersistedDraftIndexEntry::updatedAtEpochMillis)
                .take(MAX_DRAFT_COUNT)
                .let(json::encodeToString),
        )
    }

    private fun storageKey(key: PostDraftKey) =
        "post_draft_v1:${key.sourceId}:${key.targetKind.name.lowercase()}:${key.targetId}"

    private companion object {
        const val INDEX_KEY = "post_draft_index_v1"
        const val MAX_DRAFT_COUNT = 100
        const val MAX_ATTACHMENT_COUNT = 10
        const val MAX_ATTACHMENT_FILE_BYTES = 10 * 1024 * 1024
        const val MAX_ATTACHMENT_TOTAL_BYTES = 30 * 1024 * 1024
    }
}

/** A tag never grows into a second paragraph; the composer's own cap is stricter. */
private const val MAX_TAG_LENGTH = 50

@Serializable
private data class PersistedDraftIndexEntry(
    val sourceId: String,
    val targetKind: String,
    val targetId: String,
    val updatedAtEpochMillis: Long,
) {
    val stableKey: String get() = "$sourceId:${targetKind.lowercase()}:$targetId"

    fun toDomain() = PostDraftKey(sourceId, PostDraftTargetKind.valueOf(targetKind), targetId)

    companion object {
        fun fromDomain(value: SavedPostDraft) = PersistedDraftIndexEntry(
            sourceId = value.key.sourceId,
            targetKind = value.key.targetKind.name,
            targetId = value.key.targetId,
            updatedAtEpochMillis = value.updatedAtEpochMillis,
        )
    }
}

private fun PostDraft.isEmpty() =
    content.isBlank() && name.isNullOrBlank() && title.isNullOrBlank() &&
        resolvedAttachments.isEmpty() && poll == null && tags.isEmpty()

@Serializable
private data class PersistedPostDraft(
    val version: Int = 1,
    val sourceId: String,
    val targetKind: String,
    val targetId: String,
    val content: String = "",
    val name: String? = null,
    val title: String? = null,
    val water: Boolean = false,
    /** Version 1 single file; kept so old documents decode unchanged. */
    val attachment: PersistedPostAttachment? = null,
    /** Version 2 ordered list; a version 1 document has none and uses [attachment]. */
    val attachments: List<PersistedPostAttachment> = emptyList(),
    /** Version 3 topic tags; older documents have none and decode as empty. */
    val tags: List<String> = emptyList(),
    val updatedAtEpochMillis: Long,
) {
    fun toDomain(expectedKey: PostDraftKey): SavedPostDraft {
        require(version <= SavedPostDraft.CURRENT_VERSION) {
            "Unsupported draft document version $version"
        }
        val persistedKey = PostDraftKey(
            sourceId,
            PostDraftTargetKind.valueOf(targetKind),
            targetId,
        )
        require(persistedKey == expectedKey) { "Draft storage key mismatch" }
        val files = if (attachments.isNotEmpty()) {
            attachments.map(PersistedPostAttachment::toDomain)
        } else {
            listOfNotNull(attachment?.toDomain())
        }
        return SavedPostDraft(
            version = SavedPostDraft.CURRENT_VERSION,
            key = persistedKey,
            draft = PostDraft(
                content = content,
                name = name,
                title = title,
                water = water,
                // The single field mirrors the first file so a legacy single-attachment
                // reader keeps seeing one; the ordered list stays authoritative.
                attachment = files.firstOrNull(),
                attachments = files,
                tags = tags,
            ),
            updatedAtEpochMillis = updatedAtEpochMillis,
        )
    }

    companion object {
        fun fromDomain(value: SavedPostDraft) = PersistedPostDraft(
            version = SavedPostDraft.CURRENT_VERSION,
            sourceId = value.key.sourceId,
            targetKind = value.key.targetKind.name,
            targetId = value.key.targetId,
            content = value.draft.content.take(200_000),
            name = value.draft.name?.take(200),
            title = value.draft.title?.take(500),
            water = value.draft.water,
            // One representation only: the ordered list carries every file, including a
            // single one, so a document never stores the same bytes twice.
            attachment = null,
            attachments = value.draft.resolvedAttachments.map(PersistedPostAttachment::fromDomain),
            tags = value.draft.tags.map { it.take(MAX_TAG_LENGTH) },
            updatedAtEpochMillis = value.updatedAtEpochMillis,
        )
    }
}

@Serializable
private data class PersistedPostAttachment(
    val fileName: String,
    val bytes: ByteArray,
    val contentType: String,
) {
    fun toDomain() = PostAttachment(fileName, bytes, contentType)

    companion object {
        fun fromDomain(value: PostAttachment) = PersistedPostAttachment(
            value.fileName.take(255),
            value.bytes,
            value.contentType.take(120),
        )
    }
}
