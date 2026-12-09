package ai.saniou.thread.feature.settings

import ai.saniou.thread.domain.model.consent.ConsentState
import ai.saniou.thread.domain.model.consent.ThirdPartyService

/**
 * The consent slice of [FakeSettingsDependencies], split into its own file so the shared
 * support file stays under the project's line budget.
 *
 * It mirrors `SettingsConsentRepository`'s semantics: `answer` records the ids in `asked`,
 * adds or removes them from `consented`, and a configured failure writes nothing at all.
 */
class SettingsConsentFake(initial: ConsentState = ConsentState()) {

    /** Stored consent state; a write mutates it the same way the repository does. */
    var storedConsent: ConsentState = initial

    /** Every answer the port accepted, in call order. */
    val answers: MutableList<Pair<List<String>, Boolean>> = mutableListOf()

    /** When set, a write fails and the state stays untouched. */
    var writeResult: Result<Unit>? = null

    /** When set, a read fails with this error. */
    var readFailure: Throwable? = null

    suspend fun read(): Result<ConsentState> {
        readFailure?.let { return Result.failure(it) }
        return Result.success(storedConsent)
    }

    suspend fun answer(services: List<ThirdPartyService>, consented: Boolean): Result<Unit> {
        answers += services.map { it.id } to consented
        val failure = writeResult
        if (failure != null) return failure
        storedConsent = storedConsent.answered(services, consented)
        return Result.success(Unit)
    }
}
