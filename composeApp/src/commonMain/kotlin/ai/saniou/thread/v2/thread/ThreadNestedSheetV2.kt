package ai.saniou.thread.v2.thread

import ai.saniou.coreui.v2.content.ThreadRichBodyV2
import ai.saniou.coreui.v2.patterns.ThreadSheetScaffold
import ai.saniou.coreui.v2.primitives.ThreadAvatar
import ai.saniou.coreui.v2.primitives.ThreadAvatarSizeV2
import ai.saniou.coreui.v2.primitives.ThreadButton
import ai.saniou.coreui.v2.primitives.ThreadButtonSize
import ai.saniou.coreui.v2.primitives.ThreadButtonVariant
import ai.saniou.coreui.v2.primitives.ThreadSpinner
import ai.saniou.coreui.v2.primitives.ThreadTag
import ai.saniou.coreui.v2.primitives.ThreadTextField
import ai.saniou.coreui.v2.primitives.ThreadTextFieldAppearanceV2
import ai.saniou.coreui.v2.theme.ThreadThemeV2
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
 * `sendReply` port with [ReplyDraftV2.replyToPostId] set, which is what the connector maps to
 * the source's sub-reply field.
 */
@Composable
internal fun ThreadNestedSheetV2(
    post: ThreadPostV2?,
    sheet: ThreadNestedSheetV2,
    replies: List<ThreadNestedReplyV2>,
    loading: Boolean,
    error: String?,
    canCompose: Boolean,
    onDismiss: () -> Unit,
    onReplyTo: (ThreadNestedReplyV2) -> Unit,
    onClearTarget: () -> Unit,
    onLoadMore: () -> Unit,
    onDraftChanged: (String) -> Unit,
    onSend: () -> Unit,
    /** 查看原帖 / 在浏览器打开; null when the source delivered no link for this floor. */
    onOpenExternal: (() -> Unit)? = null,
) {
    val colors = ThreadThemeV2.colors
    val spacing = ThreadThemeV2.spacing
    val typography = ThreadThemeV2.typography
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
                            size = ThreadAvatarSizeV2.Xs,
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
                            ThreadRichBodyV2(
                                source = reply.body,
                                style = scaleReadingBodyStyleV2(
                                    typography.postBody,
                                    LocalThreadReadingV2.current.bodyScale,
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
                        appearance = ThreadTextFieldAppearanceV2.Boxed,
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
