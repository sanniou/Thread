package ai.saniou.thread.data.source.discourse

import ai.saniou.thread.data.source.discourse.remote.dto.DiscourseTopic
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals

class DiscourseTagShapeTest {

    @Test
    fun tagsDecodeFromBothTheStringAndTheObjectShape() {
        // A modern Discourse returns `tags: [{id,name,slug}]`. Decoding that as a string threw
        // inside `latest.json` and failed the whole topic list, so a current site rendered no
        // feed at all. Both shapes must work.
        val json = Json { ignoreUnknownKeys = true }

        val legacy = json.decodeFromString(
            DiscourseTopic.serializer(),
            """{"id":1,"title":"t","slug":"s","category_id":2,"tags":["a","b"]}""",
        )
        assertEquals(listOf("a", "b"), legacy.tags)

        val modern = json.decodeFromString(
            DiscourseTopic.serializer(),
            """{"id":1,"title":"t","slug":"s","category_id":2,
               "tags":[{"id":7,"name":"a","slug":"a"},{"id":8,"name":"b","slug":"b"}]}""",
        )
        assertEquals(listOf("a", "b"), modern.tags)

        val mixed = json.decodeFromString(
            DiscourseTopic.serializer(),
            """{"id":1,"title":"t","slug":"s","category_id":2,"tags":["a",{"name":"b"},{"id":9}]}""",
        )
        assertEquals(listOf("a", "b"), mixed.tags, "an entry without a name is dropped, not blank")
    }
}
