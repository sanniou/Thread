package ai.saniou.forum.workflow.topicdetail

import ai.saniou.corecommon.utils.toRelativeTimeString
import ai.saniou.coreui.atoms.ThreadBadge
import ai.saniou.coreui.atoms.ThreadCard
import ai.saniou.coreui.atoms.ThreadIconButton
import ai.saniou.coreui.atoms.ThreadIconButtonVariant
import ai.saniou.coreui.atoms.ThreadTag
import ai.saniou.coreui.atoms.ThreadTone
import ai.saniou.coreui.foundation.spacing
import ai.saniou.forum.ui.components.CollapsibleThreadBody
import ai.saniou.forum.ui.components.SubCommentPreview
import ai.saniou.forum.ui.components.ThreadAuthor
import ai.saniou.thread.domain.model.forum.Comment
import ai.saniou.thread.domain.model.forum.Image
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Reply
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Report
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import org.jetbrains.compose.resources.stringResource
import thread.feature_forum.generated.resources.Res
import thread.feature_forum.generated.resources.bookmark
import thread.feature_forum.generated.resources.bookmark_reply
import thread.feature_forum.generated.resources.copy_content
import thread.feature_forum.generated.resources.empty_title
import thread.feature_forum.generated.resources.flag_admin
import thread.feature_forum.generated.resources.report_action
import thread.feature_forum.generated.resources.reply

/** One reply card; click opens the sub-comment sheet, long press opens actions. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ThreadReply(
    reply: Comment,
    poUserHash: String,
    onReplyClicked: (String) -> Unit,
    refClick: (Long) -> Unit,
    onImageClick: (Image) -> Unit,
    onCopy: () -> Unit,
    onBookmark: () -> Unit,
    onBookmarkImage: (Image) -> Unit,
    onUserClick: (String) -> Unit,
    onComposeReply: ((Comment) -> Unit)? = null,
    onReport: (() -> Unit)? = null,
    isHighlighted: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val spacing = MaterialTheme.spacing
    val composeReply = onComposeReply ?: { onReplyClicked(it.id) }
    val isPo = remember(reply.author.id, poUserHash) { reply.author.id == poUserHash }
    val emptyTitle = stringResource(Res.string.empty_title)
    var showMenu by remember { mutableStateOf(false) }
    val haptic = LocalHapticFeedback.current

    ThreadCard(
        modifier = modifier
            .fillMaxWidth()
            .combinedClickable(
                role = Role.Button,
                onClick = { onReplyClicked(reply.id) },
                onLongClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    showMenu = true
                },
            ),
        selected = isHighlighted,
        contentPadding = PaddingValues(
            horizontal = spacing.md,
            vertical = spacing.md,
        ),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ThreadAuthor(
                author = reply.author,
                threadTime = reply.createdAt.toRelativeTimeString(),
                isPo = isPo,
                onClick = onUserClick,
                badges = {
                    if (reply.isAdmin) {
                        ThreadTag(
                            text = stringResource(Res.string.flag_admin),
                            tone = ThreadTone.Danger,
                        )
                    }
                },
                modifier = Modifier.weight(1f),
            )

            ThreadBadge(
                text = "#${reply.floor}",
                tone = ThreadTone.Brand,
            )
        }

        if (!reply.title.isNullOrBlank() && reply.title != emptyTitle) {
            Spacer(modifier = Modifier.size(spacing.xs))
            Text(
                text = reply.title!!,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }

        Spacer(modifier = Modifier.size(spacing.sm))

        CollapsibleThreadBody(
            content = reply.content,
            images = reply.images,
            onReferenceClick = refClick,
            onImageClick = onImageClick,
            onImageLongClick = onBookmarkImage,
        )

        if (reply.subCommentsPreview.isNotEmpty() || reply.subCommentCount > 0) {
            Spacer(modifier = Modifier.size(spacing.sm))
            SubCommentPreview(
                subComments = reply.subCommentsPreview,
                totalCount = reply.subCommentCount,
                onViewMoreClick = { onReplyClicked(reply.id) },
                onCommentClick = { onReplyClicked(reply.id) },
            )
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = spacing.sm),
            horizontalArrangement = Arrangement.spacedBy(spacing.xs, Alignment.End),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ThreadIconButton(
                icon = Icons.AutoMirrored.Filled.Reply,
                contentDescription = stringResource(Res.string.reply),
                onClick = { composeReply(reply) },
                variant = ThreadIconButtonVariant.Ghost,
            )
            ThreadIconButton(
                icon = Icons.Outlined.BookmarkBorder,
                contentDescription = stringResource(Res.string.bookmark),
                onClick = onBookmark,
                variant = ThreadIconButtonVariant.Ghost,
            )
        }
    }

    DropdownMenu(
        expanded = showMenu,
        onDismissRequest = { showMenu = false },
    ) {
        DropdownMenuItem(
            text = { Text(stringResource(Res.string.reply)) },
            leadingIcon = { Icon(Icons.AutoMirrored.Filled.Reply, contentDescription = null) },
            onClick = {
                composeReply(reply)
                showMenu = false
            },
        )
        DropdownMenuItem(
            text = { Text(stringResource(Res.string.copy_content)) },
            leadingIcon = { Icon(Icons.Filled.ContentCopy, contentDescription = null) },
            onClick = {
                onCopy()
                showMenu = false
            },
        )
        DropdownMenuItem(
            text = { Text(stringResource(Res.string.bookmark_reply)) },
            leadingIcon = { Icon(Icons.Outlined.BookmarkBorder, contentDescription = null) },
            onClick = {
                onBookmark()
                showMenu = false
            },
        )
        if (onReport != null) {
            DropdownMenuItem(
                text = { Text(stringResource(Res.string.report_action)) },
                leadingIcon = { Icon(Icons.Default.Report, contentDescription = null) },
                onClick = {
                    onReport()
                    showMenu = false
                },
            )
        }
    }
}
