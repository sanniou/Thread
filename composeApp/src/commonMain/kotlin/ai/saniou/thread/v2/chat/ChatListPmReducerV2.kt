package ai.saniou.thread.v2.chat

import ai.saniou.thread.domain.paging.PageAnchor

/**
 * Private-message half of the chat-list reducer: mailbox paging, archive and the
 * PM open effect. Split out of [ChatListReducerV2] to keep both files readable;
 * every function is still called from that object's single `when`.
 */
object ChatListPmReducerV2 {
    internal fun onSelectPmFolder(
        state: ChatListStateV2,
        event: ChatListEventV2.SelectPmFolder,
    ): ChatListReductionV2 {
        if (state.pmFolder == event.folder && !state.pmNeedsLoad) return state.reduction()
        return state.copy(
            pmFolder = event.folder,
            pmItems = emptyList(),
            pmPhase = ChatListPhaseV2.Loading,
            pmError = null,
            pmNextToken = null,
            pmLoadingMore = false,
        ).reduction(
            ChatListEffectV2.LoadPrivateMessages(
                folder = event.folder,
                anchor = PageAnchor.Start,
                append = false,
            ),
        )
    }

    internal fun onPrivateMessagesLoaded(
        state: ChatListStateV2,
        event: ChatListEventV2.PrivateMessagesLoaded,
    ): ChatListReductionV2 {
        if (event.folder != state.pmFolder) return state.reduction()
        val items = if (event.append) {
            (state.pmItems + event.items).distinctBy { it.topicId }
        } else {
            event.items.distinctBy { it.topicId }
        }
        return state.copy(
            pmItems = items,
            pmPhase = ChatListPhaseV2.Ready,
            pmError = null,
            pmNextToken = event.nextToken,
            pmLoadingMore = false,
        ).reduction()
    }

    internal fun onPrivateMessagesFailed(
        state: ChatListStateV2,
        event: ChatListEventV2.PrivateMessagesFailed,
    ): ChatListReductionV2 {
        if (event.folder != state.pmFolder) return state.reduction()
        if (event.append && event.staleToken) {
            // A stale mailbox anchor restarts once; the restart is non-append,
            // so a second stale answer is an ordinary failure and cannot loop.
            return state.copy(
                pmItems = emptyList(),
                pmPhase = ChatListPhaseV2.Loading,
                pmError = null,
                pmNextToken = null,
                pmLoadingMore = false,
            ).reduction(
                ChatListEffectV2.LoadPrivateMessages(
                    folder = state.pmFolder,
                    anchor = PageAnchor.Start,
                    append = false,
                ),
            )
        }
        if (event.append) {
            // Keep pmNextToken so the footer retry requests exactly the same anchor.
            return state.copy(
                pmLoadingMore = false,
                bannerMessage = event.message,
                bannerIsError = true,
            ).reduction()
        }
        val empty = state.pmItems.isEmpty()
        return state.copy(
            pmPhase = if (empty) ChatListPhaseV2.Error else ChatListPhaseV2.Ready,
            pmError = event.message.takeIf { empty },
            pmLoadingMore = false,
            bannerMessage = event.message.takeIf { !empty },
            bannerIsError = !empty,
        ).reduction()
    }

    internal fun onLoadMorePrivateMessages(state: ChatListStateV2): ChatListReductionV2 {
        val token = state.pmNextToken ?: return state.reduction()
        if (state.pmLoadingMore) return state.reduction()
        return state.copy(pmLoadingMore = true).reduction(
            ChatListEffectV2.LoadPrivateMessages(
                folder = state.pmFolder,
                anchor = PageAnchor.After(token),
                append = true,
            ),
        )
    }






    internal fun onRequestArchive(
        state: ChatListStateV2,
        event: ChatListEventV2.RequestArchive,
    ): ChatListReductionV2 {
        if (state.archiving) return state.reduction()
        if (state.pmItems.none { it.topicId == event.topicId }) return state.reduction()
        return state.copy(pendingArchiveId = event.topicId, pmCompose = null).reduction()
    }

    internal fun onConfirmArchive(state: ChatListStateV2): ChatListReductionV2 {
        val id = state.pendingArchiveId ?: return state.reduction()
        if (state.archiving) return state.reduction()
        return state.copy(archiving = true).reduction(
            ChatListEffectV2.ArchivePrivateMessage(
                topicId = id,
                archive = state.pmFolder != ChatPmFolderV2.Archive,
            ),
        )
    }

    internal fun onArchived(
        state: ChatListStateV2,
        event: ChatListEventV2.Archived,
    ): ChatListReductionV2 = state.copy(
        pmItems = state.pmItems.filterNot { it.topicId == event.topicId },
        pendingArchiveId = null,
        archiving = false,
        bannerMessage = if (state.pmFolder == ChatPmFolderV2.Archive) {
            "已移回收件箱"
        } else {
            "已归档"
        },
        bannerIsError = false,
    ).reduction()
}
