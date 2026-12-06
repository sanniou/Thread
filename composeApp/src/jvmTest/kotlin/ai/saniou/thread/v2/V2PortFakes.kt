package ai.saniou.thread.v2

import ai.saniou.thread.domain.model.bookmark.Bookmark
import ai.saniou.thread.domain.model.inbox.InboxEvent
import ai.saniou.thread.domain.model.inbox.InboxFilterCounts
import ai.saniou.thread.v2.inbox.InboxDependenciesV2
import ai.saniou.thread.v2.inbox.InboxFilterKindV2
import ai.saniou.thread.v2.inbox.InboxItemV2
import ai.saniou.thread.v2.inbox.InboxMuteSourceV2
import ai.saniou.thread.v2.inbox.InboxPageDataV2
import ai.saniou.thread.v2.library.LibraryDependenciesV2
import ai.saniou.thread.v2.library.LibraryItemV2
import ai.saniou.thread.v2.library.LibraryPageDataV2
import ai.saniou.thread.v2.library.LibraryQueryV2

/**
 * Empty Library port for shell/wiring tests that never open the Library page.
 * The real paging, detail and undo paths are covered by their own tests.
 */
val EmptyLibraryPortV2: LibraryDependenciesV2 = object : LibraryDependenciesV2 {
    override suspend fun load(query: LibraryQueryV2): Result<LibraryPageDataV2> =
        Result.success(LibraryPageDataV2(items = emptyList()))

    override suspend fun remove(item: LibraryItemV2): Result<Unit> = Result.success(Unit)

    override suspend fun restore(bookmark: Bookmark): Result<Unit> = Result.success(Unit)
}

/** Empty Inbox port for shell/wiring tests that never open the Inbox page. */
val EmptyInboxPortV2: InboxDependenciesV2 = object : InboxDependenciesV2 {
    override suspend fun loadPage(
        filter: InboxFilterKindV2,
        anchor: ai.saniou.thread.domain.paging.PageAnchor,
        limit: Int,
    ): Result<InboxPageDataV2> = Result.success(
        InboxPageDataV2(
            items = emptyList(),
            totalCount = 0,
            counts = InboxFilterCounts(),
        ),
    )

    override suspend fun counts(): Result<InboxFilterCounts> =
        Result.success(InboxFilterCounts())

    override suspend fun markRead(id: String, sourceId: String): Result<Unit> = Result.success(Unit)

    override suspend fun markAllRead(filter: InboxFilterKindV2): Result<Unit> = Result.success(Unit)

    override suspend fun delete(id: String): Result<Unit> = Result.success(Unit)

    override suspend fun restore(event: InboxEvent): Result<Unit> = Result.success(Unit)

    override suspend fun muteSources(): Result<List<InboxMuteSourceV2>> =
        Result.success(emptyList())

    override suspend fun setSourceMuted(sourceId: String, muted: Boolean): Result<Unit> =
        Result.success(Unit)
}
