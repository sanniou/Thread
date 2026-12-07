package ai.saniou.thread.v2.compose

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
 * Executes [ComposeEffectV2]s and owns the Compose state.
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
class ComposeStoreV2(
    private val dependencies: ComposeDependenciesV2,
    private val scope: CoroutineScope,
    initialState: ComposeStateV2 = ComposeStateV2(),
    private val initialChannelId: String? = null,
    private val draftDebounceMs: Long = DRAFT_DEBOUNCE_MS,
) {
    private val startSourceId: String? = initialState.selectedSourceId

    private val mutableState = MutableStateFlow(initialState)
    val state: StateFlow<ComposeStateV2> = mutableState.asStateFlow()

    private val effectChannel = Channel<ComposeEffectV2>(Channel.BUFFERED)
    val effects: Flow<ComposeEffectV2> = effectChannel.receiveAsFlow()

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
                        ComposeEventV2.SourcesLoaded(
                            sources = sources,
                            preferredSourceId = startSourceId.takeIf { applyPreselection },
                            preferredChannelId = initialChannelId.takeIf { applyPreselection },
                        ),
                    )
                },
                onFailure = { error ->
                    dispatch(
                        ComposeEventV2.SourcesFailed(error.message ?: "来源读取失败"),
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
        scope.launch { persist(ComposeEffectV2.PersistDraft(sourceId, channelId, draft)) }
    }

    fun dispatch(event: ComposeEventV2) {
        val reduction = ComposeReducerV2.reduce(mutableState.value, event)
        if (reduction.state != mutableState.value) mutableState.value = reduction.state
        reduction.effects.forEach(::execute)
        maybeLoadDraft()
    }

    private fun execute(effect: ComposeEffectV2) {
        when (effect) {
            ComposeEffectV2.LoadSources -> loadSources(applyPreselection = false)
            is ComposeEffectV2.LoadChannels -> loadChannels(effect.sourceId)
            is ComposeEffectV2.RefreshChannels -> refreshChannels(effect.sourceId)
            is ComposeEffectV2.Submit -> submit(effect)
            is ComposeEffectV2.PersistDraft -> scheduleDraftSave(effect)
            is ComposeEffectV2.DiscardDraft -> discardDraft(effect)
            ComposeEffectV2.PickAttachment -> pickAttachment(media = false)
            ComposeEffectV2.PickMedia -> pickAttachment(media = true)
            ComposeEffectV2.LoadPhrases -> loadPhrases()
            is ComposeEffectV2.SavePhrases -> savePhrases(effect.library)
            is ComposeEffectV2.SearchPeople -> searchPeople(effect.sourceId, effect.query)
            is ComposeEffectV2.SearchTags -> searchTags(effect.sourceId, effect.query)
            ComposeEffectV2.LoadDraftList -> loadDraftList()
            is ComposeEffectV2.DeleteDraftRecord ->
                deleteDraftRecord(effect.sourceId, effect.channelId)
            is ComposeEffectV2.Finished -> {
                // The draft is committed as a topic; keeping the stored copy would
                // resurrect it the next time the composer opens on this channel.
                draftSaveJob?.cancel()
                scope.launch {
                    discardStoredDraft()
                    effectChannel.trySend(effect)
                }
            }

            ComposeEffectV2.Cancelled -> {
                // Flush before the host pops so a back/dispose never loses the tail.
                scope.launch {
                    flushDraft()
                    effectChannel.trySend(ComposeEffectV2.Cancelled)
                }
            }
        }
    }

    private fun loadChannels(sourceId: String) {
        channelsJob?.cancel()
        channelsJob = scope.launch {
            dependencies.channels(sourceId).fold(
                onSuccess = { groups ->
                    dispatch(ComposeEventV2.ChannelsLoaded(sourceId, groups))
                },
                onFailure = { error ->
                    dispatch(
                        ComposeEventV2.ChannelsFailed(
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
                        ComposeEventV2.ChannelsFailed(
                            sourceId = sourceId,
                            message = error.message ?: "刷新板块失败",
                        ),
                    )
                },
            )
        }
    }

    private fun submit(effect: ComposeEffectV2.Submit) {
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
                            ComposeEventV2.MentionsRejected(
                                attemptId = attemptId,
                                names = validation.invalid,
                            ),
                        )
                        return@launch
                    }
                },
                onFailure = { error ->
                    dispatch(
                        ComposeEventV2.SubmitFailed(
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
                        ComposeEventV2.AttachmentUploadProgress(
                            attemptId = attemptId,
                            uploadedBytes = progress.uploadedBytes,
                            totalBytes = progress.totalBytes,
                        ),
                    )
                },
            ).fold(
                onSuccess = { result ->
                    dispatch(
                        ComposeEventV2.SubmitSucceeded(
                            result = result.copy(
                                sourceId = result.sourceId.ifBlank { effect.sourceId },
                            ),
                            attemptId = attemptId,
                        ),
                    )
                },
                onFailure = { error ->
                    dispatch(
                        ComposeEventV2.SubmitFailed(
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
                dispatch(ComposeEventV2.DraftLoaded(sourceId, channelId, draft))
            }
        }
    }

    private fun scheduleDraftSave(effect: ComposeEffectV2.PersistDraft) {
        draftSaveJob?.cancel()
        draftSaveJob = scope.launch {
            delay(draftDebounceMs)
            persist(effect)
        }
    }

    private suspend fun persist(effect: ComposeEffectV2.PersistDraft) {
        if (mutableState.value.success != null) return
        if (effect.draft.isEmpty) {
            // An emptied form must not leave a stored draft behind.
            runCatching { dependencies.discardDraft(effect.sourceId, effect.channelId) }
            dispatch(ComposeEventV2.DraftSaved)
            return
        }
        dispatch(ComposeEventV2.DraftSaveStarted)
        runCatching {
            dependencies.saveDraft(effect.sourceId, effect.channelId, effect.draft)
        }.fold(
            onSuccess = { dispatch(ComposeEventV2.DraftSaved) },
            onFailure = { error ->
                dispatch(ComposeEventV2.DraftSaveFailed(error.message ?: "草稿保存失败"))
            },
        )
    }

    private fun discardDraft(effect: ComposeEffectV2.DiscardDraft) {
        draftSaveJob?.cancel()
        scope.launch {
            runCatching { dependencies.discardDraft(effect.sourceId, effect.channelId) }
            dispatch(ComposeEventV2.DraftSaved)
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
        persist(ComposeEffectV2.PersistDraft(sourceId, channelId, draft))
    }

    private fun pendingDraft(): ComposeDraftV2? {
        val snapshot = mutableState.value
        if (!snapshot.hasDraftContent) return null
        return ComposeDraftV2(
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
                .getOrDefault(ComposerPhraseLibraryV2.Default)
            dispatch(ComposeEventV2.PhrasesLoaded(library))
        }
    }

    private fun savePhrases(library: ComposerPhraseLibraryV2) {
        scope.launch { runCatching { dependencies.savePhrases(library) } }
    }

    private fun searchPeople(sourceId: String, query: String) {
        peopleJob?.cancel()
        peopleJob = scope.launch {
            val result = runCatching { dependencies.directory.people(sourceId, query) }
            result.fold(
                onSuccess = { people ->
                    dispatch(
                        ComposeEventV2.PeopleLoaded(
                            query = query,
                            people = people.getOrDefault(emptyList()),
                        ),
                    )
                },
                onFailure = { error ->
                    dispatch(
                        ComposeEventV2.PeopleLoaded(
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
                        ComposeEventV2.TagSuggestionsLoaded(
                            query = query,
                            tags = tags.getOrDefault(emptyList()),
                        ),
                    )
                },
                onFailure = { error ->
                    dispatch(
                        ComposeEventV2.TagSuggestionsLoaded(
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
                onSuccess = { dispatch(ComposeEventV2.DraftListLoaded(it)) },
                onFailure = {
                    dispatch(
                        ComposeEventV2.DraftListFailed(it.message ?: "草稿读取失败"),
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
                        dispatch(ComposeEventV2.AttachmentPicked(attachment))
                    }
                },
                onFailure = { error ->
                    dispatch(
                        ComposeEventV2.AttachmentPickFailed(error.message ?: "附件读取失败"),
                    )
                },
            )
        }
    }

    private companion object {
        const val DRAFT_DEBOUNCE_MS = 800L
    }
}
