package ai.saniou.thread.domain.source

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * 支付地址策略的可穷举测试。
 *
 * 这是全仓库唯一"点错就丢钱"的地方，所以每条拒绝理由都单独钉住：一个只测
 * `credit.linux.do.evil.com` 的用例会让 `http`、8443、userinfo、同形字四条规则
 * 悄悄退化而没人发现。
 */
class StorePaymentUrlTest {

    private val valid = "https://credit.linux.do/epay/pay/submit?trade_no=LDR_T1_P2_1234"

    @Test
    fun theRealPaymentHostIsAccepted() {
        assertEquals(valid, StorePaymentUrl.parse(valid))
        assertTrue(StorePaymentUrl.isTrusted(valid))
    }

    @Test
    fun aBareHostWithNoPathIsAccepted() {
        assertEquals("https://credit.linux.do", StorePaymentUrl.parse("https://credit.linux.do"))
    }

    @Test
    fun theHostIsComparedCaseInsensitively() {
        assertTrue(StorePaymentUrl.isTrusted("https://CREDIT.LINUX.DO/pay"))
    }

    @Test
    fun anExplicitFourFourThreePortIsAccepted() {
        assertTrue(StorePaymentUrl.isTrusted("https://credit.linux.do:443/pay"))
    }

    @Test
    fun leadingAndTrailingWhitespaceIsTrimmed() {
        assertEquals(valid, StorePaymentUrl.parse("  $valid  "))
    }

    @Test
    fun plainHttpIsRejected() {
        assertNull(StorePaymentUrl.parse("http://credit.linux.do/epay"))
    }

    @Test
    fun aHostThatMerelyEndsWithThePaymentHostIsRejected() {
        // The classic suffix spoof: the real registrable domain is evil.com.
        assertNull(StorePaymentUrl.parse("https://credit.linux.do.evil.com/epay"))
    }

    @Test
    fun aHostThatMerelyStartsWithThePaymentHostIsRejected() {
        assertNull(StorePaymentUrl.parse("https://credit.linux.doevil.com/epay"))
    }

    @Test
    fun aLookalikeSubdomainOfAnotherDomainIsRejected() {
        assertNull(StorePaymentUrl.parse("https://credit-linux.do/epay"))
        assertNull(StorePaymentUrl.parse("https://evilcredit.linux.do/epay"))
    }

    @Test
    fun aNonStandardPortIsRejected() {
        assertNull(StorePaymentUrl.parse("https://credit.linux.do:8443/epay"))
    }

    @Test
    fun aUserInfoPrefixIsRejected() {
        // Reads as the payment host, actually resolves to evil.com.
        assertNull(StorePaymentUrl.parse("https://credit.linux.do@evil.com/epay"))
    }

    @Test
    fun aUserInfoWithPasswordIsRejected() {
        assertNull(StorePaymentUrl.parse("https://user:pass@credit.linux.do/epay"))
    }

    @Test
    fun aUnicodeHomographHostIsRejected() {
        // Cyrillic 'е' (U+0435) and 'ѕ' (U+0455) in place of ASCII letters.
        assertNull(StorePaymentUrl.parse("https://credit.linux.d\u043E/epay"))
        assertNull(StorePaymentUrl.parse("https://\u0441redit.linux.do/epay"))
    }

    @Test
    fun aPunycodeHostIsRejected() {
        assertNull(StorePaymentUrl.parse("https://xn--redit-8qa.linux.do/epay"))
    }

    @Test
    fun aNonHttpsSchemeIsRejected() {
        assertNull(StorePaymentUrl.parse("ftp://credit.linux.do/epay"))
        assertNull(StorePaymentUrl.parse("javascript:alert(1)"))
        assertNull(StorePaymentUrl.parse("data:text/html,<script>alert(1)</script>"))
        assertNull(StorePaymentUrl.parse("//credit.linux.do/epay"))
    }

    @Test
    fun aBlankOrMissingUrlIsRejected() {
        assertNull(StorePaymentUrl.parse(null))
        assertNull(StorePaymentUrl.parse(""))
        assertNull(StorePaymentUrl.parse("   "))
        assertNull(StorePaymentUrl.parse("https://"))
    }

    @Test
    fun aHostOnlySpoofWithNoPathIsStillRejected() {
        assertNull(StorePaymentUrl.parse("https://credit.linux.do.evil.com"))
        assertNull(StorePaymentUrl.parse("https://credit.linux.do@evil.com"))
    }
}
