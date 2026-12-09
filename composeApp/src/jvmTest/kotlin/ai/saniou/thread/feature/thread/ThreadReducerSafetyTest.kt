package ai.saniou.thread.feature.thread

import ai.saniou.thread.feature.preview.previewThreadState
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * 指派 (`discourse-assign`) and 约定 (`discourse-policy`) reducer state.
 *
 * Both features are gated by the payload, not by a settings guess: a topic must carry
 * `can_assign` before a menu entry can fire, and a floor must carry `policy_can_accept`/
 * `policy_can_revoke` before its row renders a button. These cases pin that gate and the exact
 * rollback a failed request leaves behind.
 */
class ThreadReducerSafetyTest {

    private fun state(
        canAssign: Boolean = true,
        assignedTo: String? = null,
    ): ThreadState {
        val preview = previewThreadState()
        return preview.copy(
            header = preview.header!!.copy(
                assignment = ThreadAssignment(canAssign = canAssign, assignedTo = assignedTo),
            ),
        )
    }

    private fun stateWithPolicy(postId: String, policy: ThreadPolicy): ThreadState {
        val preview = previewThreadState()
        return preview.copy(
            posts = preview.posts.map { post ->
                if (post.id == postId) post.copy(policy = policy) else post
            },
        )
    }

    @Test
    fun claimingATopicIsOnlyOfferedWhenTheServerAllowsIt() {
        val allowed = ThreadReducer.reduce(state(), ThreadEvent.ClaimTopic)
        assertIs<ThreadEffect.ClaimTopic>(allowed.effects.single())

        val forbidden = ThreadReducer.reduce(state(canAssign = false), ThreadEvent.ClaimTopic)
        assertTrue(
            forbidden.effects.isEmpty(),
            "a reader the site does not allow must not send an assign request",
        )
    }

    @Test
    fun anAlreadyAssignedTopicReleasesInsteadOfClaiming() {
        val claimed = ThreadReducer.reduce(state(assignedTo = "bob"), ThreadEvent.ClaimTopic)
        assertTrue(claimed.effects.isEmpty(), "a taken topic cannot be claimed again")

        val released = ThreadReducer.reduce(state(assignedTo = "bob"), ThreadEvent.ReleaseTopic)
        assertIs<ThreadEffect.ReleaseTopic>(released.effects.single())

        val nothingToRelease = ThreadReducer.reduce(state(), ThreadEvent.ReleaseTopic)
        assertTrue(nothingToRelease.effects.isEmpty())
    }

    @Test
    fun aSettledClaimPrintsTheNewAssigneeAndNotifies() {
        val settled = ThreadReducer.reduce(
            state(),
            ThreadEvent.AssignmentSettled(assignedTo = "我"),
        )

        assertEquals("我", settled.state.header?.assignment?.assignedTo)
        assertTrue(settled.state.header?.assignment?.isAssigned == true)
        assertTrue(settled.effects.any { it is ThreadEffect.Notify })
    }

    @Test
    fun aSettledReleaseClearsTheAssignee() {
        val settled = ThreadReducer.reduce(
            state(assignedTo = "bob"),
            ThreadEvent.AssignmentSettled(assignedTo = null),
        )

        assertNull(settled.state.header?.assignment?.assignedTo)
        assertFalse(settled.state.header?.assignment?.isAssigned == true)
    }

    @Test
    fun aFailedAssignmentExplainsItselfInsteadOfVanishing() {
        val failed = ThreadReducer.reduce(
            state(),
            ThreadEvent.AssignmentFailed("该站点未启用指派插件（discourse-assign）"),
        )

        assertEquals("该站点未启用指派插件（discourse-assign）", failed.state.bannerMessage)
    }

    @Test
    fun acceptingAPolicySendsTheDirectionTheStateImplied() {
        val postId = previewThreadState().posts[1].id
        val state = stateWithPolicy(postId, ThreadPolicy(canAccept = true))

        val accepted = ThreadReducer.reduce(state, ThreadEvent.TogglePolicy(postId))
        val effect = assertIs<ThreadEffect.SetPolicy>(accepted.effects.single())
        assertTrue(effect.accepted, "an unaccepted policy with canAccept is accepted")
        assertTrue(accepted.state.post(effect.postId)?.policy?.accepted == true)
    }

    @Test
    fun revokingUsesTheServersOwnPermission() {
        val postId = previewThreadState().posts[1].id
        val state = stateWithPolicy(
            postId,
            ThreadPolicy(canRevoke = true, accepted = true),
        )

        val revoked = ThreadReducer.reduce(state, ThreadEvent.TogglePolicy(postId))
        val effect = assertIs<ThreadEffect.SetPolicy>(revoked.effects.single())
        assertFalse(effect.accepted)
    }

    @Test
    fun aPolicyTheServerForbidsIsNotToggled() {
        val postId = previewThreadState().posts[1].id
        val state = stateWithPolicy(postId, ThreadPolicy(accepted = false))

        val ignored = ThreadReducer.reduce(state, ThreadEvent.TogglePolicy(postId))

        assertTrue(ignored.effects.isEmpty(), "no request for a permission the payload denied")
        assertNull(ignored.state.post(postId)?.policy?.accepted?.takeIf { it })
    }

    @Test
    fun aFailedPolicyRequestRollsTheRowBack() {
        val postId = previewThreadState().posts[1].id
        val state = stateWithPolicy(postId, ThreadPolicy(canAccept = true))
        val optimistic = ThreadReducer.reduce(state, ThreadEvent.TogglePolicy(postId)).state

        val failed = ThreadReducer.reduce(
            optimistic,
            ThreadEvent.PolicyFailed(postId, "你不在该约定的分组里"),
        )

        assertEquals(false, failed.state.post(postId)?.policy?.accepted)
        assertTrue(failed.effects.any { it is ThreadEffect.Notify })
    }

    @Test
    fun aSettledPolicyFlipsTheAvailableAction() {
        val postId = previewThreadState().posts[1].id
        val state = stateWithPolicy(postId, ThreadPolicy(canAccept = true, accepted = true))

        val settled = ThreadReducer.reduce(state, ThreadEvent.PolicySettled(postId, accepted = true))
        val policy = settled.state.post(postId)?.policy

        assertEquals(true, policy?.accepted)
        assertEquals(true, policy?.canRevoke)
        assertEquals(false, policy?.canAccept)
    }
}
