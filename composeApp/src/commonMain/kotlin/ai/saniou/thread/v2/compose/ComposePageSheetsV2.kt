package ai.saniou.thread.v2.compose

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import ai.saniou.coreui.v2.patterns.ThreadSheetScaffold
import ai.saniou.coreui.v2.primitives.ThreadButton
import ai.saniou.coreui.v2.primitives.ThreadButtonSize
import ai.saniou.coreui.v2.primitives.ThreadButtonVariant
import ai.saniou.coreui.v2.theme.ThreadThemeV2

/**
 * Page-level modals: the tool sheets and the three standing sheets.
 *
 * Kept out of [ComposePageV2] so the page reads as a form; every action still binds to the
 * same reducer events the inline toolbar uses.
 */
@Composable
internal fun ComposePageSheetsV2(
    sheet: ComposeSheetV2?,
    state: ComposeStateV2,
    textState: ComposerTextStateV2,
    onEvent: (ComposeEventV2) -> Unit,
    onSheetDismiss: () -> Unit,
    onInsert: (String) -> Unit,
    onInsertDate: (String) -> Unit,
    onTool: (ComposerToolV2) -> Unit,
) {
    when (sheet) {
        ComposeSheetV2.Emoji -> ComposerEmojiSheetV2(
            supportsTokens = state.selectedSource?.supportsEmoticonTokens == true,
            onInsert = onInsert,
            onDismiss = onSheetDismiss,
        )

        ComposeSheetV2.Phrases -> ComposerPhrasePanelV2(
            library = state.phrases,
            onLibraryChange = { onEvent(ComposeEventV2.PhrasesChanged(it)) },
            // A phrase is one insertion: close so the reader sees it land in the field.
            onInsert = { onInsert(it); onSheetDismiss() },
            onDismiss = onSheetDismiss,
        )

        ComposeSheetV2.Dice -> ComposerDiceSheetV2(
            onInsert = { onInsert(it); onSheetDismiss() },
            onDismiss = onSheetDismiss,
        )

        ComposeSheetV2.Date -> ComposeDateSheetV2(
            onInsert = onInsertDate,
            onDismiss = onSheetDismiss,
        )

        null -> Unit
    }

    if (state.draftListOpen) {
        ComposeDraftManagerSheetV2(state = state, onEvent = onEvent)
    }
    if (state.warningOpen) {
        ComposeWarningSheetV2(
            onDismiss = { onEvent(ComposeEventV2.WarningDismissed) },
            onConfirm = { onEvent(ComposeEventV2.WarningConfirmed) },
        )
    }
    if (state.fullscreen) {
        ComposeFullscreenOverlayV2(
            state = state,
            textState = textState,
            onEvent = onEvent,
            onTool = onTool,
            onDismiss = { onEvent(ComposeEventV2.ToggleFullscreen) },
        )
    }
    if (state.confirmDiscard) {
        DiscardConfirmV2(
            onDismiss = { onEvent(ComposeEventV2.DiscardDismissed) },
            onConfirm = { onEvent(ComposeEventV2.DiscardConfirmed) },
        )
    }
}

@Composable
private fun DiscardConfirmV2(
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    val colors = ThreadThemeV2.colors
    val spacing = ThreadThemeV2.spacing
    val typography = ThreadThemeV2.typography

    ThreadSheetScaffold(
        title = "放弃未发布的内容？",
        onDismiss = onDismiss,
        actions = {
            ThreadButton(
                onClick = onDismiss,
                text = "继续编辑",
                variant = ThreadButtonVariant.Quiet,
                size = ThreadButtonSize.Compact,
            )
            ThreadButton(
                onClick = onConfirm,
                text = "放弃",
                variant = ThreadButtonVariant.Destructive,
                size = ThreadButtonSize.Compact,
            )
        },
    ) {
        Text(
            text = "已输入的内容会保存为本机草稿（若本机提供草稿存储），下次打开这个版块可以继续编辑。",
            style = typography.uiBody,
            color = colors.inkSecondary,
            modifier = Modifier.padding(bottom = spacing.s4),
        )
        Spacer(Modifier.height(spacing.s2))
    }
}
