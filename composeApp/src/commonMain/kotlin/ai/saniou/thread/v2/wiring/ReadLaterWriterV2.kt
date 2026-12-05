package ai.saniou.thread.v2.wiring

import ai.saniou.thread.domain.model.readlater.ReadLaterItem
import ai.saniou.thread.domain.repository.ReadLaterRepository
import kotlin.time.Clock
import kotlin.time.ExperimentalTime

/**
 * The one 稍后读 writer in the v2 shell.
 *
 * A read-later row is a pointer, so writing one needs nothing but the target
 * identity plus the title/excerpt the user is looking at. Every caller passes a
 * real target (`sourceId` + `sourceType` + `targetId`) that a reader route can
 * open; a caller without a real target must not call this, because the row it
 * would write could not be opened afterwards.
 *
 * Saving the same target twice is one row (`INSERT OR REPLACE` on the identity
 * id), so the button is safe to press twice.
 */
class ReadLaterWriterV2(
    private val repository: ReadLaterRepository,
    private val nowMs: () -> Long = { currentTimeMs() },
) {
    /** Saves [targetId] for later and returns the stored row. */
    suspend fun save(
        sourceId: String,
        sourceType: String,
        targetId: String,
        title: String,
        excerpt: String? = null,
        url: String? = null,
    ): Result<ReadLaterItem> {
        if (sourceId.isBlank() || targetId.isBlank()) {
            return Result.failure(IllegalArgumentException("稍后读目标缺少来源或 ID"))
        }
        if (title.isBlank()) {
            return Result.failure(IllegalArgumentException("稍后读目标缺少标题"))
        }
        val item = ReadLaterItem(
            id = ReadLaterItem.idOf(sourceId, sourceType, targetId),
            sourceId = sourceId,
            sourceType = sourceType,
            targetId = targetId,
            title = title,
            excerpt = excerpt?.takeIf { it.isNotBlank() },
            url = url?.takeIf { it.isNotBlank() },
            createdAt = kotlin.time.Instant.fromEpochMilliseconds(nowMs()),
        )
        return repository.add(item)
    }

    suspend fun remove(sourceId: String, sourceType: String, targetId: String): Result<Unit> =
        repository.remove(ReadLaterItem.idOf(sourceId, sourceType, targetId))
}

@OptIn(ExperimentalTime::class)
private fun currentTimeMs(): Long = Clock.System.now().toEpochMilliseconds()
