package ai.saniou.thread.data.source.tieba

import ai.saniou.thread.data.source.tieba.model.ThreadContentBean
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Tieba media rows become body markup the reading surface can classify.
 *
 * A voice message (`type == "10"`) has no URL in the payload — only `voice_md5` and
 * `during_time` — so the mapping has to build the voice endpoint itself. The tests
 * pin both the URL shape the official client uses and the honest degradation when
 * the payload carries no md5.
 */
class TiebaMediaMappingTest {

    private fun thread(vararg content: ThreadContentBean.ContentBean): ThreadContentBean =
        ThreadContentBean(
            postList = listOf(
                ThreadContentBean.PostListItemBean(
                    id = "1",
                    floor = "1",
                    time = "1700000000",
                    title = "语音测试",
                    author = ThreadContentBean.UserInfoBean(id = "7", nameShow = "楼主"),
                    content = content.toList(),
                ),
            ),
        )

    @Test
    fun aVoiceRowBecomesAnAudioElementCarryingTheMd5AndTheLength() {
        val topic = TiebaMapper.mapThreadContentToTopic(
            thread(
                ThreadContentBean.ContentBean(type = "0", text = "听一下"),
                ThreadContentBean.ContentBean(
                    type = "10",
                    voiceMD5 = "0123456789abcdef",
                    duringTime = "4",
                ),
            ),
            threadId = "42",
        )

        assertTrue(topic.content.contains("听一下"), topic.content)
        assertTrue(topic.content.contains("<audio "), topic.content)
        assertTrue(
            topic.content.contains(
                "https://tiebac.baidu.com/c/p/voice?voice_md5=0123456789abcdef&amp;play_from=pb_voice_play",
            ),
            topic.content,
        )
        // The length travels as the element title, which the clip slot renders as the
        // player's name; it is not invented when the payload omits during_time.
        assertTrue(topic.content.contains("title=\"语音 4″\""), topic.content)
        // A voice message is not an image and must never enter the image grid.
        assertTrue(topic.images.isEmpty(), topic.images.toString())
    }

    @Test
    fun aVoiceRowWithoutADurationStillPlays() {
        val topic = TiebaMapper.mapThreadContentToTopic(
            thread(
                ThreadContentBean.ContentBean(type = "10", voiceMD5 = "abc", duringTime = null),
            ),
            threadId = "42",
        )
        assertTrue(topic.content.contains("voice_md5=abc"))
        assertTrue(topic.content.contains("title=\"语音\""))
    }

    @Test
    fun aVoiceRowWithoutAnMd5ProducesNoElement() {
        val topic = TiebaMapper.mapThreadContentToTopic(
            thread(
                ThreadContentBean.ContentBean(type = "10", voiceMD5 = null, duringTime = "3"),
                ThreadContentBean.ContentBean(type = "10", voiceMD5 = "  ", duringTime = "3"),
            ),
            threadId = "42",
        )
        assertFalse(topic.content.contains("<audio"), topic.content)
    }

    @Test
    fun voiceRowsInAFloorCommentAreMappedToo() {
        val response = ThreadContentBean(
            postList = listOf(
                ThreadContentBean.PostListItemBean(
                    id = "2",
                    floor = "2",
                    time = "1700000001",
                    author = ThreadContentBean.UserInfoBean(id = "8", nameShow = "二楼"),
                    content = listOf(
                        ThreadContentBean.ContentBean(type = "0", text = "回复："),
                        ThreadContentBean.ContentBean(type = "10", voiceMD5 = "ffee", duringTime = "2"),
                    ),
                ),
            ),
        )

        val comments = TiebaMapper.mapThreadContentToComments(response, "42")
        assertEquals(1, comments.size)
        assertTrue(comments.first().content.contains("voice_md5=ffee"), comments.first().content)
        assertTrue(comments.first().content.contains("title=\"语音 2″\""), comments.first().content)
    }

    @Test
    fun anOrdinaryImageRowStaysAnImageAndNotAPlayer() {
        val topic = TiebaMapper.mapThreadContentToTopic(
            thread(
                ThreadContentBean.ContentBean(
                    type = "3",
                    cdnSrc = "https://h.test/thumb/1.jpg",
                    bigCdnSrc = "https://h.test/full/1.jpg",
                    width = "1600",
                    height = "900",
                ),
            ),
            threadId = "42",
        )
        assertEquals(1, topic.images.size)
        assertEquals("https://h.test/full/1.jpg", topic.images.first().originalUrl)
        assertFalse(topic.content.contains("<audio"), topic.content)
    }
}
