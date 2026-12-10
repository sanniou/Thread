package ai.saniou.thread.domain.model.block

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The one matcher that every list surface asks.
 *
 * These cases pin the three things a regression would silently break: keyword rules are AND
 * (TiebaLite semantics), user rules match id or name, and a scoped rule fires only inside the
 * scope it names. The old implementation had no scope at all, so the scope cases could not even
 * be expressed before the model change.
 */
class ContentBlockMatcherTest {

    private val userRule = ContentBlock(id = 1, type = ContentBlockType.USER, userId = "a1", userName = "Alice")
    private val keywordRule = ContentBlock(id = 2, type = ContentBlockType.KEYWORD, keywords = listOf("剧透", "结局"))
    private val rules = listOf(userRule, keywordRule)

    @Test
    fun userRuleMatchesIdExactlyAndNameCaseInsensitively() {
        assertTrue(
            ContentBlockMatcher.shouldBlockUser("a1", null, rules),
            "an id match hides the row",
        )
        assertTrue(
            ContentBlockMatcher.shouldBlockUser(null, "alice", rules),
            "the name comparison ignores case",
        )
        assertFalse(ContentBlockMatcher.shouldBlockUser("a2", "Bob", rules))
        // A rule with an id must not fire on a row that only knows a name.
        assertFalse(ContentBlockMatcher.shouldBlockUser(null, "Alice", listOf(userRule.copy(userName = null))))
    }

    @Test
    fun keywordRuleRequiresEveryKeyword() {
        assertTrue(ContentBlockMatcher.shouldBlockText("这帖全是剧透，结局也写了", rules))
        assertFalse(
            ContentBlockMatcher.shouldBlockText("只有剧透", rules),
            "AND semantics: one keyword is not the rule",
        )
        assertFalse(ContentBlockMatcher.shouldBlockText(null, rules), "a null body never matches")
        assertFalse(ContentBlockMatcher.shouldBlockText("", rules))
    }

    @Test
    fun globalRuleAppliesOnEverySurface() {
        assertTrue(ContentBlockMatcher.matches(userRule, ContentBlockTarget(userId = "a1")))
        assertTrue(
            ContentBlockMatcher.matches(
                userRule,
                ContentBlockTarget(userId = "a1", sourceId = "discourse", channelId = "9", topicId = "77"),
            ),
        )
    }

    @Test
    fun sourceScopedRuleOnlyFiresOnItsSource() {
        val scoped = userRule.copy(scope = ContentBlockScope.source("discourse"))
        assertTrue(ContentBlockMatcher.matches(scoped, ContentBlockTarget(userId = "a1", sourceId = "discourse")))
        assertFalse(ContentBlockMatcher.matches(scoped, ContentBlockTarget(userId = "a1", sourceId = "tieba")))
        assertFalse(
            ContentBlockMatcher.matches(scoped, ContentBlockTarget(userId = "a1")),
            "a row that does not name a source cannot be proven to be in scope",
        )
    }

    @Test
    fun channelScopedRuleNeedsBothSourceAndChannel() {
        val scoped = userRule.copy(scope = ContentBlockScope.channel("discourse", "12"))
        assertTrue(
            ContentBlockMatcher.matches(
                scoped,
                ContentBlockTarget(userId = "a1", sourceId = "discourse", channelId = "12"),
            ),
        )
        assertFalse(
            ContentBlockMatcher.matches(
                scoped,
                ContentBlockTarget(userId = "a1", sourceId = "discourse", channelId = "13"),
            ),
        )
        assertFalse(
            ContentBlockMatcher.matches(
                scoped,
                ContentBlockTarget(userId = "a1", sourceId = "tieba", channelId = "12"),
            ),
        )
    }

    @Test
    fun topicScopedRuleNeedsBothSourceAndTopic() {
        val scoped = keywordRule.copy(scope = ContentBlockScope.topic("discourse", "t1"))
        assertTrue(
            ContentBlockMatcher.matches(
                scoped,
                ContentBlockTarget(text = "剧透 结局", sourceId = "discourse", topicId = "t1"),
            ),
        )
        assertFalse(
            ContentBlockMatcher.matches(
                scoped,
                ContentBlockTarget(text = "剧透 结局", sourceId = "discourse", topicId = "t2"),
            ),
        )
    }

    @Test
    fun firstMatchExplainsWithTheRuleNotTheHiddenText() {
        val match = ContentBlockMatcher.firstMatch(
            ContentBlockTarget(userId = "a1", text = "秘密内容"),
            rules,
        )
        assertNotNull(match)
        assertEquals(userRule, match.rule)
        assertEquals("用户 Alice", match.reason)
        assertFalse(match.reason.contains("秘密内容"), "the placeholder must not leak the body")

        val keywordMatch = ContentBlockMatcher.firstMatch(
            ContentBlockTarget(text = "剧透 结局", userId = "someone"),
            rules,
        )
        assertEquals("关键词 剧透 结局", keywordMatch?.reason)
        assertNull(ContentBlockMatcher.firstMatch(ContentBlockTarget(text = "普通内容"), rules))
    }

    @Test
    fun shouldBlockContentUsesTheSameDecisionAsTheRowMatcher() {
        assertEquals(
            ContentBlockMatcher.firstMatch(ContentBlockTarget(text = "剧透 结局", userId = "a1"), rules) != null,
            ContentBlockMatcher.shouldBlockContent("剧透 结局", userId = "a1", rules = rules),
        )
    }

    @Test
    fun postScopedRuleHidesOnlyThatPost() {
        val rule = ContentBlock(
            id = 3,
            type = ContentBlockType.POST,
            scope = ContentBlockScope.post("tieba", "9001"),
        )
        assertTrue(
            ContentBlockMatcher.matches(
                rule,
                ContentBlockTarget(sourceId = "tieba", postId = "9001"),
            ),
        )
        assertFalse(
            ContentBlockMatcher.matches(
                rule,
                ContentBlockTarget(sourceId = "tieba", postId = "9002"),
            ),
            "the neighbouring floor stays visible",
        )
        assertFalse(
            ContentBlockMatcher.matches(
                rule,
                ContentBlockTarget(sourceId = "discourse", postId = "9001"),
            ),
            "the same post id on another source is a different row",
        )
        assertEquals("楼层 9001", ContentBlockMatcher.describe(rule))
    }

    @Test
    fun scopeRejectsMissingTargetsAtConstruction() {
        val channel = runCatching { ContentBlockScope(ContentBlockScopeKind.CHANNEL, "discourse") }
        assertTrue(channel.isFailure, "a channel rule without a target is a programming error")

        val noSource = runCatching { ContentBlockScope(ContentBlockScopeKind.SOURCE) }
        assertTrue(noSource.isFailure, "a non-global rule must name its source")
    }
}
