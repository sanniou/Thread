package ai.saniou.thread.ui.pages.channels

import ai.saniou.coreui.design.primitives.ThreadEmpty
import ai.saniou.coreui.design.primitives.ThreadEmptyKind
import ai.saniou.coreui.design.primitives.ThreadSkeleton
import ai.saniou.coreui.design.tokens.ThreadTheme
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
import ai.saniou.thread.ui.shell.LocalThreadOffline
import ai.saniou.thread.feature.channels.ChannelDependencies
import ai.saniou.thread.feature.channels.ChannelItem
import ai.saniou.thread.feature.channels.ChannelSource
import ai.saniou.thread.feature.channels.PublishedTopic
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlin.time.Clock
import kotlinx.coroutines.CancellationException

/**
 * 发帖 of the Channels workspace: the real composer page, wired to the selected board.
 *
 * The page itself owns the buffer, the 800 ms autosave and the submit lifecycle; this adapter
 * only supplies the host's real ports:
 * - [ChannelDependencies.publishTopic] is `PostingConnector.createThread`; a result without
 *   a post/topic id is a failure and its message lands inline, never a painted 发布成功.
 * - drafts are stored under the same `CHANNEL` key the Compose page uses
 *   ([PostDraftKey] + [PostDraftTargetKind.CHANNEL]), so one board keeps one draft rather than
 *   two competing copies.
 * - poll/body-limit/attachment limits are the source's own declarations; nothing is guessed.
 *
 * The stored draft is read *before* the page exists: [ChannelDependencies.loadComposeDraft]
 * runs in the loading frame, so the composer's first composition already holds the saved text
 * and its debounce never replaces the store with a blank form. A read failure is a real state
 * with 重试 / 继续撰写 instead of a silent blank editor that would overwrite the copy.
 *
 * @param nowMs timestamp written into the saved draft; injectable for tests.
 * @param onPublished called after the server accepted the topic. A failed draft cleanup is
 *   reported by the page and still reaches this callback: the topic exists, so the host closes
 *   the overlay and re-reads the board; the stored copy stays visible in 草稿箱.
 */
@Composable
internal fun ChannelComposeOverlay(
    channelDependencies: ChannelDependencies,
    source: ChannelSource,
    channel: ChannelItem,
    modifier: Modifier = Modifier,
    nowMs: () -> Long = { Clock.System.now().toEpochMilliseconds() },
    onPublished: (PublishedTopic) -> Unit,
    onCancel: () -> Unit,
) {
    val sourceId = source.id
    val channelId = channel.id
    val capabilities = source.capabilities
    // The shell's probe, not the connector's timeout, decides whether a publish can be
    // attempted. Offline submit fails immediately and keeps the editor content.
    val offline = LocalThreadOffline.current
    val draftKey = remember(sourceId, channelId) {
        PostDraftKey(sourceId, PostDraftTargetKind.CHANNEL, channelId)
    }
    var attempt by remember(draftKey) { mutableStateOf(0) }
    var load by remember(draftKey) { mutableStateOf<ComposeDraftLoad>(ComposeDraftLoad.Loading) }
    // The server's own answer, kept so `onPublished` can carry the id instead of a bare
    // "it worked". A success without an id never reaches here: the port fails first.
    var publishedTopic by remember(draftKey) { mutableStateOf<PublishedTopic?>(null) }

    LaunchedEffect(draftKey, attempt) {
        load = ComposeDraftLoad.Loading
        load = try {
            ComposeDraftLoad.Loaded(
                channelDependencies.loadComposeDraft(draftKey)?.toInitialDraft(
                    sourceId = sourceId,
                    channelId = channelId,
                    channelName = channel.title,
                ),
            )
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (failure: Throwable) {
            ComposeDraftLoad.Unreadable(
                failure.message?.takeIf(String::isNotBlank) ?: "未知错误",
            )
        }
    }

    when (val phase = load) {
        ComposeDraftLoad.Loading -> ComposeDraftLoading(modifier)

        is ComposeDraftLoad.Unreadable -> ComposeDraftUnreadable(
            message = phase.message,
            onRetry = { attempt += 1 },
            onContinueBlank = { load = ComposeDraftLoad.Loaded(null) },
            modifier = modifier,
        )

        is ComposeDraftLoad.Loaded -> ThreadComposePage(
            dependencies = ThreadComposeDependencies(
                sourceId = sourceId,
                channelId = channelId,
                channelName = channel.title,
                supportsPoll = capabilities.supportsPollCreation,
                supportsTags = capabilities.supportsTags,
                // The page only paints success or the failure's own sentence; the new topic's
                // id belongs to the host, which re-reads the list instead of opening it blind.
                onSubmit = { submission ->
                    if (offline) {
                        Result.failure(
                            IllegalStateException("当前离线，无法发布；内容仍保存在本机草稿"),
                        )
                    } else {
                        channelDependencies
                            .publishTopicResult(sourceId, channelId, submission.toPostDraft())
                            .map { published -> publishedTopic = published }
                    }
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
                initialDraft = phase.draft,
            ),
            modifier = modifier,
            // The composer only reports "the submit succeeded"; the address comes from the
            // port's own answer, so the host never invents an id to open.
            onPublished = { publishedTopic?.let(onPublished) },
        )
    }
}

/** What the overlay shows while the draft store settles. */
private sealed interface ComposeDraftLoad {
    data object Loading : ComposeDraftLoad

    /** [draft] is null when the store answered "nothing stored" or the row was blank. */
    data class Loaded(val draft: ComposeDraftState?) : ComposeDraftLoad

    data class Unreadable(val message: String) : ComposeDraftLoad
}

/**
 * 草稿存储的读取中状态：骨架条而不是一个空白编辑器，避免用户在读取完成前开始输入。
 *
 * The shapes mirror the composer's title/body/toolbar rows so the swap to the real page does
 * not jump.
 */
@Composable
private fun ComposeDraftLoading(modifier: Modifier) {
    val spacing = ThreadTheme.spacing
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(ThreadTheme.colors.surfaceRaised),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier.widthIn(max = 320.dp).padding(spacing.s24),
            verticalArrangement = Arrangement.spacedBy(spacing.s12),
        ) {
            ThreadSkeleton(width = 160.dp, height = spacing.s20)
            ThreadSkeleton(height = spacing.s12)
            ThreadSkeleton(width = 220.dp, height = spacing.s12)
            BasicText(
                text = "正在读取草稿…",
                style = ThreadTheme.typography.meta.copy(color = ThreadTheme.colors.inkMuted),
            )
        }
    }
}

/**
 * A failed read is not "no draft": continuing silently would let the first autosave overwrite
 * a copy nobody managed to read, so the choice is explicit and retrying re-reads the same key.
 */
@Composable
private fun ComposeDraftUnreadable(
    message: String,
    onRetry: () -> Unit,
    onContinueBlank: () -> Unit,
    modifier: Modifier,
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(ThreadTheme.colors.surfaceRaised)
            .padding(ThreadTheme.spacing.s24),
        contentAlignment = Alignment.Center,
    ) {
        ThreadEmpty(
            title = "无法读取草稿",
            message = "草稿存储读取失败：$message。继续撰写会在下一次自动保存时覆盖已保存的草稿。",
            kind = ThreadEmptyKind.Error,
            actionLabel = "重试",
            onAction = onRetry,
            secondaryLabel = "继续撰写",
            onSecondary = onContinueBlank,
        )
    }
}

/**
 * The stored row projected back into editor state. A blank row reads as "no draft": restoring
 * it would only paint an empty form and then let the autosave write over the store.
 */
internal fun SavedPostDraft.toInitialDraft(
    sourceId: String,
    channelId: String,
    channelName: String,
): ComposeDraftState? = ComposeDraftState(
    sourceId = sourceId,
    channelId = channelId,
    channelName = channelName,
    title = draft.title.orEmpty(),
    body = draft.content,
    // The connector's real file order: the ordered list first, then the legacy single field
    // without byte-identical duplicates.
    attachments = draft.resolvedAttachments,
    poll = draft.poll,
    tags = draft.tags,
).takeUnless { it.isEmpty }

/** What 发布 actually sends: the raw editor text plus the already-normalized poll. */
internal fun ComposeSubmission.toPostDraft(): PostDraft = postDraftOf(
    title = title,
    body = body,
    attachments = attachments,
    poll = poll,
    tags = tags,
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
    tags = tags,
)

/** The one projection both composer payloads share; nothing is trimmed or repaired here. */
private fun postDraftOf(
    title: String,
    body: String,
    attachments: List<PostAttachment>,
    poll: PostPollDraft?,
    tags: List<String>,
): PostDraft = PostDraft(
    content = body,
    title = title.takeIf { it.isNotBlank() },
    // The single field mirrors the first file for legacy single-attachment connectors;
    // `resolvedAttachments` dedupes the two fields, so nothing is uploaded twice.
    attachment = attachments.singleOrNull(),
    attachments = attachments,
    poll = poll,
    tags = tags,
)
