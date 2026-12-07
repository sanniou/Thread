package ai.saniou.thread.v2.wiring

import ai.saniou.thread.domain.model.block.ContentBlock
import ai.saniou.thread.domain.model.block.ContentBlockScope
import ai.saniou.thread.domain.model.block.ContentBlockType
import ai.saniou.thread.domain.paging.Page
import ai.saniou.thread.domain.repository.ContentBlockRepository
import ai.saniou.thread.domain.repository.SettingsRepository
import ai.saniou.thread.v2.feed.FeedPreferencesV2
import ai.saniou.thread.v2.feed.FeedQueryV2
import ai.saniou.thread.v2.feed.FeedViewModeV2
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import kotlin.reflect.KType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * The discovery state the adapter persists or reads back: view preferences, the block rules
 * behind the “已隐藏 N 条” manager, and the stale-page fallback of a failed refresh.
 */
class DomainFeedPreferencesV2Test {

    @Test
    fun preferencesRoundTripThroughTheSettingsStore() = runTest {
        val store = FeedSettingsStore()
        val dependencies = dependencies(settings = store)
        val preferences = FeedPreferencesV2(
            viewMode = FeedViewModeV2.Card,
            columnWidthDp = 320,
            multiColumn = true,
            pinnedCategoryIds = mapOf("discourse" to listOf("7", "8")),
        )

        dependencies.savePreferences(preferences).getOrThrow()

        assertEquals(preferences, dependencies.preferences())
        // The pin encoding is the documented `sourceId<TAB>ids` format, not an opaque blob.
        assertEquals("discourse\t7,8", store.values["v2.feed.category_tabs"])
        assertEquals("Card", store.values["v2.feed.view_mode"])
        assertEquals("320", store.values["v2.feed.column_width"])
        assertEquals("true", store.values["v2.feed.multi_column"])
    }

    @Test
    fun aPortWithoutAStoreReportsTheDefaultsAndAFailedWrite() = runTest {
        val dependencies = dependencies()

        assertEquals(FeedPreferencesV2.Default, dependencies.preferences())
        val result = dependencies.savePreferences(FeedPreferencesV2(viewMode = FeedViewModeV2.Card))

        // D3: a host with no store must fail honestly; the page then reverts and toasts.
        assertTrue(result.isFailure)
        assertEquals(FeedPreferencesV2.Default, dependencies.preferences())
    }

    @Test
    fun blockRulesAreTheTableTheRowsAreFilteredWith() = runTest {
        val rules = FeedBlockStore()
        val source = FakeDiscoverSource(
            id = "discourse",
            name = "来源 discourse",
            capabilities = ai.saniou.thread.domain.model.SourceCapabilities(
                feed = DiscoverFeedCapabilities,
            ),
        )
        source.feedPage = { _, _ ->
            Result.success(
                Page(
                    listOf(
                        // The block matcher reads the row the mapper produced: title + excerpt.
                        topicRow("1", "discourse", title = "spam 推销", content = "spam 推销"),
                        topicRow("2", "discourse", title = "正常内容", content = "正常内容"),
                    ),
                    hasMore = false,
                ),
            )
        }
        val dependencies = DomainFeedDependenciesV2(
            sourceRepository = DiscoverSourceRepository(listOf(source)),
            blockFilter = DomainContentBlockFilterV2(rules),
            nowMs = { 0L },
        )

        val before = dependencies.load(FeedQueryV2(sourceId = "discourse")).getOrThrow()
        assertEquals(listOf("discourse:1", "discourse:2"), before.items.map { it.id })
        assertEquals(0, before.hiddenByFilter)

        val added = dependencies.addBlockKeyword("spam").getOrThrow()
        assertEquals(listOf("关键词 spam"), added.map { it.label })

        val after = dependencies.load(FeedQueryV2(sourceId = "discourse")).getOrThrow()
        assertEquals(listOf("discourse:2"), after.items.map { it.id })
        assertEquals(1, after.hiddenByFilter, "the hidden row is counted, not silently dropped")

        val remaining = dependencies.removeBlockRule(added.single().id).getOrThrow()
        assertTrue(remaining.isEmpty())
        val restored = dependencies.load(FeedQueryV2(sourceId = "discourse")).getOrThrow()
        assertEquals(2, restored.items.size)
        assertEquals(0, restored.hiddenByFilter)
    }

    @Test
    fun oneConfigurableSourceKeepsBothDiscoveryRulesIndependent() = runTest {
        val rules = FeedBlockStore()
        val source = FakeDiscoverSource(
            id = "discourse",
            name = "来源 discourse",
            capabilities = ai.saniou.thread.domain.model.SourceCapabilities(
                feed = DiscoverFeedCapabilities,
            ),
        )
        source.feedPage = { _, _ ->
            Result.success(
                Page(listOf(topicRow("1", "discourse", title = "spam", content = "spam")), hasMore = false),
            )
        }
        val dependencies = DomainFeedDependenciesV2(
            sourceRepository = DiscoverSourceRepository(listOf(source)),
            blockFilter = DomainContentBlockFilterV2(rules),
            nowMs = { 0L },
        )

        // A rule scoped to another source must not hide this source's rows.
        rules.addKeywordRule(listOf("spam"), ContentBlockScope.source("tieba"))
        assertEquals(1, dependencies.load(FeedQueryV2(sourceId = "discourse")).getOrThrow().items.size)

        rules.addKeywordRule(listOf("spam"), ContentBlockScope.source("discourse"))
        assertEquals(0, dependencies.load(FeedQueryV2(sourceId = "discourse")).getOrThrow().items.size)
    }

    @Test
    fun aFailedRefreshServesTheLastPageAndLabelsItStale() = runTest {
        val source = FakeDiscoverSource(
            id = "discourse",
            name = "来源 discourse",
            capabilities = ai.saniou.thread.domain.model.SourceCapabilities(
                feed = DiscoverFeedCapabilities,
            ),
        )
        var fail = false
        source.feedPage = { _, _ ->
            if (fail) {
                Result.failure(IllegalStateException("网络不可用"))
            } else {
                Result.success(Page(listOf(topicRow("1", "discourse")), hasMore = true))
            }
        }
        val dependencies = DomainFeedDependenciesV2(
            sourceRepository = DiscoverSourceRepository(listOf(source)),
            nowMs = { 0L },
        )

        val first = dependencies.load(FeedQueryV2(sourceId = "discourse")).getOrThrow()
        assertEquals(listOf("discourse:1"), first.items.map { it.id })
        assertFalse(first.cached)

        fail = true
        val stale = dependencies.load(FeedQueryV2(sourceId = "discourse")).getOrThrow()

        assertTrue(stale.cached)
        assertNotNull(stale.staleLabel)
        assertEquals(listOf("discourse:1"), stale.items.map { it.id })
        assertFalse(stale.hasMore, "stale rows are not paged: the old cursor belongs to the old read")

        // A different query has no cached page, so it still fails honestly.
        val error = assertFailsWith<IllegalStateException> {
            dependencies.load(
                FeedQueryV2(sourceId = "discourse", filter = ai.saniou.thread.v2.dialect.FeedFilterKindV2.Hot),
            ).getOrThrow()
        }
        assertTrue(error.message.orEmpty().contains("网络不可用"))
    }

    private fun dependencies(settings: SettingsRepository? = null) = DomainFeedDependenciesV2(
        sourceRepository = DiscoverSourceRepository(emptyList()),
        settings = settings,
        nowMs = { 0L },
    )
}

internal class FeedSettingsStore : SettingsRepository {
    val values = mutableMapOf<String, Any>()

    override suspend fun <T : Any> saveValue(key: String, value: T?, type: KType) {
        if (value == null) values.remove(key) else values[key] = value
    }

    @Suppress("UNCHECKED_CAST")
    override suspend fun <T : Any> getValue(key: String, type: KType): T? = values[key] as? T

    @Suppress("UNCHECKED_CAST")
    override fun <T : Any> observeValue(key: String, type: KType): Flow<T?> =
        flowOf(values[key] as? T)
}

internal class FeedBlockStore : ContentBlockRepository {
    private val blocks = mutableListOf<ContentBlock>()
    private var nextId = 1L

    override fun observeBlocks(): Flow<List<ContentBlock>> = flowOf(blocks.toList())

    override suspend fun getBlocks(): List<ContentBlock> = blocks.toList()

    override suspend fun addKeywordRule(
        keywords: List<String>,
        scope: ContentBlockScope,
    ): ContentBlock = ContentBlock(
        id = nextId++,
        type = ContentBlockType.KEYWORD,
        keywords = keywords,
        scope = scope,
    ).also { blocks += it }

    override suspend fun addUserRule(
        userId: String?,
        userName: String?,
        scope: ContentBlockScope,
    ): ContentBlock = ContentBlock(
        id = nextId++,
        type = ContentBlockType.USER,
        userId = userId,
        userName = userName,
        scope = scope,
    ).also { blocks += it }

    override suspend fun removeBlock(id: Long) {
        blocks.removeAll { it.id == id }
    }

    override suspend fun clearBlocks() {
        blocks.clear()
    }
}
