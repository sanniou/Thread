package ai.saniou.thread.data.repository

import ai.saniou.corecommon.coroutines.ioDispatcher
import ai.saniou.thread.db.Database
import ai.saniou.thread.db.table.InboxEventEntity
import ai.saniou.thread.domain.model.content.ContentReference
import ai.saniou.thread.domain.model.content.ContentReferenceKind
import ai.saniou.thread.domain.model.inbox.InboxEvent
import ai.saniou.thread.domain.model.inbox.InboxFilter
import ai.saniou.thread.domain.model.inbox.InboxFilterCounts
import ai.saniou.thread.domain.model.inbox.InboxKind
import ai.saniou.thread.domain.model.inbox.InboxPage
import ai.saniou.thread.domain.model.inbox.InboxSourceCount
import ai.saniou.thread.data.paging.LocalKeysetCursor
import ai.saniou.thread.data.paging.LocalKeysetTokens
import ai.saniou.thread.domain.paging.LocalPagingQueries
import ai.saniou.thread.data.paging.PagingSurfaces
import ai.saniou.thread.domain.model.inbox.InboxSummary
import ai.saniou.thread.domain.paging.Page
import ai.saniou.thread.domain.paging.PageRequest
import ai.saniou.thread.domain.paging.threadPagingConfig
import ai.saniou.thread.domain.repository.InboxPagingRepository
import ai.saniou.thread.domain.repository.InboxRepository
import androidx.paging.Pager
import androidx.paging.PagingData
import androidx.paging.map
import app.cash.sqldelight.coroutines.asFlow
import app.cash.sqldelight.coroutines.mapToList
import app.cash.sqldelight.coroutines.mapToOne
import app.cash.sqldelight.paging3.QueryPagingSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlin.time.Clock
import kotlin.time.Instant

class InboxRepositoryImpl(
    private val db: Database,
) : InboxRepository, InboxPagingRepository {
    override fun getInbox(filter: InboxFilter): Flow<PagingData<InboxEvent>> = Pager(
        config = threadPagingConfig(),
        pagingSourceFactory = {
            QueryPagingSource(
                transacter = db.inboxEventQueries,
                context = Dispatchers.Default,
                countQuery = db.inboxEventQueries.countInbox(
                    unreadOnly = filter.unreadOnly.asLong(),
                    sourceIdFilter = filter.sourceId,
                    kindFilter = filter.kind?.name,
                    systemOnly = filter.systemOnly.asLong(),
                    includeMuted = filter.includeMuted.asLong(),
                    query = filter.query.trim(),
                ),
                queryProvider = { limit, offset ->
                    db.inboxEventQueries.getInboxPaging(
                        unreadOnly = filter.unreadOnly.asLong(),
                        sourceIdFilter = filter.sourceId,
                        kindFilter = filter.kind?.name,
                        systemOnly = filter.systemOnly.asLong(),
                        includeMuted = filter.includeMuted.asLong(),
                        query = filter.query.trim(),
                        limit = limit,
                        offset = offset,
                    )
                },
            )
        },
    ).flow.map { data -> data.map(InboxEventEntity::toDomain) }

    override suspend fun getInboxPage(filter: InboxFilter, limit: Int, offset: Int): InboxPage =
        withContext(ioDispatcher) {
            require(limit > 0) { "limit must be positive" }
            require(offset >= 0) { "offset must not be negative" }
            val query = filter.query.trim()
            val rows = db.inboxEventQueries.getInboxPaging(
                unreadOnly = filter.unreadOnly.asLong(),
                sourceIdFilter = filter.sourceId,
                kindFilter = filter.kind?.name,
                systemOnly = filter.systemOnly.asLong(),
                includeMuted = filter.includeMuted.asLong(),
                query = query,
                limit = limit.toLong(),
                offset = offset.toLong(),
            ).executeAsList()
            val total = db.inboxEventQueries.countInbox(
                unreadOnly = filter.unreadOnly.asLong(),
                sourceIdFilter = filter.sourceId,
                kindFilter = filter.kind?.name,
                systemOnly = filter.systemOnly.asLong(),
                includeMuted = filter.includeMuted.asLong(),
                query = query,
            ).executeAsOne().toInt()
            InboxPage(
                items = rows.map(InboxEventEntity::toDomain),
                total = total,
                limit = limit,
                offset = offset,
            )
        }

    /**
     * One keyset page for the v2 Inbox.
     *
     * The token carries `(priority, occurredAt, id)`: the same three columns the
     * existing query orders by. The predicate is that order's strict "after"
     * position, so a newly synced event (or a deletion) between two reads cannot
     * shift the next page the way an offset would. One extra row is read so
     * `next` only exists when another row really does.
     */
    override suspend fun getInboxPage(
        filter: InboxFilter,
        request: PageRequest,
    ): Result<Page<InboxEvent>> = withContext(ioDispatcher) {
        runCatching {
            val query = filter.query.trim()
            val tokens = LocalKeysetTokens(
                surface = PagingSurfaces.INBOX,
                query = LocalPagingQueries.inbox(filter),
            )
            val cursor = tokens.cursorOf(request)
            val rows = db.inboxEventQueries.getInboxPagingKeyset(
                unreadOnly = filter.unreadOnly.asLong(),
                sourceIdFilter = filter.sourceId,
                kindFilter = filter.kind?.name,
                systemOnly = filter.systemOnly.asLong(),
                includeMuted = filter.includeMuted.asLong(),
                query = query,
                cursorPriority = cursor?.sortKeys?.getOrNull(0),
                cursorOccurredAt = cursor?.sortKeys?.getOrNull(1),
                cursorId = cursor?.id,
                limit = (request.limit + 1).toLong(),
            ).executeAsList()
            val pageRows = rows.take(request.limit).map(InboxEventEntity::toDomain)
            val next = if (rows.size > request.limit) {
                tokens.encode(pageRows.last().toKeysetCursor())
            } else {
                null
            }
            tokens.page(
                items = pageRows,
                nextToken = next,
                totalItems = db.inboxEventQueries.countInbox(
                    unreadOnly = filter.unreadOnly.asLong(),
                    sourceIdFilter = filter.sourceId,
                    kindFilter = filter.kind?.name,
                    systemOnly = filter.systemOnly.asLong(),
                    includeMuted = filter.includeMuted.asLong(),
                    query = query,
                ).executeAsOne(),
            )
        }
    }

    private fun InboxEvent.toKeysetCursor(): LocalKeysetCursor = LocalKeysetCursor(
        sortKeys = listOf(priority.toLong(), occurredAt.toEpochMilliseconds()),
        id = id,
    )

    override suspend fun getInboxFilterCounts(): InboxFilterCounts = withContext(ioDispatcher) {
        val row = db.inboxEventQueries.getInboxFilterCounts().executeAsOne()
        InboxFilterCounts(
            all = row.allCount.toInt(),
            unread = row.unreadCount.toInt(),
            mentions = row.mentionCount.toInt(),
            system = row.systemCount.toInt(),
        )
    }

    override suspend fun getUnreadSourceIds(filter: InboxFilter): List<String> =
        withContext(ioDispatcher) {
            db.inboxEventQueries.getUnreadInboxSourceIds(
                sourceIdFilter = filter.sourceId,
                kindFilter = filter.kind?.name,
                systemOnly = filter.systemOnly.asLong(),
                includeMuted = filter.includeMuted.asLong(),
                query = filter.query.trim(),
            ).executeAsList()
        }

    override fun observeMutedSourceIds(): Flow<Set<String>> =
        db.inboxEventQueries.getAllInboxSourcePreferences()
            .asFlow()
            .mapToList(ioDispatcher)
            .map { rows -> rows.filter { it.muted != 0L }.mapTo(mutableSetOf()) { it.sourceId } }

    override suspend fun getInboxEvent(id: String): InboxEvent? = withContext(ioDispatcher) {
        db.inboxEventQueries.getInboxEvent(id).executeAsOneOrNull()?.toDomain()
    }

    override fun observeSummary(): Flow<InboxSummary> = combine(
        db.inboxEventQueries.getInboxSummary().asFlow().mapToOne(ioDispatcher),
        db.inboxEventQueries.getInboxSourceCounts().asFlow().mapToList(ioDispatcher),
        db.inboxEventQueries.getUnreadInboxKindCounts().asFlow().mapToList(ioDispatcher),
    ) { summary, sources, kinds ->
        InboxSummary(
            total = summary.totalCount.toInt(),
            unread = summary.unreadCount.toInt(),
            muted = summary.mutedCount.toInt(),
            sourceCounts = sources.map { row ->
                InboxSourceCount(
                    sourceId = row.sourceId,
                    total = row.totalCount.toInt(),
                    unread = row.unreadCount.toInt(),
                    muted = row.muted,
                )
            },
            unreadByKind = kinds.mapNotNull { row ->
                InboxKind.entries.firstOrNull { it.name == row.kind }?.let { it to row.unreadCount.toInt() }
            }.toMap(),
        )
    }

    override suspend fun upsert(event: InboxEvent) = withContext(ioDispatcher) {
        val sourceMuted = db.inboxEventQueries.getInboxSourcePreference(event.sourceId)
            .executeAsOneOrNull()?.muted == 1L
        val reference = event.reference
        db.inboxEventQueries.upsertInboxEvent(
            id = event.id,
            kind = event.kind.name,
            sourceId = event.sourceId,
            title = event.title,
            summary = event.summary,
            contentKind = reference?.kind?.name,
            contentId = reference?.id,
            contentSourceId = reference?.sourceId,
            parentId = reference?.parentId,
            canonicalUrl = reference?.canonicalUrl,
            occurredAt = event.occurredAt.toEpochMilliseconds(),
            readAt = event.readAt?.toEpochMilliseconds(),
            muted = (event.muted || sourceMuted).asLong(),
            priority = event.priority.toLong(),
            actorName = event.actorName?.takeIf { it.isNotBlank() },
        )
        Unit
    }

    override suspend fun upsertSynced(event: InboxEvent) = withContext(ioDispatcher) {
        val sourceMuted = db.inboxEventQueries.getInboxSourcePreference(event.sourceId)
            .executeAsOneOrNull()?.muted == 1L
        val reference = event.reference
        db.inboxEventQueries.upsertSyncedInboxEvent(
            id = event.id,
            kind = event.kind.name,
            sourceId = event.sourceId,
            title = event.title,
            summary = event.summary,
            contentKind = reference?.kind?.name,
            contentId = reference?.id,
            contentSourceId = reference?.sourceId,
            parentId = reference?.parentId,
            canonicalUrl = reference?.canonicalUrl,
            occurredAt = event.occurredAt.toEpochMilliseconds(),
            readAt = event.readAt?.toEpochMilliseconds(),
            muted = (event.muted || sourceMuted).asLong(),
            priority = event.priority.toLong(),
            actorName = event.actorName?.takeIf { it.isNotBlank() },
        )
        Unit
    }

    override suspend fun markRead(id: String, read: Boolean) = withContext(ioDispatcher) {
        db.inboxEventQueries.markInboxRead(
            readAt = Clock.System.now().toEpochMilliseconds().takeIf { read },
            id = id,
        )
        Unit
    }

    override suspend fun markAllRead(filter: InboxFilter) = withContext(ioDispatcher) {
        db.inboxEventQueries.markAllInboxRead(
            readAt = Clock.System.now().toEpochMilliseconds(),
            sourceIdFilter = filter.sourceId,
            kindFilter = filter.kind?.name,
            systemOnly = filter.systemOnly.asLong(),
            includeMuted = filter.includeMuted.asLong(),
            query = filter.query.trim(),
        )
        Unit
    }

    override suspend fun setSourceMuted(sourceId: String, muted: Boolean) = withContext(ioDispatcher) {
        require(sourceId.isNotBlank())
        db.transaction {
            db.inboxEventQueries.upsertInboxSourcePreference(
                sourceId = sourceId,
                muted = muted.asLong(),
                updatedAt = Clock.System.now().toEpochMilliseconds(),
            )
            db.inboxEventQueries.setInboxSourceMuted(muted.asLong(), sourceId)
        }
    }

    override suspend fun delete(id: String) = withContext(ioDispatcher) {
        db.inboxEventQueries.deleteInboxEvent(id)
        Unit
    }
}

private fun InboxEventEntity.toDomain(): InboxEvent {
    val reference = contentKind?.let { kind ->
        contentId?.let { contentId ->
            runCatching {
                ContentReference(
                    kind = ContentReferenceKind.valueOf(kind),
                    id = contentId,
                    sourceId = contentSourceId,
                    parentId = parentId,
                    canonicalUrl = canonicalUrl,
                )
            }.getOrNull()
        }
    }
    return InboxEvent(
        id = id,
        kind = runCatching { InboxKind.valueOf(kind) }.getOrDefault(InboxKind.SYSTEM),
        sourceId = sourceId,
        title = title,
        summary = summary,
        reference = reference,
        occurredAt = Instant.fromEpochMilliseconds(occurredAt),
        readAt = readAt?.let { Instant.fromEpochMilliseconds(it) },
        muted = muted != 0L,
        priority = priority.toInt().coerceIn(0, 3),
        actorName = actorName?.takeIf { it.isNotBlank() },
    )
}

private fun Boolean.asLong() = if (this) 1L else 0L
