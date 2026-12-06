package ai.saniou.thread.feature.settings

import ai.saniou.thread.domain.model.activity.ProductActionRequest
import ai.saniou.thread.domain.model.activity.ProductActionResult
import ai.saniou.thread.domain.model.block.ContentBlock
import ai.saniou.thread.domain.model.block.ContentBlockScope
import ai.saniou.thread.domain.model.block.ContentBlockType
import ai.saniou.thread.domain.model.collection.SmartCollection
import ai.saniou.thread.domain.model.collection.SmartCollectionRules
import ai.saniou.thread.domain.model.reader.ReaderRefreshReport
import ai.saniou.thread.domain.model.reader.ReaderSchedulerState
import ai.saniou.thread.domain.model.search.GlobalSearchResult
import ai.saniou.thread.domain.model.settings.AppearancePreferences
import ai.saniou.thread.domain.model.social.CursorDirection
import ai.saniou.thread.domain.model.social.SocialInteraction
import ai.saniou.thread.domain.model.social.SocialPost
import ai.saniou.thread.domain.model.social.SocialRefreshReport
import ai.saniou.thread.domain.model.social.SocialSourceDescriptor
import ai.saniou.thread.domain.model.sync.UserDataExport
import ai.saniou.thread.domain.model.sync.UserDataImportReport
import ai.saniou.thread.domain.model.sync.WebDavConfig
import ai.saniou.thread.domain.reader.ReaderRefreshScheduler
import ai.saniou.thread.domain.refresh.RefreshCoordinator
import ai.saniou.thread.domain.refresh.RefreshPolicy
import ai.saniou.thread.domain.refresh.RefreshTaskState
import ai.saniou.thread.domain.repository.AppearanceRepository
import ai.saniou.thread.domain.repository.ContentBlockRepository
import ai.saniou.thread.domain.repository.ProductActionExecutor
import ai.saniou.thread.domain.repository.SmartCollectionRepository
import ai.saniou.thread.domain.repository.SocialRepository
import ai.saniou.thread.domain.repository.SyncRepository
import ai.saniou.thread.domain.usecase.activity.ExecuteProductActionUseCase
import ai.saniou.thread.domain.usecase.block.AddContentBlockUseCase
import ai.saniou.thread.domain.usecase.block.ObserveContentBlocksUseCase
import ai.saniou.thread.domain.usecase.block.RemoveContentBlockUseCase
import ai.saniou.thread.domain.usecase.reader.ObserveReaderSchedulerUseCase
import ai.saniou.thread.domain.usecase.refresh.ObserveRefreshDiagnosticsUseCase
import ai.saniou.thread.domain.usecase.social.ObserveSocialSourcesUseCase
import ai.saniou.thread.domain.usecase.social.RemoveSocialSourceUseCase
import ai.saniou.thread.domain.usecase.social.SaveSocialSourceUseCase
import ai.saniou.thread.domain.usecase.sync.ObserveWebDavConfigUseCase
import ai.saniou.thread.domain.usecase.sync.SaveWebDavConfigUseCase
import androidx.paging.PagingData
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.update

/** Stable, human-readable strings so holder tests never touch Compose resources. */
internal val TEST_SETTINGS_TEXTS = SyncSettingsTextResolver { text ->
    when (text) {
        is SyncSettingsText.SmartCollectionQueryLabel -> "query:${text.query}"
        else -> "text:$text"
    }
}

internal const val WEB_DAV_SAVED_MESSAGE = "text:WebDavSaved"
internal const val WEB_DAV_CLEARED_MESSAGE = "text:WebDavCleared"
internal const val COLLECTION_SAVED_MESSAGE = "text:SmartCollectionSaved"
internal const val COLLECTION_INVALID_MESSAGE = "text:SmartCollectionInvalid"
internal const val SOCIAL_SAVED_MESSAGE = "text:SocialSourceSaved"
internal const val SOCIAL_INVALID_MESSAGE = "text:SocialSourceInvalid"
internal const val SOCIAL_REMOVED_MESSAGE = "text:SocialSourceRemoved"
internal const val BLOCK_ADDED_MESSAGE = "text:ContentBlockAdded"
internal const val BLOCK_REMOVED_MESSAGE = "text:ContentBlockRemoved"
internal const val ACTION_FAILED_MESSAGE = "text:ActionFailed"

internal fun testSmartCollection(
    id: String,
    name: String = id,
    query: String = "kotlin",
): SmartCollection = SmartCollection(
    id = id,
    name = name,
    rules = SmartCollectionRules(query = query),
    createdAtEpochMillis = 1L,
    updatedAtEpochMillis = 1L,
)

internal fun testSocialSource(
    id: String = "social-example-com",
    displayName: String = "Example",
    baseUrl: String = "https://social.example.com",
    enabled: Boolean = true,
): SocialSourceDescriptor = SocialSourceDescriptor(
    id = id,
    displayName = displayName,
    baseUrl = baseUrl,
    enabled = enabled,
)

internal class FakeSyncRepository : SyncRepository {
    val webDavConfig = MutableStateFlow<WebDavConfig?>(null)
    private val savedConfigLog = CopyOnWriteArrayList<WebDavConfig?>()

    /** Snapshot-iterating view so `waitUntil`/assertions never race the caller coroutine. */
    val savedConfigs: List<WebDavConfig?> get() = savedConfigLog
    var saveFailure: Throwable? = null

    override suspend fun exportUserData(): Result<UserDataExport> = notUsed()
    override suspend fun importUserData(payload: String): Result<UserDataImportReport> = notUsed()

    override fun observeWebDavConfig(): Flow<WebDavConfig?> = webDavConfig

    override suspend fun saveWebDavConfig(config: WebDavConfig?) {
        saveFailure?.let { throw it }
        savedConfigLog += config
        webDavConfig.value = config
    }

    override suspend fun backupToWebDav(): Result<UserDataExport> = notUsed()
    override suspend fun restoreFromWebDav(): Result<UserDataImportReport> = notUsed()

    private fun <T> notUsed(): Result<T> =
        Result.failure(UnsupportedOperationException("not used by transfer tests"))
}

internal class FakeProductActionExecutor : ProductActionExecutor {
    val requests = mutableListOf<ProductActionRequest>()

    var handler: suspend (ProductActionRequest) -> Result<ProductActionResult> = {
        Result.success(ProductActionResult(message = "done"))
    }

    override val runningConflictKeys: StateFlow<Set<String>> = MutableStateFlow(emptySet())

    override suspend fun execute(request: ProductActionRequest): Result<ProductActionResult> {
        requests += request
        return handler(request)
    }
}

internal class FakeAppearanceRepository : AppearanceRepository {
    val preferences = MutableStateFlow(AppearancePreferences())
    val saved = mutableListOf<AppearancePreferences>()
    var resetCount = 0

    override fun observe(): Flow<AppearancePreferences> = preferences

    override suspend fun save(preferences: AppearancePreferences) {
        saved += preferences
        this.preferences.value = preferences
    }

    override suspend fun reset() {
        resetCount += 1
        preferences.value = AppearancePreferences()
    }
}

internal class FakeSmartCollectionRepository(
    initial: List<SmartCollection> = emptyList(),
) : SmartCollectionRepository {
    val collections = MutableStateFlow(initial)
    val saved = mutableListOf<SmartCollection>()
    val deleted = mutableListOf<String>()
    val pinned = mutableListOf<Pair<String, Boolean>>()
    val reorders = mutableListOf<List<String>>()

    override fun observeCollections(): Flow<List<SmartCollection>> = collections

    override suspend fun save(collection: SmartCollection) {
        saved += collection
        collections.update { it + collection }
    }

    override suspend fun delete(id: String) {
        deleted += id
        collections.update { list -> list.filterNot { it.id == id } }
    }

    override suspend fun setPinned(id: String, pinned: Boolean) {
        this.pinned += id to pinned
    }

    override suspend fun reorder(orderedIds: List<String>) {
        reorders += orderedIds
    }

    override suspend fun resolve(id: String, limit: Int): List<GlobalSearchResult> = emptyList()

    override fun resolvePaging(id: String): Flow<PagingData<GlobalSearchResult>> =
        flowOf(PagingData.empty())
}

internal class FakeContentBlockRepository : ContentBlockRepository {
    val blocks = MutableStateFlow<List<ContentBlock>>(emptyList())
    val keywordCalls = mutableListOf<List<String>>()
    val userCalls = mutableListOf<Pair<String?, String?>>()
    val removed = mutableListOf<Long>()
    var addFailure: Throwable? = null

    override fun observeBlocks(): Flow<List<ContentBlock>> = blocks

    override suspend fun getBlocks(): List<ContentBlock> = blocks.value

    override suspend fun addKeywordRule(
        keywords: List<String>,
        scope: ContentBlockScope,
    ): ContentBlock {
        addFailure?.let { throw it }
        keywordCalls += keywords
        return ContentBlock(
            id = 1L,
            type = ContentBlockType.KEYWORD,
            keywords = keywords,
            scope = scope,
        )
    }

    override suspend fun addUserRule(
        userId: String?,
        userName: String?,
        scope: ContentBlockScope,
    ): ContentBlock {
        addFailure?.let { throw it }
        userCalls += userId to userName
        return ContentBlock(
            id = 2L,
            type = ContentBlockType.USER,
            userId = userId,
            userName = userName,
            scope = scope,
        )
    }

    override suspend fun removeBlock(id: Long) {
        removed += id
    }

    override suspend fun clearBlocks() = Unit
}

/** Only the capabilities the settings sources section uses are real. */
internal class FakeSocialRepository : SocialRepository {
    val sources = MutableStateFlow<List<SocialSourceDescriptor>>(emptyList())
    val savedSources = mutableListOf<Pair<SocialSourceDescriptor, String?>>()
    val removedSources = mutableListOf<String>()
    var saveFailure: Throwable? = null
    var removeFailure: Throwable? = null

    override fun observeSources(): Flow<List<SocialSourceDescriptor>> = sources

    override suspend fun getSources(): List<SocialSourceDescriptor> = sources.value

    override fun getTimeline(
        sourceIds: Set<String>?,
        query: String,
    ): Flow<PagingData<SocialPost>> = flowOf(PagingData.empty())

    override suspend fun getCachedPosts(
        sourceIds: Set<String>?,
        limit: Long,
        offset: Long,
    ): List<SocialPost> = emptyList()

    override suspend fun getPost(sourceId: String, postId: String): SocialPost? = null

    override suspend fun upsertSource(
        descriptor: SocialSourceDescriptor,
        accessToken: String?,
    ) {
        saveFailure?.let { throw it }
        savedSources += descriptor to accessToken
        sources.update { it + descriptor }
    }

    override suspend fun removeSource(sourceId: String) {
        removeFailure?.let { throw it }
        removedSources += sourceId
    }

    override suspend fun refresh(
        sourceIds: Set<String>?,
        direction: CursorDirection,
    ): SocialRefreshReport = SocialRefreshReport()

    override suspend fun interact(
        sourceId: String,
        postId: String,
        interaction: SocialInteraction,
        enabled: Boolean,
    ): Result<SocialPost> = Result.failure(UnsupportedOperationException("not used"))
}

internal class FakeReaderRefreshScheduler : ReaderRefreshScheduler {
    override val state: MutableStateFlow<ReaderSchedulerState> = MutableStateFlow(ReaderSchedulerState())

    override fun start() = Unit

    override fun stop() = Unit

    override suspend fun refreshDueNow(): ReaderRefreshReport = ReaderRefreshReport()
}

internal class FakeRefreshCoordinator : RefreshCoordinator {
    override val states = MutableStateFlow<Map<String, RefreshTaskState>>(emptyMap())

    override suspend fun <T> execute(
        key: String,
        label: String,
        policy: RefreshPolicy,
        operation: suspend () -> Result<T>,
    ): Result<T> = operation()

    override fun clear(key: String) = Unit
}

internal fun refreshTask(key: String, status: ai.saniou.thread.domain.refresh.RefreshStatus): RefreshTaskState =
    RefreshTaskState(
        key = key,
        label = key,
        status = status,
        attempt = 0,
        startedAtEpochMillis = 0L,
    )

/**
 * Builds the four holders against fakes. The store is shared exactly like the ViewModel does,
 * so tests exercise the same single-state composition.
 */
/** Fixed epoch millis so generated ids and timestamps are deterministic. */
internal const val SYNC_SETTINGS_NOW = 1_700_000_654_321L

internal class SyncSettingsHarness(scope: CoroutineScope) {
    val sync = FakeSyncRepository()
    val executor = FakeProductActionExecutor()
    val appearance = FakeAppearanceRepository()
    val collections = FakeSmartCollectionRepository()
    val social = FakeSocialRepository()
    val blocks = FakeContentBlockRepository()
    val scheduler = FakeReaderRefreshScheduler()
    val diagnostics = FakeRefreshCoordinator()

    val store = SyncSettingsStore()

    val transfer = SyncSettingsTransferHolder(
        store = store,
        observeWebDavConfig = ObserveWebDavConfigUseCase(sync),
        saveWebDavConfig = SaveWebDavConfigUseCase(sync),
        executeProductAction = ExecuteProductActionUseCase(executor),
        observeReaderScheduler = ObserveReaderSchedulerUseCase(scheduler),
        observeRefreshDiagnostics = ObserveRefreshDiagnosticsUseCase(diagnostics),
        texts = TEST_SETTINGS_TEXTS,
        scope = scope,
    )

    val appearanceHolder = SyncSettingsAppearanceHolder(
        store = store,
        appearanceRepository = appearance,
        smartCollectionRepository = collections,
        texts = TEST_SETTINGS_TEXTS,
        now = { SYNC_SETTINGS_NOW },
        scope = scope,
    )

    val sourcesHolder = SyncSettingsSourcesHolder(
        store = store,
        observeSocialSources = ObserveSocialSourcesUseCase(social),
        saveSocialSource = SaveSocialSourceUseCase(social),
        removeSocialSource = RemoveSocialSourceUseCase(social),
        texts = TEST_SETTINGS_TEXTS,
        now = { SYNC_SETTINGS_NOW },
        scope = scope,
    )

    val blocksHolder = SyncSettingsBlocksHolder(
        store = store,
        observeContentBlocks = ObserveContentBlocksUseCase(blocks),
        addContentBlock = AddContentBlockUseCase(blocks),
        removeContentBlock = RemoveContentBlockUseCase(blocks),
        texts = TEST_SETTINGS_TEXTS,
        scope = scope,
    )

    val state: SyncSettingsUiState get() = store.state.value
}
