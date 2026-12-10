package ai.saniou.thread.data.source.discourse

import ai.saniou.thread.data.source.discourse.remote.dto.DiscoursePost
import ai.saniou.thread.data.source.discourse.remote.dto.toDomainComment
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** `post_type=4` is the only whisper marker; a regular post must never paint the badge. */
class DiscourseWhisperMappingTest {
    private val json = Json { ignoreUnknownKeys = true }

    private fun post(postType: Int?) = json.decodeFromString(
        DiscoursePost.serializer(),
        buildString {
            append("""{"id":9,"username":"alice","cooked":"<p>note</p>","post_number":2""")
            if (postType != null) append(""","post_type":$postType""")
            append("}")
        },
    )

    @Test
    fun whisperPostTypeBecomesADomainWhisper() {
        val comment = post(4).toDomainComment("forum", "Forum", "42", "")
        assertTrue(comment.isWhisper)
    }

    @Test
    fun aMissingPostTypeIsAnOrdinaryFloor() {
        assertFalse(post(null).toDomainComment("forum", "Forum", "42", "").isWhisper)
        assertFalse(post(1).toDomainComment("forum", "Forum", "42", "").isWhisper)
    }
}
