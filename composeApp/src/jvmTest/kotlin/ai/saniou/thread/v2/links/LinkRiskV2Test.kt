package ai.saniou.thread.v2.links

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class LinkRiskV2Test {

    @Test
    fun rulesAreEvaluatedInPriorityOrder() {
        val rules = LinkRulesV2(
            blocked = listOf("evil.example"),
            dangerous = listOf("*.phish.test"),
            risky = listOf("**login-verify"),
            trusted = listOf("forum.example"),
        )
        assertEquals(LinkRiskV2.Blocked, rules.classify("https://evil.example/t/1"))
        assertEquals(LinkRiskV2.Dangerous, rules.classify("https://a.phish.test/t/1"))
        assertEquals(LinkRiskV2.Risky, rules.classify("https://other.test/login-verify?x=1"))
        assertEquals(LinkRiskV2.Trusted, rules.classify("https://forum.example/t/1"))
        assertEquals(LinkRiskV2.Normal, rules.classify("https://unknown.test/t/1"))
    }

    @Test
    fun theSameHostCanBeBothBlockedAndTrustedAndBlockWins() {
        val rules = LinkRulesV2(blocked = listOf("forum.example"), trusted = listOf("forum.example"))
        assertEquals(LinkRiskV2.Blocked, rules.classify("https://forum.example/t/1"))
    }

    @Test
    fun hostPathRulesMatchOnlyThatHostAndPrefix() {
        val rules = LinkRulesV2(dangerous = listOf("forum.example/session/login/*"))
        assertEquals(LinkRiskV2.Dangerous, rules.classify("https://forum.example/session/login/x"))
        assertEquals(LinkRiskV2.Normal, rules.classify("https://forum.example/t/1"))
        assertEquals(LinkRiskV2.Normal, rules.classify("https://other.example/session/login/x"))
    }

    @Test
    fun aBrokenRegexRuleIsIgnoredInsteadOfThrowing() {
        val rules = LinkRulesV2(blocked = listOf("^(unclosed"), trusted = listOf("forum.example"))
        assertEquals(LinkRiskV2.Trusted, rules.classify("https://forum.example/t/1"))
    }

    @Test
    fun loopbackAndPrivateAddressesAreRiskyButNotBlocked() {
        val rules = LinkRulesV2.Empty
        assertEquals(LinkRiskV2.Risky, rules.classify("http://localhost:8080/t/1"))
        assertEquals(LinkRiskV2.Risky, rules.classify("http://192.168.1.4/t/1"))
        assertEquals(LinkRiskV2.Risky, rules.classify("http://10.0.0.2/t/1"))
        assertEquals(LinkRiskV2.Risky, rules.classify("http://172.20.1.1/t/1"))
        // 172.32 is outside the private block, so it is a normal public host.
        assertEquals(LinkRiskV2.Normal, rules.classify("http://172.32.1.1/t/1"))
        // 169.254 link-local is not a forum and is risky like loopback.
        assertEquals(LinkRiskV2.Risky, rules.classify("http://169.254.1.1/t/1"))
    }

    @Test
    fun aUrlWithoutAHostIsNeverClassifiedAsTrusted() {
        val rules = LinkRulesV2(trusted = listOf("forum.example"))
        assertEquals(LinkRiskV2.Normal, rules.classify("thread://thread/1"))
    }

    @Test
    fun aRememberedPreferenceAnswersPlainLinksOnly() {
        assertEquals(
            LinkOpenChoiceV2.InApp,
            resolveLinkOpenV2(LinkRiskV2.Normal, LinkOpenPreferenceV2.InApp),
        )
        assertEquals(
            LinkOpenChoiceV2.System,
            resolveLinkOpenV2(LinkRiskV2.Trusted, LinkOpenPreferenceV2.System),
        )
        // Ask always asks, whatever the risk.
        assertNull(resolveLinkOpenV2(LinkRiskV2.Normal, LinkOpenPreferenceV2.Ask))
    }

    @Test
    fun aRiskyDangerousOrBlockedLinkAlwaysAsksEvenWithARememberedPreference() {
        listOf(LinkRiskV2.Risky, LinkRiskV2.Dangerous, LinkRiskV2.Blocked).forEach { risk ->
            assertNull(
                resolveLinkOpenV2(risk, LinkOpenPreferenceV2.InApp),
                "$risk must not be answered by a remembered preference",
            )
        }
    }

    @Test
    fun hostExtractionStripsSchemePortAndPath() {
        assertEquals("forum.example", linkHostV2("https://forum.example:8443/t/1?x=2#p3"))
        assertEquals("forum.example", linkHostV2("https://user@forum.example/t/1"))
        assertNull(linkHostV2("not a url"))
        assertNotNull(linkHostV2("https://Forum.Example/t/1"))
    }
}
