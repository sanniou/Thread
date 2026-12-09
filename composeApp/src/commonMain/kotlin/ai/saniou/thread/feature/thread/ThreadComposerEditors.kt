package ai.saniou.thread.feature.thread

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import ai.saniou.coreui.components.primitives.ThreadIconButton
import ai.saniou.coreui.components.primitives.ThreadIconButtonEmphasis
import ai.saniou.coreui.components.primitives.ThreadIconButtonSize
import ai.saniou.coreui.components.theme.ThreadTheme
import ai.saniou.thread.feature.compose.ComposerEditControls
import ai.saniou.thread.feature.compose.ComposerFieldAppearance
import ai.saniou.thread.feature.compose.ComposerField
import ai.saniou.thread.feature.compose.ComposerFullscreenButton
import ai.saniou.thread.feature.compose.ComposerPerson
import ai.saniou.thread.feature.compose.ComposerTextState
import ai.saniou.thread.feature.compose.ComposerToolAvailability
import ai.saniou.thread.feature.compose.ComposerToolRail
import ai.saniou.thread.feature.compose.ComposerTool
import ai.saniou.thread.feature.compose.composerReplaceTrigger
import ai.saniou.thread.feature.compose.composerTriggerQuery

/** One autocomplete search intent from the caret's `@`/`#` token. */
internal fun syncThreadComposerTrigger(
    typed: ComposerTextState,
    state: ThreadState,
    onEvent: (ThreadEvent) -> Unit,
) {
    val trigger = composerTriggerQuery(typed.text, typed.selection.end)
    when {
        trigger?.isMention == true && state.dialect.supportsMentions ->
            onEvent(ThreadEvent.ComposerPeopleQueryChanged(trigger.query))

        trigger?.isHashtag == true && state.dialect.supportsHashtags ->
            onEvent(ThreadEvent.ComposerTagQueryChanged(trigger.query))

        else -> {
            if (state.composer.peopleQuery.isNotEmpty()) {
                onEvent(ThreadEvent.ComposerPeopleQueryChanged(""))
            }
            if (state.composer.tagQuery.isNotEmpty()) {
                onEvent(ThreadEvent.ComposerTagQueryChanged(""))
            }
        }
    }
}

internal fun pickThreadPerson(
    textState: ComposerTextState,
    person: ComposerPerson,
    state: ThreadState,
    onEvent: (ThreadEvent) -> Unit,
) {
    val edit = composerReplaceTrigger(
        text = textState.text,
        caret = textState.selection.end,
        replacement = "${person.insertText} ",
    )
    textState.apply(edit)
    onEvent(ThreadEvent.DraftChanged(edit.text))
    onEvent(ThreadEvent.ComposerPeopleQueryChanged(""))
}

internal fun pickThreadTag(
    textState: ComposerTextState,
    tag: String,
    state: ThreadState,
    onEvent: (ThreadEvent) -> Unit,
) {
    val edit = composerReplaceTrigger(
        text = textState.text,
        caret = textState.selection.end,
        replacement = "#$tag ",
    )
    textState.apply(edit)
    onEvent(ThreadEvent.DraftChanged(edit.text))
    onEvent(ThreadEvent.ComposerTagQueryChanged(""))
}

/**
 * Full-height dock editor: same buffer and rail, more room.
 *
 * A real `Dialog` so the page below keeps its scroll position; 退出全屏 returns to the dock
 * with the caret where it was.
 */
@Composable
internal fun ThreadComposerFullscreen(
    state: ThreadState,
    textState: ComposerTextState,
    availability: ai.saniou.thread.feature.compose.ComposerToolAvailability,
    quickNonce: Int,
    /** The dock's 内容操作 controls; the pad and the history act on the shared buffer. */
    editControls: ComposerEditControls? = null,
    /** The platform's clipboard refusal, surfaced from the dock's row. */
    clipboardError: String? = null,
    onTool: (ComposerTool) -> Unit,
    onEvent: (ThreadEvent) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = ThreadTheme.colors
    val spacing = ThreadTheme.spacing
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(20.dp)
                .testTag(COMPOSER_FULLSCREEN_TAG),
            verticalArrangement = Arrangement.spacedBy(spacing.s3),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = if (state.composer.isEditing) "编辑" else "回复",
                    style = ThreadTheme.typography.sectionTitle,
                    color = colors.ink,
                    modifier = Modifier.weight(1f),
                )
                ComposerFullscreenButton(fullscreen = true, onClick = onDismiss)
            }
            ComposerField(
                state = textState,
                onTextChange = { onEvent(ThreadEvent.DraftChanged(it)) },
                modifier = Modifier.weight(1f),
                placeholder = "回复主题…",
                enabled = !state.composer.sending,
                appearance = ComposerFieldAppearance.Boxed,
                error = state.composer.error,
                minHeight = 200,
                maxHeight = 5_000,
                contentDescription = "回复内容",
                onValueChange = { typed ->
                    syncThreadComposerTrigger(typed, state, onEvent)
                },
            )
            if (clipboardError != null) {
                Text(
                    text = clipboardError,
                    style = ThreadTheme.typography.meta,
                    color = colors.danger,
                )
            }
            ComposerToolRail(
                availability = availability,
                onTool = onTool,
                quickPanelNonce = quickNonce,
                editControls = editControls,
            ) {
                ThreadIconButton(
                    contentDescription = "发送回复",
                    onClick = { onEvent(ThreadEvent.SendReply) },
                    enabled = state.composer.canSubmit(state.dialect, state.isLocked),
                    loading = state.composer.sending,
                    emphasis = ThreadIconButtonEmphasis.Solid,
                    size = ThreadIconButtonSize.Large,
                ) { Text("➤", style = ThreadTheme.typography.sectionTitle) }
            }
        }
    }
}
