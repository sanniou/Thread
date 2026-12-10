package ai.saniou.thread.domain.model.forum

/**
 * Platform-neutral payload used by forum posting use cases.
 *
 * Network multipart types deliberately stay in the data layer. Platform image pickers only need
 * to turn their result into bytes before dispatching the draft to common business logic.
 */
data class PostDraft(
    val content: String = "",
    val name: String? = null,
    val title: String? = null,
    val water: Boolean = false,
    /**
     * Upload the original image rather than a re-compressed copy.
     *
     * Only a source that declares [ai.saniou.thread.domain.model.SourceCapabilities.supportsOriginalImage]
     * reads it; the composer keeps the toggle off where the wire has no such field.
     */
    val original: Boolean = false,
    /**
     * The legacy single attachment. Kept so existing callers (and older drafts) keep working;
     * connectors read [resolvedAttachments], never this field alone.
     */
    val attachment: PostAttachment? = null,
    /**
     * Ordered files for sources that accept more than one upload in a post.
     *
     * Precedence is documented on [resolvedAttachments]: this list first, then the legacy
     * single [attachment], with byte-identical duplicates collapsed to their first
     * occurrence. A source that only accepts one file must reject a longer list explicitly
     * instead of dropping entries.
     */
    val attachments: List<PostAttachment> = emptyList(),
    /** Floor post id when composing a 楼中楼 / quoted reply (Tieba quote_id / repostid). */
    val quotePostId: String? = null,
    /**
     * Server floor number of the quoted post, when the caller knows it.
     *
     * Discourse threads a reply with `reply_to_post_number` (a floor), not with a post id, so the
     * adapter that owns the loaded thread resolves [quotePostId] to this value before posting.
     */
    val quotePostFloor: Long? = null,
    /** Target user id for the quoted floor (Tieba reply_uid). */
    val replyUserId: String? = null,
    /**
     * A nested 楼中楼 target (Tieba `sub_post_id`). No connector may ignore it: one that cannot
     * express a nested target refuses the reply instead of posting it as a top-level answer.
     */
    val subPostId: String? = null,
    /** Optional poll for a new topic. Replies never carry one. */
    val poll: PostPollDraft? = null,
    /**
     * Server tags carried by a **new topic**, in the author's order.
     *
     * Only a source that declares [ai.saniou.thread.domain.model.SourceCapabilities.supportsTags]
     * reads this. Connectors without that capability must reject a non-empty list rather than
     * publish the topic with the tags silently dropped; replies never carry tags.
     */
    val tags: List<String> = emptyList(),
    /**
     * Discourse 悄悄话（whisper）：仅版主/管理员可见的回复。
     *
     * 首楼不能是悄悄话（`PostsController#post_type` 明确拒绝把首帖改成 whisper），所以只有
     * 回复发送它。服务端自己校验 `can_create_whisper?`；客户端只负责把读者选中的值送上
     * wire（`whisper=true`），不据此声明权限。
     */
    val whisper: Boolean = false,
) {
    /**
     * Files this draft actually carries: [attachments] in order, then the legacy single
     * [attachment] when it is not already listed there.
     *
     * A file counts as the same one when [fileName] matches and the bytes are identical, so a
     * caller that sets both fields never uploads a file twice and a caller that only sets the
     * single field still uploads exactly one.
     */
    val resolvedAttachments: List<PostAttachment>
        get() {
            val files = buildList {
                addAll(attachments)
                attachment?.let(::add)
            }
            if (files.size < 2) return files
            val unique = ArrayList<PostAttachment>(files.size)
            files.forEach { candidate ->
                if (unique.none { it.isSameFileAs(candidate) }) unique += candidate
            }
            return unique
        }
}

/**
 * Server-side poll chart style (Discourse `chartType`).
 *
 * The wire value is the source's own keyword; a source that draws polls differently maps this
 * itself and never sees the string.
 */
enum class PollChartType(val wire: String) {
    Bar("bar"),
    Pie("pie"),
    Donut("donut"),
}

/**
 * Platform-neutral poll draft.
 *
 * Connectors that advertise `SourceCapabilities.supportsPollCreation` translate this
 * into their own wire format (Discourse renders a `[poll]` Markdown block); sources
 * without the capability must reject or drop it instead of silently publishing text.
 *
 * @param question the poll question shown above the options
 * @param options 2–20 non-blank, unique labels
 * @param multiple whether a voter may pick more than one option
 * @param durationDays poll lifetime in days; null keeps it open until closed manually
 * @param minSelections fewest choices accepted (multiple-choice only)
 * @param maxSelections most choices accepted (multiple-choice only)
 * @param chartType server-side chart style; null keeps the source's default
 */
data class PostPollDraft(
    val question: String,
    val options: List<String>,
    val multiple: Boolean = false,
    val durationDays: Int? = null,
    /** Minimum choices a voter must make; only meaningful on a multiple-choice poll. */
    val minSelections: Int? = null,
    /** Maximum choices a voter may make; only meaningful on a multiple-choice poll. */
    val maxSelections: Int? = null,
    /** Chart style the server should draw; null keeps the source's default. */
    val chartType: PollChartType? = null,
) {
    companion object {
        const val MIN_OPTIONS: Int = 2
        const val MAX_OPTIONS: Int = 20
        const val MIN_DURATION_DAYS: Int = 1
        const val MAX_DURATION_DAYS: Int = 365
    }

    /** Trimmed, non-blank options in input order. */
    val normalizedOptions: List<String>
        get() = options.map(String::trim).filter(String::isNotBlank)

    /**
     * Structurally valid poll: a question, 2–20 non-blank unique options, an in-range duration
     * and a consistent selection range. Connectors may still reject server-side.
     */
    val isValid: Boolean
        get() = question.isNotBlank() &&
            normalizedOptions.size in MIN_OPTIONS..MAX_OPTIONS &&
            normalizedOptions.size == options.size &&
            normalizedOptions.distinct().size == normalizedOptions.size &&
            (durationDays == null || durationDays in MIN_DURATION_DAYS..MAX_DURATION_DAYS) &&
            validSelectionRange

    /**
     * `min`/`max` describe a *number of choices*; a single-choice poll ignores them.
     *
     * The server would silently drop an out-of-range value, so the composer refuses it first.
     */
    val validSelectionRange: Boolean
        get() {
            if (!multiple) return minSelections == null && maxSelections == null
            val min = minSelections
            val max = maxSelections
            if (min != null && min !in 1..normalizedOptions.size) return false
            if (max != null && max !in 1..normalizedOptions.size) return false
            if (min != null && max != null && min > max) return false
            return true
        }
}

class PostAttachment(
    val fileName: String,
    val bytes: ByteArray,
    val contentType: String = "application/octet-stream",
)

/**
 * Identity of one picked file: same name, same length and identical bytes. Used to collapse
 * a duplicated pick (and a draft that carries the same file in both fields) instead of
 * uploading it twice.
 */
fun PostAttachment.isSameFileAs(other: PostAttachment): Boolean =
    fileName == other.fileName && bytes.size == other.bytes.size && bytes.contentEquals(other.bytes)

