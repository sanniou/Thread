package ai.saniou.thread.feature.invites

internal fun testInviteLink(
    id: String = "invite-1",
    email: String? = null,
    url: String? = "https://forum.example.com/invites/abc123",
    redeemedCount: Int = 2,
    maxRedemptions: Int? = 10,
    createdLabel: String? = "3 天前",
    expiresLabel: String? = "27 天后过期",
): Invite = Invite(
    id = id,
    email = email,
    url = url,
    redeemedCount = redeemedCount,
    maxRedemptions = maxRedemptions,
    createdLabel = createdLabel,
    expiresLabel = expiresLabel,
)

internal fun testPendingInvites(): List<Invite> = listOf(
    testInviteLink(
        id = "invite-1",
        email = "friend@example.com",
        redeemedCount = 0,
        maxRedemptions = 1,
    ),
    testInviteLink(id = "invite-2"),
)

/** One recorded create call from the fake port. */
internal data class InviteCreateCall(
    val sourceId: String,
    val email: String?,
    val maxRedemptions: Int?,
    val expiresDays: Int?,
)

internal class FakeInvitesDependencies(
    var availableSourceIds: Set<String> = setOf("discourse"),
    var listResult: Result<List<Invite>> = Result.success(testPendingInvites()),
    var createResult: Result<Invite> = Result.success(
        testInviteLink(id = "invite-new", url = "https://forum.example.com/invites/new"),
    ),
    var revokeResult: Result<Unit> = Result.success(Unit),
) : InvitesDependencies {
    val listRequests = mutableListOf<String>()
    val createCalls = mutableListOf<InviteCreateCall>()
    val revokeCalls = mutableListOf<Pair<String, String>>()
    val copied = mutableListOf<String>()

    override fun available(sourceId: String): Boolean = sourceId in availableSourceIds

    override suspend fun list(sourceId: String): Result<List<Invite>> {
        listRequests += sourceId
        return listResult
    }

    override suspend fun create(
        sourceId: String,
        email: String?,
        maxRedemptions: Int?,
        expiresDays: Int?,
    ): Result<Invite> {
        createCalls += InviteCreateCall(sourceId, email, maxRedemptions, expiresDays)
        return createResult
    }

    override suspend fun revoke(sourceId: String, inviteId: String): Result<Unit> {
        revokeCalls += sourceId to inviteId
        return revokeResult
    }

    override fun copy(text: String) {
        copied += text
    }
}
