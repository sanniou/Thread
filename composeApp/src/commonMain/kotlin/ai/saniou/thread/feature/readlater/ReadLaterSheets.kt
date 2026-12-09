package ai.saniou.thread.feature.readlater

import ai.saniou.coreui.v2.patterns.ThreadSheetScaffold
import ai.saniou.coreui.v2.primitives.ThreadButton
import ai.saniou.coreui.v2.primitives.ThreadButtonSize
import ai.saniou.coreui.v2.primitives.ThreadButtonVariant
import ai.saniou.coreui.v2.theme.ThreadThemeV2
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag

internal const val READ_LATER_REMOVE_SHEET_TAG = "thread-read-later-remove-sheet"

/**
 * Remove-one confirmation. The copy names exactly what happens: the pointer row
 * is deleted; the topic/article itself is untouched.
 */
@Composable
internal fun ReadLaterRemoveSheet(
    state: ReadLaterState,
    onEvent: (ReadLaterEvent) -> Unit,
) {
    val pending = state.pendingRemovalId?.let(state::row) ?: return
    ThreadSheetScaffold(
        title = "移出稍后读？",
        subtitle = pending.item.title,
        onDismiss = { onEvent(ReadLaterEvent.CancelRemove) },
        dismissContentDescription = "取消移除",
        modifier = Modifier.testTag(READ_LATER_REMOVE_SHEET_TAG),
        actions = {
            ThreadButton(
                onClick = { onEvent(ReadLaterEvent.CancelRemove) },
                text = "取消",
                variant = ThreadButtonVariant.Quiet,
                size = ThreadButtonSize.Compact,
            )
            ThreadButton(
                onClick = { onEvent(ReadLaterEvent.ConfirmRemove) },
                text = "移出",
                variant = ThreadButtonVariant.Destructive,
                size = ThreadButtonSize.Compact,
            )
        },
    ) {
        Text(
            text = "这条稍后读会从本机移除，帖子或文章本身不会被删除。",
            style = ThreadThemeV2.typography.uiBody,
            color = ThreadThemeV2.colors.inkSecondary,
            modifier = Modifier.padding(
                horizontal = ThreadThemeV2.spacing.s6,
                vertical = ThreadThemeV2.spacing.s4,
            ),
        )
    }
}
