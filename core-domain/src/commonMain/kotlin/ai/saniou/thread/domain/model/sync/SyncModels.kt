package ai.saniou.thread.domain.model.sync

data class WebDavConfig(
    val endpoint: String,
    val username: String = "",
    val password: String = "",
    /**
     * ETag of the remote file this device last read or wrote.
     *
     * Used as `If-Match` on the next backup so a file changed by another device is not
     * overwritten silently. Null means "no known version" and the next write is create-only.
     */
    val etag: String? = null,
) {
    init {
        require(endpoint.startsWith("https://") || endpoint.startsWith("http://")) {
            "WebDAV endpoint must use http:// or https://"
        }
    }
}

data class SyncContentSummary(
    val sourceCount: Int,
    val feedSourceCount: Int,
    val bookmarkCount: Int,
    val articleStateCount: Int,
    val settingCount: Int,
)

data class UserDataExport(
    val payload: String,
    val exportedAtEpochMillis: Long,
    val summary: SyncContentSummary,
)

data class UserDataImportReport(
    val importedAtEpochMillis: Long,
    val summary: SyncContentSummary,
    val sourceIds: Set<String>,
    val feedSourceIds: Set<String>,
)

/**
 * The WebDAV file changed since this device last saw it (HTTP 412).
 *
 * A real choice for the caller: keep the local export (force overwrite) or take the
 * remote file (restore).
 */
class WebDavRemoteChangedException(
    message: String = "远程备份已更新",
) : Exception(message)
