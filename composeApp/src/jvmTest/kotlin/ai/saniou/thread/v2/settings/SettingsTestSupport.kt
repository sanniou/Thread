package ai.saniou.thread.v2.settings

import ai.saniou.coreui.v2.theme.ThreadSourceV2
import ai.saniou.thread.domain.model.block.BlockHideMode
import ai.saniou.thread.domain.model.block.ContentBlock
import ai.saniou.thread.domain.model.block.ContentBlockScope
import ai.saniou.thread.domain.model.block.ContentBlockType
import ai.saniou.thread.domain.model.inbox.InboxEvent
import ai.saniou.thread.domain.model.settings.AppearancePreferences
import ai.saniou.thread.domain.model.settings.ThemeMode
import ai.saniou.thread.v2.EmptyInboxPortV2
import ai.saniou.thread.v2.EmptyLibraryPortV2
import ai.saniou.thread.v2.app.ThreadV2Source
import ai.saniou.thread.v2.feed.FeedDependenciesV2
import ai.saniou.thread.v2.feed.FeedPageDataV2
import ai.saniou.thread.v2.feed.FeedQueryV2
import ai.saniou.thread.v2.feed.FeedSourceV2
import ai.saniou.thread.v2.inbox.InboxDependenciesV2
import ai.saniou.thread.v2.inbox.InboxItemV2
import ai.saniou.thread.v2.library.LibraryDependenciesV2
import ai.saniou.thread.v2.library.LibraryPageDataV2
import ai.saniou.thread.v2.library.LibraryQueryV2
import ai.saniou.thread.v2.shell.WorkbenchDestination
import ai.saniou.thread.v2.shell.WorkbenchNavState
import ai.saniou.thread.v2.shell.WorkbenchRoutes
import ai.saniou.thread.v2.thread.ThreadDependenciesV2
import ai.saniou.thread.v2.thread.ThreadPageDataV2
import ai.saniou.thread.v2.thread.ThreadRequestV2
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf

/** Enable/disable-able fake for the Settings port; records every write. */
class FakeSettingsDependenciesV2(
    initial: AppearancePreferences = AppearancePreferences(),
    private val sourceList: List<SourceSettingV2> = testSettingsSources,
    var saveResult: Result<Unit> = Result.success(Unit),
    var resetResult: Result<Unit> = Result.success(Unit),
    var sourcesFailure: Throwable? = null,
    initialNetwork: NetworkSettingsV2 = NetworkSettingsV2(),
    var networkLoadFailure: Throwable? = null,
    var networkLoadDelayMs: Long = 0L,
    var networkSaveResult: Result<Unit> = Result.success(Unit),
    var dohTestResult: Result<DohTestResult> = Result.success(testDohResult),
    initialBlocks: BlockRulesV2 = BlockRulesV2(),
    var blockWriteResult: Result<BlockRulesV2>? = null,
) : SettingsDependenciesV2 {

    private val preferences = MutableStateFlow(initial)
    private val network = MutableStateFlow(initialNetwork)
    private val blocks = MutableStateFlow(initialBlocks)

    /** Every block write the port accepted, so a smoke test can prove the affordance is wired. */
    val addedKeywords: MutableList<Pair<List<String>, ContentBlockScope>> = mutableListOf()
    val addedUsers: MutableList<Pair<String, ContentBlockScope>> = mutableListOf()
    val removedBlocks: MutableList<Long> = mutableListOf()
    val savedHideModes: MutableList<BlockHideMode> = mutableListOf()

    val saved: MutableList<AppearancePreferences> = mutableListOf()
    var resetCount: Int = 0
        private set

    /** Every network write the store attempted, in call order. */
    val savedNetwork: MutableList<NetworkSettingsV2> = mutableListOf()

    /** Every diagnostic the store requested, so the endpoint passed through is visible. */
    val testedDoh: MutableList<Pair<NetworkDohProviderV2, String>> = mutableListOf()

    var closed: Boolean = false
        private set

    override fun observe(): Flow<AppearancePreferences> = preferences

    override suspend fun save(preferences: AppearancePreferences): Result<Unit> {
        saved += preferences
        return saveResult.onSuccess { this.preferences.value = preferences }
    }

    override suspend fun reset(): Result<Unit> {
        resetCount += 1
        return resetResult.onSuccess {
            this.preferences.value = AppearancePreferences()
        }
    }

    override fun sources(): List<SourceSettingV2> {
        sourcesFailure?.let { throw it }
        return sourceList
    }

    fun emit(preferences: AppearancePreferences) {
        this.preferences.value = preferences
    }

    override suspend fun loadNetworkSettings(): Result<NetworkSettingsV2> {
        if (networkLoadDelayMs > 0) delay(networkLoadDelayMs)
        networkLoadFailure?.let { return Result.failure(it) }
        return Result.success(network.value)
    }

    override suspend fun saveNetworkSettings(settings: NetworkSettingsV2): Result<Unit> {
        savedNetwork += settings
        return networkSaveResult.onSuccess { network.value = settings }
    }

    override suspend fun testDoh(
        provider: NetworkDohProviderV2,
        customUrl: String,
    ): Result<DohTestResult> {
        testedDoh += provider to customUrl
        return dohTestResult
    }

    override suspend fun blockRules(): Result<BlockRulesV2> = Result.success(blocks.value)

    override suspend fun addKeywordRule(
        keywords: List<String>,
        scope: ContentBlockScope,
    ): Result<BlockRulesV2> {
        addedKeywords += keywords to scope
        return blockWrite(blocks.value.copy(rules = blocks.value.rules + keywordRule(keywords, scope)))
    }

    override suspend fun addUserRule(
        userName: String,
        scope: ContentBlockScope,
    ): Result<BlockRulesV2> {
        addedUsers += userName to scope
        return blockWrite(blocks.value.copy(rules = blocks.value.rules + userRule(userName, scope)))
    }

    override suspend fun removeBlockRule(id: Long): Result<BlockRulesV2> {
        removedBlocks += id
        return blockWrite(blocks.value.copy(rules = blocks.value.rules.filterNot { it.id == id }))
    }

    override suspend fun saveBlockHideMode(mode: BlockHideMode): Result<BlockRulesV2> {
        savedHideModes += mode
        return blockWrite(blocks.value.copy(hideMode = mode))
    }

    private fun blockWrite(next: BlockRulesV2): Result<BlockRulesV2> =
        (blockWriteResult ?: Result.success(next)).onSuccess { blocks.value = it }

    override fun close() {
        closed = true
    }

    fun emitNetwork(settings: NetworkSettingsV2) {
        network.value = settings
    }
}

val testDohResult: DohTestResult = DohTestResult(
    providerLabel = "Cloudflare",
    hostname = DOH_TEST_HOSTNAME,
    addresses = listOf("104.21.16.1", "172.67.160.1"),
    latencyMillis = 42,
)

/** Network slice already loaded from the port; drafts mirror the persisted values. */
fun loadedNetworkState(settings: NetworkSettingsV2 = NetworkSettingsV2()): NetworkStateV2 =
    NetworkStateV2(
        settings = settings,
        lastSaved = settings,
        customUrlDraft = settings.customUrl,
        cdnBaseDraft = settings.imageCdnBase,
        proxyHostDraft = settings.proxyHost,
        proxyPortDraft = settings.proxyPort.takeIf { it > 0 }?.toString().orEmpty(),
        loaded = true,
    )

val testSettingsSources: List<SourceSettingV2> = listOf(
    SourceSettingV2(
        id = "tieba",
        name = "贴吧",
        capabilities = listOf("板块", "聚合", "搜索"),
    ),
    SourceSettingV2(
        id = "nmb",
        name = "A岛",
        capabilities = listOf("板块", "聚合", "回复"),
    ),
    SourceSettingV2(
        id = "discourse",
        name = "Linux.do",
        capabilities = listOf("板块", "聚合"),
    ),
)

/** Loaded state with explicit preferences, mirroring one real repository emission. */
fun loadedSettingsState(
    preferences: AppearancePreferences = AppearancePreferences(),
    theme: ai.saniou.coreui.v2.theme.ThreadThemeModeV2 =
        SettingsAppearanceMapperV2.themeMode(preferences.themeMode),
): SettingsStateV2 = SettingsStateV2(
    preferences = preferences,
    themeSelection = theme,
    lastSaved = SettingsSnapshotV2(preferences, theme),
    loaded = true,
)

val DarkPreferences: AppearancePreferences = AppearancePreferences(themeMode = ThemeMode.DARK)

/* ------------------------------------------------------------------------- */
/* Real shell fixtures for Settings integration/screenshot tests             */
/* ------------------------------------------------------------------------- */

val settingsShellSources: List<ThreadV2Source> = listOf(
    ThreadV2Source("tieba", "贴吧", ThreadSourceV2.Tieba),
    ThreadV2Source("nmb", "A岛", ThreadSourceV2.Nmbxd),
)

fun settingsShellNavState(): WorkbenchNavState = WorkbenchNavState(
    destination = WorkbenchDestination.Home,
    sourceId = "tieba",
    stacks = WorkbenchNavState.defaultStacks() +
        (WorkbenchDestination.Home to listOf(
            WorkbenchRoutes.root(WorkbenchDestination.Home),
            WorkbenchRoutes.settings,
        )),
)

object SettingsShellFeedDependencies : FeedDependenciesV2 {
    override suspend fun sources(): List<FeedSourceV2> = emptyList()
    override suspend fun load(query: FeedQueryV2): Result<FeedPageDataV2> =
        Result.success(FeedPageDataV2(items = emptyList()))
}

object SettingsShellThreadDependencies : ThreadDependenciesV2 {
    override suspend fun loadThread(request: ThreadRequestV2): Result<ThreadPageDataV2> =
        Result.failure(UnsupportedOperationException("not used by the Settings screens"))
}

val SettingsShellLibraryDependencies: LibraryDependenciesV2 = EmptyLibraryPortV2

val SettingsShellInboxDependencies: InboxDependenciesV2 = EmptyInboxPortV2

private fun keywordRule(keywords: List<String>, scope: ContentBlockScope): ContentBlock =
    ContentBlock(
        id = 100L + keywords.size,
        type = ContentBlockType.KEYWORD,
        keywords = keywords,
        scope = scope,
    )

private fun userRule(userName: String, scope: ContentBlockScope): ContentBlock =
    ContentBlock(
        id = 200L + userName.length,
        type = ContentBlockType.USER,
        userName = userName,
        scope = scope,
    )
