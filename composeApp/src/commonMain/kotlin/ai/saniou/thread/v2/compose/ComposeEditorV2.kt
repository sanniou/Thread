package ai.saniou.thread.v2.compose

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
import ai.saniou.coreui.v2.primitives.ThreadButton
import ai.saniou.coreui.v2.primitives.ThreadButtonSize
import ai.saniou.coreui.v2.primitives.ThreadButtonVariant
import ai.saniou.coreui.v2.primitives.ThreadProgressBar
import ai.saniou.coreui.v2.primitives.ThreadTextField
import ai.saniou.coreui.v2.theme.ThreadThemeV2

@Composable
internal fun ComposeTitleFieldV2(
    state: ComposeStateV2,
    onEvent: (ComposeEventV2) -> Unit,
) {
    ThreadTextField(
        value = state.title,
        onValueChange = { onEvent(ComposeEventV2.TitleChanged(it)) },
        label = "标题",
        placeholder = "给主题起一个标题",
        error = state.validation.title,
        enabled = !state.submitting,
        maxLength = ComposeLimitsV2.TITLE_MAX_LENGTH,
        fieldModifier = Modifier.testTag(COMPOSE_TITLE_FIELD_TAG),
    )
}

/**
 * Body editor of the new-topic page.
 *
 * The input is a [ComposerTextStateV2] (real caret/selection) so the tool rail edits the field
 * itself. Autocomplete is driven from the caret (`@`/`#` token), not from a second text copy.
 */
@Composable
internal fun ComposeBodySectionV2(
    state: ComposeStateV2,
    onEvent: (ComposeEventV2) -> Unit,
    textState: ComposerTextStateV2,
    onTool: (ComposerToolV2) -> Unit,
    quickPanelNonce: Int = 0,
    /** 撤销/重做/剪切/复制/粘贴 + 光标方向键盘 over [textState]. */
    editControls: ComposerEditControlsV2? = null,
    /** The platform's clipboard refusal, shown under the rail instead of being swallowed. */
    clipboardError: String? = null,
) {
    val colors = ThreadThemeV2.colors
    val spacing = ThreadThemeV2.spacing
    val typography = ThreadThemeV2.typography

    Column(verticalArrangement = Arrangement.spacedBy(spacing.s1)) {
        ComposerFieldV2(
            state = textState,
            onTextChange = { onEvent(ComposeEventV2.BodyChanged(it)) },
            label = "正文",
            placeholder = "写点什么…",
            enabled = !state.submitting,
            appearance = ComposerFieldAppearanceV2.Boxed,
            error = state.validation.body,
            minHeight = 120,
            maxHeight = 320,
            contentDescription = "正文",
            fieldModifier = Modifier.testTag(COMPOSE_BODY_FIELD_TAG),
            onValueChange = { typed ->
                syncComposerTriggerV2(typed, state, onEvent)
            },
        )
        if (state.people.isNotEmpty() || state.tagSuggestions.isNotEmpty() ||
            state.peopleQuery.isNotBlank() || state.tagQuery.isNotBlank()
        ) {
            ComposerSuggestionBarV2(
                people = state.people,
                tags = state.tagSuggestions,
                onPerson = { person ->
                    applyComposerTriggerV2(
                        textState = textState,
                        replacement = "${person.insertText} ",
                        state = state,
                        onEvent = onEvent,
                    )
                },
                onTag = { tag ->
                    applyComposerTriggerV2(
                        textState = textState,
                        replacement = "#$tag ",
                        state = state,
                        onEvent = onEvent,
                    )
                },
            )
        }
        ComposerToolRailV2(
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
        ComposeAttachmentAddButtonV2(state = state, onEvent = onEvent)
        ComposeAttachmentListV2(state = state, onEvent = onEvent)
        if (state.showsUploadProgress) {
            ComposeUploadProgressV2(state = state)
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (state.draftStatusLabel.isNotBlank()) {
                Text(
                    text = state.draftStatusLabel,
                    style = typography.meta,
                    color = if (state.draftStatus == ComposeDraftStatusV2.Error) {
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
                    onClick = { onEvent(ComposeEventV2.ClearDraft) },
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
internal fun syncComposerTriggerV2(
    typed: ComposerTextStateV2,
    state: ComposeStateV2,
    onEvent: (ComposeEventV2) -> Unit,
) {
    val trigger = composerTriggerQueryV2(typed.text, typed.selection.end)
    when {
        trigger?.isMention == true && state.selectedSource?.supportsMentions == true ->
            onEvent(ComposeEventV2.PeopleQueryChanged(trigger.query))

        trigger?.isHashtag == true && state.selectedSource?.supportsHashtags == true ->
            onEvent(ComposeEventV2.TagQueryChanged(trigger.query))

        else -> {
            if (state.peopleQuery.isNotEmpty()) onEvent(ComposeEventV2.PeopleQueryChanged(""))
            if (state.tagQuery.isNotEmpty()) onEvent(ComposeEventV2.TagQueryChanged(""))
        }
    }
}

/** Replaces the open `@`/`#token` with a picked candidate and closes the suggestion row. */
internal fun applyComposerTriggerV2(
    textState: ComposerTextStateV2,
    replacement: String,
    state: ComposeStateV2,
    onEvent: (ComposeEventV2) -> Unit,
) {
    val edit = composerReplaceTriggerV2(
        text = textState.text,
        caret = textState.selection.end,
        replacement = replacement,
    )
    textState.apply(edit)
    onEvent(ComposeEventV2.BodyChanged(edit.text))
    if (state.peopleQuery.isNotEmpty()) onEvent(ComposeEventV2.PeopleQueryChanged(""))
    if (state.tagQuery.isNotEmpty()) onEvent(ComposeEventV2.TagQueryChanged(""))
}

/**
 * The visible add-file affordance of the new-topic form.
 *
 * The tool rail also has an attachment button, but the list must say what it does even
 * while the rail is scrolled away: the label carries the real count and the source limit.
 */
@Composable
private fun ComposeAttachmentAddButtonV2(
    state: ComposeStateV2,
    onEvent: (ComposeEventV2) -> Unit,
) {
    if (!state.supportsAttachments()) return
    val spacing = ThreadThemeV2.spacing
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.s2),
    ) {
        ThreadButton(
            onClick = { onEvent(ComposeEventV2.PickAttachment) },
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
                onClick = { onEvent(ComposeEventV2.PickMedia) },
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
 * disabled for both because [ComposeStateV2.uploading] gates [ComposeStateV2.canSubmit].
 */
@Composable
private fun ComposeUploadProgressV2(state: ComposeStateV2) {
    val colors = ThreadThemeV2.colors
    val spacing = ThreadThemeV2.spacing
    val typography = ThreadThemeV2.typography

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
                    text = "${attachmentSizeLabelV2((state.uploadedBytes ?: 0).toInt())} / " +
                        attachmentSizeLabelV2(total.toInt()),
                    style = typography.numeric,
                    color = colors.inkMuted,
                )
            }
        }
        ThreadProgressBar(fraction = state.uploadFraction)
    }
}
