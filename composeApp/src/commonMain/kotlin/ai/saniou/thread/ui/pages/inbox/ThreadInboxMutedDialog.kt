package ai.saniou.thread.ui.pages.inbox

import ai.saniou.coreui.design.primitives.ThreadButton
import ai.saniou.coreui.design.primitives.ThreadButtonSize
import ai.saniou.coreui.design.primitives.ThreadButtonVariant
import ai.saniou.coreui.design.primitives.ThreadDialog
import ai.saniou.coreui.design.tokens.ThreadTheme
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable

/**
 * Confirms clearing the mute of one source.
 *
 * The inbox stores mute as a per-source preference (`InboxSourcePreferenceEntity`), so
 * the only honest way to clear a row's 已静音 badge is to unmute that source. The dialog
 * deliberately does not print the raw `sourceId`: the row surfaces never expose storage
 * ids, and the inbox dependencies carry no display name for a source.
 */
@Composable
internal fun InboxUnmuteDialog(
    visible: Boolean,
    busy: Boolean,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    ThreadDialog(
        visible = visible,
        onDismiss = { if (!busy) onDismiss() },
        title = "取消静音？",
        actions = {
            ThreadButton(
                text = "取消",
                onClick = onDismiss,
                enabled = !busy,
                variant = ThreadButtonVariant.Ghost,
                size = ThreadButtonSize.Small,
            )
            ThreadButton(
                text = "取消静音",
                onClick = onConfirm,
                loading = busy,
                variant = ThreadButtonVariant.Secondary,
                size = ThreadButtonSize.Small,
            )
        },
    ) {
        BasicText(
            text = "该来源的新消息会重新出现在消息箱里，已静音的行也会恢复为普通行。",
            style = ThreadTheme.typography.body.copy(color = ThreadTheme.colors.inkSecondary),
        )
    }
}
