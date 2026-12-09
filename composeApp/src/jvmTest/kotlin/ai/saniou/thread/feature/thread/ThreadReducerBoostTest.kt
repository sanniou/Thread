package ai.saniou.thread.feature.thread

import ai.saniou.thread.feature.preview.PreviewDiscourseCapabilities
import ai.saniou.thread.feature.preview.previewThreadState
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Boost transitions against the real reducer.
 *
 * Every assertion is about a fact the server owns: which row exists, whether the entry point
 * is still offered, and which effect (if any) leaves the reducer. Nothing here asserts that a
 * row is invented, because the reducer must never invent one.
 */
class ThreadReducerBoostTest {

    private val postId = "r2"
    private val boost = ThreadBoost(
        id = "7",
        authorId = "u9",
        authorName = "dave",
        body = "<p>值得一读</p>",
        canDelete = true,
        canFlag = false,
    )

    /** A Discourse state whose reply [postId] carries [boosts] and can still be boosted. */
    private fun state(
        boosts: List<ThreadBoost> = emptyList(),
        canBoost: Boolean = true,
        supportsBoost: Boolean = true,
    ): ThreadState {
        val base = previewThreadState(
            PreviewDiscourseCapabilities.copy(supportsBoost = supportsBoost),
        )
        // Every reply gets the same per-floor gate: the helper must not decide which floor a
        // test may boost, or a draft test would silently pass by never opening a sheet.
        val posts = base.posts.map { post ->
            if (post.kind == PostKind.Reply) {
                post.copy(
                    boosts = if (post.id == postId) boosts else post.boosts,
                    canBoost = canBoost,
                )
            } else {
                post
            }
        }
        return base.copy(posts = posts)
    }

    private fun reduce(state: ThreadState, event: ThreadEvent): ThreadReduction =
        ThreadReducer.reduce(state, event)

    @Test
    fun theEntryPointNeedsBothTheSourceCapabilityAndTheServerPerFloorGate() {
        assertTrue(state().canAddBoost(state().post(postId)!!))
        assertFalse(
            state(canBoost = false).canAddBoost(state(canBoost = false).post(postId)!!),
            "a post whose can_boost is false must not offer an entry point",
        )
        val noCapability = state(supportsBoost = false)
        assertFalse(
            noCapability.canAddBoost(noCapability.post(postId)!!),
            "a source that does not advertise the connector must not offer an entry point",
        )
    }

    @Test
    fun openingTheComposerStartsBlankAndKeepsTheDraftPerFloor() {
        val opened = reduce(state(), ThreadEvent.OpenBoostComposer(postId)).state
        assertEquals(postId, opened.boostComposer.postId)
        assertEquals("", opened.boostComposer.text)

        val typed = reduce(opened, ThreadEvent.BoostTextChanged("推荐")).state
        assertEquals("推荐", typed.boostComposer.text)
        assertTrue(typed.boostComposer.canSubmit)

        // Reopening for another floor drops the draft instead of sending post A's text to B.
        val other = reduce(typed, ThreadEvent.OpenBoostComposer("r3")).state
        assertEquals("r3", other.boostComposer.postId)
        assertEquals("", other.boostComposer.text)
    }

    @Test
    fun aBlankDraftCannotBeSubmitted() {
        val opened = reduce(state(), ThreadEvent.OpenBoostComposer(postId)).state
        val reduction = reduce(opened.copy(boostComposer = opened.boostComposer.copy(text = "  ")), ThreadEvent.SubmitBoost)
        assertTrue(reduction.effects.isEmpty())
        assertFalse(reduction.state.boostComposer.sending)
    }

    @Test
    fun submittingSendsTheTrimmedTextAndWritesNothingLocally() {
        val typed = reduce(
            reduce(state(), ThreadEvent.OpenBoostComposer(postId)).state,
            ThreadEvent.BoostTextChanged("  值得一读  "),
        ).state
        val reduction = reduce(typed, ThreadEvent.SubmitBoost)

        val effect = reduction.effects.single() as ThreadEffect.CreateBoost
        assertEquals(postId, effect.postId)
        assertEquals("值得一读", effect.raw)
        assertTrue(reduction.state.boostComposer.sending)
        // The row list is untouched: the server has not answered yet.
        assertEquals(emptyList(), reduction.state.post(postId)?.boosts)
    }

    @Test
    fun aConfirmedBoostIsAppendedAndClosesTheEntryPoint() {
        val typed = reduce(
            reduce(state(), ThreadEvent.OpenBoostComposer(postId)).state,
            ThreadEvent.BoostTextChanged("值得一读"),
        ).state
        val reduction = reduce(typed, ThreadEvent.BoostSettled(postId, boost))

        val post = reduction.state.post(postId)!!
        assertEquals(listOf("7"), post.boosts.map { it.id })
        assertFalse(post.canBoost, "the plugin allows one boost per post per user")
        assertFalse(reduction.state.boostComposer.open)
        assertFalse(reduction.state.canAddBoost(post))
    }

    @Test
    fun theBareOkAcknowledgementShowsNoRowAndSaysToRefresh() {
        val typed = reduce(
            reduce(state(), ThreadEvent.OpenBoostComposer(postId)).state,
            ThreadEvent.BoostTextChanged("值得一读"),
        ).state
        val reduction = reduce(typed, ThreadEvent.BoostSettled(postId, boost = null))

        assertEquals(emptyList(), reduction.state.post(postId)?.boosts)
        assertFalse(reduction.state.boostComposer.open)
        val notify = reduction.effects.filterIsInstance<ThreadEffect.Notify>().single()
        assertEquals("已发布，刷新后可见", notify.message)
    }

    @Test
    fun aFailureKeepsTheDraftAndShowsTheServerMessageInTheSheet() {
        val typed = reduce(
            reduce(state(), ThreadEvent.OpenBoostComposer(postId)).state,
            ThreadEvent.BoostTextChanged("值得一读"),
        ).state
        val sending = reduce(typed, ThreadEvent.SubmitBoost).state
        val failed = reduce(sending, ThreadEvent.BoostFailed("该站点未启用 discourse-boosts 插件"))

        assertEquals("值得一读", failed.state.boostComposer.text)
        assertEquals("该站点未启用 discourse-boosts 插件", failed.state.boostComposer.error)
        assertFalse(failed.state.boostComposer.sending)
        assertTrue(failed.state.boostComposer.open, "the sheet stays open so the reader can retry")
    }

    @Test
    fun deleteIsOnlyOfferedWhenTheServerSaysSoAndTheRowDisappearsAfterwards() {
        val undeletable = boost.copy(canDelete = false, canFlag = true)
        val guarded = reduce(
            state(boosts = listOf(undeletable)),
            ThreadEvent.ConfirmDeleteBoost(BoostRef(postId, undeletable.id)),
        )
        assertTrue(guarded.effects.none { it is ThreadEffect.DeleteBoost })
        assertEquals("不能删除这条 Boost", (guarded.effects.single() as ThreadEffect.Notify).message)

        val deletable = state(boosts = listOf(boost))
        val requested = reduce(deletable, ThreadEvent.ConfirmDeleteBoost(BoostRef(postId, boost.id)))
        assertTrue(boost.id in requested.state.boostDeleting)
        assertEquals(
            ThreadEffect.DeleteBoost(postId, boost.id),
            requested.effects.filterIsInstance<ThreadEffect.DeleteBoost>().single(),
        )

        val deleted = reduce(requested.state, ThreadEvent.BoostDeleted(BoostRef(postId, boost.id)))
        assertEquals(emptyList(), deleted.state.post(postId)?.boosts)
        assertFalse(boost.id in deleted.state.boostDeleting)
    }

    @Test
    fun flaggingUsesTheServersReasonsAndMarksTheRowFromTheReread() {
        val open = reduce(state(boosts = listOf(boost)), ThreadEvent.OpenBoostFlag(BoostRef(postId, boost.id)))
        assertEquals(ThreadEffect.LoadBoostFlagReasons, open.effects.single())

        val loaded = reduce(
            open.state,
            ThreadEvent.BoostFlagReasonsLoaded(
                listOf(ReportReason(3, "垃圾内容"), ReportReason(4, "需要说明", requiresMessage = true)),
            ),
        ).state
        assertEquals(listOf(3, 4), loaded.boostFlagReasons.map { it.id })

        val submitting = reduce(
            loaded,
            ThreadEvent.SubmitBoostFlag(BoostRef(postId, boost.id), flagTypeId = 3, message = "  "),
        )
        val effect = submitting.effects.filterIsInstance<ThreadEffect.FlagBoost>().single()
        assertEquals(3, effect.flagTypeId)
        assertNull(effect.message, "a blank message is not sent at all")
        assertTrue(submitting.state.boostFlagSending)

        val flaggedRow = boost.copy(canFlag = false, userFlagStatus = 3)
        val settled = reduce(
            submitting.state,
            ThreadEvent.BoostFlagSettled(BoostRef(postId, boost.id), flaggedRow, flagTypeId = 3),
        )
        val row = settled.state.post(postId)!!.boosts.single()
        assertTrue(row.alreadyFlagged)
        // The row is still deletable, so the menu stays: what the flag removed is the second
        // flag entry, not the whole action menu.
        assertFalse(row.canFlag, "a second flag on the same boost is not offered")
        assertNull(settled.state.boostFlagTarget)
    }

    @Test
    fun aFailedFlagKeepsTheSheetOpenWithTheServersText() {
        val open = reduce(state(boosts = listOf(boost)), ThreadEvent.OpenBoostFlag(BoostRef(postId, boost.id)))
        val failed = reduce(
            open.state,
            ThreadEvent.BoostFlagFailed(BoostRef(postId, boost.id), "您不能举报自己的 Boost。"),
        )
        assertEquals("您不能举报自己的 Boost。", failed.state.boostFlagError)
        assertFalse(failed.state.boostFlagSending)
        assertEquals(BoostRef(postId, boost.id), failed.state.boostFlagTarget)
    }

    @Test
    fun aLateReasonListDoesNotRepopulateAClosedSheet() {
        val open = reduce(state(boosts = listOf(boost)), ThreadEvent.OpenBoostFlag(BoostRef(postId, boost.id)))
        val closed = reduce(open.state, ThreadEvent.DismissBoostFlag).state
        val late = reduce(closed, ThreadEvent.BoostFlagReasonsLoaded(listOf(ReportReason(3, "垃圾内容"))))
        assertEquals(emptyList(), late.state.boostFlagReasons)
        assertFalse(late.state.boostFlagReasonsLoading)
    }

    @Test
    fun aSourceWithoutTheConnectorRejectsTheComposerOutright() {
        val noCapability = state(supportsBoost = false)
        val reduction = reduce(noCapability, ThreadEvent.OpenBoostComposer(postId))
        assertFalse(reduction.state.boostComposer.open)
        assertTrue(reduction.effects.isEmpty())
    }
}
