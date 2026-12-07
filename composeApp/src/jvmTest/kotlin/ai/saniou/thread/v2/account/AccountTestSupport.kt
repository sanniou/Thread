package ai.saniou.thread.v2.account

import ai.saniou.coreui.v2.theme.ThreadSourceV2
import ai.saniou.thread.domain.model.inbox.InboxEvent
import ai.saniou.thread.domain.model.user.LoginStrategy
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
import ai.saniou.thread.v2.thread.ThreadDependenciesV2
import ai.saniou.thread.v2.thread.ThreadPageDataV2
import ai.saniou.thread.v2.thread.ThreadRequestV2
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf

val testAccountSources: List<AccountSourceV2> = listOf(
    AccountSourceV2(
        id = "tieba",
        name = "贴吧",
        accent = ThreadSourceV2.Tieba,
        supportsLogin = true,
    ),
    AccountSourceV2(
        id = "nmb",
        name = "A岛",
        accent = ThreadSourceV2.Nmbxd,
        supportsLogin = true,
    ),
)

val testManualStrategy: LoginStrategy = LoginStrategy.Manual(
    title = "A岛匿名版 - 饼干导入",
    description = "请输入饼干。",
    fields = emptyList(),
)

val testWebViewStrategy: LoginStrategy = LoginStrategy.WebView(
    url = "https://tieba.baidu.com",
    targetCookieKeys = listOf("BDUSS"),
)

fun testAccount(
    id: String,
    sourceId: String,
    displayName: String,
    detail: String? = null,
    isCurrent: Boolean = false,
): AccountV2 = AccountV2(
    id = id,
    sourceId = sourceId,
    displayName = displayName,
    detail = detail,
    isCurrent = isCurrent,
)

/** Open list state with one current account per source, mirroring a repository emission. */
fun loadedAccountState(
    selectedSourceId: String = "tieba",
    strategy: LoginStrategy? = testWebViewStrategy,
): AccountStateV2 = AccountStateV2(
    sources = testAccountSources,
    accountsBySource = linkedMapOf(
        "tieba" to listOf(
            testAccount("t1", "tieba", "旧账号", detail = "UID 41", isCurrent = true),
        ),
        "nmb" to listOf(
            testAccount("n1", "nmb", "测试昵称", detail = "UID 7", isCurrent = true),
            testAccount("n2", "nmb", "备用昵称"),
        ),
    ),
    selectedSourceId = selectedSourceId,
    mode = AccountSheetModeV2.List,
    loginStrategy = strategy,
    loaded = true,
)

/**
 * Recording in-memory port. The accounts flow is a [MutableStateFlow], so a test
 * can emit a new list to simulate the repository after a login or sign-out.
 */
class FakeAccountDependenciesV2(
    accounts: List<AccountV2> = emptyList(),
    private val sourceList: List<AccountSourceV2> = testAccountSources,
    private val strategies: Map<String, LoginStrategy> = mapOf(
        "tieba" to testWebViewStrategy,
        "nmb" to testManualStrategy,
    ),
    var switchResult: Result<Unit> = Result.success(Unit),
    var signOutResult: Result<Unit> = Result.success(Unit),
    var loginResult: Result<AccountV2> = Result.success(
        testAccount("new", "nmb", "新账户"),
    ),
    var verification: AccountVerificationV2 = AccountVerificationV2.Valid,
    var credentialResult: Result<String> = Result.success("stored-credential"),
    var revokeResult: Result<Unit> = Result.success(Unit),
) : AccountDependenciesV2 {

    private val accountState = MutableStateFlow(accounts)

    var sourcesCalls: Int = 0
        private set
    val strategyCalls: MutableList<String> = mutableListOf()
    val switchCalls: MutableList<Pair<String, String>> = mutableListOf()
    val signOutCalls: MutableList<Pair<String, String>> = mutableListOf()
    val loginCalls: MutableList<Pair<String, Map<String, String>>> = mutableListOf()
    val verifyCalls: MutableList<Pair<String, String>> = mutableListOf()
    val credentialCalls: MutableList<Pair<String, String>> = mutableListOf()
    val revokeCalls: MutableList<Pair<String, String>> = mutableListOf()
    var accountSubscriptions: Int = 0
        private set

    override fun sources(): List<AccountSourceV2> {
        sourcesCalls += 1
        return sourceList
    }

    override fun strategy(sourceId: String): LoginStrategy? {
        strategyCalls += sourceId
        return strategies[sourceId]
    }

    override fun observeAccounts(): Flow<List<AccountV2>> {
        accountSubscriptions += 1
        return accountState
    }

    override suspend fun switchAccount(sourceId: String, accountId: String): Result<Unit> {
        switchCalls += sourceId to accountId
        return switchResult
    }

    override suspend fun signOut(sourceId: String, accountId: String): Result<Unit> {
        signOutCalls += sourceId to accountId
        return signOutResult
    }

    override suspend fun login(
        sourceId: String,
        inputs: Map<String, String>,
    ): Result<AccountV2> {
        loginCalls += sourceId to inputs
        return loginResult
    }

    override suspend fun verifyAccount(
        sourceId: String,
        accountId: String,
    ): AccountVerificationV2 {
        verifyCalls += sourceId to accountId
        return verification
    }

    override suspend fun credential(sourceId: String, accountId: String): Result<String> {
        credentialCalls += sourceId to accountId
        return credentialResult
    }

    override suspend fun revoke(sourceId: String, accountId: String): Result<Unit> {
        revokeCalls += sourceId to accountId
        return revokeResult
    }

    /** Replaces the observed list, like a DB write re-emitting the repository flow. */
    fun emit(accounts: List<AccountV2>) {
        accountState.value = accounts
    }
}

/* ------------------------------------------------------------------------- */
/* Real-shell fixtures for integration/screenshot tests                      */
/* ------------------------------------------------------------------------- */

val accountShellSources: List<ThreadV2Source> = listOf(
    ThreadV2Source("tieba", "贴吧", ThreadSourceV2.Tieba),
    ThreadV2Source("nmb", "A岛", ThreadSourceV2.Nmbxd),
)

object AccountShellFeedDependencies : FeedDependenciesV2 {
    override suspend fun sources(): List<FeedSourceV2> = emptyList()
    override suspend fun load(query: FeedQueryV2): Result<FeedPageDataV2> =
        Result.success(FeedPageDataV2(items = emptyList()))
}

object AccountShellThreadDependencies : ThreadDependenciesV2 {
    override suspend fun loadThread(request: ThreadRequestV2): Result<ThreadPageDataV2> =
        Result.failure(UnsupportedOperationException("not used by the account tests"))
}

val AccountShellLibraryDependencies: LibraryDependenciesV2 = EmptyLibraryPortV2

val AccountShellInboxDependencies: InboxDependenciesV2 = EmptyInboxPortV2
