package ai.saniou.thread.feature.social

import ai.saniou.thread.feature.SocialPostScreen
import ai.saniou.thread.feature.TestTheme
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import kotlinx.coroutines.CompletableDeferred
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Detail pane replies driven end to end: page + store + fake port. The conversation
 * read is a real call (recorded), failures keep the pane and offer a retry, an empty
 * conversation says so, and a reply row opens its own route.
 */
@OptIn(ExperimentalTestApi::class)
class SocialDetailRepliesUiTest {

    private val post = testSocialPost(id = "post-1")

    @Test
    fun theConversationReadRunsAndItsRowsRenderAuthorBodyAndTime() = runComposeUiTest {
        val dependencies = FakeSocialDependencies(
            onDetail = { _, _ -> Result.success(SocialDetailData(post = post)) },
            onLoadConversation = { _, _ ->
                Result.success(
                    listOf(
                        testSocialPost(id = "reply-1", authorName = "回复者", body = "<p>第一条回复</p>"),
                    ),
                )
            },
        )
        setContent {
            TestTheme { SocialPostScreen("mastodon", "post-1", dependencies) }
        }
        waitForIdle()

        onNodeWithTag(SOCIAL_DETAIL_REPLIES_TAG).assertExists()
        onNodeWithTag(socialReplyRowTag("reply-1")).assertExists()
        onNodeWithText("第一条回复").assertExists()
        onNodeWithText("回复者").assertExists()
        assertEquals(listOf("mastodon" to "post-1"), dependencies.conversationRequests)
    }

    @Test
    fun anInFlightConversationShowsTheLoadingCopyAndThenTheRows() = runComposeUiTest {
        val gate = CompletableDeferred<List<SocialPostV2>>()
        val dependencies = FakeSocialDependencies(
            onDetail = { _, _ -> Result.success(SocialDetailData(post = post)) },
            onLoadConversation = { _, _ -> Result.success(gate.await()) },
        )
        setContent {
            TestTheme { SocialPostScreen("mastodon", "post-1", dependencies) }
        }
        waitUntil(timeoutMillis = 5_000) { dependencies.conversationRequests.isNotEmpty() }
        onNodeWithText("正在读取回复…").assertExists()

        gate.complete(listOf(testSocialPost(id = "reply-1", body = "<p>终于到了</p>")))
        waitForIdle()

        onNodeWithText("终于到了").assertExists()
        onNodeWithText("正在读取回复…").assertDoesNotExist()
    }

    @Test
    fun aFailedConversationShowsTheErrorAndARetryThatRunsAgain() = runComposeUiTest {
        var attempts = 0
        val dependencies = FakeSocialDependencies(
            onDetail = { _, _ -> Result.success(SocialDetailData(post = post)) },
            onLoadConversation = { _, _ ->
                attempts += 1
                if (attempts == 1) {
                    Result.failure(IllegalStateException("HTTP 503 服务不可用"))
                } else {
                    Result.success(listOf(testSocialPost(id = "reply-1", body = "<p>重试后的回复</p>")))
                }
            },
        )
        setContent {
            TestTheme { SocialPostScreen("mastodon", "post-1", dependencies) }
        }
        waitForIdle()

        onNodeWithText("HTTP 503 服务不可用").assertExists()
        // A failure must not be dressed up as "no replies".
        onNodeWithText("这条动态还没有回复。").assertDoesNotExist()

        onNodeWithTag(SOCIAL_REPLIES_RETRY_TAG).performClick()
        waitForIdle()

        assertEquals(2, attempts)
        onNodeWithText("重试后的回复").assertExists()
        onNodeWithText("HTTP 503 服务不可用").assertDoesNotExist()
    }

    @Test
    fun anEmptyConversationSaysItIsEmptyInsteadOfLoading() = runComposeUiTest {
        val dependencies = FakeSocialDependencies(
            onDetail = { _, _ -> Result.success(SocialDetailData(post = post)) },
            onLoadConversation = { _, _ -> Result.success(emptyList()) },
        )
        setContent {
            TestTheme { SocialPostScreen("mastodon", "post-1", dependencies) }
        }
        waitForIdle()

        onNodeWithText("这条动态还没有回复。").assertExists()
        onNodeWithText("正在读取回复…").assertDoesNotExist()
        onNodeWithTag(SOCIAL_REPLIES_RETRY_TAG).assertDoesNotExist()
    }

    @Test
    fun aReplyRowOpensItsOwnSocialPostRoute() = runComposeUiTest {
        val dependencies = FakeSocialDependencies(
            onDetail = { _, _ -> Result.success(SocialDetailData(post = post)) },
            onLoadConversation = { _, _ ->
                Result.success(listOf(testSocialPost(id = "reply-1", body = "<p>回复正文</p>")))
            },
        )
        setContent {
            TestTheme { SocialPostScreen("mastodon", "post-1", dependencies) }
        }
        waitForIdle()

        onNodeWithTag(socialReplyRowTag("reply-1")).performClick()
        waitForIdle()

        assertEquals(listOf("reply-1"), dependencies.opened.map { it.id })
    }

    @Test
    fun aReplyWithAContentWarningKeepsItsBodyHiddenUntilShown() = runComposeUiTest {
        val dependencies = FakeSocialDependencies(
            onDetail = { _, _ -> Result.success(SocialDetailData(post = post)) },
            onLoadConversation = { _, _ ->
                Result.success(
                    listOf(
                        testSocialPost(
                            id = "reply-1",
                            body = "<p>剧透回复</p>",
                            contentWarning = "剧透",
                        ),
                    ),
                )
            },
        )
        setContent {
            TestTheme { SocialPostScreen("mastodon", "post-1", dependencies) }
        }
        waitForIdle()

        onNodeWithText("剧透").assertExists()
        onNodeWithText("剧透回复").assertDoesNotExist()

        onNodeWithText("显示").performClick()
        waitForIdle()

        onNodeWithText("剧透回复").assertExists()
    }

    @Test
    fun theReplySectionNeverReplacesTheServerCountWithTheListLength() = runComposeUiTest {
        val dependencies = FakeSocialDependencies(
            onDetail = { _, _ ->
                Result.success(
                    SocialDetailData(
                        post = testSocialPost(
                            id = "post-1",
                            counts = mapOf(ai.saniou.thread.domain.model.social.SocialInteraction.REPLY to 42L),
                        ),
                    ),
                )
            },
            onLoadConversation = { _, _ -> Result.success(listOf(testSocialPost(id = "reply-1"))) },
        )
        setContent {
            TestTheme { SocialPostScreen("mastodon", "post-1", dependencies) }
        }
        waitForIdle()

        // One row is rendered, but the header still states the server's count.
        onNodeWithTag(socialReplyRowTag("reply-1")).assertExists()
        onNodeWithText("原站计 42").assertExists()
        assertTrue(dependencies.conversationRequests.isNotEmpty())
    }
}
