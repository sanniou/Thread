package ai.saniou.thread

import ai.saniou.thread.data.database.createDatabase
import ai.saniou.thread.db.Database
import ai.saniou.thread.domain.reader.ReaderRefreshScheduler
import ai.saniou.thread.domain.repository.SyncRepository
import ai.saniou.thread.domain.repository.GlobalSearchRepository
import ai.saniou.thread.domain.repository.OperationsRepository
import ai.saniou.thread.domain.repository.WorkspaceSessionRepository
import ai.saniou.thread.domain.source.SourceCatalog
import app.cash.sqldelight.async.coroutines.synchronous
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import org.kodein.di.direct
import org.kodein.di.instance
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AppCompositionSmokeTest {
    @Test
    fun desktopCompositionResolvesConformantRuntimeCatalog() {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        Database.Schema.synchronous().create(driver)
        val di = createAppDi(createDatabase(driver))

        val catalog = di.direct.instance<SourceCatalog>()
        val descriptors = catalog.descriptors.value

        assertEquals(setOf("nmb", "tieba", "discourse"), descriptors.mapTo(mutableSetOf()) { it.id })
        val nmb = catalog.source("nmb")!!
        assertTrue(nmb.capabilities.supportsAttachments)
        assertNotNull(catalog.search("nmb"))
        assertNotNull(catalog.userContent("nmb"))
        assertNotNull(catalog.posting("nmb"))
        assertNotNull(catalog.login("nmb"))

        val tieba = catalog.source("tieba")!!
        assertTrue(tieba.capabilities.supportsAttachments)
        assertTrue(tieba.capabilities.supportsSearch)
        assertTrue(tieba.capabilities.supportsTopicCreation)
        assertTrue(tieba.capabilities.hasSubComments)
        assertTrue(tieba.capabilities.hasUpvote)
        assertNotNull(catalog.search("tieba"))
        assertNotNull(catalog.userContent("tieba"))
        assertNotNull(catalog.posting("tieba"))
        assertNotNull(catalog.login("tieba"))
        assertNotNull(catalog.subComments("tieba"))
        assertNotNull(catalog.reactions("tieba"))
        // Non-admin extras (0.58): suggestions, forum profile, topic hub, report.
        assertTrue(tieba.capabilities.supportsSearchSuggestions)
        assertTrue(tieba.capabilities.supportsForumDetail)
        assertTrue(tieba.capabilities.supportsTopicHub)
        assertTrue(tieba.capabilities.supportsReport)
        assertNotNull(catalog.forumDetail("tieba"))
        assertNotNull(catalog.topicHub("tieba"))
        assertNotNull(catalog.report("tieba"))
        assertNotNull(di.direct.instance<ai.saniou.thread.domain.usecase.search.GetSearchSuggestionsUseCase>())
        assertNotNull(di.direct.instance<ai.saniou.thread.domain.usecase.channel.GetForumDetailUseCase>())
        assertNotNull(di.direct.instance<ai.saniou.thread.domain.usecase.thread.GetTopicHubUseCase>())
        assertNotNull(di.direct.instance<ai.saniou.thread.domain.usecase.post.PrepareReportUseCase>())

        val discourse = catalog.source("discourse")!!
        assertTrue(discourse.capabilities.supportsAttachments)
        assertTrue(discourse.capabilities.supportsTopicCreation)
        assertNotNull(catalog.search("discourse"))
        assertNotNull(catalog.userContent("discourse"))
        assertNotNull(catalog.posting("discourse"))
        assertNotNull(catalog.login("discourse"))
        assertNull(catalog.subComments("discourse"))
        assertNull(catalog.reactions("discourse"))
        // 商城只挂在 linux.do 上（组合根为它建了独立客户端与连接器）。这条断言是
        // "入口有可能出现"的证据；能不能真的打开仍由 probe() 决定。
        assertTrue(discourse.capabilities.supportsStore)
        assertNotNull(catalog.store("discourse"))
        assertNull(catalog.store("tieba"))
        assertNotNull(di.direct.instance<SyncRepository>())
        assertNotNull(di.direct.instance<GlobalSearchRepository>())
        assertNotNull(di.direct.instance<OperationsRepository>())
        assertNotNull(di.direct.instance<WorkspaceSessionRepository>())

        di.direct.instance<ReaderRefreshScheduler>().stop()
    }
}
