package ai.saniou.thread.feature.compose

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch

/**
 * Executes [ComposeEffect]s and owns the Compose state.
 *
 * The reducer stays pure; this holder performs the sources/channels reads, the single
 * create-thread call, and the draft lifecycle:
 *
 * - when a source+channel pair becomes addressable the stored draft is read once and
 *   offered to the reducer, which only applies it while the form is blank;
 * - edits schedule a debounced (800 ms) save, and an emptied form deletes the stored
 *   copy instead of writing an empty one;
 * - leaving the route (back/dispose) flushes the pending save before the host pops;
 * - a successful submit discards the stored copy before navigation.
 * A submit is never retried or double-fired: the reducer refuses a second Submit.
 */
class ComposeStore(
    private val dependencies: ComposeDependencies,
    private val scope: CoroutineScope,
    initialState: ComposeState = ComposeState(),
    private val initialChannelId: String? = null,
    private val draftDebounceMs: Long = DRAFT_DEBOUNCE_MS,
) {
    private val startSourceId: String? = initialState.selectedSourceId

    private val mutableState = MutableStateFlow(initialState)
    val state: StateFlow<ComposeState> = mutableState.asStateFlow()

    private val effectChannel = Channel<ComposeEffect>(Channel.BUFFERED)
    val effects: Flow<ComposeEffect> = effectChannel.receiveAsFlow()

    private var channelsJob: Job? = null
    private var submitJob: Job? = null
    private var draftSaveJob: Job? = null
    private var draftLoadJob: Job? = null
    private var pickJob: Job? = null
    private var peopleJob: Job? = null
    private var tagsJob: Job? = null
    private var loadedDraftKey: String? = null
    private var started: Boolean = false

    fun start() {
        if (started) return
        started = true
        loadSources()
        loadPhrases()
        maybeLoadDraft()
    }

    private fun loadSources(applyPreselection: Boolean = true) {
        scope.launch {
            runCatching { dependencies.sources() }.fold(
                onSuccess = { sources ->
                    dispatch(
                        ComposeEvent.SourcesLoaded(
                            sources = sources,
                            preferredSourceId = startSourceId.takeIf { applyPreselection },
                            preferredChannelId = initialChannelId.takeIf { applyPreselection },
                        ),
                    )
                },
                onFailure = { error ->
                    dispatch(
                        ComposeEvent.SourcesFailed(error.message ?: "来源读取失败"),
                    )
                },
            )
        }
    }

    fun stop() {
        channelsJob?.cancel()
        submitJob?.cancel()
        draftLoadJob?.cancel()
        pickJob?.cancel()
        peopleJob?.cancel()
        tagsJob?.cancel()
        draftSaveJob?.cancel()
        // Best-effort flush: the host's scope may already be cancelling, so the
        // debounced save remains the normal path and this only catches the tail.
        val snapshot = mutableState.value
        if (snapshot.success != null || snapshot.submitting) return
        val draft = pendingDraft() ?: return
        val sourceId = snapshot.selectedSourceId ?: return
        val channelId = snapshot.selectedChannelId ?: return
        scope.launch { persist(ComposeEffect.PersistDraft(sourceId, channelId, draft)) }
    }

    fun dispatch(event: ComposeEvent) {
        val reduction = ComposeReducer.reduce(mutableState.value, event)
        if (reduction.state != mutableState.value) mutableState.value = reduction.state
        reduction.effects.forEach(::execute)
        maybeLoadDraft()
    }

    private fun execute(effect: ComposeEffect) {
        when (effect) {
            ComposeEffect.LoadSources -> loadSources(applyPreselection = false)
            is ComposeEffect.LoadChannels -> loadChannels(effect.sourceId)
            is ComposeEffect.RefreshChannels -> refreshChannels(effect.sourceId)
            is ComposeEffect.Submit -> submit(effect)
            is ComposeEffect.PersistDraft -> scheduleDraftSave(effect)
            is ComposeEffect.DiscardDraft -> discardDraft(effect)
            ComposeEffect.PickAttachment -> pickAttachment(media = false)
            ComposeEffect.PickMedia -> pickAttachment(media = true)
            ComposeEffect.LoadPhrases -> loadPhrases()
            is ComposeEffect.SavePhrases -> savePhrases(effect.library)
            is ComposeEffect.SearchPeople -> searchPeople(effect.sourceId, effect.query)
            is ComposeEffect.SearchTags -> searchTags(effect.sourceId, effect.query)
            ComposeEffect.LoadDraftList -> loadDraftList()
            is ComposeEffect.DeleteDraftRecord ->
                deleteDraftRecord(effect.sourceId, effect.channelId)
            is ComposeEffect.Finished -> {
                // The draft is committed as a topic; keeping the stored copy would
                // resurrect it the next time the composer opens on this channel.
                draftSaveJob?.cancel()
                scope.launch {
                    discardStoredDraft()
                    effectChannel.trySend(effect)
                }
            }

            ComposeEffect.Cancelled -> {
                // Flush before the host pops so a back/dispose never loses the tail.
                scope.launch {
                    flushDraft()
                    effectChannel.trySend(ComposeEffect.Cancelled)
                }
            }
        }
    }

    private fun loadChannels(sourceId: String) {
        channelsJob?.cancel()
        channelsJob = scope.launch {
            dependencies.channels(sourceId).fold(
                onSuccess = { groups ->
                    dispatch(ComposeEvent.ChannelsLoaded(sourceId, groups))
                },
                onFailure = { error ->
                    dispatch(
                        ComposeEvent.ChannelsFailed(
                            sourceId = sourceId,
                            message = error.message ?: "板块读取失败",
                        ),
                    )
                },
            )
        }
    }

    private fun refreshChannels(sourceId: String) {
        channelsJob?.cancel()
        channelsJob = scope.launch {
            dependencies.refreshChannels(sourceId).fold(
                onSuccess = { loadChannels(sourceId) },
                onFailure = { error ->
                    dispatch(
                        ComposeEvent.ChannelsFailed(
                            sourceId = sourceId,
                            message = error.message ?: "刷新板块失败",
                        ),
                    )
                },
            )
        }
    }

    private fun submit(effect: ComposeEffect.Submit) {
        submitJob?.cancel()
        val attemptId = mutableState.value.submitAttempt
        submitJob = scope.launch {
            // Real pre-send mention validation. A source without the endpoint answers
            // `supported = false`, which is not a rejection: the gate only exists where it
            // was actually run, and a transport failure is reported instead of posting a
            // draft whose mentions were never checked.
            val mentions = dependencies.validateMentions(effect.sourceId, effect.body)
            mentions.fold(
                onSuccess = { validation ->
                    if (validation.hasInvalid) {
                        dispatch(
                            ComposeEvent.MentionsRejected(
                                attemptId = attemptId,
                                names = validation.invalid,
                            ),
                        )
                        return@launch
                    }
                },
                onFailure = { error ->
                    dispatch(
                        ComposeEvent.SubmitFailed(
                            message = "@提及校验失败：${error.message ?: "未知错误"}",
                            attemptId = attemptId,
                        ),
                    )
                    return@launch
                },
            )
            dependencies.submitWithProgress(
                sourceId = effect.sourceId,
                channelId = effect.channelId,
                title = effect.title,
                body = effect.body,
                attachments = effect.attachments,
                poll = effect.poll,
                water = effect.water,
                original = effect.original,
                authorName = effect.authorName,
                onUploadProgress = { progress ->
                    dispatch(
                        ComposeEvent.AttachmentUploadProgress(
                            attemptId = attemptId,
                            uploadedBytes = progress.uploadedBytes,
                            totalBytes = progress.totalBytes,
                        ),
                    )
                },
            ).fold(
                onSuccess = { result ->
                    dispatch(
                        ComposeEvent.SubmitSucceeded(
                            result = result.copy(
                                sourceId = result.sourceId.ifBlank { effect.sourceId },
                            ),
                            attemptId = attemptId,
                        ),
                    )
                },
                onFailure = { error ->
                    dispatch(
                        ComposeEvent.SubmitFailed(
                            message = error.message ?: "发布失败",
                            attemptId = attemptId,
                        ),
                    )
                },
            )
        }
    }

    /**
     * Reads the stored draft once per (source, channel) pair. The key is remembered even
     * when the read fails so a broken store does not retry on every keystroke.
     */
    private fun maybeLoadDraft() {
        val snapshot = mutableState.value
        if (snapshot.success != null) return
        val sourceId = snapshot.selectedSourceId ?: return
        val channelId = snapshot.selectedChannelId ?: return
        val key = "$sourceId|$channelId"
        if (key == loadedDraftKey) return
        loadedDraftKey = key
        draftLoadJob?.cancel()
        draftLoadJob = scope.launch {
            val draft = runCatching { dependencies.loadDraft(sourceId, channelId) }.getOrNull()
            if (draft != null) {
                dispatch(ComposeEvent.DraftLoaded(sourceId, channelId, draft))
            }
        }
    }

    private fun scheduleDraftSave(effect: ComposeEffect.PersistDraft) {
        draftSaveJob?.cancel()
        draftSaveJob = scope.launch {
            delay(draftDebounceMs)
            persist(effect)
        }
    }

    private suspend fun persist(effect: ComposeEffect.PersistDraft) {
        if (mutableState.value.success != null) return
        if (effect.draft.isEmpty) {
            // An emptied form must not leave a stored draft behind.
            runCatching { dependencies.discardDraft(effect.sourceId, effect.channelId) }
            dispatch(ComposeEvent.DraftSaved)
            return
        }
        dispatch(ComposeEvent.DraftSaveStarted)
        runCatching {
            dependencies.saveDraft(effect.sourceId, effect.channelId, effect.draft)
        }.fold(
            onSuccess = { dispatch(ComposeEvent.DraftSaved) },
            onFailure = { error ->
                dispatch(ComposeEvent.DraftSaveFailed(error.message ?: "草稿保存失败"))
            },
        )
    }

    private fun discardDraft(effect: ComposeEffect.DiscardDraft) {
        draftSaveJob?.cancel()
        scope.launch {
            runCatching { dependencies.discardDraft(effect.sourceId, effect.channelId) }
            dispatch(ComposeEvent.DraftSaved)
        }
    }

    /** Saves whatever is on screen right now, bypassing the debounce. */
    private suspend fun flushDraft() {
        val snapshot = mutableState.value
        if (snapshot.success != null || snapshot.submitting) return
        val sourceId = snapshot.selectedSourceId ?: return
        val channelId = snapshot.selectedChannelId ?: return
        val draft = pendingDraft() ?: return
        draftSaveJob?.cancel()
        persist(ComposeEffect.PersistDraft(sourceId, channelId, draft))
    }

    private fun pendingDraft(): ComposeDraft? {
        val snapshot = mutableState.value
        if (!snapshot.hasDraftContent) return null
        return ComposeDraft(
            title = snapshot.title,
            body = snapshot.body,
            attachments = snapshot.attachments.map { it.attachment },
            poll = snapshot.poll?.toDraft(),
            water = snapshot.water,
            original = snapshot.original,
            authorName = snapshot.authorName,
        )
    }

    private suspend fun discardStoredDraft() {
        val snapshot = mutableState.value
        val sourceId = snapshot.selectedSourceId ?: return
        val channelId = snapshot.selectedChannelId ?: return
        runCatching { dependencies.discardDraft(sourceId, channelId) }
    }

    private fun loadPhrases() {
        scope.launch {
            val library = runCatching { dependencies.loadPhrases() }
                .getOrDefault(ComposerPhraseLibrary.Default)
            dispatch(ComposeEvent.PhrasesLoaded(library))
        }
    }

    private fun savePhrases(library: ComposerPhraseLibrary) {
        scope.launch { runCatching { dependencies.savePhrases(library) } }
    }

    private fun searchPeople(sourceId: String, query: String) {
        peopleJob?.cancel()
        peopleJob = scope.launch {
            val result = runCatching { dependencies.directory.people(sourceId, query) }
            result.fold(
                onSuccess = { people ->
                    dispatch(
                        ComposeEvent.PeopleLoaded(
                            query = query,
                            people = people.getOrDefault(emptyList()),
                        ),
                    )
                },
                onFailure = { error ->
                    dispatch(
                        ComposeEvent.PeopleLoaded(
                            query = query,
                            people = emptyList(),
                            failure = "@用户搜索失败：${error.message ?: "未知错误"}",
                        ),
                    )
                },
            )
        }
    }

    private fun searchTags(sourceId: String, query: String) {
        tagsJob?.cancel()
        tagsJob = scope.launch {
            val result = runCatching { dependencies.directory.tags(sourceId, query) }
            result.fold(
                onSuccess = { tags ->
                    dispatch(
                        ComposeEvent.TagSuggestionsLoaded(
                            query = query,
                            tags = tags.getOrDefault(emptyList()),
                        ),
                    )
                },
                onFailure = { error ->
                    dispatch(
                        ComposeEvent.TagSuggestionsLoaded(
                            query = query,
                            tags = emptyList(),
                            failure = "标签搜索失败：${error.message ?: "未知错误"}",
                        ),
                    )
                },
            )
        }
    }

    private fun loadDraftList() {
        scope.launch {
            runCatching { dependencies.drafts() }.fold(
                onSuccess = { dispatch(ComposeEvent.DraftListLoaded(it)) },
                onFailure = {
                    dispatch(
                        ComposeEvent.DraftListFailed(it.message ?: "草稿读取失败"),
                    )
                },
            )
        }
    }

    private fun deleteDraftRecord(sourceId: String, channelId: String) {
        scope.launch {
            runCatching { dependencies.deleteDraftRecord(sourceId, channelId) }
            loadDraftList()
        }
    }

    private fun pickAttachment(media: Boolean) {
        pickJob?.cancel()
        pickJob = scope.launch {
            val result = if (media) {
                runCatching { dependencies.pickMedia() }
            } else {
                runCatching { dependencies.pickAttachment() }
            }
            result.fold(
                onSuccess = { attachment ->
                    if (attachment != null) {
                        dispatch(ComposeEvent.AttachmentPicked(attachment))
                    }
                },
                onFailure = { error ->
                    dispatch(
                        ComposeEvent.AttachmentPickFailed(error.message ?: "附件读取失败"),
                    )
                },
            )
        }
    }

    private companion object {
        const val DRAFT_DEBOUNCE_MS = 800L
    }
}
