package ai.saniou.thread.data.live

import ai.saniou.thread.data.source.tieba.TiebaMapper
import ai.saniou.thread.data.source.tieba.remote.createWebTiebaApi
import ai.saniou.thread.network.SaniouHttpClient
import ai.saniou.thread.network.SaniouKtorfit
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertTrue

class TiebaLiveProbeTest {

    @Test
    fun aRealForumPageStillMapsToTopics() = runBlocking {
        requireLiveProbe()
        val client = SaniouHttpClient()
        try {
            val api = SaniouKtorfit(BASE_URL, client).createWebTiebaApi()
            val response = runCatching {
                api.frs(forumName = FORUM, pn = 0, sort_type = 0, cid = "")
            }.getOrElse { error ->
                // Baidu answers 403 with an HTML anti-bot page from datacenter IPs. That is a
                // network refusal, not a mapper defect — skip instead of pretending to pass.
                println("tieba probe: refused by the site ($error)")
                org.junit.Assume.assumeTrue("Baidu refused this network: ${error.message}", false)
                throw error
            }

            println("tieba probe: forum=$FORUM rows=${response.threadList?.size ?: 0}")
            val topics = TiebaMapper.mapForumPageToTopics(response)
            assertTrue(topics.isNotEmpty(), "a live forum page maps to topics")
            topics.forEach { topic ->
                assertTrue(topic.id.isNotBlank(), "every row carries a tid")
                assertTrue(topic.sourceUrl.contains(topic.id), "canonical URL points at the tid")
            }
        } finally {
            client.close()
        }
    }

    private companion object {
        const val BASE_URL = "https://tieba.baidu.com/"
        const val FORUM = "java"
    }
}
