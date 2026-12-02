package ai.saniou.thread.data.source.tieba

import ai.saniou.thread.domain.source.ReportTarget
import com.huanchengfly.tieba.post.api.models.protos.Error
import com.huanchengfly.tieba.post.api.models.protos.ForumMemberInfo
import com.huanchengfly.tieba.post.api.models.protos.SimpleThreadInfo
import com.huanchengfly.tieba.post.api.models.protos.User
import com.huanchengfly.tieba.post.api.models.protos.getForumDetail.GetForumDetailResponse
import com.huanchengfly.tieba.post.api.models.protos.getForumDetail.GetForumDetailResponseData
import com.huanchengfly.tieba.post.api.models.protos.getLevelInfo.GetLevelInfoResponseData
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TiebaForumDetailMappingTest {

    private val forumInfo = com.huanchengfly.tieba.post.api.models.protos.RecommendForumInfo(
        avatar = "https://img.example/avatar.png",
        forum_id = 42,
        forum_name = "测试吧",
        is_like = 1,
        member_count = 1200,
        thread_count = 340,
        slogan = "简介第一行",
    )

    @Test
    fun mapsForumProfileLevelAndMembers() {
        val response = GetForumDetailResponse(
            data_ = GetForumDetailResponseData(
                forum_info = forumInfo,
                thread_list = listOf(
                    SimpleThreadInfo(
                        tid = 900,
                        title = "热门主题",
                        reply_num = 12,
                        last_time_int = 1_700_000_000,
                    ),
                ),
                forum_member = ForumMemberInfo(
                    total = "1200",
                    member_list = listOf(
                        User(
                            id = 7,
                            name = "member",
                            nameShow = "成员",
                            portrait = "p7",
                            level_id = 9,
                        ),
                    ),
                ),
            ),
        )
        val level = GetLevelInfoResponseData(is_like = 1, user_level = 6, level_name = "常驻吧友")

        val detail = mapGetForumDetailResponse(response, level, "42")

        assertEquals("42", detail.channelId)
        assertEquals("测试吧", detail.forumName)
        assertEquals("https://img.example/avatar.png", detail.avatarUrl)
        assertEquals(1200, detail.memberCount)
        assertEquals(340, detail.threadCount)
        assertTrue(detail.isFollowed)
        assertEquals(6, detail.level)
        assertEquals("常驻吧友", detail.levelName)
        assertEquals("成员", detail.members.single().name)
        assertTrue(detail.members.single().avatarUrl.orEmpty().endsWith("/p7"))
        assertEquals("900", detail.threads.single().id)
        assertEquals("热门主题", detail.threads.single().title)
        assertEquals(TiebaMapper.SOURCE_ID, detail.threads.single().sourceId)
    }

    @Test
    fun missingLevelDoesNotHidePublicProfile() {
        val response = GetForumDetailResponse(
            data_ = GetForumDetailResponseData(forum_info = forumInfo),
        )

        val detail = mapGetForumDetailResponse(response, level = null, channelId = "42")

        assertNull(detail.level)
        assertNull(detail.levelName)
        assertEquals("测试吧", detail.forumName)
    }

    @Test
    fun emptyPayloadFallsBackToChannelId() {
        val detail = mapGetForumDetailResponse(
            GetForumDetailResponse(),
            level = null,
            channelId = "42",
        )

        assertEquals("42", detail.forumName)
        assertNull(detail.avatarUrl)
        assertTrue(detail.members.isEmpty())
        assertTrue(detail.threads.isEmpty())
    }

    @Test
    fun reportRequestMapsPostIdAndFallbacks() {
        val byPost = buildTiebaReportRequest(
            ReportTarget(topicId = "100", postId = "101"),
        )
        assertEquals(TIEBA_REPORT_CATEGORY_POST, byPost.category)
        assertEquals("101", byPost.params["pid"])

        val byTopic = buildTiebaReportRequest(
            ReportTarget(topicId = "100", postId = ""),
        )
        assertEquals("100", byTopic.params["pid"])

        assertFailsWith<IllegalArgumentException> {
            buildTiebaReportRequest(ReportTarget(topicId = "", postId = ""))
        }
    }
}
