package ai.saniou.thread.feature.social

import ai.saniou.coreui.components.primitives.ThreadAvatar
import ai.saniou.coreui.components.primitives.ThreadAvatarSize
import ai.saniou.coreui.components.primitives.ThreadButton
import ai.saniou.coreui.components.primitives.ThreadButtonSize
import ai.saniou.coreui.components.primitives.ThreadButtonVariant
import ai.saniou.coreui.components.primitives.ThreadDivider
import ai.saniou.coreui.components.primitives.ThreadTextField
import ai.saniou.coreui.components.primitives.ThreadTextFieldAppearance
import ai.saniou.coreui.components.theme.ThreadTheme
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/** Test tag of the inline reply dock. */
const val SOCIAL_REPLY_COMPOSER_TAG = "thread-social-reply-composer"

/** Test tag of the dock's send button. */
const val SOCIAL_REPLY_SEND_TAG = "thread-social-reply-send"

/** Test tag of the dock's body field. */
const val SOCIAL_REPLY_BODY_TAG = "thread-social-reply-body"

/** Test tag of the dock's content-warning field. */
const val SOCIAL_REPLY_WARNING_TAG = "thread-social-reply-warning"

/** Test tag of the inline server error inside the dock. */
const val SOCIAL_REPLY_ERROR_TAG = "thread-social-reply-error"

/** Test tag of one reply action (the post's, or a reply row's). */
fun socialReplyActionTag(id: String): String = "thread-social-reply-action-$id"

/**
 * C36 ComposerDock, social variant — the reply surface of the reading pane.
 *
 * The spec puts replies in a dock pinned above the IME rather than a full composer
 * route (T5: "replies never use it"), and the social detail pane answers one of
 * several targets (the post or any reply row), so the dock names its target and
 * stays open until the server answers or the reader closes it.
 *
 * Nothing here decides state: the draft, the pending flag and the error come from
 * [SocialReplyComposer] through the reducer, and the send button only reports the
 * intent. A reply is rendered by the list only after the server returned it.
 */
@Composable
internal fun SocialReplyComposerDock(
    state: SocialDetailState,
    onEvent: (SocialDetailEvent) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = ThreadTheme.colors
    val spacing = ThreadTheme.spacing
    val typography = ThreadTheme.typography
    val composer = state.composer
    // Two independent gates: the reducer only opens a composer for a reply-capable
    // source, and the dock itself refuses to render otherwise (e.g. if the source's
    // capabilities changed under an open draft).
    if (!composer.isOpen || !state.replySupported) return

    val target = composer.targetAuthor?.takeIf { it.isNotBlank() }
    val counter = "${composer.body.length}/$SocialReplyMaxLength"

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(colors.surface)
            .imePadding()
            .testTag(SOCIAL_REPLY_COMPOSER_TAG),
    ) {
        ThreadDivider()
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = spacing.s5, vertical = spacing.s3),
            verticalArrangement = Arrangement.spacedBy(spacing.s2),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.s3),
            ) {
                ThreadAvatar(
                    name = target ?: "回复",
                    size = ThreadAvatarSize.Sm,
                )
                Text(
                    text = if (target != null) "回复 $target" else "回复这条动态",
                    style = typography.label,
                    color = colors.inkSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = counter,
                    style = typography.numeric,
                    color = if (composer.isOverLimit) colors.danger else colors.inkMuted,
                    maxLines = 1,
                )
                ThreadButton(
                    onClick = { onEvent(SocialDetailEvent.CloseReply) },
                    text = "取消",
                    variant = ThreadButtonVariant.Quiet,
                    size = ThreadButtonSize.Compact,
                    enabled = !composer.sending,
                    contentDescription = "关闭回复",
                )
            }

            // No maxLength here on purpose: silently truncating a draft loses the
            // reader's text. The counter turns danger, submit disables, and the draft
            // stays intact until it fits.
            ThreadTextField(
                value = composer.body,
                onValueChange = { onEvent(SocialDetailEvent.ReplyBodyChanged(it)) },
                modifier = Modifier.testTag(SOCIAL_REPLY_BODY_TAG),
                placeholder = target?.let { "回复 $it…" } ?: "写下你的回复…",
                appearance = ThreadTextFieldAppearance.Composer,
                singleLine = false,
                enabled = !composer.sending,
                imeAction = ImeAction.Default,
                contentDescription = "回复内容",
            )

            if (state.contentWarningsSupported) {
                ThreadTextField(
                    value = composer.contentWarning,
                    onValueChange = { onEvent(SocialDetailEvent.ReplyContentWarningChanged(it)) },
                    modifier = Modifier.testTag(SOCIAL_REPLY_WARNING_TAG),
                    label = "内容警告",
                    placeholder = "可选：折叠正文的提示语",
                    appearance = ThreadTextFieldAppearance.Boxed,
                    singleLine = true,
                    enabled = !composer.sending,
                    contentDescription = "内容警告",
                )
            }

            val error = composer.error
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.s3),
            ) {
                if (error != null) {
                    Text(
                        text = error,
                        style = typography.meta,
                        color = colors.danger,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .weight(1f)
                            .testTag(SOCIAL_REPLY_ERROR_TAG),
                    )
                } else if (composer.isOverLimit) {
                    Text(
                        text = "超出字数上限",
                        style = typography.meta,
                        color = colors.danger,
                        modifier = Modifier.weight(1f),
                    )
                } else {
                    Spacer(Modifier.weight(1f))
                }
                // Sending is the button's own loading state (it swaps the label for a
                // spinner and disables clicks), so the dock never shows two spinners.
                ThreadButton(
                    onClick = { onEvent(SocialDetailEvent.SubmitReply) },
                    text = "发送",
                    modifier = Modifier.testTag(SOCIAL_REPLY_SEND_TAG),
                    variant = ThreadButtonVariant.Primary,
                    size = ThreadButtonSize.Compact,
                    enabled = composer.canSubmit,
                    loading = composer.sending,
                    contentDescription = "发送回复",
                )
            }
        }
    }
}
