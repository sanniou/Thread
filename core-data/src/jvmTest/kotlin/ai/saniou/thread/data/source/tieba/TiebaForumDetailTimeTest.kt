package ai.saniou.thread.data.source.tieba

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull

class TiebaForumDetailTimeTest {

    @Test
    fun aForumRowCarriesLastActivityButNotAFabricatedCreationTime() {
        // `SimpleThreadInfo` has `last_time_int` only. Using it as `createdAt` made a 2015
        // thread that was replied to a minute ago render 「1 分钟前」.
        val topic = mapSimpleThreadInfoToTopic(
            tid = "42",
            title = "老帖",
            abstractText = "内容",
            replyCount = 7,
            forumId = "55",
            forumName = "测试吧",
            createdAtEpochSec = 0,
            lastActivityEpochSec = 1_700_000_000,
            createdAtKnown = false,
        )

        assertFalse(topic.createdAtKnown)
        assertEquals(0, topic.createdAt.toEpochMilliseconds())
        assertEquals(1_700_000_000, topic.lastReplyAt)
    }

    @Test
    fun aPlainMappingStillClaimsItsCreationTime() {
        val topic = mapSimpleThreadInfoToTopic(
            tid = "43",
            title = "新帖",
            abstractText = "内容",
            replyCount = 0,
            forumId = "55",
            forumName = "测试吧",
            createdAtEpochSec = 1_600_000_000,
        )

        assertEquals(true, topic.createdAtKnown)
        assertEquals(1_600_000_000_000, topic.createdAt.toEpochMilliseconds())
        assertNull(topic.lastReplyAt)
    }
}
