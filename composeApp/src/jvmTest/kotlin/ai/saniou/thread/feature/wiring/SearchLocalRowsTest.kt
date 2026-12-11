package ai.saniou.thread.feature.wiring

import ai.saniou.thread.domain.model.SourceCapabilities
import ai.saniou.thread.domain.model.search.GlobalSearchResult
import ai.saniou.thread.domain.model.search.GlobalSearchType
import ai.saniou.thread.feature.preview.PreviewTiebaCapabilities
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * G5a: a cached hit is a row like any other, so its stored payload strings go through the
 * same dialect rules. 无标题/无名氏 are blank-field sentinels, not content, and a source that
 * sends no portrait (A岛/NMB) declares `showAuthorAvatar = false`. Tieba/Discourse unchanged.
 */
class SearchLocalRowsTest {

    private val nmbCapabilities = SourceCapabilities(
        supportsReplies = true,
        supportsPagination = true,
        hasPageJump = true,
        authorIdentityIsId = true,
        supportsAuthorAvatars = false,
        quotesByReference = true,
        usesPlaceholderSentinels = true,
    )

    private fun hit(
        sourceId: String,
        sourceName: String,
        title: String,
        author: String?,
        type: GlobalSearchType = GlobalSearchType.TOPIC,
    ) = GlobalSearchResult(
        type = type,
        id = "1",
        sourceId = sourceId,
        sourceName = sourceName,
        title = title,
        snippet = "片段",
        author = author,
        publishedAtEpochMillis = 0,
    )

    @Test
    fun nmbCacheTopicBanksTheSentinelsAndTheDisc() {
        val row = hit("nmb", "A岛", "无标题", "无名氏").toLocalTopic(0, nmbCapabilities)

        assertEquals("", row.title, "无标题 is the payload's 'title was left blank' sentinel")
        assertTrue(row.usesPlaceholderSentinels, "the row must show the snippet, not a placeholder")
        assertEquals("", row.authorName, "无名氏 is the payload's blank-name sentinel")
        assertFalse(row.showAuthorAvatar, "NMB sends no portrait, so no initials disc")
        assertTrue(row.isLocal)
    }

    @Test
    fun nmbCachePostBanksTheSentinelsAndTheDisc() {
        val row = hit("nmb", "A岛", "无标题", "无名氏", GlobalSearchType.COMMENT)
            .toLocalPost(0, nmbCapabilities)

        assertEquals("", row.authorName)
        assertFalse(row.showAuthorAvatar)
        assertTrue(row.isLocal)
    }

    @Test
    fun tiebaCacheTopicsKeepTheirTitleNameAndPortrait() {
        val row = hit("tieba", "贴吧", "贴吧标题", "吧友甲")
            .toLocalTopic(0, PreviewTiebaCapabilities)

        assertEquals("贴吧标题", row.title)
        assertEquals("吧友甲", row.authorName)
        assertTrue(row.showAuthorAvatar)
    }
}
