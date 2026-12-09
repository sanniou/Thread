package ai.saniou.thread.feature.links

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class LinkRiskTest {

    @Test
    fun rulesAreEvaluatedInPriorityOrder() {
        val rules = LinkRules(
            blocked = listOf("evil.example"),
            dangerous = listOf("*.phish.test"),
            risky = listOf("**login-verify"),
            trusted = listOf("forum.example"),
        )
        assertEquals(LinkRisk.Blocked, rules.classify("https://evil.example/t/1"))
        assertEquals(LinkRisk.Dangerous, rules.classify("https://a.phish.test/t/1"))
        assertEquals(LinkRisk.Risky, rules.classify("https://other.test/login-verify?x=1"))
        assertEquals(LinkRisk.Trusted, rules.classify("https://forum.example/t/1"))
        assertEquals(LinkRisk.Normal, rules.classify("https://unknown.test/t/1"))
    }

    @Test
    fun theSameHostCanBeBothBlockedAndTrustedAndBlockWins() {
        val rules = LinkRules(blocked = listOf("forum.example"), trusted = listOf("forum.example"))
        assertEquals(LinkRisk.Blocked, rules.classify("https://forum.example/t/1"))
    }

    @Test
    fun hostPathRulesMatchOnlyThatHostAndPrefix() {
        val rules = LinkRules(dangerous = listOf("forum.example/session/login/*"))
        assertEquals(LinkRisk.Dangerous, rules.classify("https://forum.example/session/login/x"))
        assertEquals(LinkRisk.Normal, rules.classify("https://forum.example/t/1"))
        assertEquals(LinkRisk.Normal, rules.classify("https://other.example/session/login/x"))
    }

    @Test
    fun aBrokenRegexRuleIsIgnoredInsteadOfThrowing() {
        val rules = LinkRules(blocked = listOf("^(unclosed"), trusted = listOf("forum.example"))
        assertEquals(LinkRisk.Trusted, rules.classify("https://forum.example/t/1"))
    }

    @Test
    fun loopbackAndPrivateAddressesAreRiskyButNotBlocked() {
        val rules = LinkRules.Empty
        assertEquals(LinkRisk.Risky, rules.classify("http://localhost:8080/t/1"))
        assertEquals(LinkRisk.Risky, rules.classify("http://192.168.1.4/t/1"))
        assertEquals(LinkRisk.Risky, rules.classify("http://10.0.0.2/t/1"))
        assertEquals(LinkRisk.Risky, rules.classify("http://172.20.1.1/t/1"))
        // 172.32 is outside the private block, so it is a normal public host.
        assertEquals(LinkRisk.Normal, rules.classify("http://172.32.1.1/t/1"))
        // 169.254 link-local is not a forum and is risky like loopback.
        assertEquals(LinkRisk.Risky, rules.classify("http://169.254.1.1/t/1"))
    }

    @Test
    fun aUrlWithoutAHostIsNeverClassifiedAsTrusted() {
        val rules = LinkRules(trusted = listOf("forum.example"))
        assertEquals(LinkRisk.Normal, rules.classify("thread://thread/1"))
    }

    @Test
    fun aRememberedPreferenceAnswersPlainLinksOnly() {
        assertEquals(
            LinkOpenChoice.InApp,
            resolveLinkOpen(LinkRisk.Normal, LinkOpenPreference.InApp),
        )
        assertEquals(
            LinkOpenChoice.System,
            resolveLinkOpen(LinkRisk.Trusted, LinkOpenPreference.System),
        )
        // Ask always asks, whatever the risk.
        assertNull(resolveLinkOpen(LinkRisk.Normal, LinkOpenPreference.Ask))
    }

    @Test
    fun aRiskyDangerousOrBlockedLinkAlwaysAsksEvenWithARememberedPreference() {
        listOf(LinkRisk.Risky, LinkRisk.Dangerous, LinkRisk.Blocked).forEach { risk ->
            assertNull(
                resolveLinkOpen(risk, LinkOpenPreference.InApp),
                "$risk must not be answered by a remembered preference",
            )
        }
    }

    @Test
    fun hostExtractionStripsSchemePortAndPath() {
        assertEquals("forum.example", linkHost("https://forum.example:8443/t/1?x=2#p3"))
        assertEquals("forum.example", linkHost("https://user@forum.example/t/1"))
        assertNull(linkHost("not a url"))
        assertNotNull(linkHost("https://Forum.Example/t/1"))
    }
}
