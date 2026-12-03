package ai.saniou.thread.v2.compose

/**
 * The narrow port the Compose surface needs.
 *
 * Wiring adapts `SourceRepository`/`PostRepository` to this interface; tests and
 * previews supply fakes. Nothing here mentions Paging, a connector type or a database.
 *
 * [channels] is a snapshot read of the source catalog (`observeChannels().first()`),
 * not a live collection: the composer keeps a stable channel choice while the user
 * types, and [refreshChannels] re-reads on demand. A live flow here would silently
 * reselect a channel mid-compose.
 *
 * There is deliberately no attachment, draft or preview port: the domain has
 * `PostDraft.attachment` but no cross-platform picker wired in v2 yet, and the
 * draft store is not part of this surface, so the page reports both as unavailable
 * instead of pretending.
 */
interface ComposeDependenciesV2 {
    suspend fun sources(): List<ComposeSourceV2>

    suspend fun channels(sourceId: String): Result<List<ComposeChannelGroupV2>>

    suspend fun refreshChannels(sourceId: String): Result<Unit>

    suspend fun submit(
        sourceId: String,
        channelId: String,
        title: String,
        body: String,
    ): Result<ComposeResultV2>

    /** Honest empty port for previews/tests that do not exercise Compose. */
    object Empty : ComposeDependenciesV2 {
        override suspend fun sources(): List<ComposeSourceV2> = emptyList()

        override suspend fun channels(sourceId: String): Result<List<ComposeChannelGroupV2>> =
            Result.success(emptyList())

        override suspend fun refreshChannels(sourceId: String): Result<Unit> =
            Result.success(Unit)

        override suspend fun submit(
            sourceId: String,
            channelId: String,
            title: String,
            body: String,
        ): Result<ComposeResultV2> = Result.failure(
            UnsupportedOperationException("Compose is not wired for source '$sourceId'"),
        )
    }
}
