package ai.saniou.thread.data.source.discourse.remote

import ai.saniou.thread.network.SaniouResult
import de.jensklingenberg.ktorfit.http.POST
import de.jensklingenberg.ktorfit.http.Path
import de.jensklingenberg.ktorfit.http.Query
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * The `discourse-ai` summarisation route.
 *
 * Kept apart from [DiscourseApi] because the plugin is optional: a site without it answers
 * 403/404, and the caller must surface that as "this site has no AI summaries" instead of a
 * broken chat feature. No site capability flag advertises the plugin, so the request itself is
 * the only honest probe.
 *
 * `since` accepts exactly 1/3/6/12/24/72/168 hours (the plugin rejects every other value); the
 * server rate-limits to 6 requests per 5 minutes and answers slowly (the reference client allows
 * 120 s). Mirrors `CFluxDo/lib/services/discourse/_chat.dart:320-334`.
 *
 * The result is a [SaniouResult] rather than a bare DTO so a 403/404 keeps its status code: the
 * plugin's error body (`{"errors":[...]}`) decodes into a DTO whose `summary` is simply `null`,
 * which would otherwise look like a successful empty summary.
 */
interface DiscourseChatAiApi {

    @POST("discourse-ai/summarization/channels/{channelId}")
    suspend fun summarizeChannel(
        @Path("channelId") channelId: Long,
        @Query("since") sinceHours: Int,
    ): SaniouResult<DiscourseChatSummaryDto>
}

@Serializable
data class DiscourseChatSummaryDto(
    @SerialName("summary")
    val summary: String? = null,
)

/** The only `since` values the plugin accepts. */
val DiscourseChatSummarySinceHours: Set<Int> = setOf(1, 3, 6, 12, 24, 72, 168)

/** A channel summary is a slow server-side LLM call; the reference client waits 120 s. */
const val DiscourseChatSummaryTimeoutMillis: Long = 120_000L
