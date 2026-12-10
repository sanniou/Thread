package ai.saniou.thread.feature.compose

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import ai.saniou.coreui.components.primitives.ThreadButton
import ai.saniou.coreui.components.primitives.ThreadButtonSize
import ai.saniou.coreui.components.primitives.ThreadButtonVariant
import ai.saniou.coreui.components.primitives.ThreadProgressBar
import ai.saniou.coreui.components.primitives.ThreadTextField
import ai.saniou.coreui.components.theme.ThreadTheme

@Composable
internal fun ComposeTitleField(
    state: ComposeState,
    onEvent: (ComposeEvent) -> Unit,
) {
    ThreadTextField(
        value = state.title,
        onValueChange = { onEvent(ComposeEvent.TitleChanged(it)) },
        label = "标题",
        placeholder = "给主题起一个标题",
        error = state.validation.title,
        enabled = !state.submitting,
        maxLength = ComposeLimits.TITLE_MAX_LENGTH,
        fieldModifier = Modifier.testTag(COMPOSE_TITLE_FIELD_TAG),
    )
}

/**
 * Body editor of the new-topic page.
 *
 * The input is a [ComposerTextState] (real caret/selection) so the tool rail edits the field
 * itself. Autocomplete is driven from the caret (`@`/`#` token), not from a second text copy.
 */
@Composable
internal fun ComposeBodySection(
    state: ComposeState,
    onEvent: (ComposeEvent) -> Unit,
    textState: ComposerTextState,
    onTool: (ComposerTool) -> Unit,
    quickPanelNonce: Int = 0,
    /** 撤销/重做/剪切/复制/粘贴 + 光标方向键盘 over [textState]. */
    editControls: ComposerEditControls? = null,
    /** The platform's clipboard refusal, shown under the rail instead of being swallowed. */
    clipboardError: String? = null,
) {
    val colors = ThreadTheme.colors
    val spacing = ThreadTheme.spacing
    val typography = ThreadTheme.typography

    Column(verticalArrangement = Arrangement.spacedBy(spacing.s1)) {
        ComposerField(
            state = textState,
            onTextChange = { onEvent(ComposeEvent.BodyChanged(it)) },
            label = "正文",
            placeholder = "写点什么…",
            enabled = !state.submitting,
            appearance = ComposerFieldAppearance.Boxed,
            error = state.validation.body,
            minHeight = 120,
            maxHeight = 320,
            contentDescription = "正文",
            fieldModifier = Modifier.testTag(COMPOSE_BODY_FIELD_TAG),
            onValueChange = { typed ->
                syncComposerTrigger(typed, state, onEvent)
            },
        )
        if (state.people.isNotEmpty() || state.tagSuggestions.isNotEmpty() ||
            state.peopleQuery.isNotBlank() || state.tagQuery.isNotBlank()
        ) {
            ComposerSuggestionBar(
                people = state.people,
                tags = state.tagSuggestions,
                onPerson = { person ->
                    applyComposerTrigger(
                        textState = textState,
                        replacement = "${person.insertText} ",
                        state = state,
                        onEvent = onEvent,
                    )
                },
                onTag = { tag ->
                    applyComposerTrigger(
                        textState = textState,
                        replacement = "#$tag ",
                        state = state,
                        onEvent = onEvent,
                    )
                },
            )
        }
        ComposerToolRail(
            availability = state.toolAvailability,
            onTool = onTool,
            quickPanelNonce = quickPanelNonce,
            editControls = editControls,
        ) {
            Text(
                text = state.characterCountLabel,
                style = typography.numeric,
                color = if (state.overLimit) colors.danger else colors.inkMuted,
            )
        }
        if (clipboardError != null) {
            Text(
                text = clipboardError,
                style = typography.meta,
                color = colors.danger,
            )
        }
        if (state.bodyMinLength > 0 && state.body.length < state.bodyMinLength &&
            state.body.isNotEmpty()
        ) {
            Text(
                text = "至少还需 ${state.bodyMinLength - state.body.length} 字",
                style = typography.micro,
                color = colors.inkMuted,
            )
        }
        ComposeAttachmentAddButton(state = state, onEvent = onEvent)
        ComposeAttachmentList(state = state, onEvent = onEvent)
        if (state.showsUploadProgress) {
            ComposeUploadProgress(state = state)
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (state.draftStatusLabel.isNotBlank()) {
                Text(
                    text = state.draftStatusLabel,
                    style = typography.meta,
                    color = if (
                        state.draftStatus == ComposeDraftStatus.Error ||
                        state.draftStatus == ComposeDraftStatus.Conflict
                    ) {
                        colors.danger
                    } else {
                        colors.inkMuted
                    },
                    modifier = Modifier.weight(1f),
                )
            } else {
                Spacer(Modifier.weight(1f))
            }
            if (state.hasDraftContent && !state.submitting) {
                ThreadButton(
                    onClick = { onEvent(ComposeEvent.ClearDraft) },
                    text = "清除草稿",
                    variant = ThreadButtonVariant.Quiet,
                    size = ThreadButtonSize.Compact,
                )
            }
        }
    }
}

/**
 * Schedules one autocomplete search from the caret's token.
 *
 * Called on every keystroke; the store cancels the previous job and debounces, so this only
 * describes the intent. A null/blank token clears both result lists.
 */
internal fun syncComposerTrigger(
    typed: ComposerTextState,
    state: ComposeState,
    onEvent: (ComposeEvent) -> Unit,
) {
    val trigger = composerTriggerQuery(typed.text, typed.selection.end)
    when {
        trigger?.isMention == true && state.selectedSource?.supportsMentions == true ->
            onEvent(ComposeEvent.PeopleQueryChanged(trigger.query))

        trigger?.isHashtag == true && state.selectedSource?.supportsHashtags == true ->
            onEvent(ComposeEvent.TagQueryChanged(trigger.query))

        else -> {
            if (state.peopleQuery.isNotEmpty()) onEvent(ComposeEvent.PeopleQueryChanged(""))
            if (state.tagQuery.isNotEmpty()) onEvent(ComposeEvent.TagQueryChanged(""))
        }
    }
}

/** Replaces the open `@`/`#token` with a picked candidate and closes the suggestion row. */
internal fun applyComposerTrigger(
    textState: ComposerTextState,
    replacement: String,
    state: ComposeState,
    onEvent: (ComposeEvent) -> Unit,
) {
    val edit = composerReplaceTrigger(
        text = textState.text,
        caret = textState.selection.end,
        replacement = replacement,
    )
    textState.apply(edit)
    onEvent(ComposeEvent.BodyChanged(edit.text))
    if (state.peopleQuery.isNotEmpty()) onEvent(ComposeEvent.PeopleQueryChanged(""))
    if (state.tagQuery.isNotEmpty()) onEvent(ComposeEvent.TagQueryChanged(""))
}

/**
 * The visible add-file affordance of the new-topic form.
 *
 * The tool rail also has an attachment button, but the list must say what it does even
 * while the rail is scrolled away: the label carries the real count and the source limit.
 */
@Composable
private fun ComposeAttachmentAddButton(
    state: ComposeState,
    onEvent: (ComposeEvent) -> Unit,
) {
    if (!state.supportsAttachments()) return
    val spacing = ThreadTheme.spacing
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.s2),
    ) {
        ThreadButton(
            onClick = { onEvent(ComposeEvent.PickAttachment) },
            text = when {
                !state.canAddAttachment && state.attachments.isNotEmpty() ->
                    "附件已达上限（${state.attachments.size}/${state.attachmentLimit}）"

                state.attachments.isEmpty() -> "添加附件"
                else -> "继续添加（${state.attachments.size}/${state.attachmentLimit}）"
            },
            variant = ThreadButtonVariant.Secondary,
            size = ThreadButtonSize.Compact,
            enabled = !state.submitting && state.canAddAttachment,
        )
        if (state.supportsMedia()) {
            ThreadButton(
                onClick = { onEvent(ComposeEvent.PickMedia) },
                text = "添加视频/音频",
                variant = ThreadButtonVariant.Quiet,
                size = ThreadButtonSize.Compact,
                enabled = !state.submitting && state.canAddAttachment,
            )
        }
    }
}

/**
 * Honest upload state: a determinate bar only when the transport reported a byte
 * length, otherwise the indeterminate bar with the same "上传中" label. Submit stays
 * disabled for both because [ComposeState.uploading] gates [ComposeState.canSubmit].
 */
@Composable
private fun ComposeUploadProgress(state: ComposeState) {
    val colors = ThreadTheme.colors
    val spacing = ThreadTheme.spacing
    val typography = ThreadTheme.typography

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag(COMPOSE_UPLOAD_TAG),
        verticalArrangement = Arrangement.spacedBy(spacing.s1),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = state.uploadLabel,
                style = typography.meta,
                color = colors.inkMuted,
                modifier = Modifier.weight(1f),
            )
            state.uploadTotalBytes?.takeIf { it > 0 }?.let { total ->
                Text(
                    text = "${attachmentSizeLabel((state.uploadedBytes ?: 0).toInt())} / " +
                        attachmentSizeLabel(total.toInt()),
                    style = typography.numeric,
                    color = colors.inkMuted,
                )
            }
        }
        ThreadProgressBar(fraction = state.uploadFraction)
    }
}
