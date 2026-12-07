package ai.saniou.thread.v2.wiring

import ai.saniou.thread.domain.repository.AccountRepository
import ai.saniou.thread.domain.repository.SettingsRepository
import ai.saniou.thread.domain.repository.SourceRepository
import ai.saniou.thread.domain.repository.getValue
import ai.saniou.thread.domain.repository.saveValue
import ai.saniou.thread.v2.auth.AuthOnboardingDependenciesV2
import ai.saniou.thread.v2.auth.AuthOnboardingSourceV2
import ai.saniou.thread.v2.dialect.SourceIdentityTableV2
import kotlinx.coroutines.flow.first

/**
 * Production first-run port: the real source catalog plus one persisted boolean.
 *
 * The flag is a settings value instead of a DB row because it is a view decision, not account
 * data: resetting settings makes the app first-run again, which is what a reader expects from a
 * "restore defaults" action, and it never leaks into the account tables.
 *
 * Absence of the key means "never decided" — the same answer as `false`, so an existing install
 * that upgrades gets the screen exactly once. Nothing is written until the reader chooses, so
 * merely launching the app cannot mark onboarding as done.
 */
class DomainAuthOnboardingDependenciesV2(
    private val settingsRepository: SettingsRepository,
    private val sourceRepository: SourceRepository,
    /**
     * Existing accounts prove the install already decided.
     *
     * Without this an upgrade would greet a reader who has been signed in for months with a
     * first-run welcome screen — the flag only exists since this feature, so absence is not
     * evidence of a fresh install.
     */
    private val accountRepository: AccountRepository? = null,
) : AuthOnboardingDependenciesV2 {

    override fun sources(): List<AuthOnboardingSourceV2> =
        sourceRepository.getAvailableSources().map { source ->
            AuthOnboardingSourceV2(
                id = source.id,
                name = source.name,
                accent = SourceIdentityTableV2.accentFor(source.id),
                canLogin = source.capabilities.supportsLogin,
            )
        }

    override suspend fun isCompleted(): Boolean {
        if (settingsRepository.getValue<Boolean>(COMPLETED_KEY) == true) return true
        val accounts = accountRepository?.getCurrentAccounts()?.first() ?: return false
        return accounts.isNotEmpty()
    }

    override suspend fun markCompleted() {
        settingsRepository.saveValue(COMPLETED_KEY, true)
    }

    companion object {
        /** Stable key; changing it would replay the first-run screen for everyone. */
        const val COMPLETED_KEY: String = "v2.auth.onboarding.completed"
    }
}
