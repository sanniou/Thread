package ai.saniou.thread.v2.thread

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
import ai.saniou.coreui.v2.primitives.ThreadIconButton
import ai.saniou.coreui.v2.primitives.ThreadIconButtonEmphasisV2
import ai.saniou.coreui.v2.primitives.ThreadIconButtonSizeV2
import ai.saniou.coreui.v2.theme.ThreadThemeV2
import ai.saniou.thread.v2.compose.ComposerEditControlsV2
import ai.saniou.thread.v2.compose.ComposerFieldAppearanceV2
import ai.saniou.thread.v2.compose.ComposerFieldV2
import ai.saniou.thread.v2.compose.ComposerFullscreenButtonV2
import ai.saniou.thread.v2.compose.ComposerPersonV2
import ai.saniou.thread.v2.compose.ComposerTextStateV2
import ai.saniou.thread.v2.compose.ComposerToolAvailabilityV2
import ai.saniou.thread.v2.compose.ComposerToolRailV2
import ai.saniou.thread.v2.compose.ComposerToolV2
import ai.saniou.thread.v2.compose.composerReplaceTriggerV2
import ai.saniou.thread.v2.compose.composerTriggerQueryV2

/** One autocomplete search intent from the caret's `@`/`#` token. */
internal fun syncThreadComposerTriggerV2(
    typed: ComposerTextStateV2,
    state: ThreadStateV2,
    onEvent: (ThreadEventV2) -> Unit,
) {
    val trigger = composerTriggerQueryV2(typed.text, typed.selection.end)
    when {
        trigger?.isMention == true && state.dialect.supportsMentions ->
            onEvent(ThreadEventV2.ComposerPeopleQueryChanged(trigger.query))

        trigger?.isHashtag == true && state.dialect.supportsHashtags ->
            onEvent(ThreadEventV2.ComposerTagQueryChanged(trigger.query))

        else -> {
            if (state.composer.peopleQuery.isNotEmpty()) {
                onEvent(ThreadEventV2.ComposerPeopleQueryChanged(""))
            }
            if (state.composer.tagQuery.isNotEmpty()) {
                onEvent(ThreadEventV2.ComposerTagQueryChanged(""))
            }
        }
    }
}

internal fun pickThreadPerson(
    textState: ComposerTextStateV2,
    person: ComposerPersonV2,
    state: ThreadStateV2,
    onEvent: (ThreadEventV2) -> Unit,
) {
    val edit = composerReplaceTriggerV2(
        text = textState.text,
        caret = textState.selection.end,
        replacement = "${person.insertText} ",
    )
    textState.apply(edit)
    onEvent(ThreadEventV2.DraftChanged(edit.text))
    onEvent(ThreadEventV2.ComposerPeopleQueryChanged(""))
}

internal fun pickThreadTag(
    textState: ComposerTextStateV2,
    tag: String,
    state: ThreadStateV2,
    onEvent: (ThreadEventV2) -> Unit,
) {
    val edit = composerReplaceTriggerV2(
        text = textState.text,
        caret = textState.selection.end,
        replacement = "#$tag ",
    )
    textState.apply(edit)
    onEvent(ThreadEventV2.DraftChanged(edit.text))
    onEvent(ThreadEventV2.ComposerTagQueryChanged(""))
}

/**
 * Full-height dock editor: same buffer and rail, more room.
 *
 * A real `Dialog` so the page below keeps its scroll position; 退出全屏 returns to the dock
 * with the caret where it was.
 */
@Composable
internal fun ThreadComposerFullscreenV2(
    state: ThreadStateV2,
    textState: ComposerTextStateV2,
    availability: ai.saniou.thread.v2.compose.ComposerToolAvailabilityV2,
    quickNonce: Int,
    /** The dock's 内容操作 controls; the pad and the history act on the shared buffer. */
    editControls: ComposerEditControlsV2? = null,
    /** The platform's clipboard refusal, surfaced from the dock's row. */
    clipboardError: String? = null,
    onTool: (ComposerToolV2) -> Unit,
    onEvent: (ThreadEventV2) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = ThreadThemeV2.colors
    val spacing = ThreadThemeV2.spacing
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
                    style = ThreadThemeV2.typography.sectionTitle,
                    color = colors.ink,
                    modifier = Modifier.weight(1f),
                )
                ComposerFullscreenButtonV2(fullscreen = true, onClick = onDismiss)
            }
            ComposerFieldV2(
                state = textState,
                onTextChange = { onEvent(ThreadEventV2.DraftChanged(it)) },
                modifier = Modifier.weight(1f),
                placeholder = "回复主题…",
                enabled = !state.composer.sending,
                appearance = ComposerFieldAppearanceV2.Boxed,
                error = state.composer.error,
                minHeight = 200,
                maxHeight = 5_000,
                contentDescription = "回复内容",
                onValueChange = { typed ->
                    syncThreadComposerTriggerV2(typed, state, onEvent)
                },
            )
            if (clipboardError != null) {
                Text(
                    text = clipboardError,
                    style = ThreadThemeV2.typography.meta,
                    color = colors.danger,
                )
            }
            ComposerToolRailV2(
                availability = availability,
                onTool = onTool,
                quickPanelNonce = quickNonce,
                editControls = editControls,
            ) {
                ThreadIconButton(
                    contentDescription = "发送回复",
                    onClick = { onEvent(ThreadEventV2.SendReply) },
                    enabled = state.composer.canSubmit(state.dialect, state.isLocked),
                    loading = state.composer.sending,
                    emphasis = ThreadIconButtonEmphasisV2.Solid,
                    size = ThreadIconButtonSizeV2.Large,
                ) { Text("➤", style = ThreadThemeV2.typography.sectionTitle) }
            }
        }
    }
}
