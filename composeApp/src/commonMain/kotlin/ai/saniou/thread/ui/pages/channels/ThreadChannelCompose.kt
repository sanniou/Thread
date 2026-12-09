package ai.saniou.thread.ui.pages.channels

import ai.saniou.thread.domain.model.forum.PostAttachment
import ai.saniou.thread.domain.model.forum.PostDraft
import ai.saniou.thread.domain.model.forum.PostDraftKey
import ai.saniou.thread.domain.model.forum.PostDraftTargetKind
import ai.saniou.thread.domain.model.forum.PostPollDraft
import ai.saniou.thread.domain.model.forum.SavedPostDraft
import ai.saniou.thread.ui.pages.compose.ComposeDraftState
import ai.saniou.thread.ui.pages.compose.ComposeSubmission
import ai.saniou.thread.ui.pages.compose.ThreadComposeDependencies
import ai.saniou.thread.ui.pages.compose.ThreadComposePage
import ai.saniou.thread.v2.channels.ChannelDependenciesV2
import ai.saniou.thread.v2.channels.ChannelItemV2
import ai.saniou.thread.v2.channels.ChannelSourceV2
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import kotlin.time.Clock

/**
 * 发帖 of the Channels workspace: the real composer page, wired to the selected board.
 *
 * The page itself owns the buffer, the 800 ms autosave and the submit lifecycle; this adapter
 * only supplies the host's real ports:
 * - [ChannelDependenciesV2.publishTopic] is `PostingConnector.createThread`; a result without
 *   a post/topic id is a failure and its message lands inline, never a painted 发布成功.
 * - drafts are stored under the same `CHANNEL` key the v2 Compose page uses
 *   ([PostDraftKey] + [PostDraftTargetKind.CHANNEL]), so one board keeps one draft rather than
 *   two competing copies.
 * - poll/body-limit/attachment limits are the source's own declarations; nothing is guessed.
 *
 * @param nowMs timestamp written into the saved draft; injectable for tests.
 * @param onPublished called after the server accepted the topic and the draft was cleared.
 */
@Composable
internal fun ChannelComposeOverlay(
    channelDependencies: ChannelDependenciesV2,
    source: ChannelSourceV2,
    channel: ChannelItemV2,
    modifier: Modifier = Modifier,
    nowMs: () -> Long = { Clock.System.now().toEpochMilliseconds() },
    onPublished: () -> Unit,
    onCancel: () -> Unit,
) {
    val sourceId = source.id
    val channelId = channel.id
    val capabilities = source.capabilities
    val draftKey = PostDraftKey(sourceId, PostDraftTargetKind.CHANNEL, channelId)
    ThreadComposePage(
        dependencies = ThreadComposeDependencies(
            sourceId = sourceId,
            channelId = channelId,
            channelName = channel.title,
            supportsPoll = capabilities.supportsPollCreation,
            // The page only paints success or the failure's own sentence; the new topic's id
            // belongs to the host, which re-reads the list instead of opening it blind.
            onSubmit = { submission ->
                channelDependencies
                    .publishTopic(sourceId, channelId, submission.toPostDraft())
                    .map { }
            },
            onSaveDraft = { state ->
                channelDependencies.saveComposeDraft(
                    SavedPostDraft(
                        key = draftKey,
                        draft = state.toPostDraft(),
                        updatedAtEpochMillis = nowMs(),
                    ),
                ).getOrThrow()
            },
            onDiscardDraft = {
                channelDependencies.discardComposeDraft(draftKey).getOrThrow()
            },
            onCancel = onCancel,
            pickAttachment = channelDependencies.composeAttachmentPicker(sourceId),
            maxBodyLength = capabilities.maxPostLength,
            // 0 means "this source takes no files"; the picker is null in that case too, so
            // the tile stays absent while the page keeps its conservative 1-file contract.
            maxAttachments = capabilities.attachmentLimit.coerceAtLeast(1),
        ),
        modifier = modifier,
        onPublished = onPublished,
    )
}

/** What 发布 actually sends: the raw editor text plus the already-normalized poll. */
internal fun ComposeSubmission.toPostDraft(): PostDraft = postDraftOf(
    title = title,
    body = body,
    attachments = attachments,
    poll = poll,
)

/**
 * The autosaved form, kept raw: an incomplete poll, blank option rows and the user's original
 * whitespace all have to come back after a restart, so this never validates or trims.
 */
internal fun ComposeDraftState.toPostDraft(): PostDraft = postDraftOf(
    title = title,
    body = body,
    attachments = attachments,
    poll = poll,
)

/** The one projection both composer payloads share; nothing is trimmed or repaired here. */
private fun postDraftOf(
    title: String,
    body: String,
    attachments: List<PostAttachment>,
    poll: PostPollDraft?,
): PostDraft = PostDraft(
    content = body,
    title = title.takeIf { it.isNotBlank() },
    // The single field mirrors the first file for legacy single-attachment connectors;
    // `resolvedAttachments` dedupes the two fields, so nothing is uploaded twice.
    attachment = attachments.singleOrNull(),
    attachments = attachments,
    poll = poll,
)
