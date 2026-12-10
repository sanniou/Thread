package ai.saniou.thread.ui.pages.compose

import ai.saniou.coreui.design.primitives.ThreadField
import ai.saniou.coreui.design.primitives.ThreadFieldType
import ai.saniou.coreui.design.primitives.ThreadToolbar
import ai.saniou.coreui.design.tokens.ThreadTheme
import ai.saniou.thread.domain.model.forum.PostAttachment
import ai.saniou.thread.domain.model.forum.isSameFileAs
import ai.saniou.thread.feature.media.LocalImageCompressor
import ai.saniou.thread.feature.media.LocalVoiceRecorder
import ai.saniou.thread.feature.media.VoiceRecorder
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import kotlin.time.Clock
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Quiet window before an edit is written to the host's draft store. */
private const val DRAFT_DEBOUNCE_MS: Long = 800L

/**
 * 发新帖 / 编辑器 (contract §7 Composer).
 *
 * Real data only: the page edits a buffer, sends it through [ThreadComposeDependencies.onSubmit]
 * and shows the failure's own message. It seeds that buffer from
 * [ThreadComposeDependencies.initialDraft] when the host already read a stored copy; loading
 * a draft is never done here, and an absent attachment picker simply removes the add tile.
 *
 * Rules worth knowing:
 * - 发布 needs a non-blank title and body, no title/body limit violation, a complete poll when
 *   one is open, and no in-flight submit. A blank poll is incomplete by design.
 * - Drafts autosave 800 ms after the last edit, and only after the first edit. Emptied forms
 *   delete the stored copy instead of saving `""`. 取消 flushes the pending buffer before it
 *   hands control back to [ThreadComposeDependencies.onCancel].
 * - A successful publish discards the draft and calls [onPublished]; the page does not paint a
 *   fake success state of its own. A failed discard is reported on the draft footer and the
 *   stored copy is left in place — the publish itself is not rolled back, because the server
 *   already accepted the topic.
 * - Ctrl/Cmd+Enter publishes from any field, matching the reader dock.
 *
 * @param onPublished called after the host's submit succeeded. The draft cleanup is attempted
 *   first, but a failed cleanup still reaches this callback: the topic exists and the host has
 *   to re-read its list. Calling it twice is impossible because the form is then frozen.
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
    // Lifecycle state resets only when the target changes, not when the host re-creates the
    // dependency object (and its callbacks) on a later recomposition.
    val editorKey = dependencies.sourceId to dependencies.channelId
    // A stored copy is seeded only when it names this target: restoring a draft from another
    // board into this one would publish the wrong text.
    val seedDraft = dependencies.initialDraft?.takeIf {
        it.sourceId == dependencies.sourceId && it.channelId == dependencies.channelId
    }
    val bodyFocus = remember { FocusRequester() }
    val scrollState = rememberScrollState()

    // The seed is read once per target. The host loads the draft before the page exists, so a
    // later seed value is a reload the page must not apply: re-applying it would wipe whatever
    // the user has typed since (and an attachment list compares its byte-array identities).
    var title by remember(editorKey) { mutableStateOf(seedDraft?.title.orEmpty()) }
    var bodyValue by remember(editorKey) {
        mutableStateOf(TextFieldValue(seedDraft?.body.orEmpty()))
    }
    var attachments by remember(editorKey) {
        mutableStateOf(seedDraft?.attachments.orEmpty())
    }
    var poll by remember(editorKey) { mutableStateOf(seedDraft?.poll) }
    var tags by remember(editorKey) { mutableStateOf(seedDraft?.tags.orEmpty()) }
    var edited by remember(editorKey) { mutableStateOf(false) }
    var submitting by remember(editorKey) { mutableStateOf(false) }
    var published by remember(editorKey) { mutableStateOf(false) }
    var submitError by remember(editorKey) { mutableStateOf<String?>(null) }
    var attachmentError by remember(editorKey) { mutableStateOf<String?>(null) }
    var attachmentInfo by remember(editorKey) { mutableStateOf<String?>(null) }
    var pickingAttachment by remember(editorKey) { mutableStateOf(false) }
    val imageCompressor = LocalImageCompressor.current
    val voiceRecorder = LocalVoiceRecorder.current
    val voiceAvailable = remember(voiceRecorder) { voiceRecorder?.isAvailable() == true }
    var recording by remember(editorKey) { mutableStateOf(false) }
    var recordingStartedAtMs by remember(editorKey) { mutableStateOf(0L) }
    var recordingElapsedMs by remember(editorKey) { mutableStateOf(0L) }
    // Leaving the page while recording must release the line, not leave the microphone open.
    DisposableEffect(voiceRecorder) {
        onDispose { voiceRecorder?.cancel() }
    }
    var emojiOpen by remember(editorKey) { mutableStateOf(false) }
    var closing by remember(editorKey) { mutableStateOf(false) }
    var draftStatus by remember(editorKey) {
        mutableStateOf<DraftStatus>(
            if (seedDraft != null) DraftStatus.Restored else DraftStatus.Idle,
        )
    }
    // A restored copy is already stored: the first empty-form check must not claim it was
    // never saved, and 取消 must not rewrite a payload the store already holds.
    var hasSavedDraft by remember(editorKey) { mutableStateOf(seedDraft != null) }
    var lastSavedDraft by remember(editorKey) { mutableStateOf(seedDraft) }
    val draftPayload = ComposeDraftState(
        sourceId = dependencies.sourceId,
        channelId = dependencies.channelId,
        channelName = dependencies.channelName,
        title = title,
        body = bodyValue.text,
        attachments = attachments,
        poll = poll,
        tags = tags,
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
                tags = tags.takeIf { dependencies.supportsTags }.orEmpty(),
            )
            val outcome = runSubmitStep { dependencies.onSubmit(submission) }
            outcome.fold(
                onSuccess = {
                    // The topic is live, so the stored copy has to go. A failed delete is a real
                    // failure and is reported on the draft footer; [published] still becomes
                    // true because the server already accepted the topic and re-editing it
                    // would only publish a second copy. The host closes the page on onPublished,
                    // so the durable evidence is the draft row that stays in 草稿箱.
                    runComposeValue { dependencies.onDiscardDraft() }.fold(
                        onSuccess = {
                            hasSavedDraft = false
                            lastSavedDraft = null
                            draftStatus = DraftStatus.Idle
                        },
                        onFailure = { failure ->
                            draftStatus = DraftStatus.CleanupFailed(
                                failure.message?.takeIf(String::isNotBlank) ?: "未知错误",
                            )
                        },
                    )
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
            // After a publish nothing may be written back: the draft was either deleted or is
            // still the pre-publish copy, and re-saving the published body would resurrect it.
            if (published) {
                dependencies.onCancel()
            } else {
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
        attachmentInfo = null
        val picked = runComposeValue { picker() }.fold(
            onSuccess = { it },
            onFailure = { failure ->
                attachmentError = failure.message?.takeIf(String::isNotBlank)
                    ?: "无法读取所选文件"
                null
            },
        )
        if (picked == null) {
            pickingAttachment = false
            return
        }
        // Compression runs behind the platform port; a failure returns the original with
        // an honest note, so the file is never dropped by an encoder problem.
        val prepared = runComposeValue {
            imageCompressor?.compress(picked)
                ?: ai.saniou.thread.feature.media.identityCompression(picked)
        }.getOrElse { error ->
            attachmentInfo = "压缩失败，已保留原图：${error.message ?: "未知错误"}"
            ai.saniou.thread.feature.media.identityCompression(picked)
        }
        pickingAttachment = false
        if (prepared.note != null) attachmentInfo = prepared.note
        val finalAttachment = prepared.attachment
        when {
            attachments.size >= dependencies.maxAttachments ->
                attachmentError = "最多添加 ${dependencies.maxAttachments} 个附件"

            attachments.any { it.isSameFileAs(finalAttachment) } ->
                attachmentError = "这个文件已经添加过了"

            else -> {
                attachments = attachments + finalAttachment
                edited = true
                submitError = null
            }
        }
    }

    suspend fun finishVoiceRecording(cancel: Boolean) {
        if (!recording) return
        recording = false
        val recorder = voiceRecorder ?: return
        if (cancel) {
            recorder.cancel()
            attachmentInfo = "已取消录音"
            return
        }
        runComposeValue { recorder.stop().getOrThrow() }.fold(
            onSuccess = { clip ->
                if (clip == null) {
                    attachmentError = "没有录到声音"
                    return@fold
                }
                val audio = PostAttachment(
                    fileName = clip.fileName,
                    bytes = clip.bytes,
                    contentType = "audio/wav",
                )
                when {
                    attachments.size >= dependencies.maxAttachments ->
                        attachmentError = "最多添加 ${dependencies.maxAttachments} 个附件"

                    attachments.any { it.isSameFileAs(audio) } ->
                        attachmentError = "这段录音已经添加过了"

                    else -> {
                        attachments = attachments + audio
                        edited = true
                        submitError = null
                        attachmentInfo = "已附加录音 ${clip.durationMs / 1000}s" +
                            if (clip.truncated) "（达到 ${VoiceRecorder.MAX_DURATION_MS / 1000}s 上限）" else ""
                    }
                }
            },
            onFailure = { error ->
                attachmentError = error.message?.takeIf(String::isNotBlank) ?: "录音保存失败"
            },
        )
    }

    // Real elapsed time only; the recorder itself closes at MAX_DURATION_MS. The tick
    // calls stop once the deadline is reached so the clip is still handed to the composer.
    LaunchedEffect(recording, voiceRecorder) {
        if (!recording) return@LaunchedEffect
        while (recording) {
            val elapsed = Clock.System.now().toEpochMilliseconds() - recordingStartedAtMs
            recordingElapsedMs = elapsed.coerceAtLeast(0L)
            if (elapsed >= VoiceRecorder.MAX_DURATION_MS) {
                finishVoiceRecording(cancel = false)
                break
            }
            delay(200)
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
                        info = attachmentInfo,
                        voiceAvailable = voiceAvailable,
                        recording = recording,
                        recordingElapsedMs = recordingElapsedMs,
                        onToggleVoice = {
                            if (recording) {
                                scope.launch { finishVoiceRecording(cancel = false) }
                            } else {
                                val recorder = voiceRecorder
                                if (recorder != null) {
                                    scope.launch {
                                        recorder.start().fold(
                                            onSuccess = {
                                                recordingStartedAtMs =
                                                    Clock.System.now().toEpochMilliseconds()
                                                recordingElapsedMs = 0L
                                                recording = true
                                                attachmentError = null
                                                attachmentInfo = null
                                            },
                                            onFailure = { error ->
                                                attachmentError = error.message
                                                    ?.takeIf(String::isNotBlank)
                                                    ?: "无法开始录音"
                                            },
                                        )
                                    }
                                }
                            }
                        },
                        onCancelVoice = {
                            scope.launch { finishVoiceRecording(cancel = true) }
                        },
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

                ThreadComposeTagSection(
                    tags = tags,
                    supportsTags = dependencies.supportsTags,
                    enabled = !submitting,
                    onChange = { next ->
                        tags = next
                        edited = true
                        submitError = null
                    },
                )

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
        ThreadComposeFooter(
            submitError = submitError,
            draftStatus = draftStatus,
            submitting = submitting,
            closing = closing,
            canPublish = canPublish,
            onCancel = cancel,
            onPublish = { publishNow() },
        )
    }
}
