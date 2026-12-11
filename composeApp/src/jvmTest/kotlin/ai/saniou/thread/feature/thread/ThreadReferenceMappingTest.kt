package ai.saniou.thread.feature.thread

import ai.saniou.thread.domain.model.SourceCapabilities
import ai.saniou.thread.domain.model.forum.Author
import ai.saniou.thread.domain.model.forum.Comment
import ai.saniou.thread.feature.dialect.threadDialect
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Instant

/** The reference sheet's author rule at the port boundary, not in the sheet. */
class ThreadReferenceMappingTest {

    private fun comment(author: Author) = Comment(
        id = "42",
        topicId = "t2",
        author = author,
        createdAt = Instant.fromEpochMilliseconds(0),
        title = null,
        content = "正文",
        isAdmin = false,
        floor = 0,
        sourceId = author.sourceName,
    )

    @Test
    fun nmbUsesTheHashWhenTheNameIsTheBlankSentinel() {
        val reference = comment(
            Author(id = "abc", name = "无名氏", sourceName = "nmb"),
        ).toThreadReference(42, threadDialect(SourceCapabilities.Default.copy(authorIdentityIsId = true, usesPlaceholderSentinels = true)))
        assertEquals("abc", reference.authorName)
        assertEquals("abc", reference.authorHash)
    }

    @Test
    fun nmbFallsBackToAnonymousOnlyWhenHashAndRealNameAreAbsent() {
        val reference = comment(
            Author(id = "", name = "无名氏", sourceName = "nmb"),
        ).toThreadReference(42, threadDialect(SourceCapabilities.Default.copy(authorIdentityIsId = true, usesPlaceholderSentinels = true)))
        assertEquals("匿名", reference.authorName)
    }

    @Test
    fun nameBasedSourcesKeepTheirDisplayName() {
        val reference = comment(
            Author(id = "u1", name = "张三", sourceName = "tieba"),
        ).toThreadReference(42, threadDialect(SourceCapabilities.Default))
        assertEquals("张三", reference.authorName)
        assertEquals("u1", reference.authorHash)
    }
}
