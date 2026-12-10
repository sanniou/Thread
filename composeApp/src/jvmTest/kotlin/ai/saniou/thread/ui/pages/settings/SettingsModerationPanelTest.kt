package ai.saniou.thread.ui.pages.settings

import ai.saniou.thread.domain.model.forum.Account
import ai.saniou.thread.domain.model.settings.AppearancePreferences
import ai.saniou.thread.domain.repository.AccountRepository
import ai.saniou.thread.domain.repository.AppearanceRepository
import ai.saniou.thread.domain.repository.SettingsRepository
import ai.saniou.thread.feature.TestTheme
import ai.saniou.thread.feature.profile.PendingPost
import ai.saniou.thread.ui.pages.profile.ThreadModerationSupport
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

/**
 * The 举报与审核 section: present only for a staff account whose connector can serve the queue,
 * and honest about the one write the API has.
 *
 * The board shows 未处理 / 已处理 tabs with 查看 and 处理 actions. No connector exposes approve,
 * reject or edit, and none can list other people's reviewables, so this surface shows the
 * caller's own queue, one 撤回 action per row, and says why the rest is missing. These tests
 * fail if a fake action or a fake tab appears.
 */
@OptIn(ExperimentalTestApi::class)
class SettingsModerationPanelTest {

    private fun panel(support: ThreadModerationSupport?) = moderationDependencies(support)

    private fun androidx.compose.ui.test.ComposeUiTest.openModeration() {
        onNodeWithText("举报与审核").performClick()
        waitForIdle()
    }

    @Test
    fun aStaffAccountSeesTheQueueWithTheRealRows() = runDesktopComposeUiTest(
        width = 1180,
        height = 860,
    ) {
        val connector = FakeQueue(
            rows = listOf(
                pending("7001", title = "待审主题：广告与拉人", excerpt = "加群领福利，私聊我。"),
                pending("7002", title = null, excerpt = "一段待审的回复正文。", topicId = "9"),
            ),
        )
        setContent {
            TestTheme(width = 1180.dp, height = 860.dp) {
                ThreadSettingsPage(dependencies = panel(connector.support()))
            }
        }
        waitForIdle()
        openModeration()

        onNodeWithTag(ThreadModerationTestTags.Panel).assertExists()
        onNodeWithTag(ThreadModerationTestTags.row("7001")).assertExists()
        onNodeWithTag(ThreadModerationTestTags.row("7002")).assertExists()
        onNodeWithText("待审主题：广告与拉人").assertExists()
        onNodeWithText("一段待审的回复正文。").assertExists()
        // The payload's own kind and time, never an invented author or reason.
        onNodeWithText("待审主题 · 2 小时前").assertExists()
        assertEquals(1, connector.loads, "the section reads the queue once on open")
    }

    @Test
    fun withdrawCallsTheConnectorAndReReadsTheQueue() = runDesktopComposeUiTest(
        width = 1180,
        height = 860,
    ) {
        val connector = FakeQueue(rows = listOf(pending("7001", title = "待审主题")))
        setContent {
            TestTheme(width = 1180.dp, height = 860.dp) {
                ThreadSettingsPage(dependencies = panel(connector.support()))
            }
        }
        waitForIdle()
        openModeration()

        onNodeWithTag(ThreadModerationTestTags.withdraw("7001")).performClick()
        waitForIdle()

        assertEquals(listOf("7001"), connector.withdrawn, "撤回 must reach the connector")
        assertEquals(2, connector.loads, "the queue is re-read instead of dropped locally")
        // The server no longer holds the row, so it is gone from the list.
        onNodeWithTag(ThreadModerationTestTags.row("7001")).assertDoesNotExist()
    }

    @Test
    fun aFailedWithdrawKeepsTheRowAndPrintsTheMessageVerbatim() = runDesktopComposeUiTest(
        width = 1180,
        height = 860,
    ) {
        val connector = FakeQueue(rows = listOf(pending("7001", title = "待审主题"))).apply {
            withdrawResult = Result.failure(IllegalStateException("审核项已被他人处理"))
        }
        setContent {
            TestTheme(width = 1180.dp, height = 860.dp) {
                ThreadSettingsPage(dependencies = panel(connector.support()))
            }
        }
        waitForIdle()
        openModeration()

        onNodeWithTag(ThreadModerationTestTags.withdraw("7001")).performClick()
        waitForIdle()

        // The server still holds it, so the row stays and the message is the server's own.
        onNodeWithTag(ThreadModerationTestTags.row("7001")).assertExists()
        onNodeWithText("审核项已被他人处理").assertExists()
        assertEquals(1, connector.loads, "a failed withdraw must not pretend the list changed")
    }

    @Test
    fun aFailedReadShowsTheServersMessageAndARetry() = runDesktopComposeUiTest(
        width = 1180,
        height = 860,
    ) {
        val connector = FakeQueue(rows = emptyList()).apply {
            loadResult = Result.failure(IllegalStateException("需要登录后才能查看"))
        }
        setContent {
            TestTheme(width = 1180.dp, height = 860.dp) {
                ThreadSettingsPage(dependencies = panel(connector.support()))
            }
        }
        waitForIdle()
        openModeration()

        onNodeWithTag(ThreadModerationTestTags.Retry).assertExists()
        onNodeWithText("需要登录后才能查看").assertExists()
    }

    @Test
    fun noFakeHandledTabAndNoApproveAction() = runDesktopComposeUiTest(
        width = 1180,
        height = 860,
    ) {
        val connector = FakeQueue(rows = listOf(pending("7001", title = "待审主题")))
        setContent {
            TestTheme(width = 1180.dp, height = 860.dp) {
                ThreadSettingsPage(dependencies = panel(connector.support()))
            }
        }
        waitForIdle()
        openModeration()

        // The API has one write, so the panel says so and offers nothing else.
        onNodeWithText("已处理").assertDoesNotExist()
        assertTrue(onAllNodesWithText("处理").fetchSemanticsNodes().isEmpty())
        assertTrue(onAllNodesWithText("通过").fetchSemanticsNodes().isEmpty())
        onNodeWithText(
            "接口只提供撤回：没有审核通过、驳回或编辑的调用，因此这里不显示这些操作，" +
                "也没有「已处理」页签。",
        ).assertExists()
    }

    @Test
    fun aSourceWithoutModerationHasNoSectionAtAll() = runDesktopComposeUiTest(
        width = 1180,
        height = 860,
    ) {
        setContent {
            TestTheme(width = 1180.dp, height = 860.dp) {
                ThreadSettingsPage(dependencies = panel(support = null))
            }
        }
        waitForIdle()

        // The section never becomes a nav row, so the panel cannot be opened at all.
        assertTrue(
            onAllNodesWithText("举报与审核").fetchSemanticsNodes().isEmpty(),
            "a source without a usable queue must not list the section",
        )
        onNodeWithText("通用").assertExists()
    }

    private fun pending(
        id: String,
        title: String?,
        excerpt: String = "正文",
        topicId: String? = null,
    ) = PendingPost(
        id = id,
        excerpt = excerpt,
        title = title,
        topicId = topicId,
        timeLabel = "2 小时前",
    )
}

/** A connector stand-in that records what the panel really asked it to do. */
private class FakeQueue(private val rows: List<PendingPost>) {
    var loads: Int = 0
        private set
    var loadResult: Result<List<PendingPost>>? = null
    var withdrawResult: Result<Unit> = Result.success(Unit)
    val withdrawn = mutableListOf<String>()
    private var remaining = rows

    fun support(): ThreadModerationSupport = ThreadModerationSupport(
        sourceId = "discourse",
        username = "alice",
        staffLabel = "版主",
        load = {
            loads += 1
            loadResult ?: Result.success(remaining)
        },
        withdraw = { reviewableId ->
            withdrawn += reviewableId
            withdrawResult.onSuccess {
                remaining = remaining.filterNot { it.id == reviewableId }
            }
        },
    )
}

private fun moderationDependencies(support: ThreadModerationSupport?) = ThreadSettingsDependencies(
    appearanceRepository = ModerationAppearance,
    settingsRepository = ModerationSettings,
    accountRepository = ModerationAccountRepository,
    moderation = support,
)

private object ModerationAppearance : AppearanceRepository {
    private val state = kotlinx.coroutines.flow.MutableStateFlow(AppearancePreferences())
    override fun observe(): Flow<AppearancePreferences> = state
    override suspend fun save(preferences: AppearancePreferences) {
        state.value = preferences
    }

    override suspend fun reset() {
        state.value = AppearancePreferences()
    }
}

private object ModerationSettings : SettingsRepository {
    override suspend fun <T : Any> saveValue(key: String, value: T?, type: kotlin.reflect.KType) = Unit
    override suspend fun <T : Any> getValue(key: String, type: kotlin.reflect.KType): T? = null
    override fun <T : Any> observeValue(key: String, type: kotlin.reflect.KType): Flow<T?> =
        flowOf(null)
}

private object ModerationAccountRepository : AccountRepository {
    override fun getCurrentAccounts(): Flow<List<Account>> = flowOf(emptyList())
    override fun getAccounts(sourceId: String): Flow<List<Account>> = flowOf(emptyList())
    override fun getCurrentAccount(sourceId: String): Flow<Account?> = flowOf(null)
    override suspend fun addAccount(account: Account) = Unit
    override suspend fun updateAccount(account: Account) = Unit
    override suspend fun deleteAccount(id: String) = Unit
    override suspend fun switchAccount(sourceId: String, id: String) = Unit
}
