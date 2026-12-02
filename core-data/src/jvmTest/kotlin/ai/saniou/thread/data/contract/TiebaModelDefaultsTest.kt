package ai.saniou.thread.data.contract

import ai.saniou.thread.data.source.tieba.model.PicPageBean
import ai.saniou.thread.data.source.tieba.model.SubFloorListBean
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * Regression coverage for the Tieba DTO defaults: the production decoder tolerates responses
 * that omit optional nested blocks/fields instead of throwing `MissingFieldException`.
 * Pure serialization check, deterministic and offline.
 */
class TiebaModelDefaultsTest {

    private val json = Json {
        isLenient = true
        ignoreUnknownKeys = true
    }

    @Test
    fun subFloorListDecodesWhenOptionalBlocksAreOmitted() {
        val bean = json.decodeFromString(
            SubFloorListBean.serializer(),
            """{"error_code":"0","error_msg":"","subpost_list":[]}""",
        )

        assertEquals("0", bean.errorCode)
        assertNull(bean.post)
        assertNull(bean.page)
        assertNull(bean.forum)
        assertNull(bean.anti)
        assertNull(bean.thread)
    }

    @Test
    fun picPageDecodesWhenOptionalPicFieldsAreOmitted() {
        val bean = json.decodeFromString(
            PicPageBean.serializer(),
            """
                {"error_code":"0","forum":{"name":"测试吧","id":"42"},"pic_amount":"1",
                 "pic_list":[
                   {"overall_index":"0","is_long_pic":false,"show_original_btn":false,
                    "is_blocked_pic":false,
                    "img":{"original":{"id":"1","width":null,"height":null,"size":"10",
                            "format":"jpg","waterurl":"w","big_cdn_src":"b","url":"u",
                            "original_src":"o"}}}
                 ]}
            """.trimIndent(),
        )

        val pic = bean.picList.single()
        assertNull(pic.postId)
        assertNull(pic.userId)
        assertNull(pic.userName)
        assertNull(pic.img.medium)
        assertNull(pic.img.screen)
    }
}
