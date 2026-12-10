package ai.saniou.thread.feature.wiring

import ai.saniou.thread.domain.model.SourceCapabilities
import ai.saniou.thread.domain.model.forum.Author
import ai.saniou.thread.domain.model.forum.Comment
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Instant

/** A whisper floor carries a 悄悄话 badge; an ordinary floor must not. */
class ThreadWhisperBadgeTest {

    private fun comment(whisper: Boolean) = Comment(
        id = "9",
        topicId = "42",
        author = Author(id = "alice", name = "alice", avatar = null),
        createdAt = Instant.fromEpochMilliseconds(0),
        title = null,
        content = "内部备注",
        isAdmin = true,
        floor = 2,
        isWhisper = whisper,
    )

    private fun badges(whisper: Boolean) = comment(whisper).toReplyPost(
        topic = null,
        capabilities = SourceCapabilities.Default,
        now = 0,
        byId = emptyMap(),
        currentUserId = null,
    ).identityBadges

    @Test
    fun whisperFloorIsMarked() {
        assertTrue(badges(true).any { it.label == "悄悄话" })
        assertFalse(badges(false).any { it.label == "悄悄话" })
    }
}
