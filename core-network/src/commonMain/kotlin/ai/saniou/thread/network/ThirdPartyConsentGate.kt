package ai.saniou.thread.network

/**
 * Refuses a request before it leaves for a host the user has not agreed to reach.
 *
 * A consent page that only flips a setting is not a gate: the next background refresh, image
 * fetch or update probe still leaves the device. The engine asks this on every request, so a
 * declined service cannot be reached by any code path — including ones added later.
 *
 * [refusal] returns the user-facing reason when the host must not be contacted, or `null`
 * when the request may proceed. Implementations must be cheap and must never suspend: the
 * guard calls them inside the request pipeline.
 */
fun interface ThirdPartyConsentGate {
    fun refusal(host: String, sourceId: String?): String?

    companion object {
        /** Used by tests and by graphs that never surface a consent page: nothing is gated. */
        val AllowAll: ThirdPartyConsentGate = ThirdPartyConsentGate { _, _ -> null }
    }
}

/**
 * The request was blocked by [ThirdPartyConsentGate].
 *
 * A distinct type, not a generic IOException: the UI has to be able to say "this needs your
 * permission" instead of "network error", and a test has to be able to assert the refusal
 * without matching an English message.
 */
class ConsentRefusedException(
    val host: String,
    override val message: String,
) : Exception(message)
