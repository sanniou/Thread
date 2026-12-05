package ai.saniou.thread.v2.wiring

import ai.saniou.thread.data.paging.LocalPagingQueries
import ai.saniou.thread.domain.model.readlater.ReadLaterItem
import ai.saniou.thread.domain.paging.PageRequest
import ai.saniou.thread.domain.repository.ReadLaterRepository
import ai.saniou.thread.v2.dialect.SourceIdentityTableV2
import ai.saniou.thread.v2.format.absoluteDateTimeLabelV2
import ai.saniou.thread.v2.format.relativeTimeLabelV2
import ai.saniou.thread.v2.readlater.ReadLaterDependenciesV2
import ai.saniou.thread.v2.readlater.ReadLaterPageDataV2
import ai.saniou.thread.v2.readlater.ReadLaterQueryV2
import ai.saniou.thread.v2.readlater.ReadLaterRowV2
import kotlin.time.Clock
import kotlin.time.ExperimentalTime

/**
 * Production [ReadLaterDependenciesV2] over [ReadLaterRepository].
 *
 * One call is one keyset read on `(createdAt DESC, id ASC)`; the anchor is the
 * previous page's opaque token and the count is the repository's own count query,
 * reported as `totalItems` instead of being inferred from the page size.
 *
 * [sourceNameFor] resolves a display name for the stored `sourceId`; when the
 * source is gone the id itself is shown, because a row with an unknown source is
 * still a real saved row.
 */
class DomainReadLaterDependenciesV2(
    private val repository: ReadLaterRepository,
    private val sourceNameFor: (String) -> String? = { null },
    private val nowMs: () -> Long = { currentTimeMs() },
    private val onOpenRow: (ReadLaterRowV2) -> Unit = {},
    private val onOpenLink: (String) -> Unit = {},
) : ReadLaterDependenciesV2 {

    override suspend fun load(query: ReadLaterQueryV2): Result<ReadLaterPageDataV2> = runCatching {
        val page = repository.getPage(
            PageRequest(
                anchor = query.anchor,
                limit = PageSize,
                queryFingerprint = LocalPagingQueries.readLater(),
            ),
        ).getOrThrow()
        val now = nowMs()
        ReadLaterPageDataV2(
            items = page.items.map { it.toRow(now) },
            nextToken = page.next,
            hasMore = page.hasMore,
            totalItems = (page.totalItems ?: page.items.size.toLong()).toInt(),
        )
    }

    override suspend fun remove(id: String): Result<Unit> = repository.remove(id)

    override fun openRow(row: ReadLaterRowV2) = onOpenRow(row)

    override fun openLink(url: String) {
        if (url.isNotBlank()) onOpenLink(url)
    }

    private fun ReadLaterItem.toRow(nowMs: Long): ReadLaterRowV2 {
        val createdMs = createdAt.toEpochMilliseconds()
        return ReadLaterRowV2(
            item = this,
            sourceName = sourceNameFor(sourceId)?.takeIf { it.isNotBlank() } ?: sourceId,
            relativeLabel = relativeTimeLabelV2(nowMs, createdMs),
            absoluteLabel = absoluteDateTimeLabelV2(createdMs),
            source = SourceIdentityTableV2.accentFor(sourceId),
        )
    }

    private companion object {
        const val PageSize = 30
    }
}

@OptIn(ExperimentalTime::class)
private fun currentTimeMs(): Long = Clock.System.now().toEpochMilliseconds()
