package ai.saniou.reader.workflow.articledetail

import ai.saniou.reader.workflow.reader.FakeReaderRepository
import ai.saniou.reader.workflow.reader.testArticle
import ai.saniou.reader.workflow.reader.testFeedSource
import ai.saniou.thread.domain.model.bookmark.Bookmark
import ai.saniou.thread.domain.model.content.ContentEdge
import ai.saniou.thread.domain.model.content.ContentReference
import ai.saniou.thread.domain.model.content.ContentReferenceKind
import ai.saniou.thread.domain.model.content.RelatedContent
import ai.saniou.thread.domain.model.reader.Article
import ai.saniou.thread.domain.model.workspace.RestorableContentKind
import ai.saniou.thread.domain.model.workspace.RestorableContentReference
import ai.saniou.thread.domain.model.workspace.WorkspaceDestination
import ai.saniou.thread.domain.model.workspace.WorkspaceSession
import ai.saniou.thread.domain.repository.BookmarkRepository
import ai.saniou.thread.domain.repository.ContentGraphRepository
import ai.saniou.thread.domain.repository.WorkspaceSessionRepository
import ai.saniou.thread.domain.usecase.reader.GetArticleUseCase
import ai.saniou.thread.domain.usecase.reader.GetFeedSourceUseCase
import ai.saniou.thread.domain.usecase.reader.ToggleArticleBookmarkUseCase
import ai.saniou.thread.domain.usecase.workspace.UpdateWorkspaceSessionUseCase
import androidx.paging.PagingData
import androidx.paging.PagingSource
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class ArticleDetailStateHolderTest {

    @Test
    fun initialLoadPublishesArticleAndSourceName() = runTest {
        val repository = FakeReaderRepository()
        repository.setSources(testFeedSource("source-1", "Source 1"))
        repository.articleHandler = { testArticle("article-1") }

        val holder = createHolder(repository)
        runCurrent()

        assertEquals("article-1", holder.state.value.article?.id)
        assertEquals("Source 1", holder.state.value.feedSourceName)
        assertFalse(holder.state.value.isLoading)
        assertNull(holder.state.value.error)
    }

    @Test
    fun loadFailureIsExposedAsError() = runTest {
        val repository = FakeReaderRepository()
        repository.articleHandler = { throw IllegalStateException("boom") }

        val holder = createHolder(repository)
        runCurrent()

        assertEquals("boom", assertNotNull(holder.state.value.error).message)
        assertFalse(holder.state.value.isLoading)
        assertNull(holder.state.value.article)
    }

    @Test
    fun retryReloadsAfterFailureAndClearsTheError() = runTest {
        val repository = FakeReaderRepository()
        repository.articleHandler = { throw IllegalStateException("boom") }
        val holder = createHolder(repository)
        runCurrent()
        assertNotNull(holder.state.value.error)

        repository.articleHandler = { testArticle("article-2") }
        holder.onEvent(ArticleDetailContract.Event.OnRetry)
        runCurrent()

        assertEquals("article-2", holder.state.value.article?.id)
        assertNull(holder.state.value.error)
    }

    @Test
    fun staleLoadDoesNotOverwriteANewerRetry() = runTest {
        val repository = FakeReaderRepository()
        val gate = CompletableDeferred<Article?>()
        var calls = 0
        repository.articleHandler = {
            calls += 1
            if (calls == 1) gate.await() else testArticle("new")
        }
        val holder = createHolder(repository)
        runCurrent()

        holder.onEvent(ArticleDetailContract.Event.OnRetry)
        runCurrent()
        assertEquals("new", holder.state.value.article?.id)

        gate.complete(testArticle("old"))
        runCurrent()

        assertEquals("new", holder.state.value.article?.id)
    }

    @Test
    fun bookmarkToggleIsOptimisticAndForwardsTheStoredStatus() = runTest {
        val repository = FakeReaderRepository()
        repository.setSources(testFeedSource("source-1", "Source 1"))
        repository.articleHandler = { testArticle("article-1", isBookmarked = false) }
        val bookmarks = FakeBookmarkRepository()

        val holder = createHolder(repository, bookmarks)
        runCurrent()

        holder.onEvent(ArticleDetailContract.Event.OnToggleBookmark)
        runCurrent()

        assertTrue(assertNotNull(holder.state.value.article).isBookmarked)
        assertEquals(listOf("article-1" to true), repository.bookmarkMarks)
        assertEquals(1, bookmarks.added.size)
        assertNull(holder.state.value.error)
    }

    @Test
    fun bookmarkFailureRevertsTheOptimisticChange() = runTest {
        val repository = FakeReaderRepository()
        repository.articleHandler = { testArticle("article-1", isBookmarked = false) }
        repository.bookmarkHandler = { _, _ -> throw IllegalStateException("toggle failed") }

        val holder = createHolder(repository)
        runCurrent()

        holder.onEvent(ArticleDetailContract.Event.OnToggleBookmark)
        runCurrent()

        assertFalse(assertNotNull(holder.state.value.article).isBookmarked)
        assertEquals("toggle failed", assertNotNull(holder.state.value.error).message)
    }

    @Test
    fun fontSizeAndMenuEventsUpdateReaderChrome() = runTest {
        val repository = FakeReaderRepository()
        repository.articleHandler = { testArticle("article-1") }
        val holder = createHolder(repository)
        runCurrent()

        holder.onEvent(ArticleDetailContract.Event.OnChangeFontSize(1.4f))
        holder.onEvent(ArticleDetailContract.Event.OnToggleMenu(true))

        assertEquals(1.4f, holder.state.value.fontSizeScale)
        assertTrue(holder.state.value.isMenuExpanded)
    }

    @Test
    fun relatedPagerIsCreatedForTheArticleAndExposedInState() = runTest {
        val repository = FakeReaderRepository()
        repository.articleHandler = { testArticle("article-1") }
        val graph = FakeContentGraphRepository()
        val holder = createHolder(repository, contentGraph = graph)
        runCurrent()

        assertEquals(listOf(articleReference("article-1")), graph.relatedReferences)
        assertSame(graph.relatedFlow, holder.state.value.related)
    }

    @Test
    fun loadingTheArticleRebuildsTheContentGraph() = runTest {
        val repository = FakeReaderRepository()
        repository.articleHandler = { testArticle("article-1") }
        val graph = FakeContentGraphRepository()
        createHolder(repository, contentGraph = graph)
        runCurrent()

        assertEquals(listOf(articleReference("article-1")), graph.rebuildReferences)
    }

    @Test
    fun enteringTheScreenMarksTheArticleAsLastContent() = runTest {
        val repository = FakeReaderRepository()
        repository.articleHandler = { testArticle("article-1") }
        val workspace = FakeWorkspaceSessionRepository()
        createHolder(repository, workspace = workspace)
        runCurrent()

        val saved = workspace.updates.single()
        assertEquals(
            RestorableContentReference(
                kind = RestorableContentKind.ARTICLE,
                id = "article-1",
                workspace = WorkspaceDestination.FORUM,
            ),
            saved.lastContent,
        )
        assertEquals(1_000L, saved.updatedAtEpochMillis)
    }

    @Test
    fun closeClearsTheMatchingLastContentThenEmitsNavigateBack() = runTest {
        val repository = FakeReaderRepository()
        repository.articleHandler = { testArticle("article-1") }
        val workspace = FakeWorkspaceSessionRepository(
            WorkspaceSession(
                lastContent = RestorableContentReference(
                    kind = RestorableContentKind.ARTICLE,
                    id = "article-1",
                    workspace = WorkspaceDestination.READER,
                ),
            ),
        )
        val holder = createHolder(repository, workspace = workspace)
        val effects = backgroundScope.collectArticleEffects(holder)
        runCurrent()

        holder.onEvent(ArticleDetailContract.Event.OnClose)
        runCurrent()

        assertNull(workspace.session.value.lastContent)
        assertEquals(listOf(ArticleDetailContract.Effect.NavigateBack), effects)
    }

    @Test
    fun closeKeepsAnUnrelatedLastContent() = runTest {
        val repository = FakeReaderRepository()
        repository.articleHandler = { testArticle("article-1") }
        val workspace = FakeWorkspaceSessionRepository()
        val holder = createHolder(repository, workspace = workspace)
        runCurrent()

        val unrelated = RestorableContentReference(
            kind = RestorableContentKind.ARTICLE,
            id = "article-2",
            workspace = WorkspaceDestination.READER,
        )
        workspace.session.value = workspace.session.value.copy(lastContent = unrelated)

        holder.onEvent(ArticleDetailContract.Event.OnClose)
        runCurrent()

        assertEquals(unrelated, workspace.session.value.lastContent)
    }

    private fun TestScope.createHolder(
        repository: FakeReaderRepository,
        bookmarkRepository: FakeBookmarkRepository = FakeBookmarkRepository(),
        articleId: String = "article-1",
        contentGraph: FakeContentGraphRepository = FakeContentGraphRepository(),
        workspace: FakeWorkspaceSessionRepository = FakeWorkspaceSessionRepository(),
    ): ArticleDetailStateHolder = ArticleDetailStateHolder(
        ArticleDetailDependencies(
            articleId = articleId,
            getArticle = GetArticleUseCase(repository),
            getFeedSource = GetFeedSourceUseCase(repository),
            toggleArticleBookmark = ToggleArticleBookmarkUseCase(repository, bookmarkRepository),
            contentGraph = contentGraph,
            updateWorkspaceSession = UpdateWorkspaceSessionUseCase(workspace),
            clock = { 1_000L },
        ),
        backgroundScope,
    )
}

private fun articleReference(articleId: String): ContentReference =
    ContentReference(ContentReferenceKind.ARTICLE, articleId)

private fun CoroutineScope.collectArticleEffects(
    holder: ArticleDetailStateHolder,
): List<ArticleDetailContract.Effect> {
    val effects = mutableListOf<ArticleDetailContract.Effect>()
    launch { holder.effects.collect { effects += it } }
    return effects
}

private class FakeContentGraphRepository : ContentGraphRepository {
    val relatedReferences = mutableListOf<ContentReference>()
    val rebuildReferences = mutableListOf<ContentReference>()
    val relatedFlow: Flow<PagingData<RelatedContent>> = flowOf(PagingData.empty())

    override suspend fun upsert(edge: ContentEdge) = Unit

    override suspend fun removeFor(reference: ContentReference) = Unit

    override fun getRelated(reference: ContentReference): Flow<PagingData<RelatedContent>> {
        relatedReferences += reference
        return relatedFlow
    }

    override suspend fun rebuild(reference: ContentReference): Int {
        rebuildReferences += reference
        return 0
    }
}

private class FakeWorkspaceSessionRepository(
    initial: WorkspaceSession = WorkspaceSession(),
) : WorkspaceSessionRepository {
    val session = MutableStateFlow(initial)
    val updates = mutableListOf<WorkspaceSession>()

    override fun observe(): Flow<WorkspaceSession> = session

    override suspend fun get(): WorkspaceSession = session.value

    override suspend fun save(session: WorkspaceSession) {
        this.session.value = session
    }

    override suspend fun update(transform: (WorkspaceSession) -> WorkspaceSession) {
        val updated = transform(session.value)
        session.value = updated
        updates += updated
    }
}

private class FakeBookmarkRepository : BookmarkRepository {

    val added = mutableListOf<Bookmark>()
    val removed = mutableListOf<String>()

    override fun getBookmarks(query: String?, tags: List<String>?): PagingSource<Int, Bookmark> =
        error("not used in article detail tests")

    override suspend fun addBookmark(bookmark: Bookmark) {
        added += bookmark
    }

    override suspend fun removeBookmark(id: String) {
        removed += id
    }

    override fun isBookmarked(id: String): Flow<Boolean> = flowOf(false)
}
