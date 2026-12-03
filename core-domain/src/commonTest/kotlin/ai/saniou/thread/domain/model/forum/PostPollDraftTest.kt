package ai.saniou.thread.domain.model.forum

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PostPollDraftTest {

    @Test
    fun aTwoOptionPollIsValid() {
        assertTrue(PostPollDraft("Q", listOf("A", "B")).isValid)
        assertTrue(PostPollDraft("Q", listOf("A", "B"), multiple = true, durationDays = 7).isValid)
    }

    @Test
    fun blankDuplicateAndOutOfRangePollsAreRejected() {
        assertFalse(PostPollDraft(" ", listOf("A", "B")).isValid)
        assertFalse(PostPollDraft("Q", listOf("A")).isValid)
        assertFalse(PostPollDraft("Q", List(PostPollDraft.MAX_OPTIONS + 1) { "o$it" }).isValid)
        assertFalse(PostPollDraft("Q", listOf("A", " ")).isValid)
        assertFalse(PostPollDraft("Q", listOf("A", "A")).isValid)
        assertFalse(PostPollDraft("Q", listOf("A", "B"), durationDays = 0).isValid)
        assertFalse(
            PostPollDraft(
                "Q",
                listOf("A", "B"),
                durationDays = PostPollDraft.MAX_DURATION_DAYS + 1,
            ).isValid,
        )
    }

    @Test
    fun postDraftDefaultsKeepEveryExistingCallerCompiling() {
        val draft = PostDraft(content = "正文")
        assertTrue(draft.poll == null)
        assertTrue(draft.attachment == null)
        assertTrue(draft.title == null)
    }
}
