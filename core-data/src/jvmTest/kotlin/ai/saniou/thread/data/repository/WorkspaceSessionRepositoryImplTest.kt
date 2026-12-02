package ai.saniou.thread.data.repository

import ai.saniou.thread.domain.model.workspace.FeedWorkspaceState
import ai.saniou.thread.domain.model.workspace.ForumWorkspaceState
import ai.saniou.thread.domain.model.workspace.ReaderWorkspaceState
import ai.saniou.thread.domain.model.workspace.RestorableContentKind
import ai.saniou.thread.domain.model.workspace.RestorableContentReference
import ai.saniou.thread.domain.model.workspace.WorkspaceDestination
import ai.saniou.thread.domain.model.workspace.WorkspaceSession
import ai.saniou.thread.domain.repository.saveValue
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class WorkspaceSessionRepositoryImplTest {
    @Test
    fun missingOrCorruptPayloadFallsBackToDefaultWorkspace() = runBlocking {
        TestDb().use { db ->
            val settings = SettingsRepositoryImpl(db.database)
            val repository = WorkspaceSessionRepositoryImpl(settings)

            assertEquals(WorkspaceSession(), repository.get())
            assertEquals(WorkspaceSession(), repository.observe().first())

            settings.saveValue("workspace_session_v1", "{not-json")
            assertEquals(WorkspaceSession(), repository.get())
        }
    }

    @Test
    fun saveRoundTripsNestedWorkspaceStateAndObservesIt() = runBlocking {
        TestDb().use { db ->
            val repository = WorkspaceSessionRepositoryImpl(SettingsRepositoryImpl(db.database))
            val session = WorkspaceSession(
                destination = WorkspaceDestination.READER,
                forumSourceId = "nmb",
                globalSearchQuery = "kotlin",
                activeSmartCollectionId = "collection-1",
                forum = ForumWorkspaceState(sourceId = "nmb", channelId = "4"),
                reader = ReaderWorkspaceState(
                    feedSourceId = "feed",
                    articleFilter = "UNREAD",
                    searchQuery = "coroutines",
                    previewArticleId = "article-1",
                ),
                feed = FeedWorkspaceState(
                    selectedSourceIds = setOf("nmb", "tieba"),
                    hasExplicitSourceSelection = true,
                    includeReader = false,
                    selectedSocialSourceIds = setOf("mastodon"),
                    includeSocial = false,
                ),
                lastContent = RestorableContentReference(
                    kind = RestorableContentKind.ARTICLE,
                    id = "article-1",
                    workspace = WorkspaceDestination.READER,
                ),
                updatedAtEpochMillis = 42,
            )

            repository.save(session)

            val restored = repository.get()
            assertEquals(WorkspaceSession.CURRENT_VERSION, restored.version)
            assertEquals(WorkspaceDestination.READER, restored.destination)
            assertEquals("nmb", restored.forumSourceId)
            assertEquals("nmb", restored.forum.sourceId)
            assertEquals("4", restored.forum.channelId)
            assertEquals("feed", restored.reader.feedSourceId)
            assertEquals("UNREAD", restored.reader.articleFilter)
            assertEquals(setOf("nmb", "tieba"), restored.feed.selectedSourceIds)
            assertEquals(false, restored.feed.includeReader)
            assertEquals(setOf("mastodon"), restored.feed.selectedSocialSourceIds)
            assertEquals(false, restored.feed.includeSocial)
            assertEquals("article-1", restored.lastContent?.id)
            assertEquals(42, restored.updatedAtEpochMillis)
            assertEquals(restored, repository.observe().first())
        }
    }

    @Test
    fun saveNormalizesLegacySourceIdTrimsQueriesAndBoundsCollections() = runBlocking {
        TestDb().use { db ->
            val repository = WorkspaceSessionRepositoryImpl(SettingsRepositoryImpl(db.database))
            val tooManySources = (0 until 130).mapTo(mutableSetOf()) { "source-$it" }

            repository.save(
                WorkspaceSession(
                    version = 0,
                    forumSourceId = "legacy-source",
                    globalSearchQuery = "  " + "q".repeat(300) + "  ",
                    forum = ForumWorkspaceState(sourceId = null, channelId = "7"),
                    reader = ReaderWorkspaceState(
                        searchQuery = "r".repeat(300),
                        articleFilter = "f".repeat(60),
                    ),
                    feed = FeedWorkspaceState(
                        selectedSourceIds = tooManySources,
                        selectedSocialSourceIds = tooManySources,
                    ),
                )
            )

            val restored = repository.get()
            assertEquals(WorkspaceSession.CURRENT_VERSION, restored.version)
            assertEquals("legacy-source", restored.forumSourceId)
            assertEquals("legacy-source", restored.forum.sourceId)
            assertEquals(240, restored.globalSearchQuery.length)
            assertTrue(!restored.globalSearchQuery.startsWith(" "))
            assertEquals(240, restored.reader.searchQuery.length)
            assertEquals(40, restored.reader.articleFilter.length)
            assertEquals(100, restored.feed.selectedSourceIds.size)
            assertEquals(100, restored.feed.selectedSocialSourceIds.size)
        }
    }

    @Test
    fun updateIsSerializedSoConcurrentTransformsDoNotLoseWrites() = runBlocking {
        TestDb().use { db ->
            val repository = WorkspaceSessionRepositoryImpl(SettingsRepositoryImpl(db.database))

            coroutineScope {
                (0 until 25).map {
                    async {
                        repository.update { current ->
                            current.copy(updatedAtEpochMillis = current.updatedAtEpochMillis + 1)
                        }
                    }
                }.awaitAll()
            }

            assertEquals(25, repository.get().updatedAtEpochMillis)
        }
    }

    @Test
    fun invalidLastContentKindIsDroppedWithoutDiscardingTheRestOfTheSession() = runBlocking {
        TestDb().use { db ->
            val settings = SettingsRepositoryImpl(db.database)
            val repository = WorkspaceSessionRepositoryImpl(settings)
            settings.saveValue(
                "workspace_session_v1",
                """
                {
                  "version": 2,
                  "destination": "reader",
                  "globalSearchQuery": "kept",
                  "forum": {"sourceId": "nmb"},
                  "lastContent": {"kind": "UNKNOWN", "id": "x", "workspace": "reader"},
                  "updatedAtEpochMillis": 9
                }
                """.trimIndent(),
            )

            val restored = repository.get()
            assertEquals("kept", restored.globalSearchQuery)
            assertEquals(WorkspaceDestination.READER, restored.destination)
            assertNull(restored.lastContent)
        }
    }
}
