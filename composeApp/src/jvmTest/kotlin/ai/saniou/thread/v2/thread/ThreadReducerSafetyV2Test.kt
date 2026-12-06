package ai.saniou.thread.v2.thread

import ai.saniou.thread.v2.preview.previewThreadState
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
class ThreadReducerSafetyV2Test {

    private fun state(
        canAssign: Boolean = true,
        assignedTo: String? = null,
    ): ThreadStateV2 {
        val preview = previewThreadState()
        return preview.copy(
            header = preview.header!!.copy(
                assignment = ThreadAssignmentV2(canAssign = canAssign, assignedTo = assignedTo),
            ),
        )
    }

    private fun stateWithPolicy(postId: String, policy: ThreadPolicyV2): ThreadStateV2 {
        val preview = previewThreadState()
        return preview.copy(
            posts = preview.posts.map { post ->
                if (post.id == postId) post.copy(policy = policy) else post
            },
        )
    }

    @Test
    fun claimingATopicIsOnlyOfferedWhenTheServerAllowsIt() {
        val allowed = ThreadReducerV2.reduce(state(), ThreadEventV2.ClaimTopic)
        assertIs<ThreadEffectV2.ClaimTopic>(allowed.effects.single())

        val forbidden = ThreadReducerV2.reduce(state(canAssign = false), ThreadEventV2.ClaimTopic)
        assertTrue(
            forbidden.effects.isEmpty(),
            "a reader the site does not allow must not send an assign request",
        )
    }

    @Test
    fun anAlreadyAssignedTopicReleasesInsteadOfClaiming() {
        val claimed = ThreadReducerV2.reduce(state(assignedTo = "bob"), ThreadEventV2.ClaimTopic)
        assertTrue(claimed.effects.isEmpty(), "a taken topic cannot be claimed again")

        val released = ThreadReducerV2.reduce(state(assignedTo = "bob"), ThreadEventV2.ReleaseTopic)
        assertIs<ThreadEffectV2.ReleaseTopic>(released.effects.single())

        val nothingToRelease = ThreadReducerV2.reduce(state(), ThreadEventV2.ReleaseTopic)
        assertTrue(nothingToRelease.effects.isEmpty())
    }

    @Test
    fun aSettledClaimPrintsTheNewAssigneeAndNotifies() {
        val settled = ThreadReducerV2.reduce(
            state(),
            ThreadEventV2.AssignmentSettled(assignedTo = "我"),
        )

        assertEquals("我", settled.state.header?.assignment?.assignedTo)
        assertTrue(settled.state.header?.assignment?.isAssigned == true)
        assertTrue(settled.effects.any { it is ThreadEffectV2.Notify })
    }

    @Test
    fun aSettledReleaseClearsTheAssignee() {
        val settled = ThreadReducerV2.reduce(
            state(assignedTo = "bob"),
            ThreadEventV2.AssignmentSettled(assignedTo = null),
        )

        assertNull(settled.state.header?.assignment?.assignedTo)
        assertFalse(settled.state.header?.assignment?.isAssigned == true)
    }

    @Test
    fun aFailedAssignmentExplainsItselfInsteadOfVanishing() {
        val failed = ThreadReducerV2.reduce(
            state(),
            ThreadEventV2.AssignmentFailed("该站点未启用指派插件（discourse-assign）"),
        )

        assertEquals("该站点未启用指派插件（discourse-assign）", failed.state.bannerMessage)
    }

    @Test
    fun acceptingAPolicySendsTheDirectionTheStateImplied() {
        val postId = previewThreadState().posts[1].id
        val state = stateWithPolicy(postId, ThreadPolicyV2(canAccept = true))

        val accepted = ThreadReducerV2.reduce(state, ThreadEventV2.TogglePolicy(postId))
        val effect = assertIs<ThreadEffectV2.SetPolicy>(accepted.effects.single())
        assertTrue(effect.accepted, "an unaccepted policy with canAccept is accepted")
        assertTrue(accepted.state.post(effect.postId)?.policy?.accepted == true)
    }

    @Test
    fun revokingUsesTheServersOwnPermission() {
        val postId = previewThreadState().posts[1].id
        val state = stateWithPolicy(
            postId,
            ThreadPolicyV2(canRevoke = true, accepted = true),
        )

        val revoked = ThreadReducerV2.reduce(state, ThreadEventV2.TogglePolicy(postId))
        val effect = assertIs<ThreadEffectV2.SetPolicy>(revoked.effects.single())
        assertFalse(effect.accepted)
    }

    @Test
    fun aPolicyTheServerForbidsIsNotToggled() {
        val postId = previewThreadState().posts[1].id
        val state = stateWithPolicy(postId, ThreadPolicyV2(accepted = false))

        val ignored = ThreadReducerV2.reduce(state, ThreadEventV2.TogglePolicy(postId))

        assertTrue(ignored.effects.isEmpty(), "no request for a permission the payload denied")
        assertNull(ignored.state.post(postId)?.policy?.accepted?.takeIf { it })
    }

    @Test
    fun aFailedPolicyRequestRollsTheRowBack() {
        val postId = previewThreadState().posts[1].id
        val state = stateWithPolicy(postId, ThreadPolicyV2(canAccept = true))
        val optimistic = ThreadReducerV2.reduce(state, ThreadEventV2.TogglePolicy(postId)).state

        val failed = ThreadReducerV2.reduce(
            optimistic,
            ThreadEventV2.PolicyFailed(postId, "你不在该约定的分组里"),
        )

        assertEquals(false, failed.state.post(postId)?.policy?.accepted)
        assertTrue(failed.effects.any { it is ThreadEffectV2.Notify })
    }

    @Test
    fun aSettledPolicyFlipsTheAvailableAction() {
        val postId = previewThreadState().posts[1].id
        val state = stateWithPolicy(postId, ThreadPolicyV2(canAccept = true, accepted = true))

        val settled = ThreadReducerV2.reduce(state, ThreadEventV2.PolicySettled(postId, accepted = true))
        val policy = settled.state.post(postId)?.policy

        assertEquals(true, policy?.accepted)
        assertEquals(true, policy?.canRevoke)
        assertEquals(false, policy?.canAccept)
    }
}
