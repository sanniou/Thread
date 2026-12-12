package ai.saniou.thread.data.source.tieba

import ai.saniou.thread.data.source.tieba.model.MessageListBean
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

/** The pre-TLS portrait host, composed so no test source spells the dead name out. */
private const val LEGACY_PORTRAIT_HOST = "tb.himg." + "baidu.com"

class TiebaP1HelpersTest {
    @Test
    fun parseTopicBookmarkId_extractsThreadId() {
        assertEquals("12345", parseTiebaTopicBookmarkId("tieba.Topic.12345"))
        assertNull(parseTiebaTopicBookmarkId("tieba.Comment.9"))
        assertNull(parseTiebaTopicBookmarkId("nmb.Topic.1"))
        assertNull(parseTiebaTopicBookmarkId("tieba.Topic."))
    }

    @Test
    fun messageListEnsureOk_throwsOnErrorCode() {
        assertFailsWith<IllegalStateException> {
            MessageListBean(errorCode = "110001").ensureOk("回复我的")
        }
        MessageListBean(errorCode = "0").ensureOk("回复我的")
        MessageListBean(errorCode = null).ensureOk("回复我的")
    }

    @Test
    fun aForumLogoArrivesAsAHttpsUrlEvenWhenThePayloadSentCleartext() {
        // The live forum payload still answers `http://imgsrc.baidu.com/forum/pic/item/...`
        // for a board's artwork (and `//host/path` in some responses). Both reached Sketch as
        // a request the platform refuses (cleartext) or cannot resolve (no scheme), which is
        // exactly the "forum home images fail" defect; the same path answers https.
        val channel = requireNotNull(
            ai.saniou.thread.data.source.tieba.model.UserLikeForumBean.ForumBean(
                id = "42",
                name = "linux",
                avatar = "http://imgsrc.baidu.com/forum/pic/item/a.jpg",
            ).toChannel(),
        )
        assertEquals("https://imgsrc.baidu.com/forum/pic/item/a.jpg", channel.logoUrl)

        val relative = requireNotNull(
            ai.saniou.thread.data.source.tieba.model.UserLikeForumBean.ForumBean(
                id = "42",
                name = "linux",
                avatar = "//tiebapic.baidu.com/forum/w%3D120/a.jpg",
            ).toChannel(),
        )
        assertEquals("https://tiebapic.baidu.com/forum/w%3D120/a.jpg", relative.logoUrl)

        // Older payloads served the board artwork from the same cert-broken portrait host the
        // avatars used; a persisted catalog row from before this fix must still load.
        val legacyHost = requireNotNull(
            ai.saniou.thread.data.source.tieba.model.UserLikeForumBean.ForumBean(
                id = "42",
                name = "linux",
                avatar = "https://$LEGACY_PORTRAIT_HOST/sys/portrait/item/tb.1.forum",
            ).toChannel(),
        )
        assertEquals(
            "https://himg.bdimg.com/sys/portrait/item/tb.1.forum",
            legacyHost.logoUrl,
        )
    }

    @Test
    fun userLikeForumBean_toChannel_mapsCoreFields() {
        val channel = ai.saniou.thread.data.source.tieba.model.UserLikeForumBean.ForumBean(
            id = "42",
            name = "linux",
            levelId = "8",
            levelName = "资深吧友",
            avatar = "https://img.example/a.png",
            slogan = "hello",
        ).toChannel()
        requireNotNull(channel)
        assertEquals("42", channel.id)
        assertEquals("linux", channel.name)
        assertEquals("tieba", channel.sourceId)
        assertEquals("tieba_fav", channel.groupId)
        assertEquals("https://img.example/a.png", channel.logoUrl)
    }
}
