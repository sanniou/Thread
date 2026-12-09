package ai.saniou.thread.feature.invites

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class InvitesReducerTest {

    private fun readyState(): InvitesState = InvitesReducer.reduce(
        InvitesState(sourceId = "discourse", sourceName = "Linux.do"),
        InvitesEvent.Loaded(testPendingInvites()),
    ).state

    @Test
    fun loadSuccessAndFailureKeepAnHonestPhase() {
        val load = InvitesReducer.reduce(
            InvitesState(sourceId = "discourse"),
            InvitesEvent.Load,
        )
        assertEquals(InvitesPhase.Loading, load.state.phase)
        assertEquals(listOf(InvitesEffect.Load("discourse")), load.effects)

        val failed = InvitesReducer.reduce(load.state, InvitesEvent.LoadFailed("未登录"))
        assertEquals(InvitesPhase.Error, failed.state.phase)
        assertEquals("未登录", failed.state.error)

        val retried = InvitesReducer.reduce(failed.state, InvitesEvent.Retry)
        assertEquals(InvitesPhase.Loading, retried.state.phase)
        assertEquals(listOf(InvitesEffect.Load("discourse")), retried.effects)
    }

    @Test
    fun invalidDraftNeverReachesTheConnector() {
        val base = readyState()

        val badEmail = InvitesReducer.reduce(
            base.copy(draft = InviteDraft(email = "not-an-email")),
            InvitesEvent.Create,
        )
        assertTrue(badEmail.effects.isEmpty())
        assertEquals("请输入有效的邮箱地址，或留空创建公开链接", badEmail.state.createError)

        val badMax = InvitesReducer.reduce(
            base.copy(draft = InviteDraft(maxRedemptions = "0")),
            InvitesEvent.Create,
        )
        assertTrue(badMax.effects.isEmpty())
        assertTrue(badMax.state.createError.orEmpty().contains("最大使用次数"))

        val badDays = InvitesReducer.reduce(
            base.copy(draft = InviteDraft(expiresDays = "0")),
            InvitesEvent.Create,
        )
        assertTrue(badDays.effects.isEmpty())
        assertTrue(badDays.state.createError.orEmpty().contains("有效期"))
    }

    @Test
    fun createSendsParsedValuesAndResetsTheDraft() {
        val draft = InvitesState(
            sourceId = "discourse",
            draft = InviteDraft(
                email = " friend@example.com ",
                maxRedemptions = "5",
                expiresDays = "14",
            ),
        )

        val created = InvitesReducer.reduce(draft, InvitesEvent.Create)
        assertEquals(
            listOf(
                InvitesEffect.Create(
                    sourceId = "discourse",
                    email = "friend@example.com",
                    maxRedemptions = 5,
                    expiresDays = 14,
                ),
            ),
            created.effects,
        )
        assertTrue(created.state.creating)

        val done = InvitesReducer.reduce(
            created.state,
            InvitesEvent.Created(testInviteLink(id = "invite-new")),
        )
        assertEquals("invite-new", done.state.invites.first().id)
        assertEquals(InviteDraft(), done.state.draft)
        assertTrue(!done.state.creating)
        assertEquals("邀请链接已创建", done.state.bannerMessage)
    }

    @Test
    fun blankOptionalFieldsSendNulls() {
        val state = InvitesState(
            sourceId = "discourse",
            draft = InviteDraft(email = " ", maxRedemptions = "", expiresDays = ""),
        )

        val reduction = InvitesReducer.reduce(state, InvitesEvent.Create)

        assertEquals(
            listOf(InvitesEffect.Create("discourse", null, null, null)),
            reduction.effects,
        )
    }

    @Test
    fun createdInviteKeepsAVisibleListFailure() {
        val failed = InvitesReducer.reduce(
            InvitesState(sourceId = "discourse"),
            InvitesEvent.LoadFailed("需要登录"),
        ).state

        val created = InvitesReducer.reduce(
            failed,
            InvitesEvent.Created(testInviteLink(id = "invite-new")),
        )

        assertEquals(InvitesPhase.Error, created.state.phase)
        assertEquals("需要登录", created.state.error)
        assertEquals("invite-new", created.state.invites.single().id)
        assertEquals("邀请链接已创建", created.state.bannerMessage)
    }

    @Test
    fun createFailureSurfacesTheConnectorMessageAndClearsPending() {
        val pending = InvitesReducer.reduce(readyState(), InvitesEvent.Create).state

        val failed = InvitesReducer.reduce(
            pending,
            InvitesEvent.CreateFailed("权限不足"),
        )

        assertTrue(!failed.state.creating)
        assertEquals("权限不足", failed.state.createError)
    }

    @Test
    fun copyKeepsOnlyARealUrl() {
        val copied = InvitesReducer.reduce(
            readyState(),
            InvitesEvent.CopyUrl("https://forum.example.com/invites/abc"),
        )
        assertEquals(
            listOf(InvitesEffect.Copy("https://forum.example.com/invites/abc")),
            copied.effects,
        )
        assertEquals("已复制邀请链接", copied.state.bannerMessage)

        val missing = InvitesReducer.reduce(readyState(), InvitesEvent.CopyUrl(null))
        assertTrue(missing.effects.isEmpty())
        assertEquals("该邀请没有可复制的链接", missing.state.actionError)
    }

    @Test
    fun revokeNeedsAnExplicitConfirmationAndRemovesTheRow() {
        val requested = InvitesReducer.reduce(
            readyState(),
            InvitesEvent.RequestRevoke("invite-1"),
        )
        assertEquals("invite-1", requested.state.pendingRevokeId)
        assertTrue(requested.effects.isEmpty())

        val cancelled = InvitesReducer.reduce(
            requested.state,
            InvitesEvent.CancelRevoke,
        )
        assertNull(cancelled.state.pendingRevokeId)

        val confirmed = InvitesReducer.reduce(
            requested.state,
            InvitesEvent.ConfirmRevoke("invite-1"),
        )
        assertEquals(
            listOf(InvitesEffect.Revoke("discourse", "invite-1")),
            confirmed.effects,
        )
        assertEquals("invite-1", confirmed.state.revokingId)

        val revoked = InvitesReducer.reduce(
            confirmed.state,
            InvitesEvent.Revoked("invite-1"),
        )
        assertEquals(listOf("invite-2"), revoked.state.invites.map { it.id })
        assertNull(revoked.state.revokingId)
        assertEquals("邀请已撤销", revoked.state.bannerMessage)
    }

    @Test
    fun revokeFailureKeepsTheRowAndReportsHonestly() {
        val confirmed = InvitesReducer.reduce(
            readyState(),
            InvitesEvent.ConfirmRevoke("invite-1"),
        ).state

        val failed = InvitesReducer.reduce(
            confirmed,
            InvitesEvent.RevokeFailed("服务器拒绝"),
        )

        assertEquals(2, failed.state.invites.size)
        assertNull(failed.state.revokingId)
        assertEquals("服务器拒绝", failed.state.actionError)
    }
}
