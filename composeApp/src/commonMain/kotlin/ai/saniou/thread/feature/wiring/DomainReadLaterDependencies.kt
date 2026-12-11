package ai.saniou.thread.feature.wiring

import ai.saniou.thread.domain.paging.LocalPagingQueries
import ai.saniou.thread.domain.model.readlater.ReadLaterItem
import ai.saniou.thread.domain.paging.PageRequest
import ai.saniou.thread.domain.repository.ReadLaterRepository
import ai.saniou.thread.feature.dialect.SourceIdentityTable
import ai.saniou.thread.feature.format.absoluteDateTimeLabel
import ai.saniou.thread.feature.format.relativeTimeLabel
import ai.saniou.thread.feature.readlater.ReadLaterDependencies
import ai.saniou.thread.feature.readlater.ReadLaterPageData
import ai.saniou.thread.feature.readlater.ReadLaterQuery
import ai.saniou.thread.feature.readlater.ReadLaterRow
import kotlin.time.Clock
import kotlin.time.ExperimentalTime

/**
 * Production [ReadLaterDependencies] over [ReadLaterRepository].
 *
 * One call is one keyset read on `(createdAt DESC, id ASC)`; the anchor is the
 * previous page's opaque token and the count is the repository's own count query,
 * reported as `totalItems` instead of being inferred from the page size.
 *
 * [sourceNameFor] resolves a display name for the stored `sourceId`; when the
 * source is gone the id itself is shown, because a row with an unknown source is
 * still a real saved row.
 */
class DomainReadLaterDependencies(
    private val repository: ReadLaterRepository,
    private val sourceNameFor: (String) -> String? = { null },
    private val nowMs: () -> Long = { currentTimeMs() },
    private val onOpenRow: (ReadLaterRow) -> Unit = {},
    private val onOpenLink: (String) -> Unit = {},
) : ReadLaterDependencies {

    override suspend fun load(query: ReadLaterQuery): Result<ReadLaterPageData> = runCatching {
        val page = repository.getPage(
            PageRequest(
                anchor = query.anchor,
                limit = PageSize,
                queryFingerprint = LocalPagingQueries.readLater(),
            ),
        ).getOrThrow()
        val now = nowMs()
        ReadLaterPageData(
            items = page.items.map { it.toRow(now) },
            nextToken = page.next,
            hasMore = page.hasMore,
            totalItems = (page.totalItems ?: page.items.size.toLong()).toInt(),
        )
    }

    override suspend fun remove(id: String): Result<Unit> = repository.remove(id)

    override fun openRow(row: ReadLaterRow) = onOpenRow(row)

    override fun openLink(url: String) {
        if (url.isNotBlank()) onOpenLink(url)
    }

    private fun ReadLaterItem.toRow(nowMs: Long): ReadLaterRow {
        val createdMs = createdAt.toEpochMilliseconds()
        return ReadLaterRow(
            item = this,
            sourceName = sourceNameFor(sourceId)?.takeIf { it.isNotBlank() } ?: sourceId,
            relativeLabel = relativeTimeLabel(nowMs, createdMs),
            absoluteLabel = absoluteDateTimeLabel(createdMs),
            source = SourceIdentityTable.accentFor(sourceId),
        )
    }

    private companion object {
        const val PageSize = 30
    }
}

@OptIn(ExperimentalTime::class)
private fun currentTimeMs(): Long = Clock.System.now().toEpochMilliseconds()
