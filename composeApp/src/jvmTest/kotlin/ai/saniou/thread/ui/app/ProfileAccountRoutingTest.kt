package ai.saniou.thread.ui.app

import ai.saniou.coreui.design.tokens.ThreadTheme
import ai.saniou.coreui.design.tokens.ThreadThemeMode
import ai.saniou.thread.domain.model.user.UserSummary
import ai.saniou.thread.domain.model.forum.Account
import ai.saniou.thread.domain.model.user.LoginStrategy
import ai.saniou.thread.domain.model.forum.Topic
import ai.saniou.thread.domain.model.user.UserProfile
import ai.saniou.thread.domain.repository.AccountRepository
import ai.saniou.thread.domain.repository.Source
import ai.saniou.thread.domain.repository.SourceRepository
import ai.saniou.thread.domain.source.DefaultConnectorRegistry
import ai.saniou.thread.domain.source.UserProfileConnector
import ai.saniou.thread.ui.pages.profile.ThreadProfileLoader
import ai.saniou.thread.ui.pilot.WorkspaceAppearanceRepository
import ai.saniou.thread.ui.pilot.WorkspaceChannelDependencies
import ai.saniou.thread.ui.pilot.WorkspaceSettingsRepository
import ai.saniou.thread.ui.pilot.WorkspaceTestHost
import ai.saniou.thread.ui.pages.settings.ThreadSettingsDependencies
import ai.saniou.thread.ui.shell.ThreadDestination
import ai.saniou.thread.ui.shell.ThreadShellTestTags
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Instant

/**
 * The settings account row must hand the clicked account's real sourceId to the profile
 * surface. The second account is clicked on purpose: the old null forwarding would load the
 * first account's profile, so the assertion can tell the two apart.
 */
@OptIn(ExperimentalTestApi::class)
class ProfileAccountRoutingTest {

    @Test
    fun theClickedAccountSourceIdReachesTheProfileSurface() = runDesktopComposeUiTest(width = 1440, height = 900) {
        val accounts = TwoAccountRepository()
        val registry = DefaultConnectorRegistry(
            sources = setOf(ProfileSource("a"), ProfileSource("b")),
            userProfileConnectors = setOf(
                ProfileConnector("a", "Alice Profile"),
                ProfileConnector("b", "Bob Profile"),
            ),
        )
        setContent {
            WorkspaceTestHost(
                channelDependencies = WorkspaceChannelDependencies(),
                settingsDependencies = ThreadSettingsDependencies(
                    appearanceRepository = WorkspaceAppearanceRepository(),
                    settingsRepository = WorkspaceSettingsRepository(),
                    accountRepository = accounts,
                ),
                profileLoader = ThreadProfileLoader(accounts, registry),
                initialDestination = ThreadDestination.Home,
            )
        }
        waitForIdle()

        onNodeWithTag(ThreadShellTestTags.AccountButton).performClick()
        waitForIdle()
        onNodeWithText(ThreadDestination.Settings.label).performClick()
        waitForIdle()
        onNodeWithText("账号").performClick()
        waitForIdle()
        onNodeWithText("BobB").performClick()
        waitForIdle()

        onNodeWithText("Bob Profile").assertExists()
        onNodeWithText("Alice Profile").assertDoesNotExist()
    }

    @Test
    fun aNullSourceIdShowsTheChooseAccountStateInsteadOfGuessing() = runDesktopComposeUiTest(width = 900, height = 700) {
        val accounts = TwoAccountRepository()
        val loader = ThreadProfileLoader(accounts, DefaultConnectorRegistry(emptySet()))
        var chosen: String? = null
        setContent {
            ThreadTheme(mode = ThreadThemeMode.Paper, reducedMotion = true) {
                ProfileSurface(
                    loader = loader,
                    sourceId = null,
                    onClose = {},
                    onChooseAccount = { chosen = it },
                )
            }
        }
        waitForIdle()

        onNodeWithText("选择账号").assertExists()
        onNodeWithText("AliceA").assertExists()
        onNodeWithText("BobB").performClick()
        waitForIdle()
        assertEquals("b", chosen)
    }
}

private class TwoAccountRepository : AccountRepository {
    private val accounts = listOf(
        account("a", "AliceA", "1"),
        account("b", "BobB", "2"),
    )

    override fun getCurrentAccounts(): Flow<List<Account>> = flowOf(accounts)
    override fun getAccounts(sourceId: String): Flow<List<Account>> =
        flowOf(accounts.filter { it.sourceId == sourceId })

    override fun getCurrentAccount(sourceId: String): Flow<Account?> =
        flowOf(accounts.firstOrNull { it.sourceId == sourceId })

    override suspend fun addAccount(account: Account) = Unit
    override suspend fun updateAccount(account: Account) = Unit
    override suspend fun deleteAccount(id: String) = Unit
    override suspend fun switchAccount(sourceId: String, id: String) = Unit

    private fun account(sourceId: String, alias: String, uid: String) = Account(
        id = "$sourceId-$uid",
        sourceId = sourceId,
        alias = alias,
        value = alias,
        uid = uid,
        avatar = null,
        extraData = null,
        sort = 0,
        isCurrent = sourceId == "a",
        lastUsedAt = Instant.fromEpochMilliseconds(1_700_000_000_000),
        createdAt = Instant.fromEpochMilliseconds(1_700_000_000_000),
    )
}

private class ProfileSource(override val id: String) : Source {
    override val name: String = id
    override val isInitialized: Flow<Boolean> = flowOf(true)
    override val loginStrategy: LoginStrategy = LoginStrategy.Api("Login")
    override fun observeChannels() = flowOf(emptyList<ai.saniou.thread.domain.model.forum.Channel>())
    override suspend fun fetchChannels(): Result<Unit> = Result.success(Unit)
    override suspend fun getTopicDetail(threadId: String, page: Int): Result<Topic> =
        Result.failure(UnsupportedOperationException())
    override fun getChannel(channelId: String) =
        flowOf(null as ai.saniou.thread.domain.model.forum.Channel?)
}

/** Real profile connector: returns a profile named after the account alias it was asked for. */
private class ProfileConnector(
    override val sourceId: String,
    private val displayName: String,
) : UserProfileConnector {
    override suspend fun getProfile(username: String): Result<UserProfile> = Result.success(
        UserProfile(
            id = if (sourceId == "a") "1" else "2",
            username = username,
            name = displayName,
        ),
    )

    override suspend fun getCard(username: String, topicId: String?): Result<UserProfile> =
        getProfile(username)

    override suspend fun getSummary(username: String): Result<UserSummary> =
        Result.success(UserSummary())

    override suspend fun getActions(username: String, filter: String?, offset: Int) =
        Result.success(emptyList<ai.saniou.thread.domain.model.user.UserActionItem>())

    override suspend fun getCreatedTopics(
        username: String,
        page: Int,
    ): Result<ai.saniou.thread.domain.model.PagedResult<Topic>> =
        Result.success(ai.saniou.thread.domain.model.PagedResult(emptyList()))
}
