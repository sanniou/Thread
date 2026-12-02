package ai.saniou.forum.workflow.post

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals

/**
 * Regression tests for the composer's ScreenModel tag.
 *
 * `rememberScreenModel` keys its store by this tag, so a tag that ignores the reply target makes
 * two composers on the same topic/quote share one model: shared body text, shared draft key and a
 * submit path pointing at the wrong reply.
 */
class PostScreenModelKeyTest {

    private fun params(
        sourceId: String = "tieba",
        channelId: String? = null,
        topicId: String? = "topic-1",
        forumName: String? = null,
        quotePostId: String? = null,
        replyUserId: String? = null,
        replyPreview: String? = null,
    ) = PostViewModelParams(
        sourceId = sourceId,
        channelId = channelId,
        topicId = topicId,
        forumName = forumName,
        quotePostId = quotePostId,
        replyUserId = replyUserId,
        replyPreview = replyPreview,
    )

    @Test
    fun identicalArgumentsShareTheKey() {
        assertEquals(params().screenModelKey(), params().screenModelKey())
    }

    @Test
    fun differentReplyTargetsGetDifferentKeys() {
        val base = params(quotePostId = "floor-1")

        val replyToUser = base.copy(replyUserId = "user-1")
        val replyToOtherUser = base.copy(replyUserId = "user-2")
        val replyWithPreview = base.copy(replyPreview = "#12 alice")

        assertNotEquals(base.screenModelKey(), replyToUser.screenModelKey())
        assertNotEquals(base.screenModelKey(), replyWithPreview.screenModelKey())
        assertNotEquals(replyToUser.screenModelKey(), replyToOtherUser.screenModelKey())
        assertNotEquals(replyToUser.screenModelKey(), replyWithPreview.screenModelKey())
    }

    @Test
    fun replyPreviewThatDiffersOnlyInTextGetsItsOwnKey() {
        val base = params()

        assertNotEquals(
            base.copy(replyPreview = "#12 alice").screenModelKey(),
            base.copy(replyPreview = "#13 alice").screenModelKey(),
        )
    }

    @Test
    fun differentRoutesGetDifferentKeys() {
        val channel = params(channelId = "channel-1", topicId = null)
        val channelWithName = channel.copy(forumName = "A岛")
        val topic = params(topicId = "topic-1")
        val quotedTopic = topic.copy(quotePostId = "floor-1")

        assertNotEquals(channel.screenModelKey(), channelWithName.screenModelKey())
        assertNotEquals(channel.screenModelKey(), topic.screenModelKey())
        assertNotEquals(topic.screenModelKey(), quotedTopic.screenModelKey())
        assertNotEquals(topic.screenModelKey(), topic.copy(sourceId = "nmb").screenModelKey())
    }

    @Test
    fun nullAndBlankArgumentsStayDistinct() {
        assertNotEquals(
            params(topicId = null).screenModelKey(),
            params(topicId = "").screenModelKey(),
        )
        assertNotEquals(
            params(replyUserId = null).screenModelKey(),
            params(replyUserId = "").screenModelKey(),
        )
    }

    @Test
    fun separatorsAndEscapeCharactersInArgumentsCannotCollide() {
        val separatorInChannel = params(channelId = "a|b", topicId = null)
        val separatorInTopic = params(channelId = "a", topicId = "b")
        val nullMarkerAsText = params(topicId = "~")

        assertNotEquals(separatorInChannel.screenModelKey(), separatorInTopic.screenModelKey())
        assertNotEquals(params(topicId = null).screenModelKey(), nullMarkerAsText.screenModelKey())
    }
}
