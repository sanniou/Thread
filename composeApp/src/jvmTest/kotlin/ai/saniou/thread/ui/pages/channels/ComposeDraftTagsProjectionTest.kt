package ai.saniou.thread.ui.pages.channels

import ai.saniou.thread.domain.model.forum.PostDraft
import ai.saniou.thread.domain.model.forum.PostDraftKey
import ai.saniou.thread.domain.model.forum.PostDraftTargetKind
import ai.saniou.thread.domain.model.forum.SavedPostDraft
import ai.saniou.thread.ui.pages.compose.ComposeSubmission
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * The host projection used by 发帖: a stored draft's tags become composer state, and the
 * submission's tags reach the connector's [PostDraft] unchanged.
 */
class ComposeDraftTagsProjectionTest {
    private val key = PostDraftKey("discourse", PostDraftTargetKind.CHANNEL, "5")

    @Test
    fun storedTagsSeedTheComposerAndTheSubmissionCarriesThemBack() {
        val saved = SavedPostDraft(
            key = key,
            draft = PostDraft(
                content = "正文",
                title = "标题",
                tags = listOf("Kotlin", "中文标签"),
            ),
            updatedAtEpochMillis = 3,
        )

        val restored = saved.toInitialDraft(
            sourceId = "discourse",
            channelId = "5",
            channelName = "综合版",
        )!!

        assertEquals(listOf("Kotlin", "中文标签"), restored.tags)

        val published = ComposeSubmission(
            title = restored.title,
            body = restored.body,
            tags = restored.tags,
        ).toPostDraft()

        assertEquals(listOf("Kotlin", "中文标签"), published.tags)
    }
}