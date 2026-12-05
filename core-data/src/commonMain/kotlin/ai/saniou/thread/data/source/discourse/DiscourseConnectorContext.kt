package ai.saniou.thread.data.source.discourse

import ai.saniou.thread.data.source.discourse.remote.DiscourseApi
import ai.saniou.thread.data.source.discourse.remote.DiscourseChatAiApi
import ai.saniou.thread.network.HttpStatusException
import ai.saniou.thread.network.SaniouResult
import io.ktor.client.HttpClient
import kotlinx.coroutines.CancellationException

/**
 * Shared wiring for the optional Discourse connectors: API handle, identity and a lazy category
 * name resolver backed by the channel cache.
 *
 * [chatAi] is a separate Ktorfit interface because `discourse-ai` is an optional plugin with its
 * own route namespace; `null` means the factory did not build one and AI summaries stay
 * unsupported for that source.
 */
internal class DiscourseConnectorContext(
    val api: DiscourseApi,
    val sourceId: String,
    val sourceName: String,
    val baseUrl: String,
    val chatAi: DiscourseChatAiApi? = null,
    /**
     * The shared Ktor client, for the few routes Ktorfit cannot declare.
     *
     * Currently that is `DELETE /post_voting/vote`, which carries a form body and is therefore
     * rejected by `@FormUrlEncoded` at KSP time. `null` (fixtures that only exercise Ktorfit)
     * makes such a call fail honestly instead of silently sending the wrong shape.
     */
    val httpClient: HttpClient? = null,
    private val categoryNames: suspend () -> Map<String, String> = { emptyMap() },
) {
    suspend fun resolveCategoryNames(): Map<String, String> = categoryNames()
}

/** Runs one API call and converts [SaniouResult] to the domain [Result] contract. */
internal suspend fun <T> discourseCall(block: suspend () -> SaniouResult<T>): Result<T> = try {
    when (val result = block()) {
        is SaniouResult.Success -> Result.success(result.data)
        is SaniouResult.Error -> Result.failure(
            result.ex as? Exception ?: RuntimeException(result.ex.message, result.ex),
        )
    }
} catch (cancellation: CancellationException) {
    // Cancellation is not a failure: a store that was disposed must stop its work, and
    // `withTimeoutOrNull` can only report a timeout when the cancellation reaches it. Wrapping
    // it in Result.failure would keep a discarded page's request alive and dispatch to a dead store.
    throw cancellation
} catch (error: Exception) {
    Result.failure(error)
}

/** `true` when the failure is an HTTP 404 (used for optional draft lookups). */
internal fun Throwable.isNotFound(): Boolean =
    this is HttpStatusException && statusCode == 404

/** `true` when the failure is an HTTP 409 (draft sequence conflict). */
internal fun Throwable.isConflict(): Boolean =
    this is HttpStatusException && statusCode == 409

/**
 * `true` when an optional plugin route is simply not installed on this site.
 *
 * Discourse answers 404 for a route no plugin registered and 403 for a plugin that exists but
 * is disabled for the current user; both mean "no summaries here", not "the request broke".
 */
internal fun Throwable.isPluginUnavailable(): Boolean =
    this is HttpStatusException && (statusCode == 403 || statusCode == 404)
