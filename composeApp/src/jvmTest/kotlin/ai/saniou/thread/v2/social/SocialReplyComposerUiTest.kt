package ai.saniou.thread.v2.social

import ai.saniou.thread.domain.model.social.SocialInteraction
import ai.saniou.thread.v2.SocialPostScreenV2
import ai.saniou.thread.v2.V2TestTheme
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.v2.runComposeUiTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The reply composer end to end: page + store + fake port.
 *
 * The action is absent when the source cannot reply, and when it can the dock opens
 * on the right target, sends exactly one call, appends the server's row on success,
 * and keeps the draft with the server's message on failure.
 */
@OptIn(ExperimentalTestApi::class)
class SocialReplyComposerUiTest {

    private val post = testSocialPostV2(id = "post-1", authorName = "岛民甲")

    private fun dependencies(
        replySupported: Boolean = true,
        onReply: suspend (SocialPostV2, String, String?) -> Result<SocialPostV2> = { item, body, _ ->
            Result.success(testSocialPostV2(id = "reply-new", authorName = "我", body = "<p>$body</p>"))
        },
    ) = FakeSocialDependencies(
        onDetail = { _, _ -> Result.success(SocialDetailDataV2(post = post)) },
        onLoadConversation = { _, _ ->
            Result.success(
                listOf(
                    testSocialPostV2(id = "reply-1", authorName = "回复者", body = "<p>已有回复</p>"),
                ),
            )
        },
        replySupported = replySupported,
        onReply = onReply,
    )

    @Test
    fun theReplyActionIsAbsentWhenTheSourceCannotReply() = runComposeUiTest {
        setContent {
            V2TestTheme { SocialPostScreenV2("mastodon", "post-1", dependencies(replySupported = false)) }
        }
        waitForIdle()

        onNodeWithTag(socialReplyActionTag("post-1")).assertDoesNotExist()
        onNodeWithTag(socialReplyActionTag("reply-1")).assertDoesNotExist()
        onNodeWithTag(SOCIAL_REPLY_COMPOSER_TAG).assertDoesNotExist()
    }

    @Test
    fun replyingToAReplyUsesThatReplysIdAndAppendsTheServerRow() = runComposeUiTest {
        val calls = mutableListOf<Triple<String, String, String?>>()
        val dependencies = dependencies(
            onReply = { item, body, warning ->
                calls += Triple(item.id, body, warning)
                Result.success(
                    testSocialPostV2(
                        id = "reply-new",
                        authorName = "我",
                        body = "<p>$body</p>",
                        replyToId = item.id,
                    ),
                )
            },
        )
        setContent {
            V2TestTheme { SocialPostScreenV2("mastodon", "post-1", dependencies) }
        }
        waitForIdle()

        onNodeWithTag(socialReplyActionTag("reply-1")).performClick()
        waitForIdle()
        onNodeWithTag(SOCIAL_REPLY_COMPOSER_TAG).assertExists()
        onNodeWithText("回复 回复者").assertExists()

        onNodeWithText("回复 回复者…").assertExists()
        onNodeWithContentDescription("回复内容").performTextInput("我的第一条回复")
        waitForIdle()

        onNodeWithTag(SOCIAL_REPLY_SEND_TAG).performClick()
        waitForIdle()

        assertEquals(1, calls.size, "exactly one publish call")
        assertEquals("reply-1", calls.single().first, "replying to a reply uses that reply's id")
        assertEquals("我的第一条回复", calls.single().second)

        // The server's row is now last in the list and the dock closed.
        onNodeWithTag(socialReplyRowTag("reply-new")).assertExists()
        onNodeWithTag(SOCIAL_REPLY_COMPOSER_TAG).assertDoesNotExist()
    }

    @Test
    fun aFailedPublishKeepsTheDraftAndShowsTheServerMessage() = runComposeUiTest {
        val dependencies = dependencies(
            onReply = { _, _, _ ->
                Result.failure(IllegalStateException("ActivityPub reply failed: HTTP 422 内容太长"))
            },
        )
        setContent {
            V2TestTheme { SocialPostScreenV2("mastodon", "post-1", dependencies) }
        }
        waitForIdle()

        onNodeWithTag(socialReplyActionTag("post-1")).performClick()
        waitForIdle()
        onNodeWithContentDescription("回复内容").performTextInput("保留的草稿")
        waitForIdle()
        onNodeWithTag(SOCIAL_REPLY_SEND_TAG).performClick()
        waitForIdle()

        onNodeWithTag(SOCIAL_REPLY_COMPOSER_TAG).assertExists()
        onNodeWithTag(SOCIAL_REPLY_ERROR_TAG).assertExists()
        onNodeWithText("ActivityPub reply failed: HTTP 422 内容太长").assertExists()
        onNodeWithText("保留的草稿").assertExists()
        // No fabricated row.
        onNodeWithTag(socialReplyRowTag("reply-new")).assertDoesNotExist()
    }

    @Test
    fun theContentWarningFieldFollowsTheSourceCapability() = runComposeUiTest {
        val withWarnings = dependencies(replySupported = true).apply {
            contentWarningsSupported = true
        }
        setContent {
            V2TestTheme { SocialPostScreenV2("mastodon", "post-1", withWarnings) }
        }
        waitForIdle()
        onNodeWithTag(socialReplyActionTag("post-1")).performClick()
        waitForIdle()
        onNodeWithTag(SOCIAL_REPLY_WARNING_TAG).assertExists()
    }

    @Test
    fun aSourceWithoutContentWarningsGetsNoWarningField() = runComposeUiTest {
        val withoutWarnings = dependencies(replySupported = true).apply {
            contentWarningsSupported = false
        }
        setContent {
            V2TestTheme { SocialPostScreenV2("mastodon", "post-1", withoutWarnings) }
        }
        waitForIdle()
        onNodeWithTag(socialReplyActionTag("post-1")).performClick()
        waitForIdle()
        onNodeWithTag(SOCIAL_REPLY_COMPOSER_TAG).assertExists()
        onNodeWithTag(SOCIAL_REPLY_WARNING_TAG).assertDoesNotExist()
    }

    @Test
    fun theTruncationRowStatesTheMissingCountAndOffersTheOriginal() = runComposeUiTest {
        val external = mutableListOf<String>()
        val dependencies = FakeSocialDependencies(
            onDetail = { _, _ ->
                Result.success(
                    SocialDetailDataV2(
                        post = testSocialPostV2(
                            id = "post-1",
                            counts = mapOf(SocialInteraction.REPLY to 42L),
                        ),
                    ),
                )
            },
            onLoadConversation = { _, _ ->
                Result.success(listOf(testSocialPostV2(id = "reply-1")))
            },
            replySupported = true,
        )
        setContent {
            V2TestTheme { SocialPostScreenV2("mastodon", "post-1", dependencies) }
        }
        waitForIdle()

        onNodeWithTag(SOCIAL_REPLIES_TRUNCATED_TAG).assertExists()
        onNodeWithText("这里只列出 1 条，原站还有 41 条回复未显示").assertExists()

        onNodeWithTag(SOCIAL_REPLIES_OPEN_ORIGINAL_TAG).performClick()
        waitForIdle()
        assertEquals(listOf("https://social.example/@jia/post-1"), dependencies.openedExternal)
        assertTrue(external.isEmpty())
    }

    @Test
    fun aCompleteListShowsNoTruncationRow() = runComposeUiTest {
        val dependencies = FakeSocialDependencies(
            onDetail = { _, _ ->
                Result.success(
                    SocialDetailDataV2(
                        post = testSocialPostV2(
                            id = "post-1",
                            counts = mapOf(SocialInteraction.REPLY to 1L),
                        ),
                    ),
                )
            },
            onLoadConversation = { _, _ -> Result.success(listOf(testSocialPostV2(id = "reply-1"))) },
            replySupported = true,
        )
        setContent {
            V2TestTheme { SocialPostScreenV2("mastodon", "post-1", dependencies) }
        }
        waitForIdle()

        onNodeWithTag(SOCIAL_REPLIES_TRUNCATED_TAG).assertDoesNotExist()
    }
}
