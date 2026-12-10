package ai.saniou.thread.ui.pilot

import ai.saniou.thread.domain.model.feed.AggregatedFeedPage
import ai.saniou.thread.domain.model.forum.Channel
import ai.saniou.thread.domain.model.forum.Topic
import ai.saniou.thread.domain.model.user.LoginStrategy
import ai.saniou.thread.domain.repository.Source
import ai.saniou.thread.domain.repository.SourceRepository
import ai.saniou.thread.ui.shell.ThreadDestination
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import kotlin.test.Test
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * 设置 → 扩展 reads the source catalog as a live flow.
 *
 * The workspace used to pass `getAvailableSources()` once, inside a `remember`, so a source
 * registered after the workspace was composed never gained its row. Adding one now must
 * update the pane without restarting the app.
 */
@OptIn(ExperimentalTestApi::class)
class SettingsSourceObservationTest {

    private class TestSource(override val id: String, override val name: String) : Source {
        override val isInitialized: Flow<Boolean> = MutableStateFlow(true)
        override val loginStrategy: LoginStrategy = LoginStrategy.Api("Login")

        override fun observeChannels(): Flow<List<Channel>> = MutableStateFlow(emptyList())

        override suspend fun fetchChannels(): Result<Unit> = Result.success(Unit)

        override suspend fun getTopicDetail(threadId: String, page: Int): Result<Topic> =
            Result.failure(UnsupportedOperationException())

        override fun getChannel(channelId: String): Flow<Channel?> = MutableStateFlow(null)
    }

    private class ObservableSourceRepository(initial: List<Source>) : SourceRepository {
        val sources = MutableStateFlow(initial)

        override suspend fun getAggregatedFeed(page: Int, sourceIds: Set<String>?) =
            Result.success(AggregatedFeedPage(emptyList(), hasMore = false))

        override fun getAvailableSources(): List<Source> = sources.value

        override fun observeAvailableSources(): Flow<List<Source>> = sources

        override fun getSource(sourceId: String): Source? =
            sources.value.firstOrNull { it.id == sourceId }
    }

    @Test
    fun addingASourceAddsItsExtensionsRowWithoutRestarting() =
        runDesktopComposeUiTest(width = 1440, height = 900) {
            val repository = ObservableSourceRepository(emptyList())
            setContent {
                WorkspaceTestHost(
                    channelDependencies = WorkspaceChannelDependencies(),
                    sourceRepository = repository,
                    initialDestination = ThreadDestination.Settings,
                )
            }
            waitForIdle()

            onNodeWithText("扩展").performClick()
            waitForIdle()
            onNodeWithText("当前运行目录里还没有注册任何来源连接器。").assertExists()

            repository.sources.value = listOf(TestSource(id = "a", name = "A岛"))
            waitForIdle()

            // One card: avatar initials and name are two text nodes, so the meta line is
            // the unambiguous proof that the newly observed source gained its row.
            onNodeWithText("a · 0 项能力").assertExists()
            onNodeWithText("当前运行目录里还没有注册任何来源连接器。").assertDoesNotExist()
        }
}
