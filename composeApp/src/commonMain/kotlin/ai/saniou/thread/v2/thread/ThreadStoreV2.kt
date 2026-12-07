package ai.saniou.thread.v2.thread

import ai.saniou.coreui.v2.primitives.ThreadToastHostState
import ai.saniou.thread.domain.paging.JumpRequest
import ai.saniou.thread.v2.compose.ComposerPhraseLibraryV2
import ai.saniou.thread.domain.paging.JumpTarget
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Executes [ThreadEffectV2]s and owns the reading state.
 *
 * Draft handling lives here because the specification makes it a side effect of
 * typing, not a reducer decision: the stored text is read once on start and offered
 * to the reducer (which only applies it to a blank composer), saves are debounced
 * (800 ms), a sent reply discards its draft, and [stop] flushes the tail.
 */
class ThreadStoreV2(
    private val dependencies: ThreadDependenciesV2,
    private val scope: CoroutineScope,
    initialState: ThreadStateV2 = ThreadStateV2(),
    private val toastHost: ThreadToastHostState? = null,
) {
    private val mutableState = MutableStateFlow(initialState)
    val state: StateFlow<ThreadStateV2> = mutableState.asStateFlow()

    private var loadJob: Job? = null
    private var draftJob: Job? = null
    private var draftLoadJob: Job? = null
    private var pickJob: Job? = null
    private var peopleJob: Job? = null
    private var tagsJob: Job? = null
    private var nestedRootsJob: Job? = null
    private var nestedContextJob: Job? = null
    private var topicSearchJob: Job? = null
    private val nestedChildrenJobs = mutableMapOf<String, Job>()
    private var generation: Int = 0
    private var started: Boolean = false

    /** Notice to show after the next successful load (a failed floor jump). */
    private var pendingBanner: String? = null

    fun start() {
        if (started) return
        started = true
        loadDraft()
        loadComposerPhrases()
        val initial = mutableState.value
        val floor = initial.initialFloor
        val postId = initial.initialPostId
        if (floor != null || postId != null) {
            loadInitialPosition(floor, postId)
        } else {
            load(ThreadPageLoadV2.Refresh)
        }
    }

    /**
     * First read for a route that names a floor/post.
     *
     * A floor becomes a real `POST_NUMBER` jump; a post id rides along as a window
     * hint (`postIds`), which window sources honour. A source that cannot jump
     * fails that read with [UnsupportedOperationException]; the store then falls
     * back to a plain refresh and says so, instead of showing an error page for a
     * thread that exists.
     */
    private fun loadInitialPosition(floor: Long?, postId: String?) {
        val state = mutableState.value
        val request = state.request(
            postNumber = floor?.toInt(),
            postIds = listOfNotNull(postId?.takeIf { it.isNotBlank() }),
            jump = floor?.let { JumpRequest(JumpTarget.POST_NUMBER, it) },
        )
        load(ThreadEffectV2.LoadPage(request = request, mode = ThreadPageLoadV2.Jump))
    }

    /** Best-effort flush when the route leaves; the debounced save is the normal path. */
    fun stop() {
        draftJob?.cancel()
        draftLoadJob?.cancel()
        pickJob?.cancel()
        peopleJob?.cancel()
        tagsJob?.cancel()
        nestedRootsJob?.cancel()
        nestedContextJob?.cancel()
        topicSearchJob?.cancel()
        nestedChildrenJobs.values.forEach(Job::cancel)
        nestedChildrenJobs.clear()
        val snapshot = mutableState.value
        val topicId = snapshot.header?.topicId ?: return
        val text = snapshot.composer.text
        if (snapshot.composer.sending || text.isBlank()) return
        // An edited post body is not a reply draft; writing it under the topic key would
        // resurrect it as a reply draft on the next open.
        if (snapshot.composer.isEditing) return
        scope.launch { runCatching { dependencies.saveDraft(topicId, text) } }
    }

    fun dispatch(event: ThreadEventV2) {
        val reduction = ThreadReducerV2.reduce(mutableState.value, event)
        if (reduction.state != mutableState.value) mutableState.value = reduction.state
        reduction.effects.forEach(::execute)
    }

    private fun execute(effect: ThreadEffectV2) {
        if (effect is ThreadEffectV2.UpdateBookmarkFloor) {
            scope.launch {
                dependencies.updateBookmarkFloor(
                    bookmarkId = effect.bookmarkId,
                    topicId = effect.topicId,
                    sourceId = effect.sourceId,
                    floor = effect.floor,
                    postId = effect.postId,
                ).onSuccess { dispatch(ThreadEventV2.BookmarkFloorUpdated) }
                    .onFailure { dispatch(ThreadEventV2.BookmarkFloorUpdateFailed(it.message)) }
            }
            return
        }
        when (effect) {
            is ThreadEffectV2.LoadPage -> load(effect)
            is ThreadEffectV2.ScrollToPost -> Unit
            is ThreadEffectV2.SaveDraft -> saveDraft(effect)
            is ThreadEffectV2.DiscardDraft -> discardDraft(effect.topicId)
            ThreadEffectV2.PickAttachment -> pickAttachment(media = false)
            ThreadEffectV2.PickMedia -> pickAttachment(media = true)
            ThreadEffectV2.LoadComposerPhrases -> loadComposerPhrases()
            is ThreadEffectV2.SaveComposerPhrases -> saveComposerPhrases(effect.library)
            is ThreadEffectV2.SearchComposerPeople -> searchComposerPeople(effect)
            is ThreadEffectV2.SearchComposerTags -> searchComposerTags(effect)
            is ThreadEffectV2.SendReply -> send(effect)
            is ThreadEffectV2.SetLike -> scope.launch {
                dependencies.setPostLiked(
                    SetLikeV2(effect.topicId, effect.postId, effect.liked),
                ).fold(
                    onSuccess = { count ->
                        if (count != null) {
                            emit(
                                ThreadEventV2.LikeSettled(
                                    postId = effect.postId,
                                    count = count,
                                    liked = effect.liked,
                                ),
                            )
                        }
                    },
                    onFailure = {
                        emit(ThreadEventV2.LikeFailed(effect.postId, it.message))
                    },
                )
            }

            is ThreadEffectV2.SetSaved -> scope.launch {
                val topicId = mutableState.value.header?.topicId.orEmpty()
                dependencies.setPostSaved(topicId, effect.postId, effect.saved)
                    .onFailure { emit(ThreadEventV2.SaveFailed(effect.postId, it.message)) }
            }

            // The port owns the verdict: the page only claims 「已复制」 after the platform
            // clipboard accepted the text, and reports the platform's message when it did not.
            is ThreadEffectV2.CopyText -> dependencies.copyText(effect.text).fold(
                onSuccess = { notify("已复制") },
                onFailure = { notify(it.message ?: "复制失败") },
            )

            is ThreadEffectV2.ShareThread -> dependencies.share(effect.title, effect.link)
                .onFailure { notify(it.message ?: "分享失败") }

            is ThreadEffectV2.OpenExternal -> dependencies.openExternal(effect.url)
                .onFailure { notify(it.message ?: "无法打开链接") }
            is ThreadEffectV2.ReportPost -> scope.launch {
                dependencies.reportPost(
                    mutableState.value.header?.topicId.orEmpty(),
                    effect.postId,
                ).fold(
                    onSuccess = { outcome ->
                        when (outcome) {
                            ReportOutcomeV2.Submitted -> notify("已提交举报")
                            is ReportOutcomeV2.OpenExternal -> dependencies
                                .openExternal(outcome.url)
                                .fold(
                                    onSuccess = { notify("已打开官方举报页") },
                                    onFailure = { notify(it.message ?: "无法打开官方举报页") },
                                )
                        }
                    },
                    onFailure = { notify(it.message ?: "举报失败") },
                )
            }

            is ThreadEffectV2.RecoverPost -> scope.launch {
                dependencies.recoverPost(
                    mutableState.value.header?.topicId.orEmpty(),
                    effect.postId,
                ).fold(
                    onSuccess = { emit(ThreadEventV2.RecoverSettled(effect.postId)) },
                    onFailure = { emit(ThreadEventV2.RecoverSettled(effect.postId, it.message)) },
                )
            }

            is ThreadEffectV2.DeletePost -> scope.launch {
                dependencies.deletePost(
                    mutableState.value.header?.topicId.orEmpty(),
                    effect.postId,
                ).fold(
                    onSuccess = { emit(ThreadEventV2.DeleteSettled(effect.postId)) },
                    onFailure = { emit(ThreadEventV2.DeleteSettled(effect.postId, it.message)) },
                )
            }

            is ThreadEffectV2.BlockAuthor -> scope.launch {
                dependencies.blockAuthor(
                    mutableState.value.header?.sourceId.orEmpty(),
                    effect.authorId,
                ).fold(
                    onSuccess = {
                        emit(
                            ThreadEventV2.BlockAuthorSucceeded(
                                authorId = effect.authorId,
                                authorName = effect.authorName,
                            ),
                        )
                    },
                    // A menu that closes with nothing else happening reads as success;
                    // the rule is local, so a failure is only visible if it is reported.
                    onFailure = { error ->
                        emit(ThreadEventV2.BlockAuthorFailed(error.message))
                    },
                )
            }

            is ThreadEffectV2.EditPost -> scope.launch {
                dependencies.editPost(effect.topicId, effect.postId, effect.text).fold(
                    onSuccess = {
                        emit(ThreadEventV2.EditSucceeded(effect.postId, effect.text))
                    },
                    onFailure = { error ->
                        emit(ThreadEventV2.EditFailed(error.message ?: "保存失败"))
                    },
                )
            }
            is ThreadEffectV2.MarkRead -> scope.launch {
                dependencies.markRead(effect.sourceId, effect.topicId, effect.postIds)
            }

            is ThreadEffectV2.VotePoll -> scope.launch {
                dependencies.votePoll(
                    topicId = effect.topicId,
                    postId = effect.postId,
                    pollName = effect.pollName,
                    optionIds = effect.optionIds,
                ).fold(
                    onSuccess = { poll -> emit(ThreadEventV2.PollVoteSettled(effect.postId, poll)) },
                    onFailure = { emit(ThreadEventV2.PollVoteFailed(effect.postId, it.message)) },
                )
            }

            is ThreadEffectV2.SetReaction -> scope.launch {
                dependencies.setReaction(
                    topicId = effect.topicId,
                    postId = effect.postId,
                    reaction = effect.reaction,
                ).fold(
                    onSuccess = { state ->
                        emit(
                            ThreadEventV2.ReactionSettled(
                                postId = effect.postId,
                                reactions = state.reactions,
                                mine = state.mine,
                            ),
                        )
                    },
                    onFailure = {
                        emit(
                            ThreadEventV2.ReactionFailed(
                                postId = effect.postId,
                                previous = effect.previous,
                                message = it.message,
                            ),
                        )
                    },
                )
            }

            is ThreadEffectV2.LoadReactionUsers -> scope.launch {
                dependencies.reactionUsers(effect.topicId, effect.postId).fold(
                    onSuccess = { groups ->
                        emit(ThreadEventV2.ReactionUsersLoaded(effect.postId, groups))
                    },
                    onFailure = {
                        emit(ThreadEventV2.ReactionUsersFailed(effect.postId, it.message))
                    },
                )
            }

            is ThreadEffectV2.SetPostDownvote -> scope.launch {
                dependencies.setPostDownvoted(effect.topicId, effect.postId).fold(
                    onSuccess = { emit(ThreadEventV2.PostDownvoted(effect.postId)) },
                    onFailure = {
                        emit(ThreadEventV2.PostDownvoteFailed(effect.postId, it.message))
                    },
                )
            }

            is ThreadEffectV2.SetTopicVote -> scope.launch {
                dependencies.setTopicVoted(effect.topicId, effect.voted).fold(
                    onSuccess = { emit(ThreadEventV2.TopicVoteSettled(it)) },
                    onFailure = {
                        emit(
                            ThreadEventV2.TopicVoteFailed(
                                previous = effect.previous,
                                message = it.message,
                            ),
                        )
                    },
                )
            }

            is ThreadEffectV2.LoadTopicVoters -> scope.launch {
                dependencies.topicVoters(effect.topicId).fold(
                    onSuccess = { voters ->
                        // The who endpoint returns every voter; its own row count is the total.
                        emit(ThreadEventV2.TopicVotersLoaded(voters, voters.size.toLong()))
                    },
                    onFailure = { emit(ThreadEventV2.TopicVotersFailed(it.message)) },
                )
            }

            is ThreadEffectV2.LoadQaVoters -> scope.launch {
                dependencies.qaVoters(effect.topicId, effect.postId).fold(
                    onSuccess = { page ->
                        emit(ThreadEventV2.QaVotersLoaded(effect.postId, page.voters, page.total))
                    },
                    onFailure = {
                        emit(ThreadEventV2.QaVotersFailed(effect.postId, it.message))
                    },
                )
            }

            is ThreadEffectV2.LoadQaComments -> scope.launch {
                dependencies.qaComments(
                    topicId = effect.topicId,
                    postId = effect.postId,
                    lastCommentId = effect.lastCommentId,
                ).fold(
                    onSuccess = { comments ->
                        emit(
                            ThreadEventV2.QaCommentsLoaded(
                                postId = effect.postId,
                                comments = comments,
                                append = effect.append,
                                // A non-empty batch is only “ask again with the last id”; the
                                // next request decides whether the list ended.
                                hasMore = comments.isNotEmpty(),
                            ),
                        )
                    },
                    onFailure = {
                        emit(ThreadEventV2.QaCommentsFailed(effect.postId, it.message))
                    },
                )
            }

            is ThreadEffectV2.CreateQaComment -> scope.launch {
                dependencies.createQaComment(
                    topicId = effect.topicId,
                    postId = effect.postId,
                    raw = effect.raw,
                ).fold(
                    onSuccess = { emit(ThreadEventV2.QaCommentCreated(effect.postId, it)) },
                    onFailure = {
                        emit(ThreadEventV2.QaCommentCreateFailed(effect.postId, it.message))
                    },
                )
            }

            is ThreadEffectV2.VoteQaComment -> scope.launch {
                dependencies.setQaCommentVoted(
                    topicId = effect.topicId,
                    postId = effect.postId,
                    commentId = effect.commentId,
                    vote = effect.vote,
                ).fold(
                    // The plugin acknowledges with `{success:"OK"}` and carries no count, so
                    // the optimistic toggle is the final local value; a failure flips it back.
                    onSuccess = { },
                    onFailure = {
                        emit(
                            ThreadEventV2.QaCommentVoteFailed(
                                postId = effect.postId,
                                commentId = effect.commentId,
                                message = it.message,
                            ),
                        )
                    },
                )
            }

            is ThreadEffectV2.SetPostVote -> scope.launch {
                dependencies.setPostVoted(
                    topicId = effect.topicId,
                    postId = effect.postId,
                    direction = effect.direction,
                ).fold(
                    onSuccess = {
                        emit(ThreadEventV2.PostVoteSettled(effect.postId, it))
                    },
                    onFailure = {
                        emit(
                            ThreadEventV2.PostVoteFailed(
                                postId = effect.postId,
                                previous = effect.previous,
                                message = it.message,
                            ),
                        )
                    },
                )
            }

            is ThreadEffectV2.SetAcceptedAnswer -> scope.launch {
                dependencies.setAcceptedAnswer(
                    topicId = effect.topicId,
                    postId = effect.postId,
                    accepted = effect.accepted,
                ).fold(
                    onSuccess = {
                        emit(
                            ThreadEventV2.AcceptedAnswerSettled(
                                postId = effect.postId,
                                accepted = effect.accepted,
                            ),
                        )
                    },
                    onFailure = {
                        emit(ThreadEventV2.AcceptedAnswerFailed(effect.postId, it.message))
                    },
                )
            }

            is ThreadEffectV2.ClaimTopic -> scope.launch {
                dependencies.claimTopic(effect.topicId).fold(
                    onSuccess = { assignee ->
                        emit(ThreadEventV2.AssignmentSettled(assignedTo = assignee ?: "我"))
                    },
                    onFailure = { emit(ThreadEventV2.AssignmentFailed(it.message)) },
                )
            }

            is ThreadEffectV2.ReleaseTopic -> scope.launch {
                dependencies.releaseTopic(effect.topicId).fold(
                    onSuccess = { emit(ThreadEventV2.AssignmentSettled(assignedTo = null)) },
                    onFailure = { emit(ThreadEventV2.AssignmentFailed(it.message)) },
                )
            }

            is ThreadEffectV2.SetWatchLevel -> scope.launch {
                dependencies.setWatchLevel(
                    sourceId = effect.sourceId,
                    topicId = effect.topicId,
                    level = effect.level,
                ).fold(
                    onSuccess = { emit(ThreadEventV2.WatchLevelSettled(effect.level)) },
                    onFailure = { emit(ThreadEventV2.WatchLevelFailed(it.message)) },
                )
            }

            is ThreadEffectV2.MarkTopicUnread -> scope.launch {
                dependencies.markTopicUnread(effect.sourceId, effect.topicId).fold(
                    onSuccess = { emit(ThreadEventV2.MarkTopicUnreadSettled(all = false)) },
                    onFailure = { emit(ThreadEventV2.MarkTopicUnreadFailed(it.message)) },
                )
            }

            is ThreadEffectV2.SetPolicy -> scope.launch {
                dependencies.setPolicy(
                    topicId = effect.topicId,
                    postId = effect.postId,
                    accepted = effect.accepted,
                ).fold(
                    onSuccess = {
                        emit(ThreadEventV2.PolicySettled(effect.postId, effect.accepted))
                    },
                    onFailure = {
                        emit(ThreadEventV2.PolicyFailed(effect.postId, it.message))
                    },
                )
            }

            ThreadEffectV2.LoadBoostFlagReasons -> scope.launch {
                // A failure is reported as an empty list: the sheet then keeps submit disabled
                // with its own explanation, which is more honest than a toast that vanishes.
                val reasons = dependencies
                    .reportReasons(mutableState.value.header?.topicId.orEmpty())
                    .getOrDefault(emptyList())
                emit(ThreadEventV2.BoostFlagReasonsLoaded(reasons))
            }

            is ThreadEffectV2.Notify -> notify(effect.message)
            is ThreadEffectV2.LoadNestedReplies -> loadNested(effect)
            is ThreadEffectV2.LoadNestedRoots -> loadNestedRoots(effect)
            is ThreadEffectV2.LoadNestedChildren -> loadNestedChildren(effect)
            is ThreadEffectV2.LoadNestedContext -> loadNestedContext(effect)
            is ThreadEffectV2.SearchInTopic -> searchInTopic(effect)
            ThreadEffectV2.CancelNestedLoads -> cancelNestedLoads()
            is ThreadEffectV2.CreateBoost -> scope.launch {
                dependencies.createBoost(
                    topicId = mutableState.value.header?.topicId.orEmpty(),
                    postId = effect.postId,
                    raw = effect.raw,
                ).fold(
                    onSuccess = { boost ->
                        emit(ThreadEventV2.BoostSettled(postId = effect.postId, boost = boost))
                    },
                    onFailure = { error ->
                        emit(ThreadEventV2.BoostFailed(error.message ?: "Boost 发送失败"))
                    },
                )
            }

            is ThreadEffectV2.DeleteBoost -> scope.launch {
                val ref = BoostRefV2(postId = effect.postId, boostId = effect.boostId)
                dependencies.deleteBoost(
                    topicId = mutableState.value.header?.topicId.orEmpty(),
                    postId = effect.postId,
                    boostId = effect.boostId,
                ).fold(
                    onSuccess = { emit(ThreadEventV2.BoostDeleted(ref)) },
                    onFailure = { emit(ThreadEventV2.BoostDeleteFailed(ref, it.message)) },
                )
            }

            is ThreadEffectV2.FlagBoost -> scope.launch {
                val ref = BoostRefV2(postId = effect.postId, boostId = effect.boostId)
                dependencies.flagBoost(
                    topicId = mutableState.value.header?.topicId.orEmpty(),
                    postId = effect.postId,
                    boostId = effect.boostId,
                    flagTypeId = effect.flagTypeId,
                    message = effect.message,
                ).fold(
                    onSuccess = { boost ->
                        emit(
                            ThreadEventV2.BoostFlagSettled(
                                ref = ref,
                                boost = boost,
                                flagTypeId = effect.flagTypeId,
                            ),
                        )
                    },
                    onFailure = { emit(ThreadEventV2.BoostFlagFailed(ref, it.message)) },
                )
            }
        }
    }

    private fun emit(event: ThreadEventV2) = dispatch(event)

    private fun notify(message: String) {
        val host = toastHost ?: return
        host.show(message)
    }

    private fun load(effect: ThreadEffectV2.LoadPage) {
        if (effect.mode == ThreadPageLoadV2.Refresh || effect.mode == ThreadPageLoadV2.Jump) {
            loadJob?.cancel()
            generation += 1
        }
        val token = generation
        loadJob = scope.launch {
            val result = dependencies.loadThread(effect.request)
            if (token != generation) return@launch
            result.fold(
                onSuccess = { data ->
                    emit(ThreadEventV2.Loaded(data, effect.mode))
                    pendingBanner?.let { message ->
                        pendingBanner = null
                        emit(ThreadEventV2.ShowBanner(message))
                    }
                },
                onFailure = { error ->
                    // A route-requested floor the source cannot reach must not turn
                    // into an error page: open the topic and say the floor was not
                    // honoured.
                    if (effect.mode == ThreadPageLoadV2.Jump &&
                        mutableState.value.posts.isEmpty() &&
                        error is UnsupportedOperationException
                    ) {
                        pendingBanner = "该来源不支持跳转到指定楼层，已打开主题"
                        load(ThreadPageLoadV2.Refresh)
                        return@launch
                    }
                    emit(
                        ThreadEventV2.LoadFailed(
                            message = error.message ?: "加载失败",
                            mode = effect.mode,
                            staleToken = error is ai.saniou.thread.data.paging.StalePageToken ||
                                error is ai.saniou.thread.data.paging.InvalidPageToken,
                            offline = error.message?.contains("offline", ignoreCase = true) == true,
                        ),
                    )
                },
            )
        }
    }

    private fun load(mode: ThreadPageLoadV2) {
        val state = mutableState.value
        val request = ThreadRequestV2(
            topicId = state.header?.topicId.orEmpty(),
            sourceId = state.header?.sourceId.orEmpty(),
            poOnly = state.poOnly,
            reverse = state.reverse,
            privateMessage = state.header?.privateMessage == true,
        )
        loadJob?.cancel()
        generation += 1
        val token = generation
        loadJob = scope.launch {
            val result = dependencies.loadThread(request)
            if (token != generation) return@launch
            result.fold(
                onSuccess = { data -> emit(ThreadEventV2.Loaded(data, mode)) },
                onFailure = { error ->
                    emit(
                        ThreadEventV2.LoadFailed(
                            message = error.message ?: "加载失败",
                            mode = mode,
                            staleToken = error is ai.saniou.thread.data.paging.StalePageToken ||
                                error is ai.saniou.thread.data.paging.InvalidPageToken,
                            offline = error.message?.contains("offline", ignoreCase = true) == true,
                        ),
                    )
                },
            )
        }
    }

    private fun send(effect: ThreadEffectV2.SendReply) {
        scope.launch {
            dependencies.sendReply(effect.draft).fold(
                onSuccess = { post ->
                    emit(ThreadEventV2.SendSucceeded(post))
                    if (post == null) dispatch(ThreadEventV2.Refresh)
                },
                onFailure = { error ->
                    emit(ThreadEventV2.SendFailed(error.message ?: "发送失败"))
                },
            )
        }
    }

    private fun saveDraft(effect: ThreadEffectV2.SaveDraft) {
        draftJob?.cancel()
        draftJob = scope.launch {
            delay(DRAFT_DEBOUNCE_MS)
            runCatching { dependencies.saveDraft(effect.topicId, effect.text) }.fold(
                onSuccess = { emit(ThreadEventV2.DraftPersisted) },
                onFailure = { emit(ThreadEventV2.DraftSaveFailed) },
            )
        }
    }

    private fun discardDraft(topicId: String) {
        // Cancel the pending save first: a late write would resurrect the draft.
        draftJob?.cancel()
        scope.launch { runCatching { dependencies.discardDraft(topicId) } }
    }

    private fun loadDraft() {
        val topicId = mutableState.value.header?.topicId ?: return
        loadDraft(topicId)
    }

    private fun loadDraft(topicId: String) {
        draftLoadJob?.cancel()
        draftLoadJob = scope.launch {
            val text = runCatching { dependencies.loadDraft(topicId) }.getOrNull()
            if (text != null) emit(ThreadEventV2.DraftLoaded(topicId, text))
        }
    }

    private fun pickAttachment(media: Boolean) {
        pickJob?.cancel()
        pickJob = scope.launch {
            val picked = if (media) {
                runCatching { dependencies.pickMedia() }
            } else {
                runCatching { dependencies.pickAttachment() }
            }
            picked.fold(
                onSuccess = { attachment ->
                    if (attachment != null) emit(ThreadEventV2.AttachmentPicked(attachment))
                },
                onFailure = { notify(it.message ?: "附件读取失败") },
            )
        }
    }

    private fun loadComposerPhrases() {
        scope.launch {
            val library = runCatching { dependencies.loadComposerPhrases() }
                .getOrDefault(ComposerPhraseLibraryV2.Default)
            emit(ThreadEventV2.ComposerPhrasesLoaded(library))
        }
    }

    private fun saveComposerPhrases(library: ComposerPhraseLibraryV2) {
        scope.launch { runCatching { dependencies.saveComposerPhrases(library) } }
    }

    private fun searchComposerPeople(effect: ThreadEffectV2.SearchComposerPeople) {
        peopleJob?.cancel()
        peopleJob = scope.launch {
            delay(SEARCH_DEBOUNCE_MS)
            runCatching { dependencies.searchComposerPeople(effect.sourceId, effect.query) }.fold(
                onSuccess = { people ->
                    emit(
                        ThreadEventV2.ComposerPeopleLoaded(
                            query = effect.query,
                            people = people.getOrDefault(emptyList()),
                        ),
                    )
                },
                onFailure = { error ->
                    emit(
                        ThreadEventV2.ComposerPeopleLoaded(
                            query = effect.query,
                            people = emptyList(),
                            failure = "@用户搜索失败：${error.message ?: "未知错误"}",
                        ),
                    )
                },
            )
        }
    }

    private fun searchComposerTags(effect: ThreadEffectV2.SearchComposerTags) {
        tagsJob?.cancel()
        tagsJob = scope.launch {
            delay(SEARCH_DEBOUNCE_MS)
            runCatching { dependencies.searchComposerTags(effect.sourceId, effect.query) }.fold(
                onSuccess = { tags ->
                    emit(
                        ThreadEventV2.ComposerTagSuggestionsLoaded(
                            query = effect.query,
                            tags = tags.getOrDefault(emptyList()),
                        ),
                    )
                },
                onFailure = { error ->
                    emit(
                        ThreadEventV2.ComposerTagSuggestionsLoaded(
                            query = effect.query,
                            tags = emptyList(),
                            failure = "标签搜索失败：${error.message ?: "未知错误"}",
                        ),
                    )
                },
            )
        }
    }

    private fun loadNested(effect: ThreadEffectV2.LoadNestedReplies) {
        scope.launch {
            dependencies.loadNestedReplies(
                topicId = effect.topicId,
                postId = effect.postId,
                cursor = effect.cursor,
            ).fold(
                onSuccess = { page ->
                    emit(
                        ThreadEventV2.NestedRepliesLoaded(
                            postId = effect.postId,
                            page = page,
                            append = effect.append,
                        ),
                    )
                },
                onFailure = {
                    emit(ThreadEventV2.NestedRepliesFailed(effect.postId, it.message))
                },
            )
        }
    }

    // ---------------------------------------------------------------------------------------------
    // 树形视图与话题内搜索
    // ---------------------------------------------------------------------------------------------

    /**
     * Tree roots: one job at a time.
     *
     * A refresh/retry cancels the previous request instead of letting two pages race into the
     * same roots list; a result that arrives after a switch back to 平铺 is dropped by the
     * reducer because the view mode is no longer Tree.
     */
    private fun loadNestedRoots(effect: ThreadEffectV2.LoadNestedRoots) {
        nestedRootsJob?.cancel()
        nestedRootsJob = scope.launch {
            dependencies.loadNestedRoots(effect.topicId, effect.sort, effect.token).fold(
                onSuccess = { page ->
                    emit(ThreadEventV2.NestedRootsLoaded(page, append = effect.append))
                },
                onFailure = { error ->
                    emit(ThreadEventV2.NestedRootsFailed(error.message ?: "根节点加载失败"))
                },
            )
        }
    }

    /** One job per node, so one node's slow/failed page never blocks a sibling. */
    private fun loadNestedChildren(effect: ThreadEffectV2.LoadNestedChildren) {
        nestedChildrenJobs[effect.postId]?.cancel()
        nestedChildrenJobs[effect.postId] = scope.launch {
            dependencies.loadNestedChildren(
                topicId = effect.topicId,
                postNumber = effect.postNumber,
                depth = effect.depth,
                sort = effect.sort,
                token = effect.token,
            ).fold(
                onSuccess = { page ->
                    emit(
                        ThreadEventV2.NestedChildrenLoaded(
                            postId = effect.postId,
                            page = page,
                            append = effect.append,
                        ),
                    )
                },
                onFailure = { error ->
                    emit(ThreadEventV2.NestedChildrenFailed(effect.postId, error.message))
                },
            )
        }
    }

    private fun loadNestedContext(effect: ThreadEffectV2.LoadNestedContext) {
        nestedContextJob?.cancel()
        nestedContextJob = scope.launch {
            dependencies.nested.loadNestedContext(
                topicId = effect.topicId,
                postNumber = effect.postNumber,
                sort = effect.sort,
            ).fold(
                onSuccess = { page -> emit(ThreadEventV2.NestedContextLoaded(page)) },
                onFailure = { error ->
                    emit(ThreadEventV2.NestedContextFailed(error.message))
                },
            )
        }
    }

    /**
     * In-topic search: one job at a time.
     *
     * A stale result is dropped by the reducer (its term no longer matches the shown term), so
     * clearing the field cannot bring a result page back.
     */
    private fun searchInTopic(effect: ThreadEffectV2.SearchInTopic) {
        topicSearchJob?.cancel()
        topicSearchJob = scope.launch {
            dependencies.searchInTopic(effect.topicId, effect.term, effect.token).fold(
                onSuccess = { page ->
                    emit(
                        ThreadEventV2.TopicSearchLoaded(
                            term = effect.term,
                            page = page,
                            append = effect.append,
                        ),
                    )
                },
                onFailure = { error ->
                    emit(ThreadEventV2.TopicSearchFailed(effect.term, error.message))
                },
            )
        }
    }

    private fun cancelNestedLoads() {
        nestedRootsJob?.cancel()
        nestedRootsJob = null
        nestedContextJob?.cancel()
        nestedContextJob = null
        nestedChildrenJobs.values.forEach(Job::cancel)
        nestedChildrenJobs.clear()
    }

    private companion object {
        const val DRAFT_DEBOUNCE_MS = 800L

        /** Autocomplete latency: long enough to skip a burst of keystrokes, short enough to feel live. */
        const val SEARCH_DEBOUNCE_MS = 250L
    }
}
