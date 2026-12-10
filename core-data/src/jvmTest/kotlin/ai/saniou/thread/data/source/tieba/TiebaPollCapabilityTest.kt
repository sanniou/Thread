package ai.saniou.thread.data.source.tieba

import ai.saniou.thread.data.contract.fixtureTiebaParameterProvider
import ai.saniou.thread.data.contract.ktorfitContract
import ai.saniou.thread.data.source.tieba.remote.createMiniTiebaApi
import ai.saniou.thread.data.source.tieba.remote.createOfficialProtobufTiebaApi
import ai.saniou.thread.data.repository.TestDb
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * The real [TiebaSource] advertises poll **reading** and not poll **voting**.
 *
 * Reading is backed by `thread.poll_info` (field 74) / `thread.origin_thread_info.poll_info`
 * (field 21) on the `c/f/pb/page` response the reader already requests. There is no verified
 * in-app vote request (`TiebaLite` implements none; `c/c/post/addPollPost` is not verified in
 * this repo), so the voting capability must stay false and the UI stays read-only.
 */
class TiebaPollCapabilityTest {

    @Test
    fun tiebaAdvertisesReadOnlyPollsWithoutVotingOrCreation() = runBlocking {
        TestDb().use { db ->
            ktorfitContract().use { contract ->
                val source = TiebaSource(
                    officialProtobufTiebaApiV11 = contract.ktorfit.createOfficialProtobufTiebaApi(),
                    officialProtobufTiebaApiV12 = contract.ktorfit.createOfficialProtobufTiebaApi(),
                    database = db.database,
                    tiebaParameterProvider = fixtureTiebaParameterProvider(),
                    miniTiebaApi = contract.ktorfit.createMiniTiebaApi(),
                )

                assertTrue(source.capabilities.hasPoll)
                assertFalse(source.capabilities.supportsPollVoting)
                // Poll creation stays Discourse-only: the Tieba composer rejects a poll draft.
                assertFalse(source.capabilities.supportsPollCreation)
                // Tieba's addPost has no tag field; the composer hides 添加标签 and the
                // connector rejects a tagged draft instead of dropping it.
                assertFalse(source.capabilities.supportsTags)
            }
        }
    }
}
