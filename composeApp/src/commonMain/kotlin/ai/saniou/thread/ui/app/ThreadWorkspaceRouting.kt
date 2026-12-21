package ai.saniou.thread.ui.app

import ai.saniou.coreui.design.tokens.ThreadLayout
import ai.saniou.thread.domain.model.content.ContentReferenceKind
import ai.saniou.thread.domain.model.history.HistoryItem
import ai.saniou.thread.domain.model.history.HistoryPost
import ai.saniou.thread.domain.model.history.HistoryReply
import ai.saniou.thread.domain.model.inbox.InboxEvent
import ai.saniou.thread.feature.library.LibraryItem
import ai.saniou.thread.ui.pages.channels.PendingTopicOpen
import ai.saniou.coreui.design.primitives.ThreadToast
import ai.saniou.coreui.design.primitives.ThreadToastMessage
import ai.saniou.thread.ui.shell.ThreadShellClass
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.unit.dp

/**
 * Where the workspace sends the reader, and where its toast sits.
 *
 * These are the pure mapping rules of [ThreadWorkspace]: a pending open is built only from
 * ids the origin actually carried, and an inbox/history row becomes a topic only when it
 * really is one. They live here so the workspace composable stays readable.
 */

/**
 * A pending open is built only from ids the origin actually carried.
 *
 * A blank source/topic id is treated as "not routable" rather than replaced with a
 * default: the old behaviour of switching to Channels was exactly what a fabricated
 * target would look like, and it left the reader on an unrelated topic.
 */
internal fun pendingTopicOpenOrNull(
    sourceId: String,
    channelId: String?,
    topicId: String,
): PendingTopicOpen? {
    if (sourceId.isBlank() || topicId.isBlank()) return null
    return PendingTopicOpen(
        sourceId = sourceId,
        channelId = channelId?.takeIf { it.isNotBlank() },
        topicId = topicId,
    )
}

/**
 * Maps an inbox row to a forum topic, or null for kinds this workspace cannot open.
 *
 * A `COMMENT` reference names its parent topic in `parentId` but carries no board; the
 * reader opens the topic root. `ARTICLE`, `SOCIAL_POST` and `EXTERNAL_URL` are not forum
 * topics and are deliberately left to their own surfaces.
 */
internal fun inboxPendingTarget(event: InboxEvent): PendingTopicOpen? {
    val reference = event.reference ?: return null
    val sourceId = reference.sourceId ?: event.sourceId
    return when (reference.kind) {
        ContentReferenceKind.TOPIC -> pendingTopicOpenOrNull(
            sourceId = sourceId,
            channelId = null,
            topicId = reference.id,
        )

        ContentReferenceKind.COMMENT -> pendingTopicOpenOrNull(
            sourceId = sourceId,
            channelId = null,
            topicId = reference.parentId ?: return null,
        )

        else -> null
    }
}

/**
 * Maps one history row to a forum topic.
 *
 * A post carries its board, so the Channels page can select that board and load its
 * topics. A local reply carries only source + topic; its `floor` is not carried because
 * `ThreadReaderHost` exposes no `JumpToFloor` entry, so it opens the topic root. An article
 * is not a forum topic and stays in the shelf.
 */
internal fun historyPendingTarget(item: HistoryItem): PendingTopicOpen? = when (item) {
    is HistoryPost -> pendingTopicOpenOrNull(
        sourceId = item.post.sourceId,
        channelId = item.post.channelId,
        topicId = item.post.id,
    )

    is HistoryReply -> pendingTopicOpenOrNull(
        sourceId = item.sourceId,
        channelId = null,
        topicId = item.topicId,
    )

    else -> null
}

/**
 * Maps one real bookmark row to a forum topic when it points at one.
 *
 * A topic/floor quote carries its topic id (a floor row also resolved its parent topic at
 * read time); a link/image/media/note bookmark has no thread target and stays in the shelf.
 */
/**
 * Maps one read-later row to a forum topic when its stored `sourceType` names one.
 *
 * `Comment` rows are saved with the post id the writer originally saw; only a `Topic`
 * row carries the topic id a reader route can open. Article rows are opened by their
 * stored URL in the host instead of being guessed into a forum topic.
 */
internal fun readLaterPendingTarget(item: ai.saniou.thread.domain.model.readlater.ReadLaterItem): PendingTopicOpen? =
    if (item.sourceType == "Topic") {
        pendingTopicOpenOrNull(sourceId = item.sourceId, channelId = null, topicId = item.targetId)
    } else {
        null
    }

internal fun bookmarkPendingTarget(item: LibraryItem): PendingTopicOpen? {
    val sourceId = item.topicSourceId ?: return null
    val topicId = item.topicId ?: return null
    return pendingTopicOpenOrNull(sourceId = sourceId, channelId = null, topicId = topicId)
}

/**
 * Where the workspace toast sits: the board puts it over the workspace's bottom-left corner
 * on a desktop window, and a compact window centres it above the bottom navigation.
 *
 * The toast never overlaps the titlebar because it is anchored to the bottom of the same
 * root box the shell fills.
 */
internal fun toastAlignment(shellClass: ThreadShellClass): Alignment = when (shellClass) {
    ThreadShellClass.Compact -> Alignment.BottomCenter
    else -> Alignment.BottomStart
}

/**
 * The workspace toast layer: the last thing painted, so no surface can cover it.
 *
 * Desktop/medium pin it to the bottom-left corner (the toast pads its own 24dp inset); a
 * compact window centres it above the bottom navigation, which would otherwise sit under
 * the message.
 */
@Composable
internal fun BoxScope.WorkspaceToast(
    message: ThreadToastMessage?,
    shellClass: ThreadShellClass,
    onDismiss: () -> Unit,
) {
    ThreadToast(
        message = message,
        onDismiss = onDismiss,
        alignment = toastAlignment(shellClass),
        modifier = Modifier
            .align(toastAlignment(shellClass))
            .padding(
                bottom = if (shellClass == ThreadShellClass.Compact) {
                    ThreadLayout.bottomBarHeight
                } else {
                    0.dp
                },
            ),
    )
}
