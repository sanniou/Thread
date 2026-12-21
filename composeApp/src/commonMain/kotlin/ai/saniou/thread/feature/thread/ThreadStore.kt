package ai.saniou.thread.feature.thread

import ai.saniou.coreui.design.primitives.ThreadToastSink
import ai.saniou.thread.domain.paging.JumpRequest
import ai.saniou.thread.feature.compose.ComposerPhraseLibrary
import ai.saniou.thread.domain.paging.JumpTarget
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Executes [ThreadEffect]s and owns the reading state.
 *
 * Draft handling lives here because the specification makes it a side effect of
 * typing, not a reducer decision: the stored text is read once on start and offered
 * to the reducer (which only applies it to a blank composer), saves are debounced
 * (800 ms), a sent reply discards its draft, and [stop] flushes the tail.
 */
class ThreadStore(
    private val dependencies: ThreadDependencies,
    private val scope: CoroutineScope,
    initialState: ThreadState = ThreadState(),
    private val toastHost: ai.saniou.coreui.design.primitives.ThreadToastSink? = null,
) {
    private val mutableState = MutableStateFlow(initialState)
    val state: StateFlow<ThreadState> = mutableState.asStateFlow()

    private var loadJob: Job? = null
    private var draftJob: Job? = null
    private var draftLoadJob: Job? = null
    private var pickJob: Job? = null
    private var peopleJob: Job? = null
    private var tagsJob: Job? = null
    private var nestedRootsJob: Job? = null
    private var nestedContextJob: Job? = null
    private var topicSearchJob: Job? = null
    private var referenceJob: Job? = null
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
            load(ThreadPageLoad.Refresh)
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
        load(ThreadEffect.LoadPage(request = request, mode = ThreadPageLoad.Jump))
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
        referenceJob?.cancel()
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

    fun dispatch(event: ThreadEvent) {
        val reduction = ThreadReducer.reduce(mutableState.value, event)
        if (reduction.state != mutableState.value) mutableState.value = reduction.state
        reduction.effects.forEach(::execute)
    }

    private fun execute(effect: ThreadEffect) {
        if (effect is ThreadEffect.UpdateBookmarkFloor) {
            scope.launch {
                dependencies.updateBookmarkFloor(
                    bookmarkId = effect.bookmarkId,
                    topicId = effect.topicId,
                    sourceId = effect.sourceId,
                    floor = effect.floor,
                    postId = effect.postId,
                ).onSuccess { dispatch(ThreadEvent.BookmarkFloorUpdated) }
                    .onFailure { dispatch(ThreadEvent.BookmarkFloorUpdateFailed(it.message)) }
            }
            return
        }
        when (effect) {
            is ThreadEffect.LoadPage -> load(effect)
            is ThreadEffect.ScrollToPost -> Unit
            is ThreadEffect.SaveDraft -> saveDraft(effect)
            is ThreadEffect.DiscardDraft -> discardDraft(effect.topicId)
            is ThreadEffect.LoadReference -> loadReference(effect.refId)
            ThreadEffect.PickAttachment -> pickAttachment(media = false)
            ThreadEffect.PickMedia -> pickAttachment(media = true)
            ThreadEffect.LoadComposerPhrases -> loadComposerPhrases()
            is ThreadEffect.SaveComposerPhrases -> saveComposerPhrases(effect.library)
            is ThreadEffect.SearchComposerPeople -> searchComposerPeople(effect)
            is ThreadEffect.SearchComposerTags -> searchComposerTags(effect)
            is ThreadEffect.SendReply -> send(effect)
            is ThreadEffect.SetLike -> scope.launch {
                dependencies.setPostLiked(
                    SetLike(effect.topicId, effect.postId, effect.liked),
                ).fold(
                    onSuccess = { count ->
                        if (count != null) {
                            emit(
                                ThreadEvent.LikeSettled(
                                    postId = effect.postId,
                                    count = count,
                                    liked = effect.liked,
                                ),
                            )
                        }
                    },
                    onFailure = {
                        emit(ThreadEvent.LikeFailed(effect.postId, it.message))
                    },
                )
            }

            /** 楼中楼 点赞; failure reverses the row and names the parent it belongs to. */
            is ThreadEffect.SetNestedLike -> scope.launch {
                dependencies.setNestedReplyLiked(
                    topicId = effect.topicId,
                    replyId = effect.replyId,
                    liked = effect.liked,
                ).onFailure { error ->
                    emit(
                        ThreadEvent.NestedLikeFailed(
                            postId = mutableState.value.nestedParent(effect.replyId)?.id.orEmpty(),
                            replyId = effect.replyId,
                            message = error.message,
                        ),
                    )
                }
            }

            is ThreadEffect.SetSaved -> scope.launch {
                val topicId = mutableState.value.header?.topicId.orEmpty()
                dependencies.setPostSaved(topicId, effect.postId, effect.saved)
                    .onFailure { emit(ThreadEvent.SaveFailed(effect.postId, it.message)) }
            }

            is ThreadEffect.SaveReadLater -> scope.launch {
                dependencies.saveReadLater(
                    sourceId = effect.sourceId,
                    topicId = effect.topicId,
                    title = effect.title,
                    excerpt = effect.excerpt,
                    url = effect.url,
                ).fold(
                    onSuccess = { notify("已加入稍后读") },
                    onFailure = { notify(it.message ?: "保存稍后读失败") },
                )
            }

            is ThreadEffect.SetSubscription -> scope.launch {
                dependencies.toggleSubscription(effect.topicId, effect.subscribed).fold(
                    onSuccess = {
                        dispatch(ThreadEvent.SubscriptionSettled(effect.subscribed))
                    },
                    onFailure = { error ->
                        dispatch(ThreadEvent.SubscriptionFailed(error.message))
                    },
                )
            }

            // The port owns the verdict: the page only claims 「已复制」 after the platform
            // clipboard accepted the text, and reports the platform's message when it did not.
            is ThreadEffect.CopyText -> dependencies.copyText(effect.text).fold(
                onSuccess = { notify("已复制") },
                onFailure = { notify(it.message ?: "复制失败") },
            )

            is ThreadEffect.ShareThread -> dependencies.share(effect.title, effect.link).fold(
                onSuccess = {
                    // A clipboard fallback is a real action, but it is not a share sheet;
                    // say what happened instead of claiming one opened.
                    if (dependencies.shareCopiesToClipboard) notify("已复制链接")
                },
                onFailure = { notify(it.message ?: "分享失败") },
            )

            is ThreadEffect.OpenExternal -> dependencies.openExternal(effect.url)
                .onFailure { notify(it.message ?: "无法打开链接") }
            is ThreadEffect.LoadReportReasons -> scope.launch {
                // A source with no server reason list is a real answer (Tieba opens the official
                // page), so an empty list is reported as such rather than as a failure.
                dependencies.reportReasons(mutableState.value.header?.topicId.orEmpty()).fold(
                    onSuccess = { reasons ->
                        emit(
                            ThreadEvent.ReportReasonsLoaded(
                                postId = effect.postId,
                                reasons = reasons,
                            ),
                        )
                    },
                    onFailure = { error ->
                        emit(
                            ThreadEvent.ReportReasonsLoaded(
                                postId = effect.postId,
                                reasons = emptyList(),
                                failure = error.message,
                            ),
                        )
                    },
                )
            }

            is ThreadEffect.SubmitReportPost -> scope.launch {
                dependencies.reportPost(
                    mutableState.value.header?.topicId.orEmpty(),
                    effect.postId,
                    effect.reasonId,
                    effect.message,
                ).fold(
                    onSuccess = { outcome ->
                        when (outcome) {
                            ReportOutcome.Submitted -> {
                                emit(ThreadEvent.ReportSettled(effect.postId))
                                notify("已提交举报")
                            }
                            is ReportOutcome.OpenExternal -> dependencies
                                .openExternal(outcome.url)
                                .fold(
                                    onSuccess = {
                                        emit(ThreadEvent.ReportSettled(effect.postId))
                                        notify("已打开官方举报页")
                                    },
                                    onFailure = { error ->
                                        emit(ThreadEvent.ReportFailed(error.message))
                                    },
                                )
                        }
                    },
                    onFailure = { emit(ThreadEvent.ReportFailed(it.message)) },
                )
            }

            is ThreadEffect.RecoverPost -> scope.launch {
                dependencies.recoverPost(
                    mutableState.value.header?.topicId.orEmpty(),
                    effect.postId,
                ).fold(
                    onSuccess = { emit(ThreadEvent.RecoverSettled(effect.postId)) },
                    onFailure = { emit(ThreadEvent.RecoverSettled(effect.postId, it.message)) },
                )
            }

            is ThreadEffect.DeletePost -> scope.launch {
                dependencies.deletePost(
                    mutableState.value.header?.topicId.orEmpty(),
                    effect.postId,
                ).fold(
                    onSuccess = { emit(ThreadEvent.DeleteSettled(effect.postId)) },
                    onFailure = { emit(ThreadEvent.DeleteSettled(effect.postId, it.message)) },
                )
            }

            is ThreadEffect.BlockAuthor -> scope.launch {
                dependencies.blockAuthor(
                    mutableState.value.header?.sourceId.orEmpty(),
                    effect.authorId,
                ).fold(
                    onSuccess = {
                        emit(
                            ThreadEvent.BlockAuthorSucceeded(
                                authorId = effect.authorId,
                                authorName = effect.authorName,
                            ),
                        )
                    },
                    // A menu that closes with nothing else happening reads as success;
                    // the rule is local, so a failure is only visible if it is reported.
                    onFailure = { error ->
                        emit(ThreadEvent.BlockAuthorFailed(error.message))
                    },
                )
            }

            /** 屏蔽单楼: write the POST-scoped rule; the row becomes a placeholder on reload. */
            is ThreadEffect.BlockPost -> scope.launch {
                dependencies.blockPost(effect.sourceId, effect.postId).fold(
                    onSuccess = { emit(ThreadEvent.BlockPostSucceeded(effect.postId)) },
                    onFailure = { emit(ThreadEvent.BlockPostFailed(it.message)) },
                )
            }

            is ThreadEffect.EditPost -> scope.launch {
                dependencies.editPost(effect.topicId, effect.postId, effect.text).fold(
                    onSuccess = {
                        emit(ThreadEvent.EditSucceeded(effect.postId, effect.text))
                    },
                    onFailure = { error ->
                        emit(ThreadEvent.EditFailed(error.message ?: "保存失败"))
                    },
                )
            }
            is ThreadEffect.MarkRead -> scope.launch {
                dependencies.markRead(effect.sourceId, effect.topicId, effect.postIds)
            }

            is ThreadEffect.VotePoll -> scope.launch {
                dependencies.votePoll(
                    topicId = effect.topicId,
                    postId = effect.postId,
                    pollName = effect.pollName,
                    optionIds = effect.optionIds,
                ).fold(
                    onSuccess = { poll -> emit(ThreadEvent.PollVoteSettled(effect.postId, poll)) },
                    onFailure = { emit(ThreadEvent.PollVoteFailed(effect.postId, it.message)) },
                )
            }

            is ThreadEffect.SetReaction -> scope.launch {
                dependencies.setReaction(
                    topicId = effect.topicId,
                    postId = effect.postId,
                    reaction = effect.reaction,
                ).fold(
                    onSuccess = { state ->
                        emit(
                            ThreadEvent.ReactionSettled(
                                postId = effect.postId,
                                reactions = state.reactions,
                                mine = state.mine,
                            ),
                        )
                    },
                    onFailure = {
                        emit(
                            ThreadEvent.ReactionFailed(
                                postId = effect.postId,
                                previous = effect.previous,
                                message = it.message,
                            ),
                        )
                    },
                )
            }

            is ThreadEffect.LoadReactionUsers -> scope.launch {
                dependencies.reactionUsers(effect.topicId, effect.postId).fold(
                    onSuccess = { groups ->
                        emit(ThreadEvent.ReactionUsersLoaded(effect.postId, groups))
                    },
                    onFailure = {
                        emit(ThreadEvent.ReactionUsersFailed(effect.postId, it.message))
                    },
                )
            }

            is ThreadEffect.SetPostDownvote -> scope.launch {
                dependencies.setPostDownvoted(effect.topicId, effect.postId).fold(
                    onSuccess = { emit(ThreadEvent.PostDownvoted(effect.postId)) },
                    onFailure = {
                        emit(ThreadEvent.PostDownvoteFailed(effect.postId, it.message))
                    },
                )
            }

            is ThreadEffect.SetTopicVote -> scope.launch {
                dependencies.setTopicVoted(effect.topicId, effect.voted).fold(
                    onSuccess = { emit(ThreadEvent.TopicVoteSettled(it)) },
                    onFailure = {
                        emit(
                            ThreadEvent.TopicVoteFailed(
                                previous = effect.previous,
                                message = it.message,
                            ),
                        )
                    },
                )
            }

            is ThreadEffect.LoadTopicVoters -> scope.launch {
                dependencies.topicVoters(effect.topicId).fold(
                    onSuccess = { voters ->
                        // The who endpoint returns every voter; its own row count is the total.
                        emit(ThreadEvent.TopicVotersLoaded(voters, voters.size.toLong()))
                    },
                    onFailure = { emit(ThreadEvent.TopicVotersFailed(it.message)) },
                )
            }

            is ThreadEffect.LoadQaVoters -> scope.launch {
                dependencies.qaVoters(effect.topicId, effect.postId).fold(
                    onSuccess = { page ->
                        emit(ThreadEvent.QaVotersLoaded(effect.postId, page.voters, page.total))
                    },
                    onFailure = {
                        emit(ThreadEvent.QaVotersFailed(effect.postId, it.message))
                    },
                )
            }

            is ThreadEffect.LoadQaComments -> scope.launch {
                dependencies.qaComments(
                    topicId = effect.topicId,
                    postId = effect.postId,
                    lastCommentId = effect.lastCommentId,
                ).fold(
                    onSuccess = { comments ->
                        emit(
                            ThreadEvent.QaCommentsLoaded(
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
                        emit(ThreadEvent.QaCommentsFailed(effect.postId, it.message))
                    },
                )
            }

            is ThreadEffect.CreateQaComment -> scope.launch {
                dependencies.createQaComment(
                    topicId = effect.topicId,
                    postId = effect.postId,
                    raw = effect.raw,
                ).fold(
                    onSuccess = { emit(ThreadEvent.QaCommentCreated(effect.postId, it)) },
                    onFailure = {
                        emit(ThreadEvent.QaCommentCreateFailed(effect.postId, it.message))
                    },
                )
            }

            is ThreadEffect.VoteQaComment -> scope.launch {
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
                            ThreadEvent.QaCommentVoteFailed(
                                postId = effect.postId,
                                commentId = effect.commentId,
                                message = it.message,
                            ),
                        )
                    },
                )
            }

            is ThreadEffect.SetPostVote -> scope.launch {
                dependencies.setPostVoted(
                    topicId = effect.topicId,
                    postId = effect.postId,
                    direction = effect.direction,
                ).fold(
                    onSuccess = {
                        emit(ThreadEvent.PostVoteSettled(effect.postId, it))
                    },
                    onFailure = {
                        emit(
                            ThreadEvent.PostVoteFailed(
                                postId = effect.postId,
                                previous = effect.previous,
                                message = it.message,
                            ),
                        )
                    },
                )
            }

            is ThreadEffect.SetAcceptedAnswer -> scope.launch {
                dependencies.setAcceptedAnswer(
                    topicId = effect.topicId,
                    postId = effect.postId,
                    accepted = effect.accepted,
                ).fold(
                    onSuccess = {
                        emit(
                            ThreadEvent.AcceptedAnswerSettled(
                                postId = effect.postId,
                                accepted = effect.accepted,
                            ),
                        )
                    },
                    onFailure = {
                        emit(ThreadEvent.AcceptedAnswerFailed(effect.postId, it.message))
                    },
                )
            }

            is ThreadEffect.ClaimTopic -> scope.launch {
                dependencies.claimTopic(effect.topicId).fold(
                    onSuccess = { assignee ->
                        emit(ThreadEvent.AssignmentSettled(assignedTo = assignee ?: "我"))
                    },
                    onFailure = { emit(ThreadEvent.AssignmentFailed(it.message)) },
                )
            }

            is ThreadEffect.ReleaseTopic -> scope.launch {
                dependencies.releaseTopic(effect.topicId).fold(
                    onSuccess = { emit(ThreadEvent.AssignmentSettled(assignedTo = null)) },
                    onFailure = { emit(ThreadEvent.AssignmentFailed(it.message)) },
                )
            }

            is ThreadEffect.SetWatchLevel -> scope.launch {
                dependencies.setWatchLevel(
                    sourceId = effect.sourceId,
                    topicId = effect.topicId,
                    level = effect.level,
                ).fold(
                    onSuccess = { emit(ThreadEvent.WatchLevelSettled(effect.level)) },
                    onFailure = { emit(ThreadEvent.WatchLevelFailed(it.message)) },
                )
            }

            is ThreadEffect.MarkTopicUnread -> scope.launch {
                dependencies.markTopicUnread(effect.sourceId, effect.topicId).fold(
                    onSuccess = { emit(ThreadEvent.MarkTopicUnreadSettled(all = false)) },
                    onFailure = { emit(ThreadEvent.MarkTopicUnreadFailed(it.message)) },
                )
            }

            is ThreadEffect.SetPolicy -> scope.launch {
                dependencies.setPolicy(
                    topicId = effect.topicId,
                    postId = effect.postId,
                    accepted = effect.accepted,
                ).fold(
                    onSuccess = {
                        emit(ThreadEvent.PolicySettled(effect.postId, effect.accepted))
                    },
                    onFailure = {
                        emit(ThreadEvent.PolicyFailed(effect.postId, it.message))
                    },
                )
            }

            ThreadEffect.LoadBoostFlagReasons -> scope.launch {
                // A failure is reported as an empty list: the sheet then keeps submit disabled
                // with its own explanation, which is more honest than a toast that vanishes.
                val reasons = dependencies
                    .reportReasons(mutableState.value.header?.topicId.orEmpty())
                    .getOrDefault(emptyList())
                emit(ThreadEvent.BoostFlagReasonsLoaded(reasons))
            }

            is ThreadEffect.Notify -> notify(effect.message)
            is ThreadEffect.LoadNestedReplies -> loadNested(effect)
            is ThreadEffect.LoadNestedRoots -> loadNestedRoots(effect)
            is ThreadEffect.LoadNestedChildren -> loadNestedChildren(effect)
            is ThreadEffect.LoadNestedContext -> loadNestedContext(effect)
            is ThreadEffect.SearchInTopic -> searchInTopic(effect)
            ThreadEffect.CancelNestedLoads -> cancelNestedLoads()
            is ThreadEffect.CreateBoost -> scope.launch {
                dependencies.createBoost(
                    topicId = mutableState.value.header?.topicId.orEmpty(),
                    postId = effect.postId,
                    raw = effect.raw,
                ).fold(
                    onSuccess = { boost ->
                        emit(ThreadEvent.BoostSettled(postId = effect.postId, boost = boost))
                    },
                    onFailure = { error ->
                        emit(ThreadEvent.BoostFailed(error.message ?: "Boost 发送失败"))
                    },
                )
            }

            is ThreadEffect.DeleteBoost -> scope.launch {
                val ref = BoostRef(postId = effect.postId, boostId = effect.boostId)
                dependencies.deleteBoost(
                    topicId = mutableState.value.header?.topicId.orEmpty(),
                    postId = effect.postId,
                    boostId = effect.boostId,
                ).fold(
                    onSuccess = { emit(ThreadEvent.BoostDeleted(ref)) },
                    onFailure = { emit(ThreadEvent.BoostDeleteFailed(ref, it.message)) },
                )
            }

            is ThreadEffect.FlagBoost -> scope.launch {
                val ref = BoostRef(postId = effect.postId, boostId = effect.boostId)
                dependencies.flagBoost(
                    topicId = mutableState.value.header?.topicId.orEmpty(),
                    postId = effect.postId,
                    boostId = effect.boostId,
                    flagTypeId = effect.flagTypeId,
                    message = effect.message,
                ).fold(
                    onSuccess = { boost ->
                        emit(
                            ThreadEvent.BoostFlagSettled(
                                ref = ref,
                                boost = boost,
                                flagTypeId = effect.flagTypeId,
                            ),
                        )
                    },
                    onFailure = { emit(ThreadEvent.BoostFlagFailed(ref, it.message)) },
                )
            }
        }
    }

    private fun emit(event: ThreadEvent) = dispatch(event)

    private fun notify(message: String) {
        val host = toastHost ?: return
        host.show(message)
    }

    private fun refreshSubscription(topicId: String) {
        if (!dependencies.supportsSubscription || topicId.isBlank()) return
        scope.launch {
            runCatching { dependencies.isSubscribed(topicId) }
                .onSuccess { dispatch(ThreadEvent.SubscriptionLoaded(it)) }
        }
    }

    /**
     * Resolve one `>>No.N` reference through the source's own endpoint.
     *
     * The sheet is already open in its loading state; this only writes the result or the
     * server's reason. A late answer for a sheet the reader replaced is dropped by the
     * reducer's requested-id check.
     */
    private fun loadReference(refId: Long) {
        val sourceId = mutableState.value.header?.sourceId
            ?: return
        referenceJob?.cancel()
        referenceJob = scope.launch {
            dependencies.resolveReference(sourceId, refId).fold(
                onSuccess = { comment ->
                    dispatch(
                        ReferenceLoaded(
                            comment.toThreadReference(refId, mutableState.value.dialect),
                        ),
                    )
                },
                onFailure = { error ->
                    dispatch(ReferenceFailed(error.presentableMessage()))
                },
            )
        }
    }

    private fun load(effect: ThreadEffect.LoadPage) {
        if (effect.mode == ThreadPageLoad.Refresh || effect.mode == ThreadPageLoad.Jump) {
            loadJob?.cancel()
            generation += 1
        }
        val token = generation
        loadJob = scope.launch {
            val result = dependencies.loadThread(effect.request)
            if (token != generation) return@launch
            result.fold(
                onSuccess = { data ->
                    emit(ThreadEvent.Loaded(data, effect.mode))
                    refreshSubscription(effect.request.topicId)
                    pendingBanner?.let { message ->
                        pendingBanner = null
                        emit(ThreadEvent.ShowBanner(message))
                    }
                },
                onFailure = { error ->
                    // A route-requested floor the source cannot reach must not turn
                    // into an error page: open the topic and say the floor was not
                    // honoured.
                    if (effect.mode == ThreadPageLoad.Jump &&
                        mutableState.value.posts.isEmpty() &&
                        error is UnsupportedOperationException
                    ) {
                        pendingBanner = "该来源不支持跳转到指定楼层，已打开主题"
                        load(ThreadPageLoad.Refresh)
                        return@launch
                    }
                    emit(
                        ThreadEvent.LoadFailed(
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

    private fun load(mode: ThreadPageLoad) {
        val state = mutableState.value
        val request = ThreadRequest(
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
                onSuccess = { data ->
                    emit(ThreadEvent.Loaded(data, mode))
                    refreshSubscription(request.topicId)
                },
                onFailure = { error ->
                    emit(
                        ThreadEvent.LoadFailed(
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

    private fun send(effect: ThreadEffect.SendReply) {
        scope.launch {
            dependencies.sendReply(effect.draft).fold(
                onSuccess = { post ->
                    emit(ThreadEvent.SendSucceeded(post))
                    if (post == null) dispatch(ThreadEvent.Refresh)
                },
                onFailure = { error ->
                    emit(ThreadEvent.SendFailed(error.message ?: "发送失败"))
                },
            )
        }
    }

    private fun saveDraft(effect: ThreadEffect.SaveDraft) {
        draftJob?.cancel()
        draftJob = scope.launch {
            delay(DRAFT_DEBOUNCE_MS)
            runCatching { dependencies.saveDraft(effect.topicId, effect.text) }.fold(
                onSuccess = { emit(ThreadEvent.DraftPersisted) },
                onFailure = { emit(ThreadEvent.DraftSaveFailed) },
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
            if (text != null) emit(ThreadEvent.DraftLoaded(topicId, text))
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
                    if (attachment != null) emit(ThreadEvent.AttachmentPicked(attachment))
                },
                onFailure = { notify(it.message ?: "附件读取失败") },
            )
        }
    }

    private fun loadComposerPhrases() {
        scope.launch {
            val library = runCatching { dependencies.loadComposerPhrases() }
                .getOrDefault(ComposerPhraseLibrary.Default)
            emit(ThreadEvent.ComposerPhrasesLoaded(library))
        }
    }

    private fun saveComposerPhrases(library: ComposerPhraseLibrary) {
        scope.launch { runCatching { dependencies.saveComposerPhrases(library) } }
    }

    private fun searchComposerPeople(effect: ThreadEffect.SearchComposerPeople) {
        peopleJob?.cancel()
        peopleJob = scope.launch {
            delay(SEARCH_DEBOUNCE_MS)
            runCatching { dependencies.searchComposerPeople(effect.sourceId, effect.query) }.fold(
                onSuccess = { people ->
                    emit(
                        ThreadEvent.ComposerPeopleLoaded(
                            query = effect.query,
                            people = people.getOrDefault(emptyList()),
                        ),
                    )
                },
                onFailure = { error ->
                    emit(
                        ThreadEvent.ComposerPeopleLoaded(
                            query = effect.query,
                            people = emptyList(),
                            failure = "@用户搜索失败：${error.message ?: "未知错误"}",
                        ),
                    )
                },
            )
        }
    }

    private fun searchComposerTags(effect: ThreadEffect.SearchComposerTags) {
        tagsJob?.cancel()
        tagsJob = scope.launch {
            delay(SEARCH_DEBOUNCE_MS)
            runCatching { dependencies.searchComposerTags(effect.sourceId, effect.query) }.fold(
                onSuccess = { tags ->
                    emit(
                        ThreadEvent.ComposerTagSuggestionsLoaded(
                            query = effect.query,
                            tags = tags.getOrDefault(emptyList()),
                        ),
                    )
                },
                onFailure = { error ->
                    emit(
                        ThreadEvent.ComposerTagSuggestionsLoaded(
                            query = effect.query,
                            tags = emptyList(),
                            failure = "标签搜索失败：${error.message ?: "未知错误"}",
                        ),
                    )
                },
            )
        }
    }

    private fun loadNested(effect: ThreadEffect.LoadNestedReplies) {
        scope.launch {
            dependencies.loadNestedReplies(
                topicId = effect.topicId,
                postId = effect.postId,
                cursor = effect.cursor,
            ).fold(
                onSuccess = { page ->
                    emit(
                        ThreadEvent.NestedRepliesLoaded(
                            postId = effect.postId,
                            page = page,
                            append = effect.append,
                        ),
                    )
                },
                onFailure = {
                    emit(ThreadEvent.NestedRepliesFailed(effect.postId, it.message))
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
    private fun loadNestedRoots(effect: ThreadEffect.LoadNestedRoots) {
        nestedRootsJob?.cancel()
        nestedRootsJob = scope.launch {
            dependencies.loadNestedRoots(effect.topicId, effect.sort, effect.token).fold(
                onSuccess = { page ->
                    emit(ThreadEvent.NestedRootsLoaded(page, append = effect.append))
                },
                onFailure = { error ->
                    emit(ThreadEvent.NestedRootsFailed(error.message ?: "根节点加载失败"))
                },
            )
        }
    }

    /** One job per node, so one node's slow/failed page never blocks a sibling. */
    private fun loadNestedChildren(effect: ThreadEffect.LoadNestedChildren) {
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
                        ThreadEvent.NestedChildrenLoaded(
                            postId = effect.postId,
                            page = page,
                            append = effect.append,
                        ),
                    )
                },
                onFailure = { error ->
                    emit(ThreadEvent.NestedChildrenFailed(effect.postId, error.message))
                },
            )
        }
    }

    private fun loadNestedContext(effect: ThreadEffect.LoadNestedContext) {
        nestedContextJob?.cancel()
        nestedContextJob = scope.launch {
            dependencies.nested.loadNestedContext(
                topicId = effect.topicId,
                postNumber = effect.postNumber,
                sort = effect.sort,
            ).fold(
                onSuccess = { page -> emit(ThreadEvent.NestedContextLoaded(page)) },
                onFailure = { error ->
                    emit(ThreadEvent.NestedContextFailed(error.message))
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
    private fun searchInTopic(effect: ThreadEffect.SearchInTopic) {
        topicSearchJob?.cancel()
        topicSearchJob = scope.launch {
            dependencies.searchInTopic(effect.topicId, effect.term, effect.token).fold(
                onSuccess = { page ->
                    emit(
                        ThreadEvent.TopicSearchLoaded(
                            term = effect.term,
                            page = page,
                            append = effect.append,
                        ),
                    )
                },
                onFailure = { error ->
                    emit(ThreadEvent.TopicSearchFailed(effect.term, error.message))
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
