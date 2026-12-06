package ai.saniou.thread.data.source.discourse.remote.dto

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement

@Serializable
data class DiscoursePostActionTypesResponse(
    @SerialName("post_action_types")
    val postActionTypes: List<DiscoursePostActionType> = emptyList(),
)

@Serializable
data class DiscoursePostActionType(
    val id: Int,
    val name: String = "",
    val description: String? = null,
    /** Stable server key (`spam`, `inappropriate`, …); chat `available_flags` matches it. */
    @SerialName("name_key")
    val nameKey: String = "",
    @SerialName("enabled")
    val enabled: Boolean = true,
    @SerialName("is_flag")
    val isFlag: Boolean = false,
    @SerialName("long_form")
    val longForm: String? = null,
    @SerialName("require_message")
    val requireMessage: Boolean = false,
)

/**
 * Answer of `POST /u/{username}/profile-flags`:
 * `{"profile_flag":{"id":<reviewable score id>}}`.
 */
@Serializable
data class DiscourseProfileFlagResult(
    @SerialName("profile_flag")
    val profileFlag: DiscourseProfileFlag = DiscourseProfileFlag(),
)

@Serializable
data class DiscourseProfileFlag(
    val id: Long = 0,
)

@Serializable
data class DiscoursePostActionResult(
    val id: Long? = null,
    @SerialName("post_action_type_id")
    val postActionTypeId: Int? = null,
    val success: JsonElement? = null,
)

/** One resolved upload entry from `POST /uploads/lookup-urls`. */
@Serializable
data class DiscourseUploadLookup(
    val id: Long? = null,
    val url: String = "",
    @SerialName("short_url")
    val shortUrl: String? = null,
    @SerialName("short_path")
    val shortPath: String? = null,
    @SerialName("original_filename")
    val originalFilename: String = "",
    val filesize: Long = 0,
    val width: Int? = null,
    val height: Int? = null,
)

@Serializable
data class DiscourseUploadLookupRequest(
    @SerialName("short_urls")
    val shortUrls: List<String>,
)
