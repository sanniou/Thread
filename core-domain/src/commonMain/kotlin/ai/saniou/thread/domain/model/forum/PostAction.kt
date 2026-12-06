package ai.saniou.thread.domain.model.forum

/**
 * One reason the server offers for flagging a post (`/post_action_types.json`).
 *
 * [id] is the value to send back as `post_action_type_id`; [isFlag] marks the entries that are
 * reports rather than likes/votes.
 */
data class PostFlagReason(
    val id: Int,
    val name: String,
    val description: String? = null,
    val isFlag: Boolean = true,
    val longForm: String? = null,
    val requireMessage: Boolean = false,
    /** Server `name_key` (`spam`, `inappropriate`, …); chat gates reasons against it. */
    val nameKey: String = "",
    /** Server `enabled`; a disabled type must not be offered. */
    val enabled: Boolean = true,
)

/** A flag/report request against one post. */
data class PostReport(
    val postId: String,
    val reasonId: Int,
    val message: String? = null,
    /** Report the whole topic instead of the single post (`flag_topic`). */
    val flagTopic: Boolean = false,
)

/** One uploaded asset resolved from a short URL (`/uploads/lookup-urls`). */
data class UploadAsset(
    val id: String? = null,
    val url: String,
    val shortUrl: String? = null,
    val originalFilename: String = "",
    val filesize: Long = 0,
    val width: Int? = null,
    val height: Int? = null,
)
