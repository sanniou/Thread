package ai.saniou.thread.v2.invites

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class InvitesReducerV2Test {

    private fun readyState(): InvitesStateV2 = InvitesReducerV2.reduce(
        InvitesStateV2(sourceId = "discourse", sourceName = "Linux.do"),
        InvitesEventV2.Loaded(testPendingInvites()),
    ).state

    @Test
    fun loadSuccessAndFailureKeepAnHonestPhase() {
        val load = InvitesReducerV2.reduce(
            InvitesStateV2(sourceId = "discourse"),
            InvitesEventV2.Load,
        )
        assertEquals(InvitesPhaseV2.Loading, load.state.phase)
        assertEquals(listOf(InvitesEffectV2.Load("discourse")), load.effects)

        val failed = InvitesReducerV2.reduce(load.state, InvitesEventV2.LoadFailed("未登录"))
        assertEquals(InvitesPhaseV2.Error, failed.state.phase)
        assertEquals("未登录", failed.state.error)

        val retried = InvitesReducerV2.reduce(failed.state, InvitesEventV2.Retry)
        assertEquals(InvitesPhaseV2.Loading, retried.state.phase)
        assertEquals(listOf(InvitesEffectV2.Load("discourse")), retried.effects)
    }

    @Test
    fun invalidDraftNeverReachesTheConnector() {
        val base = readyState()

        val badEmail = InvitesReducerV2.reduce(
            base.copy(draft = InviteDraftV2(email = "not-an-email")),
            InvitesEventV2.Create,
        )
        assertTrue(badEmail.effects.isEmpty())
        assertEquals("请输入有效的邮箱地址，或留空创建公开链接", badEmail.state.createError)

        val badMax = InvitesReducerV2.reduce(
            base.copy(draft = InviteDraftV2(maxRedemptions = "0")),
            InvitesEventV2.Create,
        )
        assertTrue(badMax.effects.isEmpty())
        assertTrue(badMax.state.createError.orEmpty().contains("最大使用次数"))

        val badDays = InvitesReducerV2.reduce(
            base.copy(draft = InviteDraftV2(expiresDays = "0")),
            InvitesEventV2.Create,
        )
        assertTrue(badDays.effects.isEmpty())
        assertTrue(badDays.state.createError.orEmpty().contains("有效期"))
    }

    @Test
    fun createSendsParsedValuesAndResetsTheDraft() {
        val draft = InvitesStateV2(
            sourceId = "discourse",
            draft = InviteDraftV2(
                email = " friend@example.com ",
                maxRedemptions = "5",
                expiresDays = "14",
            ),
        )

        val created = InvitesReducerV2.reduce(draft, InvitesEventV2.Create)
        assertEquals(
            listOf(
                InvitesEffectV2.Create(
                    sourceId = "discourse",
                    email = "friend@example.com",
                    maxRedemptions = 5,
                    expiresDays = 14,
                ),
            ),
            created.effects,
        )
        assertTrue(created.state.creating)

        val done = InvitesReducerV2.reduce(
            created.state,
            InvitesEventV2.Created(testInviteLink(id = "invite-new")),
        )
        assertEquals("invite-new", done.state.invites.first().id)
        assertEquals(InviteDraftV2(), done.state.draft)
        assertTrue(!done.state.creating)
        assertEquals("邀请链接已创建", done.state.bannerMessage)
    }

    @Test
    fun blankOptionalFieldsSendNulls() {
        val state = InvitesStateV2(
            sourceId = "discourse",
            draft = InviteDraftV2(email = " ", maxRedemptions = "", expiresDays = ""),
        )

        val reduction = InvitesReducerV2.reduce(state, InvitesEventV2.Create)

        assertEquals(
            listOf(InvitesEffectV2.Create("discourse", null, null, null)),
            reduction.effects,
        )
    }

    @Test
    fun createdInviteKeepsAVisibleListFailure() {
        val failed = InvitesReducerV2.reduce(
            InvitesStateV2(sourceId = "discourse"),
            InvitesEventV2.LoadFailed("需要登录"),
        ).state

        val created = InvitesReducerV2.reduce(
            failed,
            InvitesEventV2.Created(testInviteLink(id = "invite-new")),
        )

        assertEquals(InvitesPhaseV2.Error, created.state.phase)
        assertEquals("需要登录", created.state.error)
        assertEquals("invite-new", created.state.invites.single().id)
        assertEquals("邀请链接已创建", created.state.bannerMessage)
    }

    @Test
    fun createFailureSurfacesTheConnectorMessageAndClearsPending() {
        val pending = InvitesReducerV2.reduce(readyState(), InvitesEventV2.Create).state

        val failed = InvitesReducerV2.reduce(
            pending,
            InvitesEventV2.CreateFailed("权限不足"),
        )

        assertTrue(!failed.state.creating)
        assertEquals("权限不足", failed.state.createError)
    }

    @Test
    fun copyKeepsOnlyARealUrl() {
        val copied = InvitesReducerV2.reduce(
            readyState(),
            InvitesEventV2.CopyUrl("https://forum.example.com/invites/abc"),
        )
        assertEquals(
            listOf(InvitesEffectV2.Copy("https://forum.example.com/invites/abc")),
            copied.effects,
        )
        assertEquals("已复制邀请链接", copied.state.bannerMessage)

        val missing = InvitesReducerV2.reduce(readyState(), InvitesEventV2.CopyUrl(null))
        assertTrue(missing.effects.isEmpty())
        assertEquals("该邀请没有可复制的链接", missing.state.actionError)
    }

    @Test
    fun revokeNeedsAnExplicitConfirmationAndRemovesTheRow() {
        val requested = InvitesReducerV2.reduce(
            readyState(),
            InvitesEventV2.RequestRevoke("invite-1"),
        )
        assertEquals("invite-1", requested.state.pendingRevokeId)
        assertTrue(requested.effects.isEmpty())

        val cancelled = InvitesReducerV2.reduce(
            requested.state,
            InvitesEventV2.CancelRevoke,
        )
        assertNull(cancelled.state.pendingRevokeId)

        val confirmed = InvitesReducerV2.reduce(
            requested.state,
            InvitesEventV2.ConfirmRevoke("invite-1"),
        )
        assertEquals(
            listOf(InvitesEffectV2.Revoke("discourse", "invite-1")),
            confirmed.effects,
        )
        assertEquals("invite-1", confirmed.state.revokingId)

        val revoked = InvitesReducerV2.reduce(
            confirmed.state,
            InvitesEventV2.Revoked("invite-1"),
        )
        assertEquals(listOf("invite-2"), revoked.state.invites.map { it.id })
        assertNull(revoked.state.revokingId)
        assertEquals("邀请已撤销", revoked.state.bannerMessage)
    }

    @Test
    fun revokeFailureKeepsTheRowAndReportsHonestly() {
        val confirmed = InvitesReducerV2.reduce(
            readyState(),
            InvitesEventV2.ConfirmRevoke("invite-1"),
        ).state

        val failed = InvitesReducerV2.reduce(
            confirmed,
            InvitesEventV2.RevokeFailed("服务器拒绝"),
        )

        assertEquals(2, failed.state.invites.size)
        assertNull(failed.state.revokingId)
        assertEquals("服务器拒绝", failed.state.actionError)
    }
}
