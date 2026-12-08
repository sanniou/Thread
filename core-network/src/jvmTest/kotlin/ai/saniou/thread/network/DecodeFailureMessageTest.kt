package ai.saniou.thread.network

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class DecodeFailureMessageTest {

    @Test
    fun theDecoderDetailAndABoundedBodyExcerptAreBothKept() {
        // `$.topic_list.topics[2].tags[0]` is the whole point: the old message was a JSON
        // fragment, so a shape change looked like a random string.
        val message = decodeFailureMessage(
            detail = "Unexpected JSON token at path: $.topic_list.topics[2].tags[0]",
            excerpt = """{"topic_list":{"topics":[{"tags":[{"name":"x"}]}]}}""",
        )

        assertTrue(message.contains("$.topic_list.topics[2].tags[0]"), message)
        assertTrue(message.contains("body:"), message)
        assertTrue(message.length < 400, "the body excerpt must stay bounded")
    }

    @Test
    fun aMissingDetailStillSaysTheBodyCouldNotBeParsed() {
        assertEquals("响应无法解析：oops", decodeFailureMessage(detail = null, excerpt = "oops"))
        assertEquals("响应无法解析", decodeFailureMessage(detail = null, excerpt = null))
    }
}
