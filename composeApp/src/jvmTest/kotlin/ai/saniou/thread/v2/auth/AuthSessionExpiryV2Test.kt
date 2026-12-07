package ai.saniou.thread.v2.auth

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Banner copy is asserted without composition: it is the sentence a reader acts on, and it has
 * to name what expired (one account, one source with several, or several sources).
 */
class AuthSessionExpiryV2Test {

    private fun expiry(
        accountId: String = "n1",
        sourceId: String = "nmb",
        sourceName: String = "A岛",
        accountName: String = "测试昵称",
        message: String? = null,
    ) = AuthSessionExpiryV2(
        accountId = accountId,
        sourceId = sourceId,
        sourceName = sourceName,
        accountName = accountName,
        message = message,
    )

    @Test
    fun noExpiryMeansNoBannerText() {
        assertEquals("", authSessionExpirySummaryV2(emptyList()))
    }

    @Test
    fun oneExpiredAccountIsNamed() {
        val text = authSessionExpirySummaryV2(listOf(expiry()))

        assertEquals("「测试昵称」在 A岛 的登录已失效，需要重新登录。", text)
    }

    @Test
    fun severalAccountsOfOneSourceAreCounted() {
        val text = authSessionExpirySummaryV2(
            listOf(expiry(accountId = "n1"), expiry(accountId = "n2", accountName = "备用昵称")),
        )

        assertEquals("A岛 有 2 个账户登录已失效，需要重新登录。", text)
    }

    @Test
    fun severalSourcesAreListedOnce() {
        val text = authSessionExpirySummaryV2(
            listOf(
                expiry(),
                expiry(accountId = "t1", sourceId = "tieba", sourceName = "贴吧"),
                expiry(accountId = "n2", accountName = "备用昵称"),
            ),
        )

        assertTrue(text.startsWith("3 个账户登录已失效（A岛、贴吧）"), text)
    }
}
