package ai.saniou.thread.v2.thread

import ai.saniou.thread.v2.preview.PreviewDiscourseCapabilities
import ai.saniou.thread.v2.preview.previewThreadState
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
class ThreadReducerBoostV2Test {

    private val postId = "r2"
    private val boost = ThreadBoostV2(
        id = "7",
        authorId = "u9",
        authorName = "dave",
        body = "<p>值得一读</p>",
        canDelete = true,
        canFlag = false,
    )

    /** A Discourse state whose reply [postId] carries [boosts] and can still be boosted. */
    private fun state(
        boosts: List<ThreadBoostV2> = emptyList(),
        canBoost: Boolean = true,
        supportsBoost: Boolean = true,
    ): ThreadStateV2 {
        val base = previewThreadState(
            PreviewDiscourseCapabilities.copy(supportsBoost = supportsBoost),
        )
        // Every reply gets the same per-floor gate: the helper must not decide which floor a
        // test may boost, or a draft test would silently pass by never opening a sheet.
        val posts = base.posts.map { post ->
            if (post.kind == PostKindV2.Reply) {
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

    private fun reduce(state: ThreadStateV2, event: ThreadEventV2): ThreadReductionV2 =
        ThreadReducerV2.reduce(state, event)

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
        val opened = reduce(state(), ThreadEventV2.OpenBoostComposer(postId)).state
        assertEquals(postId, opened.boostComposer.postId)
        assertEquals("", opened.boostComposer.text)

        val typed = reduce(opened, ThreadEventV2.BoostTextChanged("推荐")).state
        assertEquals("推荐", typed.boostComposer.text)
        assertTrue(typed.boostComposer.canSubmit)

        // Reopening for another floor drops the draft instead of sending post A's text to B.
        val other = reduce(typed, ThreadEventV2.OpenBoostComposer("r3")).state
        assertEquals("r3", other.boostComposer.postId)
        assertEquals("", other.boostComposer.text)
    }

    @Test
    fun aBlankDraftCannotBeSubmitted() {
        val opened = reduce(state(), ThreadEventV2.OpenBoostComposer(postId)).state
        val reduction = reduce(opened.copy(boostComposer = opened.boostComposer.copy(text = "  ")), ThreadEventV2.SubmitBoost)
        assertTrue(reduction.effects.isEmpty())
        assertFalse(reduction.state.boostComposer.sending)
    }

    @Test
    fun submittingSendsTheTrimmedTextAndWritesNothingLocally() {
        val typed = reduce(
            reduce(state(), ThreadEventV2.OpenBoostComposer(postId)).state,
            ThreadEventV2.BoostTextChanged("  值得一读  "),
        ).state
        val reduction = reduce(typed, ThreadEventV2.SubmitBoost)

        val effect = reduction.effects.single() as ThreadEffectV2.CreateBoost
        assertEquals(postId, effect.postId)
        assertEquals("值得一读", effect.raw)
        assertTrue(reduction.state.boostComposer.sending)
        // The row list is untouched: the server has not answered yet.
        assertEquals(emptyList(), reduction.state.post(postId)?.boosts)
    }

    @Test
    fun aConfirmedBoostIsAppendedAndClosesTheEntryPoint() {
        val typed = reduce(
            reduce(state(), ThreadEventV2.OpenBoostComposer(postId)).state,
            ThreadEventV2.BoostTextChanged("值得一读"),
        ).state
        val reduction = reduce(typed, ThreadEventV2.BoostSettled(postId, boost))

        val post = reduction.state.post(postId)!!
        assertEquals(listOf("7"), post.boosts.map { it.id })
        assertFalse(post.canBoost, "the plugin allows one boost per post per user")
        assertFalse(reduction.state.boostComposer.open)
        assertFalse(reduction.state.canAddBoost(post))
    }

    @Test
    fun theBareOkAcknowledgementShowsNoRowAndSaysToRefresh() {
        val typed = reduce(
            reduce(state(), ThreadEventV2.OpenBoostComposer(postId)).state,
            ThreadEventV2.BoostTextChanged("值得一读"),
        ).state
        val reduction = reduce(typed, ThreadEventV2.BoostSettled(postId, boost = null))

        assertEquals(emptyList(), reduction.state.post(postId)?.boosts)
        assertFalse(reduction.state.boostComposer.open)
        val notify = reduction.effects.filterIsInstance<ThreadEffectV2.Notify>().single()
        assertEquals("已发布，刷新后可见", notify.message)
    }

    @Test
    fun aFailureKeepsTheDraftAndShowsTheServerMessageInTheSheet() {
        val typed = reduce(
            reduce(state(), ThreadEventV2.OpenBoostComposer(postId)).state,
            ThreadEventV2.BoostTextChanged("值得一读"),
        ).state
        val sending = reduce(typed, ThreadEventV2.SubmitBoost).state
        val failed = reduce(sending, ThreadEventV2.BoostFailed("该站点未启用 discourse-boosts 插件"))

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
            ThreadEventV2.ConfirmDeleteBoost(BoostRefV2(postId, undeletable.id)),
        )
        assertTrue(guarded.effects.none { it is ThreadEffectV2.DeleteBoost })
        assertEquals("不能删除这条 Boost", (guarded.effects.single() as ThreadEffectV2.Notify).message)

        val deletable = state(boosts = listOf(boost))
        val requested = reduce(deletable, ThreadEventV2.ConfirmDeleteBoost(BoostRefV2(postId, boost.id)))
        assertTrue(boost.id in requested.state.boostDeleting)
        assertEquals(
            ThreadEffectV2.DeleteBoost(postId, boost.id),
            requested.effects.filterIsInstance<ThreadEffectV2.DeleteBoost>().single(),
        )

        val deleted = reduce(requested.state, ThreadEventV2.BoostDeleted(BoostRefV2(postId, boost.id)))
        assertEquals(emptyList(), deleted.state.post(postId)?.boosts)
        assertFalse(boost.id in deleted.state.boostDeleting)
    }

    @Test
    fun flaggingUsesTheServersReasonsAndMarksTheRowFromTheReread() {
        val open = reduce(state(boosts = listOf(boost)), ThreadEventV2.OpenBoostFlag(BoostRefV2(postId, boost.id)))
        assertEquals(ThreadEffectV2.LoadBoostFlagReasons, open.effects.single())

        val loaded = reduce(
            open.state,
            ThreadEventV2.BoostFlagReasonsLoaded(
                listOf(ReportReasonV2(3, "垃圾内容"), ReportReasonV2(4, "需要说明", requiresMessage = true)),
            ),
        ).state
        assertEquals(listOf(3, 4), loaded.boostFlagReasons.map { it.id })

        val submitting = reduce(
            loaded,
            ThreadEventV2.SubmitBoostFlag(BoostRefV2(postId, boost.id), flagTypeId = 3, message = "  "),
        )
        val effect = submitting.effects.filterIsInstance<ThreadEffectV2.FlagBoost>().single()
        assertEquals(3, effect.flagTypeId)
        assertNull(effect.message, "a blank message is not sent at all")
        assertTrue(submitting.state.boostFlagSending)

        val flaggedRow = boost.copy(canFlag = false, userFlagStatus = 3)
        val settled = reduce(
            submitting.state,
            ThreadEventV2.BoostFlagSettled(BoostRefV2(postId, boost.id), flaggedRow, flagTypeId = 3),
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
        val open = reduce(state(boosts = listOf(boost)), ThreadEventV2.OpenBoostFlag(BoostRefV2(postId, boost.id)))
        val failed = reduce(
            open.state,
            ThreadEventV2.BoostFlagFailed(BoostRefV2(postId, boost.id), "您不能举报自己的 Boost。"),
        )
        assertEquals("您不能举报自己的 Boost。", failed.state.boostFlagError)
        assertFalse(failed.state.boostFlagSending)
        assertEquals(BoostRefV2(postId, boost.id), failed.state.boostFlagTarget)
    }

    @Test
    fun aLateReasonListDoesNotRepopulateAClosedSheet() {
        val open = reduce(state(boosts = listOf(boost)), ThreadEventV2.OpenBoostFlag(BoostRefV2(postId, boost.id)))
        val closed = reduce(open.state, ThreadEventV2.DismissBoostFlag).state
        val late = reduce(closed, ThreadEventV2.BoostFlagReasonsLoaded(listOf(ReportReasonV2(3, "垃圾内容"))))
        assertEquals(emptyList(), late.state.boostFlagReasons)
        assertFalse(late.state.boostFlagReasonsLoading)
    }

    @Test
    fun aSourceWithoutTheConnectorRejectsTheComposerOutright() {
        val noCapability = state(supportsBoost = false)
        val reduction = reduce(noCapability, ThreadEventV2.OpenBoostComposer(postId))
        assertFalse(reduction.state.boostComposer.open)
        assertTrue(reduction.effects.isEmpty())
    }
}
