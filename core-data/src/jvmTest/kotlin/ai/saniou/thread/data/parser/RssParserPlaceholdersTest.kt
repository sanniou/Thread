package ai.saniou.thread.data.parser

import ai.saniou.thread.domain.model.reader.FeedSource
import ai.saniou.thread.domain.model.reader.FeedType
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals

class RssParserPlaceholdersTest {

    private val parser = RssParser()
    private val source = FeedSource(
        id = "rss",
        name = "Feed",
        url = "https://example.com/feed",
        type = FeedType.RSS,
    )

    @Test
    fun anUndatedItemIsUnknownRatherThanPublishedNow() = runBlocking {
        // `now()` made an undated item look brand new and sort above dated ones.
        val xml = """
            <?xml version="1.0"?>
            <rss version="2.0"><channel><title>t</title>
              <item><title>无日期</title><link>https://example.com/a</link>
                <description>body</description></item>
            </channel></rss>
        """.trimIndent()

        val article = parser.parse(source, xml).single()
        assertEquals(0L, article.publishDate.toEpochMilliseconds())
    }

    @Test
    fun aMissingTitleFallsBackToTheLinkInsteadOfNoTitle() = runBlocking {
        val xml = """
            <?xml version="1.0"?>
            <rss version="2.0"><channel><title>t</title>
              <item><link>https://example.com/untitled</link>
                <pubDate>Wed, 02 Oct 2024 13:00:00 GMT</pubDate>
                <description>body</description></item>
            </channel></rss>
        """.trimIndent()

        val article = parser.parse(source, xml).single()
        assertEquals("https://example.com/untitled", article.title)
    }
}
