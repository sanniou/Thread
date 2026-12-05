package ai.saniou.thread.v2.wiring

import ai.saniou.thread.domain.model.SourceCapabilities
import ai.saniou.thread.domain.model.forum.Author
import ai.saniou.thread.domain.model.forum.Comment
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Instant

/**
 * The inline 楼中楼 preview is a flat list.
 *
 * Tieba's `sub_post_list` carries no parent link, so a depth derived from row order would
 * draw a hierarchy the server never claimed. These tests pin the honest shape: every preview
 * row is depth 0, and it never prints a ">>#floor" reference back to the parent it already
 * sits under.
 */
class NestedPreviewMappingV2Test {

    private fun author(name: String) = Author(id = name, name = name)

    private fun comment(id: String, floor: Long, replyToId: String? = null) = Comment(
        id = id,
        topicId = "42",
        author = author("用户$id"),
        createdAt = Instant.fromEpochMilliseconds(1_700_000_000_000),
        title = null,
        content = "第 $floor 楼",
        isAdmin = false,
        floor = floor,
        replyToId = replyToId,
        sourceId = "tieba",
    )

    private fun parent(previewSize: Int, subCommentCount: Int = 0): Comment {
        val parent = comment(id = "100", floor = 7)
        return parent.copy(
            subCommentCount = subCommentCount,
            subCommentsPreview = List(previewSize) { index ->
                // Every preview is a direct reply to the parent floor, which is exactly what
                // Tieba's payload says; nothing here encodes a sibling-of-sibling relationship.
                comment(id = "20${index + 1}", floor = 7, replyToId = parent.id)
            },
        )
    }

    @Test
    fun aFlatPreviewIsNotTurnedIntoAFakeHierarchy() {
        val post = parent(previewSize = 4).toReplyPostV2(
            topic = null,
            capabilities = SourceCapabilities(),
            now = 1_700_000_100_000,
            byId = emptyMap(),
            currentUserId = null,
        )

        assertEquals(List(4) { 0 }, post.nestedReplies.map { it.depth })
    }

    @Test
    fun aPreviewRowDoesNotQuoteTheParentItAlreadySitsUnder() {
        val post = parent(previewSize = 3).toReplyPostV2(
            topic = null,
            capabilities = SourceCapabilities(),
            now = 1_700_000_100_000,
            byId = emptyMap(),
            currentUserId = null,
        )

        assertTrue(post.nestedReplies.all { it.refLabel == null })
    }

    @Test
    fun aPreviewTargetingAnotherFloorKeepsItsReference() {
        val parent = comment(id = "100", floor = 7)
        val sibling = comment(id = "101", floor = 3)
        val preview = comment(id = "201", floor = 7, replyToId = sibling.id)
        val post = parent.copy(subCommentsPreview = listOf(preview)).toReplyPostV2(
            topic = null,
            capabilities = SourceCapabilities(),
            now = 1_700_000_100_000,
            byId = mapOf(sibling.id to sibling),
            currentUserId = null,
        )

        assertEquals(">>#3", post.nestedReplies.single().refLabel)
    }
}
