package ai.saniou.thread.feature.user

import ai.saniou.forum.workflow.user.UserDetailPage
import ai.saniou.thread.domain.model.SourceCapabilities
import ai.saniou.thread.domain.model.forum.Account
import ai.saniou.thread.domain.model.forum.Comment
import ai.saniou.thread.domain.model.forum.Topic
import ai.saniou.thread.domain.repository.AccountRepository
import ai.saniou.thread.domain.repository.SourceRepository
import ai.saniou.thread.domain.repository.UserContentRepository
import ai.saniou.thread.domain.repository.UserRelationRepository
import ai.saniou.thread.domain.source.ProfileEditRequest
import ai.saniou.thread.domain.source.UserRelationProfile
import ai.saniou.thread.feature.PageTestHost
import ai.saniou.thread.feature.PageTestSourceRepository
import ai.saniou.thread.feature.pageTestSource
import ai.saniou.thread.feature.pageTestTopic
import ai.saniou.thread.feature.staticPagingData
import ai.saniou.thread.feature.testAppDi
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import cafe.adriel.voyager.navigator.Navigator
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import org.kodein.di.bindProvider

private const val USER_SOURCE_ID = "tieba"
private const val USER_HASH = "user-1"

// Mirrors USER_FOLLOW_ACTION_TAG (feature-forum internal seam).
private const val FOLLOW_ACTION_TAG = "user-follow-action"

private class FakeUserContentRepository(
    private val topics: List<Topic> = listOf(pageTestTopic(id = "user-topic", title = "bob topic")),
) : UserContentRepository {
    override fun getUserTopics(sourceId: String, userId: String): Flow<androidx.paging.PagingData<Topic>> =
        staticPagingData(topics)

    override fun getUserComments(
        sourceId: String,
        userId: String,
    ): Flow<androidx.paging.PagingData<Comment>> = staticPagingData(emptyList())
}

private class FakeUserRelationRepository : UserRelationRepository {
    private val profileCallLog = CopyOnWriteArrayList<String>()
    private val followLog = CopyOnWriteArrayList<String>()

    /** Snapshot-iterating views so `waitUntil`/assertions never race the caller coroutine. */
    val profileCalls: List<String> get() = profileCallLog
    val followed: List<String> get() = followLog

    override suspend fun getProfile(sourceId: String, userId: String): Result<UserRelationProfile> {
        profileCallLog += userId
        return Result.success(
            UserRelationProfile(
                userId = userId,
                name = "bob",
                intro = "About bob",
                isFollowing = false,
            ),
        )
    }

    override suspend fun follow(sourceId: String, userId: String): Result<String> {
        followLog += userId
        return Result.success("following")
    }

    override suspend fun unfollow(sourceId: String, userId: String): Result<String> =
        Result.success("unfollowed")

    override suspend fun updateProfile(
        sourceId: String,
        request: ProfileEditRequest,
    ): Result<String> = Result.success("saved")

    override suspend fun uploadPortrait(
        sourceId: String,
        fileName: String,
        bytes: ByteArray,
        contentType: String,
    ): Result<String> = Result.success("uploaded")
}

private class FakeAccountRepository : AccountRepository {
    override fun getCurrentAccounts(): Flow<List<Account>> = flowOf(emptyList())
    override fun getAccounts(sourceId: String): Flow<List<Account>> = flowOf(emptyList())
    override fun getCurrentAccount(sourceId: String): Flow<Account?> = flowOf(null)
    override suspend fun addAccount(account: Account) = Unit
    override suspend fun updateAccount(account: Account) = Unit
    override suspend fun deleteAccount(id: String) = Unit
    override suspend fun switchAccount(sourceId: String, id: String) = Unit
}

/** Rendered smoke coverage for the member profile page. */
@OptIn(ExperimentalTestApi::class)
class UserDetailPageSmokeTest {

    private fun userDi(
        relation: FakeUserRelationRepository = FakeUserRelationRepository(),
        content: UserContentRepository = FakeUserContentRepository(),
    ) = relation to testAppDi {
        bindProvider<UserRelationRepository>(overrides = true) { relation }
        bindProvider<UserContentRepository>(overrides = true) { content }
        bindProvider<AccountRepository>(overrides = true) { FakeAccountRepository() }
        bindProvider<SourceRepository>(overrides = true) {
            PageTestSourceRepository(
                listOf(
                    pageTestSource(
                        id = USER_SOURCE_ID,
                        name = "Tieba",
                        capabilities = SourceCapabilities(
                            supportsUserFollow = true,
                            supportsProfileEdit = true,
                        ),
                    ),
                ),
            )
        }
    }

    @Test
    fun rendersTheProfileHeaderContentAndFollowsTheMember() = runComposeUiTest {
        val (relation, di) = userDi()
        setContent {
            PageTestHost(di = di, page = UserDetailPage(USER_SOURCE_ID, USER_HASH))
        }
        waitForIdle()

        waitUntil(timeoutMillis = 10_000) {
            onAllNodesWithText("bob topic").fetchSemanticsNodes().isNotEmpty()
        }
        onNodeWithText("About bob").assertIsDisplayed()
        onNodeWithText("bob topic").assertIsDisplayed()

        onNodeWithTag(FOLLOW_ACTION_TAG).performClick()
        waitUntil(timeoutMillis = 10_000) { relation.followed.isNotEmpty() }
        assertEquals(listOf(USER_HASH), relation.followed)
    }

    @Test
    fun emptyTopicPagerKeepsTheProfileHeader() = runComposeUiTest {
        val (_, di) = userDi(content = FakeUserContentRepository(topics = emptyList()))
        setContent {
            PageTestHost(di = di, page = UserDetailPage(USER_SOURCE_ID, USER_HASH))
        }
        waitForIdle()

        waitUntil(timeoutMillis = 10_000) {
            onAllNodesWithText("About bob").fetchSemanticsNodes().isNotEmpty()
        }
        onNodeWithText("About bob").assertIsDisplayed()
        assertTrue(onAllNodesWithText("bob topic").fetchSemanticsNodes().isEmpty())
    }

    @Test
    fun twoMemberRoutesLoadIndependentProfiles() = runComposeUiTest {
        val relation = FakeUserRelationRepository()
        val (_, di) = userDi(relation = relation)
        setContent {
            ai.saniou.coreui.theme.ThreadTheme(darkTheme = false, reducedMotion = true) {
                org.kodein.di.compose.withDI(di) {
                    Navigator(UserDetailPage(USER_SOURCE_ID, "user-1")) {
                        Column {
                            UserDetailPage(USER_SOURCE_ID, "user-1").Content()
                            UserDetailPage(USER_SOURCE_ID, "user-2").Content()
                        }
                    }
                }
            }
        }
        waitForIdle()

        waitUntil(timeoutMillis = 10_000) {
            relation.profileCalls.toSet() == setOf("user-1", "user-2")
        }
        assertEquals(2, relation.profileCalls.size)
    }
}
