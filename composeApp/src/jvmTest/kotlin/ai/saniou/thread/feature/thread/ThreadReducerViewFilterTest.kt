package ai.saniou.thread.feature.thread

import ai.saniou.thread.feature.dialect.threadDialect
import ai.saniou.thread.feature.preview.PreviewDiscourseCapabilities
import ai.saniou.thread.feature.preview.PreviewTiebaCapabilities
import ai.saniou.thread.feature.preview.previewHeader
import ai.saniou.thread.feature.preview.previewPosts
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Server-side view filters (热门回复 / 只看顶层 / 只看某人).
 *
 * The filter is a request argument, so a switch must drop the loaded window and re-read it;
 * a source without `supportsTopicViewFilters` must ignore the event instead of showing a
 * control that changes nothing.
 */
class ThreadReducerViewFilterTest {

    private fun state(
        capabilities: ai.saniou.thread.domain.model.SourceCapabilities = PreviewDiscourseCapabilities,
    ): ThreadState = ThreadState(
        header = previewHeader(capabilities),
        dialect = threadDialect(capabilities),
        posts = previewPosts(),
        phase = ThreadPhase.Ready,
    )

    @Test
    fun anUnsupportedSourceIgnoresTheFilter() {
        val reduction = ThreadReducer.reduce(state(PreviewTiebaCapabilities), SetThreadViewFilter(ThreadViewFilter(ThreadTopicView.Hot)))

        assertTrue(reduction.state.viewFilter == ThreadViewFilter.All)
        assertTrue(reduction.state.posts.isNotEmpty())
        assertTrue(reduction.effects.isEmpty())
    }

    @Test
    fun hotRepliesReloadWithTheServerFilter() {
        val reduction = ThreadReducer.reduce(state(), SetThreadViewFilter(ThreadViewFilter(ThreadTopicView.Hot)))

        assertEquals(ThreadViewFilter(ThreadTopicView.Hot), reduction.state.viewFilter)
        assertTrue(reduction.state.posts.isEmpty())
        val load = reduction.effects.filterIsInstance<ThreadEffect.LoadPage>().single()
        assertEquals("summary", load.request.filter)
        assertNull(load.request.usernameFilters)
        assertEquals(false, load.request.filterTopLevelReplies)
    }

    @Test
    fun topLevelRepliesSendTheTopLevelFlag() {
        val reduction = ThreadReducer.reduce(state(), SetThreadViewFilter(ThreadViewFilter(ThreadTopicView.TopLevel)))

        val load = reduction.effects.filterIsInstance<ThreadEffect.LoadPage>().single()
        assertEquals(true, load.request.filterTopLevelReplies)
        assertNull(load.request.filter)
    }

    @Test
    fun aUserFilterSendsTheUsername() {
        val reduction = ThreadReducer.reduce(state(), SetThreadViewFilter(ThreadViewFilter.user("bob")))

        val load = reduction.effects.filterIsInstance<ThreadEffect.LoadPage>().single()
        assertEquals("bob", load.request.usernameFilters)
        assertEquals("只看 @bob", reduction.state.viewFilter.label)
    }

    @Test
    fun aBlankUsernameIsANoOp() {
        val reduction = ThreadReducer.reduce(state(), SetThreadViewFilter(ThreadViewFilter.user("   ")))

        assertEquals(ThreadViewFilter.All, reduction.state.viewFilter)
        assertTrue(reduction.effects.isEmpty())
    }

    @Test
    fun clearingTheFilterSendsNoFilterArguments() {
        val filtered = ThreadReducer.reduce(state(), SetThreadViewFilter(ThreadViewFilter(ThreadTopicView.Hot))).state

        val cleared = ThreadReducer.reduce(filtered, SetThreadViewFilter(ThreadViewFilter.All))

        val load = cleared.effects.filterIsInstance<ThreadEffect.LoadPage>().single()
        assertNull(load.request.filter)
        assertNull(load.request.usernameFilters)
        assertEquals(false, load.request.filterTopLevelReplies)
    }

    @Test
    fun theSameFilterIsNotReloadedAgain() {
        val filtered = ThreadReducer.reduce(state(), SetThreadViewFilter(ThreadViewFilter(ThreadTopicView.Hot))).state

        val again = ThreadReducer.reduce(filtered, SetThreadViewFilter(ThreadViewFilter(ThreadTopicView.Hot)))

        assertTrue(again.effects.isEmpty())
    }
}
