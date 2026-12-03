package ai.saniou.thread.v2.invites

/**
 * The narrow port the invite sheet needs.
 *
 * Invites are an authenticated, per-source feature: [available] answers whether
 * the current source both advertises `supportsInvites` and has a signed-in
 * account, so the Settings entry can stay hidden instead of failing later.
 * Every real operation returns [Result] and surfaces the connector error text.
 */
interface InvitesDependenciesV2 {
    /** True only when the source has an invite connector and a current account. */
    fun available(sourceId: String): Boolean

    /** Pending invites of the signed-in user. */
    suspend fun list(sourceId: String): Result<List<InviteV2>>

    /**
     * Creates an invite. A blank [email] creates a reusable link; [expiresDays]
     * is converted to an absolute `expires_at` by the adapter, `null` means the
     * source applies its own default/never.
     */
    suspend fun create(
        sourceId: String,
        email: String?,
        maxRedemptions: Int?,
        expiresDays: Int?,
    ): Result<InviteV2>

    suspend fun revoke(sourceId: String, inviteId: String): Result<Unit>

    fun copy(text: String) = Unit

    /** Honest no-op port: nothing is available and every read fails loudly. */
    object Unavailable : InvitesDependenciesV2 {
        override fun available(sourceId: String): Boolean = false

        override suspend fun list(sourceId: String): Result<List<InviteV2>> =
            Result.failure(InvitesUnsupportedExceptionV2())

        override suspend fun create(
            sourceId: String,
            email: String?,
            maxRedemptions: Int?,
            expiresDays: Int?,
        ): Result<InviteV2> = Result.failure(InvitesUnsupportedExceptionV2())

        override suspend fun revoke(sourceId: String, inviteId: String): Result<Unit> =
            Result.failure(InvitesUnsupportedExceptionV2())
    }
}

/** The current source does not expose the invite system (or is signed out). */
class InvitesUnsupportedExceptionV2(
    message: String = "该来源未接入邀请链接",
) : IllegalStateException(message)
