package ai.saniou.thread.data.source.tieba

import ai.saniou.thread.data.source.tieba.model.TopicDetailBean
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class TiebaTopicHubTest {

    private fun thread(
        tid: Long,
        title: String,
        forumId: Long = 42,
        forumName: String = "测试吧",
        userId: Long = 7,
        abstract: String = "聚合正文",
        replyNum: Long = 5,
        agreeNum: Long = 2,
    ) = TopicDetailBean.ThreadInfoBean(
        id = tid,
        feedId = tid + 1,
        title = title,
        threadId = tid,
        forumId = forumId,
        forumName = forumName,
        createTime = 1_700_000_000,
        lastTime = "1700000001",
        lastTimeInt = 1_700_000_001,
        abstractText = abstract,
        media = emptyList(),
        mediaNum = TopicDetailBean.MediaNumBean(pic = 0),
        agreeNum = agreeNum,
        replyNum = replyNum,
        shareNum = 0,
        userId = userId,
        firstPostId = tid + 2,
        userAgree = 0,
    )

    private fun bean(
        topicId: String = "500",
        topicName: String = "Kotlin 话题",
        threads: List<TopicDetailBean.ThreadBean> = listOf(
            TopicDetailBean.ThreadBean(
                feedId = 1,
                source = 1,
                threadInfo = thread(1001, "话题里的帖子"),
                userAgree = 0,
            ),
        ),
        hasMore: Boolean = true,
    ) = TopicDetailBean(
        errorCode = 0,
        errorMsg = "",
        data = TopicDetailBean.TopicDetailDataBean(
            topicInfo = TopicDetailBean.TopicInfoBean(
                topicId = topicId,
                topicName = topicName,
                candle = "",
                topicDesc = "话题简介",
                discussNum = "88",
                topicImage = "https://img.example/topic.png",
                shareTitle = "",
                sharePic = "",
                isVideoTopic = 0,
            ),
            user = TopicDetailBean.UserBean(
                isLogin = true,
                id = 1,
                uid = 1,
                name = "u",
                nameShow = "u",
                portraitUrl = "",
            ),
            tbs = "",
            relateForum = listOf(
                TopicDetailBean.RelateForumBean(
                    forumId = 42,
                    forumName = "测试吧",
                    avatar = "https://img.example/forum.png",
                    desc = "吧简介",
                    memberNum = 10,
                    threadNum = 20,
                    postNum = 30,
                ),
            ),
            specialTopic = emptyList(),
            relateThread = TopicDetailBean.RelateThreadBean(threadList = threads),
            hasMore = hasMore,
        ),
    )

    @Test
    fun mapsTopicInfoThreadsAndRelatedForums() {
        val hub = mapTopicDetailBean(bean(), fallbackTopicId = "fallback")

        assertEquals("500", hub.id)
        assertEquals("Kotlin 话题", hub.name)
        assertEquals("话题简介", hub.description)
        assertEquals(88, hub.discussCount)
        assertEquals("https://img.example/topic.png", hub.imageUrl)
        assertTrue(hub.hasMore)
        assertEquals(listOf("1001"), hub.relatedThreads.map { it.id })
        assertEquals("测试吧", hub.relatedThreads.single().channelName)
        assertEquals(5, hub.relatedThreads.single().commentCount)
        assertEquals("42", hub.relatedForums.single().id)
        assertEquals("测试吧", hub.relatedForums.single().name)
        assertEquals(TiebaMapper.SOURCE_ID, hub.relatedForums.single().sourceId)
    }

    @Test
    fun fallsBackToRequestedTopicIdAndDeduplicatesThreads() {
        val duplicated = listOf(
            TopicDetailBean.ThreadBean(1, 1, thread(1001, "A"), 0),
            TopicDetailBean.ThreadBean(2, 1, thread(1001, "A"), 0),
        )
        val hub = mapTopicDetailBean(
            bean(topicId = "", topicName = "", threads = duplicated),
            fallbackTopicId = "777",
        )

        assertEquals("777", hub.id)
        assertEquals("777", hub.name)
        assertEquals(1, hub.relatedThreads.size)
    }

    @Test
    fun threadFallsBackToTheFeedIdWhenTidIsMissing() {
        val thread = thread(1001, "A").copy(threadId = 0)
        val hub = mapTopicDetailBean(
            bean(threads = listOf(TopicDetailBean.ThreadBean(1, 1, thread, 0))),
            fallbackTopicId = "500",
        )

        assertEquals("1001", hub.relatedThreads.single().id)
        assertEquals("https://tieba.baidu.com/p/1001", hub.relatedThreads.single().sourceUrl)
    }

    @Test
    fun parsesPayloadsThatOmitSpecialTopicAndOptionalSections() {
        // Real server variants omit `special_topic`, `relate_forum`, `user` and
        // `relate_thread`; decoration must not fail the whole hub.
        val json = """
            {"no":0,"error":"","data":{
              "topic_info":{"topic_id":"9","topic_name":"最小话题"},
              "relate_thread":{"thread_list":[]},
              "has_more":false
            }}
        """.trimIndent()

        val bean = Json { ignoreUnknownKeys = true }.decodeFromString<TopicDetailBean>(json)
        val hub = mapTopicDetailBean(bean, fallbackTopicId = "fallback")

        assertEquals("9", hub.id)
        assertEquals("最小话题", hub.name)
        assertEquals(emptyList(), hub.relatedThreads)
        assertEquals(emptyList(), hub.relatedForums)
        assertEquals(false, hub.hasMore)
    }

    @Test
    fun missingDataDoesNotCrashTheMapper() {
        val bean = Json { ignoreUnknownKeys = true }
            .decodeFromString<TopicDetailBean>("""{"no":0,"error":""}""")
        val hub = mapTopicDetailBean(bean, fallbackTopicId = "777")

        assertEquals("777", hub.id)
        assertEquals("777", hub.name)
        assertEquals(emptyList(), hub.relatedThreads)
    }

    @Test
    fun ensureOkThrowsOnNonZeroCode() {
        val error = assertFailsWith<IllegalStateException> {
            bean().copy(errorCode = 9, errorMsg = "").ensureOk()
        }
        assertTrue(error.message.orEmpty().contains("9"))
    }
}
