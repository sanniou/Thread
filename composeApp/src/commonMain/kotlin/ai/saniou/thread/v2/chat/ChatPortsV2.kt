package ai.saniou.thread.v2.chat

import androidx.compose.runtime.Immutable

/**
 * The two Chat ports bound to one source. The app builds both from one
 * `DomainChatDependenciesV2`; shell tests pass fakes. Kept as a pair so the host
 * can resolve a source once and hand the same instance to the list and the
 * conversation route.
 */
@Immutable
data class ChatPortsV2(
    val list: ChatListDependenciesV2 = ChatListDependenciesV2.Empty,
    val conversation: ChatConversationDependenciesV2 = ChatConversationDependenciesV2.Empty,
)
