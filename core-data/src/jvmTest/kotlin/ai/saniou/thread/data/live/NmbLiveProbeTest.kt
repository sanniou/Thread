package ai.saniou.thread.data.live

import ai.saniou.thread.data.source.nmb.remote.createNmbXdApi
import ai.saniou.thread.data.source.nmb.NMB_TIPS_SENTINEL_ID
import ai.saniou.thread.data.source.nmb.remote.dto.toDomain
import ai.saniou.thread.network.SaniouHttpClient
import ai.saniou.thread.network.SaniouKtorfit
import ai.saniou.thread.network.SaniouResult
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class NmbLiveProbeTest {

    @Test
    fun aRealThreadStillMapsRepliesWithTheirOwnPostNumbers() = runBlocking {
        requireLiveProbe()
        val client = SaniouHttpClient()
        try {
            val api = SaniouKtorfit("https://api.nmb.best/api/", client).createNmbXdApi()
            val response = api.thread(THREAD_ID, 1)
            assertTrue(response is SaniouResult.Success, "thread request failed: $response")
            val thread = (response as SaniouResult.Success).data

            println(
                "nmb probe: id=${thread.id} fid=${thread.fid} replies=${thread.replyCount} " +
                    "pageRows=${thread.replies.size}",
            )
            assertTrue(thread.replies.isNotEmpty(), "a live thread has replies")

            val topic = thread.toDomain(CDN)
            assertTrue(
                topic.comments.none { it.id == NMB_TIPS_SENTINEL_ID.toString() },
                "the Tips sentinel is filtered before mapping",
            )
            assertEquals(thread.replyCount, topic.commentCount)
            assertTrue(topic.comments.isNotEmpty(), "mapped comments must not be empty")
            // NMB numbers posts by id; a page-relative or hardcoded floor made the reader
            // drop every reply. The topic payload's embedded replies are previews, so 0
            // ("unknown") is allowed there too — the reader path uses the real id.
            topic.comments.forEach { comment ->
                assertNotEquals(1L, comment.floor, "floor 1 is the OP sentinel; replies carry their id")
                assertTrue(
                    comment.floor == 0L || comment.floor == comment.id.toLong(),
                    "floor ${comment.floor} is neither unknown nor the post id ${comment.id}",
                )
            }
            println("nmb probe: floors=${topic.comments.take(3).map { it.floor }}")
            assertTrue(
                topic.comments.any { it.isPo } || thread.replies.none { it.userHash == thread.userHash },
                "a reply by the OP must carry isPo",
            )
        } finally {
            client.close()
        }
    }

    private companion object {
        const val THREAD_ID = 65471637L
        const val CDN = "https://image.nmb.best"
    }
}
