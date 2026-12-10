package ai.saniou.thread.ui.app

import ai.saniou.coreui.design.tokens.ThreadTheme
import ai.saniou.coreui.design.tokens.ThreadThemeMode
import ai.saniou.thread.domain.model.PagedResult
import ai.saniou.thread.domain.model.forum.Account
import ai.saniou.thread.domain.model.forum.Channel
import ai.saniou.thread.domain.model.forum.Topic
import ai.saniou.thread.domain.model.user.LoginStrategy
import ai.saniou.thread.domain.model.user.UserActionItem
import ai.saniou.thread.domain.model.user.UserProfile
import ai.saniou.thread.domain.model.user.UserSummary
import ai.saniou.thread.domain.repository.AccountRepository
import ai.saniou.thread.domain.repository.Source
import ai.saniou.thread.domain.source.DefaultConnectorRegistry
import ai.saniou.thread.domain.source.ProfileEditRequest
import ai.saniou.thread.domain.source.UserProfileConnector
import ai.saniou.thread.domain.source.UserRelationConnector
import ai.saniou.thread.domain.source.UserRelationProfile
import ai.saniou.thread.domain.model.SourceCapabilities
import ai.saniou.thread.ui.pages.profile.ThreadProfileEditTestTags
import ai.saniou.thread.ui.pages.profile.ThreadProfileLoader
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Instant

/**
 * E8b profile parity: the 动态 tab is the real `/user_actions.json` stream, 编辑资料 writes
 * through the real `UserRelationConnector.updateProfile`, and both are absent — not empty —
 * for a source that cannot serve them.
 *
 * The registry is the production `DefaultConnectorRegistry`; only the connectors are fakes,
 * so the loader's capability gates are the ones under test.
 */
@OptIn(ExperimentalTestApi::class)
class ProfileParityTest {

    @Test
    fun activityTabRendersTheRealStream() = runDesktopComposeUiTest(width = 1280, height = 900) {
        val registry = registry(
            profileConnector = FakeProfileConnector(
                actions = listOf(
                    action("t1", "真实的动态标题", "点赞"),
                    action("t2", "第二条动态", "回复"),
                ),
            ),
        )
        setContent { Surface(registry) }
        waitForIdle()

        onNodeWithText("动态").assertExists()
        onNodeWithText("帖子").assertExists()
        onNodeWithText("回复").assertExists()
        onNodeWithText("收藏").assertExists()

        onNodeWithText("动态").performClick()
        waitForIdle()
        onNodeWithText("真实的动态标题").assertExists()
        onNodeWithText("第二条动态").assertExists()
    }

    @Test
    fun aSourceWithoutAnActivityConnectorHidesOnlyThatTab() = runDesktopComposeUiTest(
        width = 1280,
        height = 900,
    ) {
        // The connector answers "no activity endpoint here", which is what hides the tab.
        val registry = registry(profileConnector = FakeProfileConnector(actionsUnsupported = true))
        setContent { Surface(registry) }
        waitForIdle()

        onNodeWithText("动态").assertDoesNotExist()
        onNodeWithText("帖子").assertExists()
        onNodeWithText("收藏").assertExists()
    }

    @Test
    fun editSheetSavesThroughTheConnectorAndRefreshesTheHeader() = runDesktopComposeUiTest(
        width = 1280,
        height = 900,
    ) {
        val profileConnector = FakeProfileConnector()
        val relation = FakeRelationConnector(onSaved = profileConnector::recordSavedNickname)
        val registry = registry(
            profileConnector = profileConnector,
            relation = relation,
        )
        setContent { Surface(registry) }
        waitForIdle()

        onNodeWithText("编辑资料").performClick()
        waitForIdle()
        onNodeWithTag(ThreadProfileEditTestTags.Sheet).assertExists()
        onNode(hasSetTextAction() and hasAnyAncestor(hasTestTag(ThreadProfileEditTestTags.Nickname)))
            .performTextClearance()
        onNode(hasSetTextAction() and hasAnyAncestor(hasTestTag(ThreadProfileEditTestTags.Nickname)))
            .performTextInput("新的昵称")
        onNode(hasSetTextAction() and hasAnyAncestor(hasTestTag(ThreadProfileEditTestTags.Signature)))
            .performTextClearance()
        onNode(hasSetTextAction() and hasAnyAncestor(hasTestTag(ThreadProfileEditTestTags.Signature)))
            .performTextInput("新的签名")
        onNodeWithTag(ThreadProfileEditTestTags.Save).performClick()
        waitForIdle()

        // The write really reached the connector, with the sheet's trimmed values.
        assertEquals("新的昵称", relation.lastRequest?.nickName)
        assertEquals("新的签名", relation.lastRequest?.intro)
        // The header re-read the profile from the source instead of patching a local string.
        onNodeWithText("新的昵称").assertExists()
    }

    @Test
    fun aSourceWithoutProfileEditHidesTheButton() = runDesktopComposeUiTest(width = 1280, height = 900) {
        // The relation connector is registered, but the source never declared the capability.
        val registry = registry(
            profileConnector = FakeProfileConnector(),
            relation = FakeRelationConnector(),
            declaresProfileEdit = false,
        )
        setContent { Surface(registry) }
        waitForIdle()

        onNodeWithText("编辑资料").assertDoesNotExist()
    }

    @androidx.compose.runtime.Composable
    private fun Surface(registry: DefaultConnectorRegistry) {
        ThreadTheme(mode = ThreadThemeMode.Paper, reducedMotion = true) {
            Box(Modifier.fillMaxSize()) {
                ProfileSurface(
                    loader = ThreadProfileLoader(ParityAccounts, registry),
                    sourceId = "tieba",
                    onClose = {},
                )
            }
        }
    }

    private fun registry(
        profileConnector: UserProfileConnector?,
        relation: UserRelationConnector? = null,
        declaresProfileEdit: Boolean = relation != null,
    ) = DefaultConnectorRegistry(
        sources = setOf(ParitySource(editable = declaresProfileEdit)),
        userProfileConnectors = setOfNotNull(profileConnector),
        userRelationConnectors = setOfNotNull(relation),
    )

    private fun action(topicId: String, title: String, label: String) = UserActionItem(
        kind = "opaque-id",
        topicId = topicId,
        postNumber = 1,
        title = title,
        excerpt = "摘要正文",
        username = "jichang.yu",
        createdAt = Instant.fromEpochMilliseconds(1_700_000_000_000),
        actionLabel = label,
    )
}

/** The source the profile surface opens; its capability flag gates 编辑资料. */
private class ParitySource(private val editable: Boolean) : Source {
    override val id: String = "tieba"
    override val name: String = "Tieba"
    override val isInitialized: Flow<Boolean> = flowOf(true)
    override val loginStrategy: LoginStrategy = LoginStrategy.Api("Login")
    override val capabilities: SourceCapabilities = SourceCapabilities(
        supportsUserFollow = true,
        supportsProfileEdit = editable,
    )

    override fun observeChannels(): Flow<List<Channel>> = flowOf(emptyList())
    override suspend fun fetchChannels(): Result<Unit> = Result.success(Unit)
    override suspend fun getTopicDetail(threadId: String, page: Int): Result<Topic> =
        Result.failure(UnsupportedOperationException())
    override fun getChannel(channelId: String): Flow<Channel?> = flowOf(null)
}

/** A real connector surface: the profile it returns changes after a successful write. */
private class FakeProfileConnector(
    private val actions: List<UserActionItem> = emptyList(),
    private val actionsUnsupported: Boolean = false,
) : UserProfileConnector {
    override val sourceId: String = "tieba"
    private var name: String = "jichang.yu"

    override suspend fun getProfile(username: String): Result<UserProfile> = Result.success(
        UserProfile(
            id = "778899",
            username = username,
            name = name,
            bio = "旧签名",
            topicCount = 12,
        ),
    )

    override suspend fun getCard(username: String, topicId: String?): Result<UserProfile> =
        getProfile(username)

    override suspend fun getSummary(username: String): Result<UserSummary> =
        Result.success(UserSummary())

    override suspend fun getActions(username: String, filter: String?, offset: Int) =
        if (actionsUnsupported) {
            Result.failure(UnsupportedOperationException("Source 'tieba' has no activity stream"))
        } else {
            Result.success(actions)
        }

    override suspend fun getCreatedTopics(username: String, page: Int): Result<PagedResult<Topic>> =
        Result.success(PagedResult(emptyList()))

    /** Mirrors the server: the next read returns the saved nickname. */
    fun recordSavedNickname(value: String) {
        name = value
    }
}

private class FakeRelationConnector(
    private val onSaved: (String) -> Unit = {},
) : UserRelationConnector {
    override val sourceId: String = "tieba"
    var lastRequest: ProfileEditRequest? = null
    var savedNickname: String? = null

    override suspend fun getProfile(userId: String): Result<UserRelationProfile> =
        Result.success(UserRelationProfile(userId = userId, name = "jichang.yu"))

    override suspend fun follow(userId: String): Result<String> = Result.success("已关注")
    override suspend fun unfollow(userId: String): Result<String> = Result.success("已取消关注")

    override suspend fun updateProfile(request: ProfileEditRequest): Result<String> {
        lastRequest = request
        savedNickname = request.nickName
        onSaved(request.nickName)
        return Result.success("资料已更新")
    }
}

private object ParityAccounts : AccountRepository {
    private val account = Account(
        id = "tieba-778899",
        sourceId = "tieba",
        alias = "jichang.yu",
        value = "jichang.yu",
        uid = "778899",
        avatar = null,
        extraData = null,
        sort = 0,
        isCurrent = true,
        lastUsedAt = Instant.fromEpochMilliseconds(1_700_000_000_000),
        createdAt = Instant.fromEpochMilliseconds(1_700_000_000_000),
    )

    override fun getCurrentAccounts(): Flow<List<Account>> = flowOf(listOf(account))
    override fun getAccounts(sourceId: String): Flow<List<Account>> = flowOf(listOf(account))
    override fun getCurrentAccount(sourceId: String): Flow<Account?> = flowOf(account)
    override suspend fun addAccount(account: Account) = Unit
    override suspend fun updateAccount(account: Account) = Unit
    override suspend fun deleteAccount(id: String) = Unit
    override suspend fun switchAccount(sourceId: String, id: String) = Unit
}
