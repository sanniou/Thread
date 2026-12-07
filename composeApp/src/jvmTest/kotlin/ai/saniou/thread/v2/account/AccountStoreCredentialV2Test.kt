package ai.saniou.thread.v2.account

import ai.saniou.thread.domain.model.user.LoginField
import ai.saniou.thread.domain.model.user.LoginStrategy
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The store is the only thing that talks to the port, so these tests check that each new
 * transition issues exactly one call with the account that owns the credential, and that the
 * port's answer lands back in the state instead of being swallowed.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class AccountStoreCredentialV2Test {

    /** The production NMB strategy: a manual form whose field is the cookie. */
    private val cookieStrategy = LoginStrategy.Manual(
        title = "饼干导入",
        description = "",
        fields = listOf(LoginField("cookie", "饼干", "", isMultiline = true)),
    )

    private val cookieStrategies = mapOf("tieba" to testWebViewStrategy, "nmb" to cookieStrategy)

    private val revocableSources = testAccountSources.map {
        it.copy(supportsRevoke = it.id == "nmb")
    }

    private val accounts = listOf(
        testAccount("t1", "tieba", "旧账号", isCurrent = true),
        testAccount("n1", "nmb", "测试昵称", isCurrent = true),
        testAccount("n2", "nmb", "备用昵称"),
    )

    @Test
    fun openingProbesTheCurrentAccountsAndAServerRefusalBecomesABanner() = runTest {
        val dependencies = FakeAccountDependenciesV2(
            accounts = accounts,
            verification = AccountVerificationV2.Expired("饼干已失效，请重新获取"),
        )
        val store = AccountStoreV2(dependencies, this)

        store.start()
        store.dispatch(AccountEventV2.Open(sourceId = "nmb"))
        advanceUntilIdle()

        assertEquals(
            setOf("tieba" to "t1", "nmb" to "n1"),
            dependencies.verifyCalls.toSet(),
        )
        assertEquals("饼干已失效，请重新获取", store.state.value.expiryMessage("n1"))
        assertEquals(
            setOf("t1", "n1"),
            store.state.value.expiredAccounts.map { it.id }.toSet(),
        )
        assertTrue(store.state.value.verifying.isEmpty())
        store.stop()
    }

    @Test
    fun anUnsupportedProbeLeavesTheSheetUntouched() = runTest {
        val dependencies = FakeAccountDependenciesV2(
            accounts = accounts,
            verification = AccountVerificationV2.Unsupported("该来源无法校验登录状态"),
        )
        val store = AccountStoreV2(dependencies, this)

        store.start()
        store.dispatch(AccountEventV2.Open(sourceId = "nmb"))
        advanceUntilIdle()

        assertTrue(store.state.value.expired.isEmpty())
        assertNull(store.state.value.errorMessage)
        store.stop()
    }

    @Test
    fun aTransportFailureIsReportedAsAnErrorNotAnExpiry() = runTest {
        val dependencies = FakeAccountDependenciesV2(
            accounts = accounts,
            verification = AccountVerificationV2.Failed("连接超时"),
        )
        val store = AccountStoreV2(dependencies, this)

        store.start()
        store.dispatch(AccountEventV2.Open(sourceId = "nmb"))
        advanceUntilIdle()

        assertTrue(store.state.value.expired.isEmpty())
        assertEquals("无法确认登录状态：连接超时", store.state.value.errorMessage)
        store.stop()
    }

    @Test
    fun copyReadsTheCredentialOnlyAfterTheConfirm() = runTest {
        val dependencies = FakeAccountDependenciesV2(
            accounts = accounts,
            credentialResult = Result.success("raw-cookie"),
        )
        val store = AccountStoreV2(dependencies, this)
        store.start()
        store.dispatch(AccountEventV2.Open(sourceId = "nmb"))
        advanceUntilIdle()

        store.dispatch(AccountEventV2.RequestCredentialCopy("n1"))
        advanceUntilIdle()
        assertTrue(dependencies.credentialCalls.isEmpty(), "the warning comes before the read")

        store.dispatch(AccountEventV2.ConfirmCredentialCopy)
        advanceUntilIdle()

        assertEquals(listOf("nmb" to "n1"), dependencies.credentialCalls)
        assertEquals("raw-cookie", store.state.value.pendingCopy)

        store.dispatch(AccountEventV2.CopyHandled)
        assertNull(store.state.value.pendingCopy)
        assertEquals(COPY_NOTICE, store.state.value.notice)
        store.stop()
    }

    @Test
    fun aFailedCredentialReadKeepsTheSecretOutOfTheState() = runTest {
        val dependencies = FakeAccountDependenciesV2(
            accounts = accounts,
            credentialResult = Result.failure(IllegalStateException("数据库不可用")),
        )
        val store = AccountStoreV2(dependencies, this)
        store.start()
        store.dispatch(AccountEventV2.Open(sourceId = "nmb"))
        advanceUntilIdle()
        store.dispatch(AccountEventV2.RequestCredentialCopy("n1"))
        store.dispatch(AccountEventV2.ConfirmCredentialCopy)
        advanceUntilIdle()

        assertNull(store.state.value.pendingCopy)
        assertEquals("数据库不可用", store.state.value.errorMessage)
        store.stop()
    }

    @Test
    fun revokeCallsThePortAndKeepsTheRow() = runTest {
        val dependencies = FakeAccountDependenciesV2(
            accounts = accounts,
            sourceList = revocableSources,
        )
        val store = AccountStoreV2(dependencies, this)
        store.start()
        store.dispatch(AccountEventV2.Open(sourceId = "nmb"))
        advanceUntilIdle()

        store.dispatch(AccountEventV2.RequestRevoke("n1"))
        store.dispatch(AccountEventV2.ConfirmRevoke)
        advanceUntilIdle()

        assertEquals(listOf("nmb" to "n1"), dependencies.revokeCalls)
        assertEquals(2, store.state.value.accountsFor("nmb").size)
        assertTrue(store.state.value.notice.orEmpty().startsWith("已在站点注销"))
        assertTrue(dependencies.signOutCalls.isEmpty(), "revoke is not a local sign-out")
        store.stop()
    }

    @Test
    fun aRefusedRevokeSurfacesTheSitesMessage() = runTest {
        val dependencies = FakeAccountDependenciesV2(
            accounts = accounts,
            sourceList = revocableSources,
            revokeResult = Result.failure(IllegalStateException("站点未确认注销：403")),
        )
        val store = AccountStoreV2(dependencies, this)
        store.start()
        store.dispatch(AccountEventV2.Open(sourceId = "nmb"))
        advanceUntilIdle()
        store.dispatch(AccountEventV2.RequestRevoke("n1"))
        store.dispatch(AccountEventV2.ConfirmRevoke)
        advanceUntilIdle()

        assertEquals("站点未确认注销：403", store.state.value.errorMessage)
        assertFalse(store.state.value.notice.orEmpty().startsWith("已在站点注销"))
        assertEquals(2, store.state.value.accountsFor("nmb").size)
        store.stop()
    }

    @Test
    fun qrImportRunsThroughTheLoginPortAndClosesOnSuccess() = runTest {
        val dependencies = FakeAccountDependenciesV2(
            accounts = accounts,
            strategies = cookieStrategies,
            loginResult = Result.success(testAccount("n9", "nmb", "扫码账户", isCurrent = true)),
        )
        val store = AccountStoreV2(dependencies, this)
        store.start()
        store.dispatch(AccountEventV2.Open(sourceId = "nmb"))
        advanceUntilIdle()

        store.dispatch(AccountEventV2.StartQrImport)
        store.dispatch(AccountEventV2.QrDraftChanged("""{"name":"扫码账户","cookie":"abc"}"""))
        store.dispatch(AccountEventV2.SubmitQrImport)
        advanceUntilIdle()

        assertEquals(
            listOf("nmb" to mapOf("cookie" to "abc", "alias" to "扫码账户")),
            dependencies.loginCalls,
        )
        assertEquals(AccountSheetModeV2.Closed, store.state.value.mode)
        assertNull(store.state.value.qrImport)
        store.stop()
    }

    @Test
    fun aRejectedQrImportKeepsTheSheetOpenWithTheReason() = runTest {
        val dependencies = FakeAccountDependenciesV2(
            accounts = accounts,
            strategies = cookieStrategies,
            loginResult = Result.failure(IllegalArgumentException("饼干无效或已失效")),
        )
        val store = AccountStoreV2(dependencies, this)
        store.start()
        store.dispatch(AccountEventV2.Open(sourceId = "nmb"))
        advanceUntilIdle()
        store.dispatch(AccountEventV2.StartQrImport)
        store.dispatch(AccountEventV2.QrDraftChanged("""{"cookie":"bad"}"""))
        store.dispatch(AccountEventV2.SubmitQrImport)
        advanceUntilIdle()

        assertEquals("饼干无效或已失效", store.state.value.qrImport?.error)
        assertEquals(AccountSheetModeV2.List, store.state.value.mode)
        assertEquals(1, dependencies.loginCalls.size)
        store.stop()
    }
}
