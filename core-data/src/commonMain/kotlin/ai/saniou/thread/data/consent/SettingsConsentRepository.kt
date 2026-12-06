package ai.saniou.thread.data.consent

import ai.saniou.thread.domain.model.consent.ConsentState
import ai.saniou.thread.domain.model.consent.ThirdPartyService
import ai.saniou.thread.domain.model.consent.ThreadThirdPartyServices
import ai.saniou.thread.domain.repository.ConsentRepository
import ai.saniou.thread.domain.repository.SettingsRepository
import ai.saniou.thread.domain.repository.getValue
import ai.saniou.thread.domain.repository.observeValue
import ai.saniou.thread.domain.repository.saveValue
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine

/**
 * Persisted consent decisions.
 *
 * The two sets are stored as two keys rather than one serialized object: the transport asks
 * on every request that could leave for a third party, and a missing key must read as "never
 * asked" without a decode step that could fail and silently grant or deny permission.
 */
class SettingsConsentRepository(
    private val settingsRepository: SettingsRepository,
) : ConsentRepository {

    override fun observe(): Flow<ConsentState> = combine(
        settingsRepository.observeValue<List<String>>(KEY_ASKED),
        settingsRepository.observeValue<List<String>>(KEY_CONSENTED),
    ) { asked, consented ->
        ConsentState(
            asked = asked.orEmpty().toSet(),
            consented = consented.orEmpty().toSet(),
        )
    }

    override suspend fun current(): ConsentState = ConsentState(
        asked = readList(KEY_ASKED),
        consented = readList(KEY_CONSENTED),
    )

    override suspend fun answer(services: Collection<ThirdPartyService>, consented: Boolean) {
        if (services.isEmpty()) return
        val before = current()
        val after = before.answered(services, consented)
        // Only write what actually changed: two writes on every page open would churn the
        // settings flow (and every observer) for nothing.
        if (after.asked != before.asked) {
            settingsRepository.saveValue(KEY_ASKED, after.asked.toList().sorted())
        }
        if (after.consented != before.consented) {
            settingsRepository.saveValue(KEY_CONSENTED, after.consented.toList().sorted())
        }
    }

    override suspend fun allows(serviceId: String): Boolean {
        val service = ThreadThirdPartyServices.firstOrNull { it.id == serviceId } ?: return false
        return current().allows(service)
    }

    private suspend fun readList(key: String): Set<String> =
        runCatching { settingsRepository.getValue<List<String>>(key) }
            .getOrNull()
            .orEmpty()
            .toSet()

    companion object {
        const val KEY_ASKED: String = "consent_asked_services"
        const val KEY_CONSENTED: String = "consent_consented_services"
    }
}
