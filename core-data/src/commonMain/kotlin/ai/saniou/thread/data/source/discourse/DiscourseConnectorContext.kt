package ai.saniou.thread.data.source.discourse

import ai.saniou.thread.data.source.discourse.remote.DiscourseApi
import ai.saniou.thread.network.HttpStatusException
import ai.saniou.thread.network.SaniouResult

/**
 * Shared wiring for the optional Discourse connectors: API handle, identity and a lazy category
 * name resolver backed by the channel cache.
 */
internal class DiscourseConnectorContext(
    val api: DiscourseApi,
    val sourceId: String,
    val sourceName: String,
    val baseUrl: String,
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
} catch (error: Exception) {
    Result.failure(error)
}

/** `true` when the failure is an HTTP 404 (used for optional draft lookups). */
internal fun Throwable.isNotFound(): Boolean =
    this is HttpStatusException && statusCode == 404

/** `true` when the failure is an HTTP 409 (draft sequence conflict). */
internal fun Throwable.isConflict(): Boolean =
    this is HttpStatusException && statusCode == 409
