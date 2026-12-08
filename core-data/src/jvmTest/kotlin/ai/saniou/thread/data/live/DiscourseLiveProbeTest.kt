package ai.saniou.thread.data.live

import ai.saniou.thread.data.source.discourse.remote.createDiscourseApi
import ai.saniou.thread.data.source.discourse.remote.dto.toDomainTopic
import ai.saniou.thread.network.SaniouHttpClient
import ai.saniou.thread.network.SaniouKtorfit
import ai.saniou.thread.network.SaniouResult
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class DiscourseLiveProbeTest {

    @Test
    fun aRealLatestPageStillMapsTopicsWithTheirRealAuthors() = runBlocking {
        requireLiveProbe()
        val client = SaniouHttpClient()
        try {
            val api = SaniouKtorfit(BASE_URL, client).createDiscourseApi()
            val response = api.getLatestTopics()
            if (response is SaniouResult.Error) {
                println("discourse probe: request failed with ${response.ex.stackTraceToString().take(1200)}")
                org.junit.Assume.assumeTrue(
                    "site refused this network: ${response.ex.message}",
                    false,
                )
            }
            assertTrue(response is SaniouResult.Success, "latest.json failed: $response")
            val payload = (response as SaniouResult.Success).data

            println(
                "discourse probe: topics=${payload.topicList.topics.size} users=${payload.users.size} " +
                    "more=${payload.topicList.moreTopicsUrl != null}",
            )
            assertTrue(payload.topicList.topics.isNotEmpty(), "a live latest page has topics")

            val users = payload.users.associateBy { it.id }
            val topics = payload.topicList.topics.map { it.toDomainTopic(users, "live", "live", BASE_URL) }
            // An empty user map made every row render `Anonymous`; the payload carries `users[]`.
            topics.forEach { topic ->
                assertNotEquals("Anonymous", topic.author.name, "author comes from users[], not a fallback")
                assertNotEquals("Unknown", topic.author.id)
            }
            assertTrue(topics.all { it.title != null }, "a listed topic has a title")
        } finally {
            client.close()
        }
    }

    private companion object {
        const val BASE_URL = "https://meta.discourse.org/"
    }
}
