package ai.saniou.thread.feature.compose

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import ai.saniou.coreui.components.patterns.ThreadSheetScaffold
import ai.saniou.coreui.components.primitives.ThreadButton
import ai.saniou.coreui.components.primitives.ThreadButtonSize
import ai.saniou.coreui.components.primitives.ThreadButtonVariant
import ai.saniou.coreui.components.theme.ThreadTheme

/**
 * Page-level modals: the tool sheets and the three standing sheets.
 *
 * Kept out of [ComposePage] so the page reads as a form; every action still binds to the
 * same reducer events the inline toolbar uses.
 */
@Composable
internal fun ComposePageSheets(
    sheet: ComposeSheet?,
    state: ComposeState,
    textState: ComposerTextState,
    onEvent: (ComposeEvent) -> Unit,
    onSheetDismiss: () -> Unit,
    onInsert: (String) -> Unit,
    onInsertDate: (String) -> Unit,
    onTool: (ComposerTool) -> Unit,
) {
    when (sheet) {
        ComposeSheet.Emoji -> ComposerEmojiSheet(
            supportsTokens = state.selectedSource?.supportsEmoticonTokens == true,
            onInsert = onInsert,
            onDismiss = onSheetDismiss,
        )

        ComposeSheet.Phrases -> ComposerPhrasePanel(
            library = state.phrases,
            onLibraryChange = { onEvent(ComposeEvent.PhrasesChanged(it)) },
            // A phrase is one insertion: close so the reader sees it land in the field.
            onInsert = { onInsert(it); onSheetDismiss() },
            onDismiss = onSheetDismiss,
        )

        ComposeSheet.Dice -> ComposerDiceSheet(
            onInsert = { onInsert(it); onSheetDismiss() },
            onDismiss = onSheetDismiss,
        )

        ComposeSheet.Date -> ComposeDateSheet(
            onInsert = onInsertDate,
            onDismiss = onSheetDismiss,
        )

        null -> Unit
    }

    if (state.draftListOpen) {
        ComposeDraftManagerSheet(state = state, onEvent = onEvent)
    }
    state.draftConflict?.let { conflict ->
        ComposeDraftConflictSheet(conflict = conflict, onEvent = onEvent)
    }
    if (state.warningOpen) {
        ComposeWarningSheet(
            onDismiss = { onEvent(ComposeEvent.WarningDismissed) },
            onConfirm = { onEvent(ComposeEvent.WarningConfirmed) },
        )
    }
    if (state.fullscreen) {
        ComposeFullscreenOverlay(
            state = state,
            textState = textState,
            onEvent = onEvent,
            onTool = onTool,
            onDismiss = { onEvent(ComposeEvent.ToggleFullscreen) },
        )
    }
    if (state.confirmDiscard) {
        DiscardConfirm(
            onDismiss = { onEvent(ComposeEvent.DiscardDismissed) },
            onConfirm = { onEvent(ComposeEvent.DiscardConfirmed) },
        )
    }
}

@Composable
private fun DiscardConfirm(
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    val colors = ThreadTheme.colors
    val spacing = ThreadTheme.spacing
    val typography = ThreadTheme.typography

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
