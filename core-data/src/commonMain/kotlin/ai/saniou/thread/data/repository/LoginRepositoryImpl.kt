package ai.saniou.thread.data.repository

import ai.saniou.thread.domain.model.forum.Account
import ai.saniou.thread.domain.repository.AccountRepository
import ai.saniou.thread.domain.repository.LoginRepository
import ai.saniou.thread.domain.repository.IdentityRepository
import ai.saniou.thread.domain.source.CredentialCheck
import ai.saniou.thread.domain.source.CredentialRejectedException
import kotlin.time.Clock
import ai.saniou.thread.domain.source.ConnectorRegistry

class LoginRepositoryImpl(
    private val registry: ConnectorRegistry,
    private val accountRepository: AccountRepository,
    private val identityRepository: IdentityRepository? = null,
) : LoginRepository {
    override suspend fun login(sourceId: String, inputs: Map<String, String>): Account {
        val connector = registry.login(sourceId)
            ?: throw UnsupportedOperationException("Source '$sourceId' does not support login")
        return connector.login(inputs).also { account ->
            require(account.sourceId == sourceId) { "Login connector returned a mismatched source id" }
            accountRepository.addAccount(account)
            identityRepository?.markAuthenticated(sourceId, Clock.System.now().toEpochMilliseconds())
        }
    }

    /**
     * Asks the source's login connector to confirm the credential still resolves to somebody.
     *
     * Only an explicit [CredentialCheck.Rejected] from the server marks the source expired;
     * a thrown network/parse error is reported as a failure and leaves the identity alone.
     * A connector without a probe returns [CredentialCheck.Unsupported], which is a failure
     * with a named reason rather than a fake success.
     */
    override suspend fun verify(account: Account): Result<Unit> {
        val connector = registry.login(account.sourceId) ?: return Result.failure(
            UnsupportedOperationException(
                "Source '${account.sourceId}' does not support login",
            ),
        )
        val check = runCatching { connector.verify(account) }.getOrElse { error ->
            return Result.failure(error)
        }
        return when (check) {
            CredentialCheck.Valid -> {
                identityRepository?.markAuthenticated(
                    account.sourceId,
                    Clock.System.now().toEpochMilliseconds(),
                )
                Result.success(Unit)
            }

            is CredentialCheck.Rejected -> {
                identityRepository?.markExpired(
                    account.sourceId,
                    check.message,
                    Clock.System.now().toEpochMilliseconds(),
                )
                Result.failure(CredentialRejectedException(account.sourceId, check.message))
            }

            CredentialCheck.Unsupported -> Result.failure(
                UnsupportedOperationException(
                    "Source '${account.sourceId}' cannot verify a stored credential",
                ),
            )
        }
    }

    override fun supportsRevoke(sourceId: String): Boolean =
        registry.login(sourceId)?.supportsRevoke == true

    /**
     * Delegates to the connector's own revoke route. An unsupported source fails with
     * [UnsupportedOperationException], which the caller must surface as "该来源不支持", never as
     * a successful revocation.
     */
    override suspend fun revoke(account: Account): Result<Unit> {
        val connector = registry.login(account.sourceId) ?: return Result.failure(
            UnsupportedOperationException(
                "Source '${account.sourceId}' does not support login",
            ),
        )
        return runCatching { connector.revoke(account) }.getOrElse { error ->
            return Result.failure(error)
        }
    }
}
