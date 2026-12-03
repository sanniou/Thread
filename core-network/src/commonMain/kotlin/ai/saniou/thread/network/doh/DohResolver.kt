package ai.saniou.thread.network.doh

/**
 * Resolves [hostname] to the records of [type] returned by a DoH provider.
 *
 * Contract:
 * - Never fabricates answers: a non-zero DNS status or a transport failure is a [Result.failure].
 * - NXDOMAIN is a definitive failure and does not trigger provider fallback.
 * - Other provider failures (HTTP error, malformed body, transport) fall through to the next provider.
 * - The returned list is the provider's real `Answer` array, normalized by the implementation;
 *   it may include CNAME records, so filter with [DohAnswer.recordType] or [addressData] when only
 *   address literals are wanted.
 */
interface DohResolver {
    suspend fun resolve(
        hostname: String,
        type: DohRecordType = DohRecordType.A,
    ): Result<List<DohAnswer>>
}
