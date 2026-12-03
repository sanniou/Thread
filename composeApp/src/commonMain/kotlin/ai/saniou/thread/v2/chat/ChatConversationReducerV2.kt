package ai.saniou.thread.v2.chat

/**
 * Pure conversation reducer.
 *
 * Window merging, last-read marking, optimistic reactions/pins/sends, edit and
 * delete confirmation, thread/pin/member/search panels and draft restoration are
 * all data transitions. The store owns connector calls; nothing here fabricates a
 * page flag or a server id.
 */
object ChatConversationReducerV2 {

    fun reduce(
        state: ChatConversationStateV2,
        event: ChatConversationEventV2,
    ): ChatConversationReductionV2 = when (event) {
        ChatConversationEventV2.Start -> onStart(state)
        ChatConversationEventV2.Retry -> onRetry(state)
        is ChatConversationEventV2.ChannelLoaded -> onChannelLoaded(state, event)
        is ChatConversationEventV2.ChannelFailed -> onChannelFailed(state, event)
        is ChatConversationEventV2.MessagesLoaded -> onMessagesLoaded(state, event)
        is ChatConversationEventV2.MessagesFailed -> onMessagesFailed(state, event)
        ChatConversationEventV2.LoadPast -> onLoadPast(state)
        ChatConversationEventV2.LoadFuture -> onLoadFuture(state)
        ChatConversationEventV2.JumpToLastRead -> onJumpToLastRead(state)
        is ChatConversationEventV2.JumpToMessage -> onJumpToMessage(state, event)
        is ChatConversationEventV2.ComposerChanged -> onComposerChanged(state, event)
        ChatConversationEventV2.ClearThreadTarget -> onClearThreadTarget(state)
        is ChatConversationEventV2.StartEdit -> onStartEdit(state, event)
        ChatConversationEventV2.CancelEdit -> onCancelEdit(state)
        ChatConversationEventV2.Send -> onSend(state)
        is ChatConversationEventV2.SendSucceeded -> onSendSucceeded(state, event)
        is ChatConversationEventV2.SendFailed -> onSendFailed(state, event)
        ChatConversationEventV2.RetryFailedSend -> onRetryFailedSend(state)
        ChatConversationEventV2.DiscardFailedSend -> state.copy(
            composer = state.composer.copy(failed = null),
        ).reduction()

        is ChatConversationEventV2.EditSucceeded -> onEditSucceeded(state, event)
        is ChatConversationEventV2.EditFailed -> onEditFailed(state, event)
        is ChatConversationEventV2.DraftLoaded -> onDraftLoaded(state, event)
        is ChatConversationEventV2.ThreadDraftLoaded -> onThreadDraftLoaded(state, event)
        is ChatConversationEventV2.DraftFailed -> state.copy(draftLoaded = true).reduction()
        is ChatConversationEventV2.SetNotificationLevel -> onSetNotificationLevel(state, event)
        is ChatConversationEventV2.NotificationLevelFailed ->
            onNotificationLevelFailed(state, event)

        ChatConversationEventV2.ToggleThreadPanel -> onToggleThreadPanel(state)
        ChatConversationEventV2.ReloadThreads -> onReloadThreads(state)
        is ChatConversationEventV2.ThreadsLoaded -> onThreadsLoaded(state, event)
        is ChatConversationEventV2.ThreadsFailed -> state.copy(
            threadsLoading = false,
            threadsError = event.message,
        ).reduction()

        is ChatConversationEventV2.ReplyInThread -> onReplyInThread(state, event)
        ChatConversationEventV2.TogglePins -> onTogglePins(state)
        ChatConversationEventV2.ReloadPins -> onReloadPins(state)
        is ChatConversationEventV2.PinsLoaded -> state.copy(
            pins = event.pins.distinctBy { it.message.id },
            pinsLoading = false,
            pinsError = null,
        ).reduction()

        is ChatConversationEventV2.PinsFailed -> state.copy(
            pinsLoading = false,
            pinsError = event.message,
        ).reduction()

        is ChatConversationEventV2.TogglePin -> onTogglePin(state, event)
        is ChatConversationEventV2.PinSettled -> onPinSettled(state, event)
        is ChatConversationEventV2.PinFailed -> onPinFailed(state, event)
        ChatConversationEventV2.ToggleMembers -> onToggleMembers(state)
        is ChatConversationEventV2.MembersQueryChanged ->
            state.copy(membersQuery = event.value).reduction()

        ChatConversationEventV2.SubmitMembersQuery -> onSubmitMembersQuery(state)
        is ChatConversationEventV2.MembersLoaded -> state.copy(
            members = event.members,
            membersLoading = false,
            membersError = null,
            membersSearched = true,
        ).reduction()

        is ChatConversationEventV2.MembersFailed -> state.copy(
            membersLoading = false,
            membersError = event.message,
            membersSearched = true,
        ).reduction()

        ChatConversationEventV2.ToggleSearch -> state.copy(
            searchOpen = !state.searchOpen,
            threadPanelOpen = if (state.searchOpen) state.threadPanelOpen else false,
            pinsOpen = if (state.searchOpen) state.pinsOpen else false,
            membersOpen = if (state.searchOpen) state.membersOpen else false,
            searchError = null,
        ).reduction()

        ChatConversationEventV2.CloseSearch -> state.copy(searchOpen = false).reduction()
        is ChatConversationEventV2.SearchQueryChanged -> state.copy(
            searchQuery = event.value,
            searchError = null,
        ).reduction()

        ChatConversationEventV2.SubmitSearch -> onSubmitSearch(state)
        is ChatConversationEventV2.SearchLoaded -> state.copy(
            searchResults = event.results.distinctBy { it.id },
            searchLoading = false,
            searchError = null,
            searchRan = true,
        ).reduction()

        is ChatConversationEventV2.SearchFailed -> state.copy(
            searchLoading = false,
            searchError = event.message,
            searchRan = true,
        ).reduction()

        is ChatConversationEventV2.OpenSearchResult -> onOpenSearchResult(state, event)
        is ChatConversationEventV2.ToggleReaction -> onToggleReaction(state, event)
        is ChatConversationEventV2.ReactionFailed -> onReactionFailed(state, event)
        is ChatConversationEventV2.RequestDelete -> onRequestDelete(state, event)
        ChatConversationEventV2.CancelDelete -> state.copy(confirmDeleteId = null).reduction()
        ChatConversationEventV2.ConfirmDelete -> onConfirmDelete(state)
        is ChatConversationEventV2.Deleted -> onDeleted(state, event)
        is ChatConversationEventV2.DeleteFailed -> state.copy(
            deleting = false,
            bannerMessage = "删除消息失败：${event.message}",
            bannerIsError = true,
        ).reduction()

        is ChatConversationEventV2.RestoreMessage -> onRestoreMessage(state, event)
        is ChatConversationEventV2.Restored -> onRestored(state, event)
        is ChatConversationEventV2.RestoreFailed -> state.copy(
            bannerMessage = "恢复消息失败：${event.message}",
            bannerIsError = true,
        ).reduction()

        is ChatConversationEventV2.CopyMessage -> onCopyMessage(state, event)
        ChatConversationEventV2.Copied -> state.copy(
            bannerMessage = "已复制消息",
            bannerIsError = false,
        ).reduction()

        ChatConversationEventV2.DismissBanner -> state.copy(
            bannerMessage = null,
            bannerIsError = false,
        ).reduction()
    }

    private fun onStart(state: ChatConversationStateV2): ChatConversationReductionV2 =
        state.copy(
            phase = if (state.messages.isEmpty()) {
                ChatConversationPhaseV2.Loading
            } else {
                ChatConversationPhaseV2.Ready
            },
            errorMessage = null,
        ).reduction(
            ChatConversationEffectV2.LoadChannel,
            ChatConversationEffectV2.LoadWindow(
                direction = null,
                targetMessageId = null,
                fetchFromLastRead = false,
                mode = ChatWindowModeV2.Initial,
            ),
            ChatConversationEffectV2.LoadDraft,
        )

    private fun onRetry(state: ChatConversationStateV2): ChatConversationReductionV2 {
        val effects = buildList {
            add(ChatConversationEffectV2.LoadChannel)
            add(
                ChatConversationEffectV2.LoadWindow(
                    direction = null,
                    targetMessageId = null,
                    fetchFromLastRead = false,
                    mode = ChatWindowModeV2.Initial,
                ),
            )
            if (!state.draftLoaded) add(ChatConversationEffectV2.LoadDraft)
        }
        return state.copy(
            phase = if (state.messages.isEmpty()) {
                ChatConversationPhaseV2.Loading
            } else {
                ChatConversationPhaseV2.Ready
            },
            errorMessage = null,
            loadingWindow = null,
            bannerMessage = null,
            bannerIsError = false,
        ).reduction(*effects.toTypedArray())
    }

    private fun onChannelLoaded(
        state: ChatConversationStateV2,
        event: ChatConversationEventV2.ChannelLoaded,
    ): ChatConversationReductionV2 {
        val channel = event.channel ?: return state.reduction()
        val level = if (
            state.notificationLevel == ChatNotificationLevelV2.Normal && channel.muted
        ) {
            ChatNotificationLevelV2.Muted
        } else {
            state.notificationLevel
        }
        return state.copy(channel = channel, notificationLevel = level).reduction()
    }

    private fun onChannelFailed(
        state: ChatConversationStateV2,
        event: ChatConversationEventV2.ChannelFailed,
    ): ChatConversationReductionV2 = state.copy(
        bannerMessage = "频道信息读取失败：${event.message}",
        bannerIsError = true,
    ).reduction()

    private fun onMessagesLoaded(
        state: ChatConversationStateV2,
        event: ChatConversationEventV2.MessagesLoaded,
    ): ChatConversationReductionV2 {
        val window = event.window
        val merged = when (event.mode) {
            ChatWindowModeV2.Initial -> {
                val pending = state.messages.filter { it.pending }
                (window.messages + pending).distinctBy { it.id }
            }

            ChatWindowModeV2.Past ->
                (window.messages + state.messages).distinctBy { it.id }

            ChatWindowModeV2.Future ->
                (state.messages + window.messages).distinctBy { it.id }

            ChatWindowModeV2.Jump ->
                (state.messages + window.messages).distinctBy { it.id }
                    .sortedBy { it.createdAtMs }
        }
        val markerVisible = state.lastReadMarkerVisible || (
            event.mode == ChatWindowModeV2.Initial && window.lastReadMessageId != null
            )
        val focus = if (event.mode == ChatWindowModeV2.Jump) {
            state.focusMessageId ?: window.lastReadMessageId
        } else {
            state.focusMessageId
        }
        return state.copy(
            messages = merged,
            phase = ChatConversationPhaseV2.Ready,
            errorMessage = null,
            loadingWindow = null,
            canLoadPast = window.canLoadPast,
            canLoadFuture = window.canLoadFuture,
            lastReadMessageId = window.lastReadMessageId ?: state.lastReadMessageId,
            lastReadMarkerVisible = markerVisible,
            focusMessageId = focus,
        ).reduction()
    }

    private fun onMessagesFailed(
        state: ChatConversationStateV2,
        event: ChatConversationEventV2.MessagesFailed,
    ): ChatConversationReductionV2 {
        val empty = state.messages.isEmpty()
        val fatal = event.mode == ChatWindowModeV2.Initial && empty
        return state.copy(
            phase = if (fatal) ChatConversationPhaseV2.Error else state.phase,
            errorMessage = event.message.takeIf { fatal },
            loadingWindow = null,
            bannerMessage = event.message.takeIf { !fatal },
            bannerIsError = !fatal,
        ).reduction()
    }

    private fun onLoadPast(state: ChatConversationStateV2): ChatConversationReductionV2 {
        if (!state.canLoadPast || state.loadingWindow != null) return state.reduction()
        val target = state.messages.firstOrNull()?.id
        return state.copy(loadingWindow = ChatWindowModeV2.Past).reduction(
            ChatConversationEffectV2.LoadWindow(
                direction = ChatMessageDirectionV2.Past,
                targetMessageId = target,
                fetchFromLastRead = false,
                mode = ChatWindowModeV2.Past,
            ),
        )
    }

    private fun onLoadFuture(state: ChatConversationStateV2): ChatConversationReductionV2 {
        if (!state.canLoadFuture || state.loadingWindow != null) return state.reduction()
        val target = state.messages.lastOrNull()?.id
        return state.copy(loadingWindow = ChatWindowModeV2.Future).reduction(
            ChatConversationEffectV2.LoadWindow(
                direction = ChatMessageDirectionV2.Future,
                targetMessageId = target,
                fetchFromLastRead = false,
                mode = ChatWindowModeV2.Future,
            ),
        )
    }

    private fun onJumpToLastRead(state: ChatConversationStateV2): ChatConversationReductionV2 {
        val lastRead = state.lastReadMessageId
            ?: return state.copy(
                bannerMessage = "来源没有返回上次阅读位置",
                bannerIsError = false,
            ).reduction()
        if (state.messages.any { it.id == lastRead }) {
            return state.copy(
                focusMessageId = lastRead,
                lastReadMarkerVisible = true,
            ).reduction()
        }
        if (state.loadingWindow != null) return state.reduction()
        return state.copy(
            loadingWindow = ChatWindowModeV2.Jump,
            focusMessageId = lastRead,
            lastReadMarkerVisible = true,
        ).reduction(
            ChatConversationEffectV2.LoadWindow(
                direction = null,
                targetMessageId = lastRead,
                fetchFromLastRead = true,
                mode = ChatWindowModeV2.Jump,
            ),
        )
    }

    private fun onJumpToMessage(
        state: ChatConversationStateV2,
        event: ChatConversationEventV2.JumpToMessage,
    ): ChatConversationReductionV2 {
        if (event.messageId.isBlank()) return state.reduction()
        if (state.messages.any { it.id == event.messageId }) {
            return state.copy(focusMessageId = event.messageId).reduction()
        }
        if (state.loadingWindow != null) return state.reduction()
        return state.copy(
            loadingWindow = ChatWindowModeV2.Jump,
            focusMessageId = event.messageId,
        ).reduction(
            ChatConversationEffectV2.LoadWindow(
                direction = null,
                targetMessageId = event.messageId,
                fetchFromLastRead = false,
                mode = ChatWindowModeV2.Jump,
            ),
        )
    }

    private fun onComposerChanged(
        state: ChatConversationStateV2,
        event: ChatConversationEventV2.ComposerChanged,
    ): ChatConversationReductionV2 {
        if (state.composer.sending) return state.reduction()
        return state.copy(
            composer = state.composer.copy(text = event.text, failed = null),
        ).reduction(ChatConversationEffectV2.ScheduleDraftSave)
    }

    private fun onClearThreadTarget(
        state: ChatConversationStateV2,
    ): ChatConversationReductionV2 {
        val threadId = state.composer.threadId
        val effects = buildList {
            if (threadId != null) add(ChatConversationEffectV2.ClearThreadDraft(threadId))
            add(ChatConversationEffectV2.ScheduleDraftSave)
        }
        return state.copy(
            composer = state.composer.copy(threadId = null, threadTitle = null),
        ).reduction(*effects.toTypedArray())
    }

    private fun onStartEdit(
        state: ChatConversationStateV2,
        event: ChatConversationEventV2.StartEdit,
    ): ChatConversationReductionV2 {
        val message = state.message(event.messageId) ?: return state.reduction()
        if (!message.canEdit) return state.reduction()
        if (state.composer.editingId == message.id) return state.reduction()
        return state.copy(
            composer = state.composer.copy(
                text = message.body,
                editingId = message.id,
                editBackup = state.composer.text,
                threadId = null,
                threadTitle = null,
                failed = null,
            ),
            bannerMessage = null,
            bannerIsError = false,
        ).reduction()
    }

    private fun onCancelEdit(state: ChatConversationStateV2): ChatConversationReductionV2 {
        if (!state.composer.isEditing) return state.reduction()
        return state.copy(
            composer = state.composer.copy(
                text = state.composer.editBackup,
                editingId = null,
                editBackup = "",
                sending = false,
            ),
        ).reduction(ChatConversationEffectV2.ScheduleDraftSave)
    }

    private fun onSend(state: ChatConversationStateV2): ChatConversationReductionV2 {
        val composer = state.composer
        if (composer.sending) return state.reduction()
        if (composer.isEditing) {
            val editingId = composer.editingId ?: return state.reduction()
            if (composer.text.isBlank()) {
                return state.copy(
                    bannerMessage = "消息不能为空",
                    bannerIsError = true,
                ).reduction()
            }
            return state.copy(
                composer = composer.copy(sending = true),
            ).reduction(ChatConversationEffectV2.Edit(editingId, composer.text))
        }
        if (!composer.canSend) return state.reduction()
        val seq = state.pendingSendSeq + 1
        val pendingId = "local:$seq"
        val pending = ChatMessageV2(
            id = pendingId,
            channelId = state.channelId,
            authorName = "我",
            body = composer.text,
            timeLabel = "发送中",
            createdAtMs = state.messages.lastOrNull()?.createdAtMs?.plus(1) ?: 0L,
            own = true,
            pending = true,
            threadId = composer.threadId,
        )
        val effects = buildList {
            add(
                ChatConversationEffectV2.Send(
                    pendingId = pendingId,
                    text = composer.text,
                    threadId = composer.threadId,
                ),
            )
            composer.threadId?.let { add(ChatConversationEffectV2.ClearThreadDraft(it)) }
            add(ChatConversationEffectV2.ScheduleDraftSave)
        }
        return state.copy(
            messages = state.messages + pending,
            pendingSendSeq = seq,
            composer = ChatComposerV2(),
            focusMessageId = null,
            bannerMessage = null,
            bannerIsError = false,
        ).reduction(*effects.toTypedArray())
    }

    private fun onSendSucceeded(
        state: ChatConversationStateV2,
        event: ChatConversationEventV2.SendSucceeded,
    ): ChatConversationReductionV2 {
        val pending = state.message(event.pendingId)
            ?: return state.copy(
                composer = state.composer.copy(sending = false),
            ).reduction()
        if (event.messageId.isBlank()) {
            return onSendFailed(
                state,
                ChatConversationEventV2.SendFailed(
                    pendingId = event.pendingId,
                    message = "来源没有返回消息 ID",
                ),
            )
        }
        val confirmed = pending.copy(
            id = event.messageId,
            pending = false,
            timeLabel = "刚刚",
            deleted = false,
        )
        val messages = state.messages.map {
            if (it.id == event.pendingId) confirmed else it
        }
        val effects = buildList {
            add(ChatConversationEffectV2.ScheduleDraftSave)
            if (state.threadPanelOpen && pending.threadId != null) {
                add(ChatConversationEffectV2.LoadThreads)
            }
        }
        return state.copy(
            messages = messages,
            composer = state.composer.copy(sending = false),
        ).reduction(*effects.toTypedArray())
    }

    private fun onSendFailed(
        state: ChatConversationStateV2,
        event: ChatConversationEventV2.SendFailed,
    ): ChatConversationReductionV2 {
        val pending = state.message(event.pendingId)
            ?: return state.copy(
                composer = state.composer.copy(sending = false),
            ).reduction()
        val messages = state.messages.filterNot { it.id == event.pendingId }
        return state.copy(
            messages = messages,
            composer = state.composer.copy(
                sending = false,
                failed = ChatFailedSendV2(
                    text = pending.body,
                    threadId = pending.threadId,
                ),
            ),
        ).reduction()
    }

    private fun onRetryFailedSend(state: ChatConversationStateV2): ChatConversationReductionV2 {
        val failed = state.composer.failed ?: return state.reduction()
        if (state.composer.sending) return state.reduction()
        val seq = state.pendingSendSeq + 1
        val pendingId = "local:$seq"
        val pending = ChatMessageV2(
            id = pendingId,
            channelId = state.channelId,
            authorName = "我",
            body = failed.text,
            timeLabel = "发送中",
            createdAtMs = state.messages.lastOrNull()?.createdAtMs?.plus(1) ?: 0L,
            own = true,
            pending = true,
            threadId = failed.threadId,
        )
        return state.copy(
            messages = state.messages + pending,
            pendingSendSeq = seq,
            composer = state.composer.copy(failed = null),
        ).reduction(
            ChatConversationEffectV2.Send(
                pendingId = pendingId,
                text = failed.text,
                threadId = failed.threadId,
            ),
        )
    }

    private fun onEditSucceeded(
        state: ChatConversationStateV2,
        event: ChatConversationEventV2.EditSucceeded,
    ): ChatConversationReductionV2 {
        val message = state.message(event.messageId)
            ?: return state.copy(
                composer = state.composer.copy(
                    text = "",
                    editingId = null,
                    editBackup = "",
                    sending = false,
                ),
                bannerMessage = "已保存修改，但该消息不在当前窗口",
                bannerIsError = false,
            ).reduction(ChatConversationEffectV2.ScheduleDraftSave)
        val messages = state.messages.map {
            if (it.id == event.messageId) {
                message.copy(body = state.composer.text, edited = true)
            } else {
                it
            }
        }
        return state.copy(
            messages = messages,
            composer = state.composer.copy(
                text = "",
                editingId = null,
                editBackup = "",
                sending = false,
            ),
            bannerMessage = "已保存修改",
            bannerIsError = false,
        ).reduction(ChatConversationEffectV2.ScheduleDraftSave)
    }

    private fun onEditFailed(
        state: ChatConversationStateV2,
        event: ChatConversationEventV2.EditFailed,
    ): ChatConversationReductionV2 = state.copy(
        composer = state.composer.copy(sending = false),
        bannerMessage = "保存修改失败：${event.message}",
        bannerIsError = true,
    ).reduction()

    private fun onDraftLoaded(
        state: ChatConversationStateV2,
        event: ChatConversationEventV2.DraftLoaded,
    ): ChatConversationReductionV2 {
        if (state.draftLoaded) return state.reduction()
        val snapshot = event.snapshot
        if (snapshot == null || snapshot.isEmpty || state.composer.isEditing ||
            state.composer.text.isNotBlank()
        ) {
            return state.copy(draftLoaded = true).reduction()
        }
        val threadTitle = snapshot.threadId?.let { id ->
            state.threads.firstOrNull { it.id == id }?.title
        }
        // `replyToMessageId` is preserved by the server draft, but the committed
        // send endpoint has no reply parameter; restoring a visible reply chip
        // would promise context the sent message cannot carry.
        return state.copy(
            draftLoaded = true,
            draftRestored = true,
            composer = state.composer.copy(
                text = snapshot.message,
                threadId = snapshot.threadId,
                threadTitle = threadTitle,
            ),
        ).reduction()
    }

    private fun onThreadDraftLoaded(
        state: ChatConversationStateV2,
        event: ChatConversationEventV2.ThreadDraftLoaded,
    ): ChatConversationReductionV2 {
        if (state.composer.threadId != event.threadId) return state.reduction()
        if (state.composer.text.isNotBlank()) return state.reduction()
        val snapshot = event.snapshot ?: return state.reduction()
        if (snapshot.isEmpty) return state.reduction()
        return state.copy(
            composer = state.composer.copy(text = snapshot.message),
        ).reduction()
    }

    private fun onSetNotificationLevel(
        state: ChatConversationStateV2,
        event: ChatConversationEventV2.SetNotificationLevel,
    ): ChatConversationReductionV2 {
        if (state.notificationLevel == event.level) return state.reduction()
        return state.copy(notificationLevel = event.level).reduction(
            ChatConversationEffectV2.SetNotificationLevel(
                level = event.level,
                previous = state.notificationLevel,
            ),
        )
    }

    private fun onNotificationLevelFailed(
        state: ChatConversationStateV2,
        event: ChatConversationEventV2.NotificationLevelFailed,
    ): ChatConversationReductionV2 = state.copy(
        notificationLevel = event.previous,
        bannerMessage = "更新通知设置失败：${event.message}",
        bannerIsError = true,
    ).reduction()

    private fun onToggleThreadPanel(
        state: ChatConversationStateV2,
    ): ChatConversationReductionV2 {
        if (state.threadPanelOpen) {
            return state.copy(threadPanelOpen = false).reduction()
        }
        val effects = if (state.threads.isEmpty() && !state.threadsLoading) {
            arrayOf<ChatConversationEffectV2>(ChatConversationEffectV2.LoadThreads)
        } else {
            emptyArray()
        }
        return state.copy(
            threadPanelOpen = true,
            pinsOpen = false,
            membersOpen = false,
            searchOpen = false,
            threadsLoading = state.threads.isEmpty() || state.threadsLoading,
        ).reduction(*effects)
    }

    private fun onReloadThreads(state: ChatConversationStateV2): ChatConversationReductionV2 {
        if (state.threadsLoading) return state.reduction()
        return state.copy(threadsLoading = true, threadsError = null).reduction(
            ChatConversationEffectV2.LoadThreads,
        )
    }

    private fun onReloadPins(state: ChatConversationStateV2): ChatConversationReductionV2 {
        if (state.pinsLoading) return state.reduction()
        return state.copy(pinsLoading = true, pinsError = null).reduction(
            ChatConversationEffectV2.LoadPins,
            ChatConversationEffectV2.MarkPinsRead,
        )
    }

    private fun onThreadsLoaded(
        state: ChatConversationStateV2,
        event: ChatConversationEventV2.ThreadsLoaded,
    ): ChatConversationReductionV2 = state.copy(
        threads = event.threads.distinctBy { it.id },
        threadsLoading = false,
        threadsError = null,
    ).reduction()

    private fun onReplyInThread(
        state: ChatConversationStateV2,
        event: ChatConversationEventV2.ReplyInThread,
    ): ChatConversationReductionV2 = state.copy(
        composer = state.composer.copy(
            threadId = event.threadId,
            threadTitle = event.title,
            failed = null,
        ),
    ).reduction(
        // A saved thread draft is restored before the first keystroke; scheduling
        // a save here would overwrite it with the empty composer first.
        ChatConversationEffectV2.LoadThreadDraft(event.threadId),
    )

    private fun onTogglePins(state: ChatConversationStateV2): ChatConversationReductionV2 {
        if (state.pinsOpen) return state.copy(pinsOpen = false).reduction()
        val effects = if (state.pins.isEmpty() && !state.pinsLoading) {
            arrayOf<ChatConversationEffectV2>(
                ChatConversationEffectV2.LoadPins,
                ChatConversationEffectV2.MarkPinsRead,
            )
        } else {
            emptyArray()
        }
        return state.copy(
            pinsOpen = true,
            threadPanelOpen = false,
            membersOpen = false,
            searchOpen = false,
            pinsLoading = state.pins.isEmpty() || state.pinsLoading,
        ).reduction(*effects)
    }

    private fun onTogglePin(
        state: ChatConversationStateV2,
        event: ChatConversationEventV2.TogglePin,
    ): ChatConversationReductionV2 {
        val message = state.message(event.messageId) ?: return state.reduction()
        if (message.deleted || message.pending) return state.reduction()
        val target = !message.pinned
        val messages = state.messages.map {
            if (it.id == message.id) it.copy(pinned = target) else it
        }
        return state.copy(messages = messages).reduction(
            if (target) {
                ChatConversationEffectV2.Pin(message.id)
            } else {
                ChatConversationEffectV2.Unpin(message.id)
            },
        )
    }

    private fun onPinSettled(
        state: ChatConversationStateV2,
        event: ChatConversationEventV2.PinSettled,
    ): ChatConversationReductionV2 {
        val messages = state.messages.map {
            if (it.id == event.messageId) it.copy(pinned = event.pinned) else it
        }
        val effects = if (state.pinsOpen) {
            arrayOf<ChatConversationEffectV2>(ChatConversationEffectV2.LoadPins)
        } else {
            emptyArray()
        }
        return state.copy(
            messages = messages,
            bannerMessage = if (event.pinned) "已置顶消息" else "已取消置顶",
            bannerIsError = false,
        ).reduction(*effects)
    }

    private fun onPinFailed(
        state: ChatConversationStateV2,
        event: ChatConversationEventV2.PinFailed,
    ): ChatConversationReductionV2 {
        val messages = state.messages.map {
            if (it.id == event.messageId) it.copy(pinned = event.previous) else it
        }
        return state.copy(
            messages = messages,
            bannerMessage = "置顶操作失败：${event.message}",
            bannerIsError = true,
        ).reduction()
    }

    private fun onToggleMembers(state: ChatConversationStateV2): ChatConversationReductionV2 {
        if (state.membersOpen) return state.copy(membersOpen = false).reduction()
        val effects = if (state.members.isEmpty() && !state.membersLoading) {
            arrayOf<ChatConversationEffectV2>(ChatConversationEffectV2.LoadMembers(null))
        } else {
            emptyArray()
        }
        return state.copy(
            membersOpen = true,
            threadPanelOpen = false,
            pinsOpen = false,
            searchOpen = false,
            membersLoading = state.members.isEmpty() || state.membersLoading,
        ).reduction(*effects)
    }

    private fun onSubmitMembersQuery(
        state: ChatConversationStateV2,
    ): ChatConversationReductionV2 {
        if (state.membersLoading) return state.reduction()
        return state.copy(membersLoading = true, membersError = null).reduction(
            ChatConversationEffectV2.LoadMembers(
                state.membersQuery.trim().ifBlank { null },
            ),
        )
    }

    private fun onSubmitSearch(state: ChatConversationStateV2): ChatConversationReductionV2 {
        val query = state.searchQuery.trim()
        if (query.isBlank()) {
            return state.copy(
                searchResults = emptyList(),
                searchRan = false,
                searchLoading = false,
                searchError = null,
            ).reduction()
        }
        if (state.searchLoading) return state.reduction()
        return state.copy(
            searchLoading = true,
            searchError = null,
            searchRan = false,
        ).reduction(ChatConversationEffectV2.Search(query))
    }

    private fun onOpenSearchResult(
        state: ChatConversationStateV2,
        event: ChatConversationEventV2.OpenSearchResult,
    ): ChatConversationReductionV2 {
        val next = state.copy(searchOpen = false)
        return reduce(next, ChatConversationEventV2.JumpToMessage(event.messageId))
    }

    private fun onToggleReaction(
        state: ChatConversationStateV2,
        event: ChatConversationEventV2.ToggleReaction,
    ): ChatConversationReductionV2 {
        val message = state.message(event.messageId) ?: return state.reduction()
        if (message.deleted || message.pending) return state.reduction()
        val existing = message.reactions.firstOrNull { it.emoji == event.emoji }
        val wasReacted = existing?.reacted == true
        val updated = if (wasReacted) {
            message.reactions.mapNotNull { reaction ->
                when {
                    reaction.emoji != event.emoji -> reaction
                    reaction.count <= 1 -> null
                    else -> reaction.copy(count = reaction.count - 1, reacted = false)
                }
            }
        } else if (existing != null) {
            message.reactions.map { reaction ->
                if (reaction.emoji == event.emoji) {
                    reaction.copy(count = reaction.count + 1, reacted = true)
                } else {
                    reaction
                }
            }
        } else {
            message.reactions + ChatReactionV2(emoji = event.emoji, count = 1, reacted = true)
        }
        val messages = state.messages.map {
            if (it.id == message.id) it.copy(reactions = updated) else it
        }
        return state.copy(messages = messages).reduction(
            ChatConversationEffectV2.React(
                messageId = message.id,
                emoji = event.emoji,
                action = if (wasReacted) {
                    ChatReactionActionV2.Remove
                } else {
                    ChatReactionActionV2.Add
                },
            ),
        )
    }

    private fun onReactionFailed(
        state: ChatConversationStateV2,
        event: ChatConversationEventV2.ReactionFailed,
    ): ChatConversationReductionV2 {
        val message = state.message(event.messageId) ?: return state.reduction()
        val reactions = if (event.wasReacted && message.reactions.none { it.emoji == event.emoji }) {
            message.reactions + ChatReactionV2(emoji = event.emoji, count = 1, reacted = true)
        } else {
            message.reactions.mapNotNull { reaction ->
                when {
                    reaction.emoji != event.emoji -> reaction
                    event.wasReacted -> reaction.copy(count = reaction.count + 1, reacted = true)
                    reaction.count <= 1 -> null
                    else -> reaction.copy(count = reaction.count - 1, reacted = false)
                }
            }
        }
        val messages = state.messages.map {
            if (it.id == message.id) it.copy(reactions = reactions) else it
        }
        return state.copy(
            messages = messages,
            bannerMessage = event.message,
            bannerIsError = true,
        ).reduction()
    }

    private fun onRequestDelete(
        state: ChatConversationStateV2,
        event: ChatConversationEventV2.RequestDelete,
    ): ChatConversationReductionV2 {
        val message = state.message(event.messageId) ?: return state.reduction()
        if (!message.canDelete || state.deleting) return state.reduction()
        return state.copy(confirmDeleteId = message.id).reduction()
    }

    private fun onConfirmDelete(state: ChatConversationStateV2): ChatConversationReductionV2 {
        val id = state.confirmDeleteId ?: return state.reduction()
        if (state.deleting) return state.reduction()
        return state.copy(deleting = true).reduction(ChatConversationEffectV2.Delete(id))
    }

    private fun onDeleted(
        state: ChatConversationStateV2,
        event: ChatConversationEventV2.Deleted,
    ): ChatConversationReductionV2 {
        val messages = state.messages.map {
            if (it.id == event.messageId) it.copy(deleted = true) else it
        }
        val editing = state.composer.editingId == event.messageId
        return state.copy(
            messages = messages,
            confirmDeleteId = null,
            deleting = false,
            composer = if (editing) {
                state.composer.copy(
                    text = "",
                    editingId = null,
                    editBackup = "",
                    sending = false,
                )
            } else {
                state.composer
            },
            bannerMessage = "已删除消息",
            bannerIsError = false,
        ).reduction()
    }

    private fun onRestoreMessage(
        state: ChatConversationStateV2,
        event: ChatConversationEventV2.RestoreMessage,
    ): ChatConversationReductionV2 {
        val message = state.message(event.messageId) ?: return state.reduction()
        if (!message.canRestore) return state.reduction()
        return state.reduction(ChatConversationEffectV2.Restore(message.id))
    }

    private fun onRestored(
        state: ChatConversationStateV2,
        event: ChatConversationEventV2.Restored,
    ): ChatConversationReductionV2 {
        val messages = state.messages.map {
            if (it.id == event.messageId) it.copy(deleted = false) else it
        }
        return state.copy(
            messages = messages,
            bannerMessage = "已恢复消息",
            bannerIsError = false,
        ).reduction()
    }

    private fun onCopyMessage(
        state: ChatConversationStateV2,
        event: ChatConversationEventV2.CopyMessage,
    ): ChatConversationReductionV2 {
        val message = state.message(event.messageId) ?: return state.reduction()
        if (message.body.isBlank()) return state.reduction()
        return state.reduction(ChatConversationEffectV2.CopyText(message.body))
    }

    private fun ChatConversationStateV2.reduction(
        vararg effects: ChatConversationEffectV2,
    ): ChatConversationReductionV2 = ChatConversationReductionV2(this, effects.toList())
}
