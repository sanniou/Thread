package ai.saniou.thread.domain.repository

import ai.saniou.thread.domain.model.forum.Account

interface LoginRepository {
    suspend fun login(sourceId: String, inputs: Map<String, String>): Account

    /**
     * Re-verifies a stored account's credential against its source.
     *
     * The default is a failure, not a success: a source whose connector has no "who am I"
     * probe cannot promise anything, and a silent `Result.success(Unit)` would let the UI
     * claim "已确认登录" without a single request leaving the device.
     */
    suspend fun verify(account: Account): Result<Unit> = Result.failure(
        UnsupportedOperationException(
            "Source '${account.sourceId}' cannot verify a stored credential",
        ),
    )

    /**
     * True when [sourceId]'s login connector can revoke a credential on the server.
     *
     * Default false, so a source that never implemented revoke keeps the affordance hidden
     * instead of offering a button whose only outcome is an error.
     */
    fun supportsRevoke(sourceId: String): Boolean = false

    /**
     * Invalidates [account]'s credential on the server that issued it.
     *
     * Default failure, for the same reason as [verify]: nothing may report a server-side
     * effect that no request performed.
     */
    suspend fun revoke(account: Account): Result<Unit> = Result.failure(
        UnsupportedOperationException(
            "Source '${account.sourceId}' cannot revoke a credential",
        ),
    )
}
