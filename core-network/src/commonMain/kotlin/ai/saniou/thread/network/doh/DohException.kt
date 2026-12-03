package ai.saniou.thread.network.doh

/** Failures produced by [DohResolver.resolve]; transport failures are never turned into answers. */
sealed class DohException(message: String, cause: Throwable? = null) : Exception(message, cause) {

    /** The caller passed something that is not a DNS hostname (scheme, path, space, non-ASCII, ...). */
    class InvalidHostname(val hostname: String) :
        DohException("Invalid DNS hostname: \"$hostname\"")

    /** Provider answered `Status: 3` (NXDOMAIN). This is a definitive answer, not a fallback trigger. */
    class NxDomain(val hostname: String, val provider: String) :
        DohException("NXDOMAIN for $hostname (provider: $provider)")

    /** Provider answered with a non-2xx HTTP status. */
    class HttpError(val provider: String, val statusCode: Int) :
        DohException("DoH provider $provider returned HTTP $statusCode")

    /** Network, TLS or timeout failure while talking to the provider. */
    class TransportError(val provider: String, cause: Throwable) :
        DohException("DoH provider $provider failed: ${cause.message ?: cause}", cause)

    /** Provider answered 2xx but with a non-zero DNS status other than NXDOMAIN. */
    class ServerError(val provider: String, val status: Int, val detail: String? = null) :
        DohException(
            "DoH provider $provider returned DNS status $status" +
                (detail?.takeIf { it.isNotBlank() }?.let { ": $it" } ?: ""),
        )

    /** Provider answered 2xx but the body was not a usable RFC 8484 JSON document. */
    class MalformedResponse(val provider: String, val detail: String, cause: Throwable? = null) :
        DohException("Malformed DoH response from $provider: $detail", cause)

    /** Every provider in the chain failed; [failures] holds one cause per attempt, in order. */
    class AllProvidersFailed(
        val hostname: String,
        val type: DohRecordType,
        val failures: List<Throwable>,
    ) : DohException(
        "All DoH providers failed for $hostname ($type): " +
            failures.joinToString("; ") { it.message ?: it.toString() },
    )
}
