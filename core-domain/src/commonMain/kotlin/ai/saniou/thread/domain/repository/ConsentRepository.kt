package ai.saniou.thread.domain.repository

import ai.saniou.thread.domain.model.consent.ConsentState
import ai.saniou.thread.domain.model.consent.ThirdPartyService
import kotlinx.coroutines.flow.Flow

/**
 * The user's third-party consent decisions.
 *
 * Two independent consumers exist, which is why this is a repository and not a settings key
 * read inline: the Settings page edits it, and the transport layer asks it before a request
 * leaves for a host the user has not agreed to. A transport that reads the settings store
 * directly could not be tested without a database, and a page that wrote the store directly
 * could not notify the transport that the answer changed.
 */
interface ConsentRepository {
    fun observe(): Flow<ConsentState>

    suspend fun current(): ConsentState

    /** Records an answer for [services] only; every other id keeps its previous answer. */
    suspend fun answer(services: Collection<ThirdPartyService>, consented: Boolean)

    /** `true` when [serviceId] may be used right now. */
    suspend fun allows(serviceId: String): Boolean
}
