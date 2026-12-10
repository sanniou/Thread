package ai.saniou.thread.feature.account

import ai.saniou.coreui.components.theme.ThreadSource as DesignThreadSource
import ai.saniou.thread.domain.model.inbox.InboxEvent
import ai.saniou.thread.domain.model.user.LoginStrategy
import ai.saniou.thread.feature.EmptyInboxPort
import ai.saniou.thread.feature.EmptyLibraryPort
import ai.saniou.thread.feature.app.ThreadSource
import ai.saniou.thread.feature.feed.FeedDependencies
import ai.saniou.thread.feature.feed.FeedPageData
import ai.saniou.thread.feature.feed.FeedQuery
import ai.saniou.thread.feature.feed.FeedSource
import ai.saniou.thread.feature.inbox.InboxDependencies
import ai.saniou.thread.feature.inbox.InboxItem
import ai.saniou.thread.feature.library.LibraryDependencies
import ai.saniou.thread.feature.library.LibraryPageData
import ai.saniou.thread.feature.library.LibraryQuery
import ai.saniou.thread.feature.thread.ThreadDependencies
import ai.saniou.thread.feature.thread.ThreadPageData
import ai.saniou.thread.feature.thread.ThreadRequest
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf

val testAccountSources: List<AccountSource> = listOf(
    AccountSource(
        id = "tieba",
        name = "贴吧",
        accent = DesignThreadSource.Tieba,
        supportsLogin = true,
    ),
    AccountSource(
        id = "nmb",
        name = "A岛",
        accent = DesignThreadSource.Nmbxd,
        supportsLogin = true,
        supportsSiteCookies = true,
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
): Account = Account(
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
): AccountState = AccountState(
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
    mode = AccountSheetMode.List,
    loginStrategy = strategy,
    loaded = true,
)

/**
 * Recording in-memory port. The accounts flow is a [MutableStateFlow], so a test
 * can emit a new list to simulate the repository after a login or sign-out.
 */
class FakeAccountDependencies(
    accounts: List<Account> = emptyList(),
    private val sourceList: List<AccountSource> = testAccountSources,
    private val strategies: Map<String, LoginStrategy> = mapOf(
        "tieba" to testWebViewStrategy,
        "nmb" to testManualStrategy,
    ),
    var switchResult: Result<Unit> = Result.success(Unit),
    var signOutResult: Result<Unit> = Result.success(Unit),
    var loginResult: Result<Account> = Result.success(
        testAccount("new", "nmb", "新账户"),
    ),
    var verification: AccountVerification = AccountVerification.Valid,
    var credentialResult: Result<String> = Result.success("stored-credential"),
    var revokeResult: Result<Unit> = Result.success(Unit),
    var siteCookiesResult: Result<List<SiteCookie>> = Result.success(emptyList()),
) : AccountDependencies {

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
    val siteCookieCalls: MutableList<String> = mutableListOf()
    var accountSubscriptions: Int = 0
        private set

    override fun sources(): List<AccountSource> {
        sourcesCalls += 1
        return sourceList
    }

    override fun strategy(sourceId: String): LoginStrategy? {
        strategyCalls += sourceId
        return strategies[sourceId]
    }

    override fun observeAccounts(): Flow<List<Account>> {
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
    ): Result<Account> {
        loginCalls += sourceId to inputs
        return loginResult
    }

    override suspend fun verifyAccount(
        sourceId: String,
        accountId: String,
    ): AccountVerification {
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

    override suspend fun siteCookies(sourceId: String): Result<List<SiteCookie>> {
        siteCookieCalls += sourceId
        return siteCookiesResult
    }

    /** Replaces the observed list, like a DB write re-emitting the repository flow. */
    fun emit(accounts: List<Account>) {
        accountState.value = accounts
    }
}

/* ------------------------------------------------------------------------- */
/* Real-shell fixtures for integration/screenshot tests                      */
/* ------------------------------------------------------------------------- */

val accountShellSources: List<ThreadSource> = listOf(
    ThreadSource("tieba", "贴吧", DesignThreadSource.Tieba),
    ThreadSource("nmb", "A岛", DesignThreadSource.Nmbxd),
)

object AccountShellFeedDependencies : FeedDependencies {
    override suspend fun sources(): List<FeedSource> = emptyList()
    override suspend fun load(query: FeedQuery): Result<FeedPageData> =
        Result.success(FeedPageData(items = emptyList()))
}

object AccountShellThreadDependencies : ThreadDependencies {
    override suspend fun loadThread(request: ThreadRequest): Result<ThreadPageData> =
        Result.failure(UnsupportedOperationException("not used by the account tests"))
}

val AccountShellLibraryDependencies: LibraryDependencies = EmptyLibraryPort

val AccountShellInboxDependencies: InboxDependencies = EmptyInboxPort
