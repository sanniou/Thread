package ai.saniou.thread.feature

import ai.saniou.thread.domain.model.bookmark.Bookmark
import ai.saniou.thread.domain.model.inbox.InboxEvent
import ai.saniou.thread.domain.model.inbox.InboxFilterCounts
import ai.saniou.thread.feature.inbox.InboxDependencies
import ai.saniou.thread.feature.inbox.InboxFilterKind
import ai.saniou.thread.feature.inbox.InboxItem
import ai.saniou.thread.feature.inbox.InboxMuteSource
import ai.saniou.thread.feature.inbox.InboxPageData
import ai.saniou.thread.feature.library.LibraryDependencies
import ai.saniou.thread.feature.library.LibraryItem
import ai.saniou.thread.feature.library.LibraryPageData
import ai.saniou.thread.feature.library.LibraryQuery

/**
 * Empty Library port for shell/wiring tests that never open the Library page.
 * The real paging, detail and undo paths are covered by their own tests.
 */
val EmptyLibraryPort: LibraryDependencies = object : LibraryDependencies {
    override suspend fun load(query: LibraryQuery): Result<LibraryPageData> =
        Result.success(LibraryPageData(items = emptyList()))

    override suspend fun remove(item: LibraryItem): Result<Unit> = Result.success(Unit)

    override suspend fun restore(bookmark: Bookmark): Result<Unit> = Result.success(Unit)
}

/** Empty Inbox port for shell/wiring tests that never open the Inbox page. */
val EmptyInboxPort: InboxDependencies = object : InboxDependencies {
    override suspend fun loadPage(
        filter: InboxFilterKind,
        anchor: ai.saniou.thread.domain.paging.PageAnchor,
        limit: Int,
    ): Result<InboxPageData> = Result.success(
        InboxPageData(
            items = emptyList(),
            totalCount = 0,
            counts = InboxFilterCounts(),
        ),
    )

    override suspend fun counts(): Result<InboxFilterCounts> =
        Result.success(InboxFilterCounts())

    override suspend fun markRead(id: String, sourceId: String): Result<Unit> = Result.success(Unit)

    override suspend fun markAllRead(filter: InboxFilterKind): Result<Unit> = Result.success(Unit)

    override suspend fun delete(id: String): Result<Unit> = Result.success(Unit)

    override suspend fun restore(event: InboxEvent): Result<Unit> = Result.success(Unit)

    override suspend fun muteSources(): Result<List<InboxMuteSource>> =
        Result.success(emptyList())

    override suspend fun setSourceMuted(sourceId: String, muted: Boolean): Result<Unit> =
        Result.success(Unit)
}
