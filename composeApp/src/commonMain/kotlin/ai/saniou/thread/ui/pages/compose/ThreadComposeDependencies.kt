package ai.saniou.thread.ui.pages.compose

import ai.saniou.thread.domain.model.forum.PostAttachment
import ai.saniou.thread.domain.model.forum.PostPollDraft
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Everything the 发新帖 page needs from its host.
 *
 * The page owns only the editing buffer, draft debounce and submit lifecycle. It never
 * guesses a source capability: [supportsPoll], [maxBodyLength] and [maxAttachments] are
 * the source's real declarations, and an absent [pickAttachment] hides the add tile
 * instead of opening an empty file dialog.
 *
 * Draft callbacks are keyed by the host, not by the page: `onSaveDraft` receives the whole
 * [ComposeDraftState] (source/channel included) so the host can persist it without a
 * second lookup. Both draft callbacks may fail; the page surfaces the exception message and
 * never claims a save that did not happen.
 *
 * Loading a stored draft is the host's job: it reads the copy, then hands it in as
 * [initialDraft]. The page only seeds its buffer from that value and never loads or invents
 * a draft itself.
 *
 * @param sourceId the forum source the topic is posted to.
 * @param channelId the board/channel id when the source models boards; null for a flat feed.
 * @param channelName the board name shown beside the page title. Blank means "no board".
 * @param supportsPoll the source's real poll-creation capability. A false value must hide
 *   the whole poll builder, not render a disabled one.
 * @param supportsTags the source's real new-topic tag capability. A false value hides the
 *   whole 添加标签 row; the page never offers a field the connector would drop.
 * @param onSubmit publishes the topic; a failure's [Throwable.message] becomes the inline
 *   error verbatim, so the host should put a user-readable sentence there.
 * @param onSaveDraft persists the in-progress form. Called after 800 ms of quiet and once
 *   more before 取消 closes the page when the buffer changed since the last save.
 * @param onDiscardDraft deletes the stored draft. Called when the form becomes empty again
 *   and after a successful publish. A publish-time failure is reported on the footer and the
 *   stored copy is left in place; the publish itself is not rolled back.
 * @param onCancel closes the page. Before a publish the page makes one last save attempt for
 *   unsaved content, so a successful final write is not lost to the debounce; once the topic
 *   was published nothing is written back.
 * @param pickAttachment platform file picker. Null means the platform/host has no picker;
 *   the add tile is absent. Returning null means the user cancelled.
 * @param maxBodyLength the source's `maxPostLength`, or null when it declares no ceiling.
 *   The counter appears only near this value, and publishing is blocked above it.
 * @param maxAttachments source-declared upload ceiling. Default 1 is the conservative
 *   server contract shared by the legacy single-attachment path.
 * @param initialDraft a draft the host already read from its store, or null for a blank
 *   composer. The page seeds title/body/attachments/poll/tags from it, treats the copy as already
 *   stored (so leaving the page does not rewrite it) and never saves an empty payload over
 *   it. A draft naming another source/channel is ignored rather than restored into the wrong
 *   target.
 */
class ThreadComposeDependencies(
    val sourceId: String,
    val channelId: String?,
    val channelName: String,
    val supportsPoll: Boolean,
    val supportsTags: Boolean = false,
    val onSubmit: suspend (ComposeSubmission) -> Result<Unit>,
    val onSaveDraft: suspend (ComposeDraftState) -> Unit,
    val onDiscardDraft: suspend () -> Unit,
    val onCancel: () -> Unit,
    val pickAttachment: (suspend () -> PostAttachment?)? = null,
    val maxBodyLength: Int? = null,
    val maxAttachments: Int = 1,
    val initialDraft: ComposeDraftState? = null,
)

/**
 * Exactly what 发布 sends. The source/channel live in [ThreadComposeDependencies], so the
 * payload stays the things the editor actually edited. A poll is already normalized
 * (trimmed question/options, no blanks); null means the topic has no poll. Tags are trimmed,
 * non-blank and unique, in the author's order.
 */
data class ComposeSubmission(
    val title: String,
    val body: String,
    val attachments: List<PostAttachment> = emptyList(),
    val poll: PostPollDraft? = null,
    val tags: List<String> = emptyList(),
)

/**
 * The autosaved payload.
 *
 * Unlike [ComposeSubmission] this deliberately keeps the raw editor state: an incomplete
 * poll, blank option rows and the user's original whitespace all have to come back after a
 * restart. [sourceId]/[channelId] make the record self-describing for the host store.
 */
data class ComposeDraftState(
    val sourceId: String,
    val channelId: String?,
    val channelName: String,
    val title: String = "",
    val body: String = "",
    val attachments: List<PostAttachment> = emptyList(),
    val poll: PostPollDraft? = null,
    val tags: List<String> = emptyList(),
) {
    /** True when there is nothing worth storing; the page then deletes the old copy. */
    val isEmpty: Boolean
        get() = title.isBlank() &&
            body.isBlank() &&
            attachments.isEmpty() &&
            poll == null &&
            tags.isEmpty()
}

/**
 * Presentation limits the server does not publish.
 *
 * [TITLE_MAX_LENGTH] is a heading cap, not a wire limit: a longer title is refused with an
 * inline explanation and never silently truncated. [COUNTER_PROXIMITY] is the same 20
 * character warning window the reader dock uses, so the counter does not shout from the
 * first keystroke.
 */
object ComposeLimits {
    const val TITLE_MAX_LENGTH: Int = 120
    const val COUNTER_PROXIMITY: Int = 20
}

/**
 * Geometry the shared token set does not name.
 *
 * These are still token values rather than scattered literals: the editor measure, the
 * body field's scroll window and the 72dp attachment tile from the board's 富文本发帖 panel.
 */
internal object ThreadComposeLayout {
    /** A composer is a reading-width form, not a full-bleed page. */
    val EditorMaxWidth: Dp = 760.dp

    /** A page-sized text area; shorter reads like a search box, taller wastes the fold. */
    val BodyMinHeight: Dp = 240.dp

    /** Above this the body scrolls inside its frame while the page keeps the form visible. */
    val BodyMaxHeight: Dp = 480.dp

    /** Board's image tile that ends the chip row with a `+`. */
    val AttachmentTile: Dp = 72.dp

    /** One filename never pushes the remove key off the chip. */
    val AttachmentNameMaxWidth: Dp = 220.dp

    /** One tag never pushes the remove key off the chip. */
    val TagMaxWidth: Dp = 180.dp

    /** 1dp rule of the token set, reused by the attachment tile's outline. */
    val HairlineWidth: Dp = 1.dp
}

/** Stable test tags for the coordinator's wiring and screenshot tests. */
object ThreadComposeTestTags {
    const val Page: String = "thread-compose-page"
    const val Title: String = "thread-compose-title"
    const val Toolbar: String = "thread-compose-toolbar"
    const val Body: String = "thread-compose-body"
    const val Emoji: String = "thread-compose-emoji"
    const val Attachments: String = "thread-compose-attachments"
    const val AttachmentAdd: String = "thread-compose-attachment-add"
    const val Poll: String = "thread-compose-poll"
    const val PollQuestion: String = "thread-compose-poll-question"
    const val Tags: String = "thread-compose-tags"
    const val TagAdd: String = "thread-compose-tag-add"
    const val TagField: String = "thread-compose-tag-field"
    const val TagError: String = "thread-compose-tag-error"
    const val Cancel: String = "thread-compose-cancel"
    const val Publish: String = "thread-compose-publish"
    const val DraftStatus: String = "thread-compose-draft-status"
    const val SubmitError: String = "thread-compose-submit-error"

    /** Option row tag, 0-based like the editor state. */
    fun pollOption(index: Int): String = "thread-compose-poll-option-$index"

    /** One selected tag chip, in the author's order. */
    fun tag(index: Int): String = "thread-compose-tag-$index"
}
