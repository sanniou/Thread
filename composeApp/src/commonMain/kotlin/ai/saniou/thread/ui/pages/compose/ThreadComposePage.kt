package ai.saniou.thread.ui.pages.compose

import ai.saniou.coreui.design.primitives.ThreadButton
import ai.saniou.coreui.design.primitives.ThreadButtonSize
import ai.saniou.coreui.design.primitives.ThreadButtonVariant
import ai.saniou.coreui.design.primitives.ThreadField
import ai.saniou.coreui.design.primitives.ThreadFieldType
import ai.saniou.coreui.design.primitives.ThreadHairline
import ai.saniou.coreui.design.primitives.ThreadToolbar
import ai.saniou.coreui.design.tokens.ThreadTheme
import ai.saniou.thread.domain.model.forum.PostAttachment
import ai.saniou.thread.domain.model.forum.PostPollDraft
import ai.saniou.thread.domain.model.forum.isSameFileAs
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import kotlin.time.Clock
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Quiet window before an edit is written to the host's draft store. */
private const val DRAFT_DEBOUNCE_MS: Long = 800L

/**
 * 发新帖 / 编辑器 (contract §7 Composer).
 *
 * Real data only: the page edits a buffer, sends it through [ThreadComposeDependencies.onSubmit]
 * and shows the failure's own message. It does not load or invent a draft; restoring one is the
 * host's call, and an absent attachment picker simply removes the add tile.
 *
 * Rules worth knowing:
 * - 发布 needs a non-blank title and body, no title/body limit violation, a complete poll when
 *   one is open, and no in-flight submit. A blank poll is incomplete by design.
 * - Drafts autosave 800 ms after the last edit, and only after the first edit. Emptied forms
 *   delete the stored copy instead of saving `""`. 取消 flushes the pending buffer before it
 *   hands control back to [ThreadComposeDependencies.onCancel].
 * - A successful publish discards the draft and calls [onPublished]; the page does not paint a
 *   fake success state of its own.
 * - Ctrl/Cmd+Enter publishes from any field, matching the reader dock.
 *
 * @param onPublished called after the host's submit succeeded and the draft was cleared. The
 *   host closes the page here; calling it twice is impossible because the form is then frozen.
 */
@Composable
fun ThreadComposePage(
    dependencies: ThreadComposeDependencies,
    modifier: Modifier = Modifier,
    onPublished: () -> Unit = {},
) {
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val spacing = ThreadTheme.spacing
    val scope = rememberCoroutineScope()
    // Reset the buffer only when the target changes, not when the host re-creates the
    // dependency object (and its callbacks) on a later recomposition.
    val editorKey = dependencies.sourceId to dependencies.channelId
    val bodyFocus = remember { FocusRequester() }
    val scrollState = rememberScrollState()

    var title by remember(editorKey) { mutableStateOf("") }
    var bodyValue by remember(editorKey) { mutableStateOf(TextFieldValue("")) }
    var attachments by remember(editorKey) { mutableStateOf(emptyList<PostAttachment>()) }
    var poll by remember(editorKey) { mutableStateOf<PostPollDraft?>(null) }
    var edited by remember(editorKey) { mutableStateOf(false) }
    var submitting by remember(editorKey) { mutableStateOf(false) }
    var published by remember(editorKey) { mutableStateOf(false) }
    var submitError by remember(editorKey) { mutableStateOf<String?>(null) }
    var attachmentError by remember(editorKey) { mutableStateOf<String?>(null) }
    var pickingAttachment by remember(editorKey) { mutableStateOf(false) }
    var emojiOpen by remember(editorKey) { mutableStateOf(false) }
    var closing by remember(editorKey) { mutableStateOf(false) }
    var draftStatus by remember(editorKey) { mutableStateOf<DraftStatus>(DraftStatus.Idle) }
    var hasSavedDraft by remember(editorKey) { mutableStateOf(false) }
    var lastSavedDraft by remember(editorKey) { mutableStateOf<ComposeDraftState?>(null) }

    val draftPayload = ComposeDraftState(
        sourceId = dependencies.sourceId,
        channelId = dependencies.channelId,
        channelName = dependencies.channelName,
        title = title,
        body = bodyValue.text,
        attachments = attachments,
        poll = poll,
    )
    val titleTooLong = title.length > ComposeLimits.TITLE_MAX_LENGTH
    val counterLimit = dependencies.maxBodyLength
    val bodyOverLimit = counterLimit != null && bodyValue.text.length > counterLimit
    val pollIssue = composePollIssue(poll)
    val canPublish = title.isNotBlank() &&
        bodyValue.text.isNotBlank() &&
        !titleTooLong &&
        !bodyOverLimit &&
        pollIssue == null &&
        !submitting &&
        !published &&
        !closing &&
        !pickingAttachment

    val counterContent: (@Composable () -> Unit)? = if (
        counterLimit != null &&
        counterLimit - bodyValue.text.length <= ComposeLimits.COUNTER_PROXIMITY
    ) {
        {
            BasicText(
                text = "${bodyValue.text.length}/$counterLimit",
                style = typography.meta.copy(
                    color = if (bodyOverLimit) colors.danger else colors.inkMuted,
                    fontFeatureSettings = "tnum",
                ),
                maxLines = 1,
            )
        }
    } else {
        null
    }

    // Debounced autosave. Restarting on every keystroke is also the debounce: the previous
    // coroutine is cancelled before its delay completes. Submit/publication cancels a pending
    // save so the host never receives a draft written during the publish.
    LaunchedEffect(draftPayload, submitting, published, closing) {
        if (!edited || submitting || published || closing) return@LaunchedEffect
        if (draftPayload.isEmpty) {
            if (!hasSavedDraft) {
                draftStatus = DraftStatus.Idle
                return@LaunchedEffect
            }
            draftStatus = DraftStatus.Saving
            runComposeValue { dependencies.onDiscardDraft() }.fold(
                onSuccess = {
                    hasSavedDraft = false
                    lastSavedDraft = null
                    draftStatus = DraftStatus.Idle
                },
                onFailure = { failure ->
                    draftStatus = DraftStatus.Failed(failure.message ?: "草稿清除失败")
                },
            )
            return@LaunchedEffect
        }
        draftStatus = DraftStatus.Pending
        delay(DRAFT_DEBOUNCE_MS)
        draftStatus = DraftStatus.Saving
        runComposeValue { dependencies.onSaveDraft(draftPayload) }.fold(
            onSuccess = {
                hasSavedDraft = true
                lastSavedDraft = draftPayload
                draftStatus = DraftStatus.Saved(Clock.System.now().toEpochMilliseconds())
            },
            onFailure = { failure ->
                draftStatus = DraftStatus.Failed(failure.message ?: "草稿保存失败")
            },
        )
    }

    fun publishNow() {
        if (!canPublish || submitting || published || closing) return
        submitting = true
        submitError = null
        scope.launch {
            val submission = ComposeSubmission(
                title = title.trim(),
                body = bodyValue.text.trim(),
                attachments = attachments,
                poll = poll?.normalizedPoll(),
            )
            val outcome = runSubmitStep { dependencies.onSubmit(submission) }
            outcome.fold(
                onSuccess = {
                    runComposeValue { dependencies.onDiscardDraft() }
                    published = true
                    submitting = false
                    onPublished()
                },
                onFailure = { failure ->
                    submitError = failure.message?.takeIf(String::isNotBlank)
                        ?: "发布失败，请稍后重试"
                    submitting = false
                },
            )
        }
    }

    // 取消 keeps the product's promise that drafts survive leaving the page: save the current
    // buffer first, delete an emptied one, and only then close. The scope stays alive until
    // onCancel removes the page, so these writes are not cancelled mid-flight.
    val cancel: () -> Unit = {
        if (!closing && !submitting) {
            closing = true
            scope.launch {
                if (!draftPayload.isEmpty) {
                    if (draftPayload != lastSavedDraft) {
                        draftStatus = DraftStatus.Saving
                        runComposeValue { dependencies.onSaveDraft(draftPayload) }
                    }
                } else if (hasSavedDraft) {
                    draftStatus = DraftStatus.Saving
                    runComposeValue { dependencies.onDiscardDraft() }
                }
                dependencies.onCancel()
            }
        }
    }

    fun editBody(next: TextFieldValue) {
        bodyValue = next
        edited = true
        submitError = null
    }

    /**
     * Appends a picked file. A cancelled pick changes nothing; a byte-identical duplicate is
     * rejected with a message instead of uploading twice, and [ThreadComposeDependencies.maxAttachments]
     * is re-checked because the host limit may be lower than the picker's own.
     */
    suspend fun addPickedAttachment(picker: suspend () -> PostAttachment?) {
        pickingAttachment = true
        attachmentError = null
        val picked = runComposeValue { picker() }.fold(
            onSuccess = { it },
            onFailure = { failure ->
                attachmentError = failure.message?.takeIf(String::isNotBlank)
                    ?: "无法读取所选文件"
                null
            },
        )
        pickingAttachment = false
        if (picked == null) return
        when {
            attachments.size >= dependencies.maxAttachments ->
                attachmentError = "最多添加 ${dependencies.maxAttachments} 个附件"

            attachments.any { it.isSameFileAs(picked) } ->
                attachmentError = "这个文件已经添加过了"

            else -> {
                attachments = attachments + picked
                edited = true
                submitError = null
            }
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(colors.surfaceRaised)
            .testTag(ThreadComposeTestTags.Page)
            .onPreviewKeyEvent { event ->
                val chord = event.type == KeyEventType.KeyDown &&
                    (event.isCtrlPressed || event.isMetaPressed) &&
                    event.key == Key.Enter
                if (!chord) {
                    false
                } else {
                    publishNow()
                    true
                }
            },
    ) {
        ThreadToolbar(
            title = "发新帖",
            subtitle = dependencies.channelName
                .takeIf(String::isNotBlank)
                ?.let { "发布到 $it" },
        )
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(scrollState)
                .padding(horizontal = spacing.s24, vertical = spacing.s20),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = ThreadComposeLayout.EditorMaxWidth)
                    .fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(spacing.s12),
            ) {
                ThreadField(
                    value = title,
                    onValueChange = {
                        title = it
                        edited = true
                        submitError = null
                    },
                    modifier = Modifier.testTag(ThreadComposeTestTags.Title),
                    type = ThreadFieldType.SingleLine,
                    placeholder = "分享一个超棒的开源项目",
                    errorMessage = if (titleTooLong) {
                        "标题最多 ${ComposeLimits.TITLE_MAX_LENGTH} 字"
                    } else {
                        null
                    },
                    enabled = !submitting,
                    fieldContentDescription = "标题",
                )

                ComposeToolbar(
                    enabled = !submitting,
                    onTool = { tool ->
                        editBody(applyComposeTool(bodyValue, tool))
                        runCatching { bodyFocus.requestFocus() }
                    },
                    emojiOpen = emojiOpen,
                    onToggleEmoji = { emojiOpen = !emojiOpen },
                    modifier = Modifier.testTag(ThreadComposeTestTags.Toolbar),
                    trailing = counterContent,
                )

                if (emojiOpen) {
                    ComposeEmojiRow(
                        enabled = !submitting,
                        onInsert = { emoji ->
                            editBody(composeInsert(bodyValue, emoji))
                            runCatching { bodyFocus.requestFocus() }
                        },
                        modifier = Modifier.testTag(ThreadComposeTestTags.Emoji),
                    )
                }

                ComposeBodyField(
                    value = bodyValue,
                    onValueChange = { editBody(it) },
                    enabled = !submitting,
                    focusRequester = bodyFocus,
                    fieldModifier = Modifier.testTag(ThreadComposeTestTags.Body),
                )

                if (attachments.isNotEmpty() || dependencies.pickAttachment != null) {
                    AttachmentSection(
                        attachments = attachments,
                        pickerAvailable = dependencies.pickAttachment != null,
                        canAddMore = attachments.size < dependencies.maxAttachments,
                        picking = pickingAttachment,
                        enabled = !submitting,
                        error = attachmentError,
                        onAdd = {
                            val picker = dependencies.pickAttachment
                            val full = attachments.size >= dependencies.maxAttachments
                            if (picker != null && !pickingAttachment && !full) {
                                scope.launch { addPickedAttachment(picker) }
                            }
                        },
                        onRemove = { target ->
                            attachments = attachments.filterNot { it === target }
                            edited = true
                            attachmentError = null
                            submitError = null
                        },
                    )
                }

                ThreadComposePollSection(
                    poll = poll,
                    supportsPoll = dependencies.supportsPoll,
                    enabled = !submitting,
                    onChange = { next ->
                        poll = next
                        edited = true
                        submitError = null
                    },
                )
            }
        }
        ThreadHairline()
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(colors.surfaceRaised)
                .padding(horizontal = spacing.s24, vertical = spacing.s12),
            verticalArrangement = Arrangement.spacedBy(spacing.s8),
        ) {
            if (submitError != null) {
                BasicText(
                    text = submitError.orEmpty(),
                    modifier = Modifier.testTag(ThreadComposeTestTags.SubmitError),
                    style = typography.meta.copy(color = colors.danger),
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.s8),
            ) {
                Box(modifier = Modifier.weight(1f)) {
                    DraftStatusLabel(status = draftStatus)
                }
                ThreadButton(
                    text = "取消",
                    onClick = cancel,
                    modifier = Modifier.testTag(ThreadComposeTestTags.Cancel),
                    variant = ThreadButtonVariant.Ghost,
                    size = ThreadButtonSize.Medium,
                    enabled = !submitting && !closing,
                )
                ThreadButton(
                    text = "发布",
                    onClick = { publishNow() },
                    modifier = Modifier.testTag(ThreadComposeTestTags.Publish),
                    variant = ThreadButtonVariant.Primary,
                    size = ThreadButtonSize.Medium,
                    enabled = canPublish,
                    loading = submitting,
                )
            }
        }
    }
}
