package ai.saniou.thread.v2.thread

import ai.saniou.thread.v2.dialect.threadDialectV2
import ai.saniou.thread.v2.preview.PreviewDiscourseCapabilities
import ai.saniou.thread.v2.preview.PreviewTiebaCapabilities
import ai.saniou.thread.v2.preview.previewHeader
import ai.saniou.thread.v2.preview.previewPosts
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
class ThreadReducerViewFilterV2Test {

    private fun state(
        capabilities: ai.saniou.thread.domain.model.SourceCapabilities = PreviewDiscourseCapabilities,
    ): ThreadStateV2 = ThreadStateV2(
        header = previewHeader(capabilities),
        dialect = threadDialectV2(capabilities),
        posts = previewPosts(),
        phase = ThreadPhaseV2.Ready,
    )

    @Test
    fun anUnsupportedSourceIgnoresTheFilter() {
        val reduction = ThreadReducerV2.reduce(state(PreviewTiebaCapabilities), SetThreadViewFilter(ThreadViewFilterV2(ThreadTopicViewV2.Hot)))

        assertTrue(reduction.state.viewFilter == ThreadViewFilterV2.All)
        assertTrue(reduction.state.posts.isNotEmpty())
        assertTrue(reduction.effects.isEmpty())
    }

    @Test
    fun hotRepliesReloadWithTheServerFilter() {
        val reduction = ThreadReducerV2.reduce(state(), SetThreadViewFilter(ThreadViewFilterV2(ThreadTopicViewV2.Hot)))

        assertEquals(ThreadViewFilterV2(ThreadTopicViewV2.Hot), reduction.state.viewFilter)
        assertTrue(reduction.state.posts.isEmpty())
        val load = reduction.effects.filterIsInstance<ThreadEffectV2.LoadPage>().single()
        assertEquals("summary", load.request.filter)
        assertNull(load.request.usernameFilters)
        assertEquals(false, load.request.filterTopLevelReplies)
    }

    @Test
    fun topLevelRepliesSendTheTopLevelFlag() {
        val reduction = ThreadReducerV2.reduce(state(), SetThreadViewFilter(ThreadViewFilterV2(ThreadTopicViewV2.TopLevel)))

        val load = reduction.effects.filterIsInstance<ThreadEffectV2.LoadPage>().single()
        assertEquals(true, load.request.filterTopLevelReplies)
        assertNull(load.request.filter)
    }

    @Test
    fun aUserFilterSendsTheUsername() {
        val reduction = ThreadReducerV2.reduce(state(), SetThreadViewFilter(ThreadViewFilterV2.user("bob")))

        val load = reduction.effects.filterIsInstance<ThreadEffectV2.LoadPage>().single()
        assertEquals("bob", load.request.usernameFilters)
        assertEquals("只看 @bob", reduction.state.viewFilter.label)
    }

    @Test
    fun aBlankUsernameIsANoOp() {
        val reduction = ThreadReducerV2.reduce(state(), SetThreadViewFilter(ThreadViewFilterV2.user("   ")))

        assertEquals(ThreadViewFilterV2.All, reduction.state.viewFilter)
        assertTrue(reduction.effects.isEmpty())
    }

    @Test
    fun clearingTheFilterSendsNoFilterArguments() {
        val filtered = ThreadReducerV2.reduce(state(), SetThreadViewFilter(ThreadViewFilterV2(ThreadTopicViewV2.Hot))).state

        val cleared = ThreadReducerV2.reduce(filtered, SetThreadViewFilter(ThreadViewFilterV2.All))

        val load = cleared.effects.filterIsInstance<ThreadEffectV2.LoadPage>().single()
        assertNull(load.request.filter)
        assertNull(load.request.usernameFilters)
        assertEquals(false, load.request.filterTopLevelReplies)
    }

    @Test
    fun theSameFilterIsNotReloadedAgain() {
        val filtered = ThreadReducerV2.reduce(state(), SetThreadViewFilter(ThreadViewFilterV2(ThreadTopicViewV2.Hot))).state

        val again = ThreadReducerV2.reduce(filtered, SetThreadViewFilter(ThreadViewFilterV2(ThreadTopicViewV2.Hot)))

        assertTrue(again.effects.isEmpty())
    }
}
