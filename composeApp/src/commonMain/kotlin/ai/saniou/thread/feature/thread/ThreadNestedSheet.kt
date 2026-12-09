package ai.saniou.thread.feature.thread

import ai.saniou.coreui.components.content.ThreadRichBody
import ai.saniou.coreui.components.patterns.ThreadSheetScaffold
import ai.saniou.coreui.components.primitives.ThreadAvatar
import ai.saniou.coreui.components.primitives.ThreadAvatarSize
import ai.saniou.coreui.components.primitives.ThreadButton
import ai.saniou.coreui.components.primitives.ThreadButtonSize
import ai.saniou.coreui.components.primitives.ThreadButtonVariant
import ai.saniou.coreui.components.primitives.ThreadSpinner
import ai.saniou.coreui.components.primitives.ThreadTag
import ai.saniou.coreui.components.primitives.ThreadTextField
import ai.saniou.coreui.components.primitives.ThreadTextFieldAppearance
import ai.saniou.coreui.components.theme.ThreadTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp

internal const val NESTED_SHEET_TAG = "thread-nested-sheet"

/** 查看原帖 in the sheet's action row; absent when the floor/topic has no link. */
internal const val NESTED_OPEN_EXTERNAL_TAG = "thread-nested-open-external"

/**
 * The 楼中楼 sheet of one floor.
 *
 * Unlike the inline preview, this sheet owns the full server page and a real answer composer:
 * a nested answer must not become a new floor, so it does not go through the dock's topic-reply
 * path. The target chip names the row being answered; the send button calls the same
 * `sendReply` port with [ReplyDraft.replyToPostId] set, which is what the connector maps to
 * the source's sub-reply field.
 */
@Composable
internal fun ThreadNestedSheet(
    post: ThreadPost?,
    sheet: ThreadNestedSheet,
    replies: List<ThreadNestedReply>,
    loading: Boolean,
    error: String?,
    canCompose: Boolean,
    onDismiss: () -> Unit,
    onReplyTo: (ThreadNestedReply) -> Unit,
    onClearTarget: () -> Unit,
    onLoadMore: () -> Unit,
    onDraftChanged: (String) -> Unit,
    onSend: () -> Unit,
    /** 查看原帖 / 在浏览器打开; null when the source delivered no link for this floor. */
    onOpenExternal: (() -> Unit)? = null,
) {
    val colors = ThreadTheme.colors
    val spacing = ThreadTheme.spacing
    val typography = ThreadTheme.typography
    ThreadSheetScaffold(
        title = "楼中楼",
        subtitle = post?.let { "第 ${it.floor ?: 1} 楼 · ${it.authorName}" } ?: "回复",
        onDismiss = onDismiss,
        actions = {
            if (onOpenExternal != null) {
                ThreadButton(
                    onClick = onOpenExternal,
                    text = "在浏览器打开",
                    variant = ThreadButtonVariant.Quiet,
                    size = ThreadButtonSize.Compact,
                    modifier = Modifier.testTag(NESTED_OPEN_EXTERNAL_TAG),
                )
            }
            ThreadButton(
                onClick = onDismiss,
                text = "关闭",
                variant = ThreadButtonVariant.Quiet,
                size = ThreadButtonSize.Compact,
            )
        },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = spacing.s3)
                .testTag(NESTED_SHEET_TAG),
            verticalArrangement = Arrangement.spacedBy(spacing.s3),
        ) {
            when {
                loading && replies.isEmpty() -> Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(spacing.s2),
                ) {
                    ThreadSpinner(size = 16.dp)
                    Text("正在读取楼中楼…", style = typography.meta, color = colors.inkSecondary)
                }

                error != null && replies.isEmpty() -> Text(
                    text = error,
                    style = typography.meta,
                    color = colors.danger,
                )

                replies.isEmpty() -> Text(
                    text = "这一楼还没有回复。",
                    style = typography.meta,
                    color = colors.inkSecondary,
                )

                else -> replies.forEach { reply ->
                    Row(horizontalArrangement = Arrangement.spacedBy(spacing.s2)) {
                        ThreadAvatar(
                            name = reply.authorName,
                            size = ThreadAvatarSize.Xs,
                            contentDescription = "${reply.authorName} 的头像",
                        )
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Row(horizontalArrangement = Arrangement.spacedBy(spacing.s2)) {
                                Text(
                                    text = reply.authorName,
                                    style = typography.label,
                                    color = colors.ink,
                                )
                                reply.replyToName?.let { ThreadTag(text = "回复 $it") }
                                Text(
                                    text = reply.timeLabel,
                                    style = typography.micro,
                                    color = colors.inkMuted,
                                )
                            }
                            ThreadRichBody(
                                source = reply.body,
                                style = scaleReadingBodyStyle(
                                    typography.postBody,
                                    LocalThreadReading.current.bodyScale,
                                ),
                                color = colors.ink,
                            )
                            if (canCompose) {
                                ThreadButton(
                                    onClick = { onReplyTo(reply) },
                                    text = "回复",
                                    variant = ThreadButtonVariant.Quiet,
                                    size = ThreadButtonSize.Compact,
                                )
                            }
                        }
                    }
                }
            }
            if (error != null && replies.isNotEmpty()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(spacing.s2),
                ) {
                    Text(text = error, style = typography.micro, color = colors.danger)
                    ThreadButton(
                        onClick = onLoadMore,
                        text = "重试",
                        variant = ThreadButtonVariant.Quiet,
                        size = ThreadButtonSize.Compact,
                    )
                }
            }
            if (canCompose) {
                Column(verticalArrangement = Arrangement.spacedBy(spacing.s2)) {
                    if (sheet.targetReplyId != null) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(spacing.s2),
                        ) {
                            ThreadTag(text = "回复 ${sheet.targetAuthor.orEmpty()}")
                            ThreadButton(
                                onClick = onClearTarget,
                                text = "改为回复本楼",
                                variant = ThreadButtonVariant.Quiet,
                                size = ThreadButtonSize.Compact,
                            )
                        }
                    }
                    ThreadTextField(
                        value = sheet.draft,
                        onValueChange = onDraftChanged,
                        label = "回复楼中楼",
                        placeholder = "回复 ${sheet.targetAuthor ?: post?.authorName.orEmpty()}…",
                        error = sheet.error,
                        singleLine = false,
                        enabled = !sheet.sending,
                        imeAction = ImeAction.Send,
                        appearance = ThreadTextFieldAppearance.Boxed,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (loading) ThreadSpinner(size = 14.dp)
                        ThreadButton(
                            onClick = onSend,
                            text = "发送",
                            size = ThreadButtonSize.Compact,
                            loading = sheet.sending,
                            enabled = sheet.draft.isNotBlank() && !sheet.sending,
                        )
                    }
                }
            }
        }
    }
}
