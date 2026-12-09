package ai.saniou.thread.feature.wiring

import ai.saniou.thread.network.doh.DohAnswer
import ai.saniou.thread.network.doh.DohProvider
import ai.saniou.thread.network.doh.DohRecordType
import ai.saniou.thread.network.doh.DohResolver

/**
 * Records which [DohProvider] the adapter resolved through, answers from a fixed
 * [Result], and keeps the queries so "no cache reuse" is observable.
 *
 * Shared by the network adapter tests: it is the seam that lets them assert the endpoint
 * the production adapter chose without any HTTP.
 */
internal class RecordingResolverFactory(
    private val answers: Result<List<DohAnswer>>,
) {
    val providers: MutableList<DohProvider> = mutableListOf()
    val queries: MutableList<Pair<String, DohRecordType>> = mutableListOf()

    fun create(provider: DohProvider): DohResolver {
        providers += provider
        return object : DohResolver {
            override suspend fun resolve(
                hostname: String,
                type: DohRecordType,
            ): Result<List<DohAnswer>> {
                queries += hostname to type
                return answers
            }
        }
    }
}
