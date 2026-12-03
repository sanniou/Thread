package ai.saniou.thread.data.source.discourse

import ai.saniou.thread.data.source.discourse.remote.dto.DiscourseUploadLookupRequest
import ai.saniou.thread.data.source.discourse.remote.dto.toDomain
import ai.saniou.thread.domain.model.forum.UploadAsset
import ai.saniou.thread.domain.source.UploadConnector

/** Resolves `upload://` short URLs returned by the composer upload endpoint. */
class DiscourseUploadConnector internal constructor(
    private val context: DiscourseConnectorContext,
) : UploadConnector {
    override val sourceId: String get() = context.sourceId

    override suspend fun lookupUrls(shortUrls: List<String>): Result<List<UploadAsset>> {
        if (shortUrls.isEmpty()) return Result.success(emptyList())
        return discourseCall {
            context.api.lookupUploadUrls(DiscourseUploadLookupRequest(shortUrls = shortUrls))
        }.map { uploads -> uploads.map { it.toDomain() } }
    }
}
