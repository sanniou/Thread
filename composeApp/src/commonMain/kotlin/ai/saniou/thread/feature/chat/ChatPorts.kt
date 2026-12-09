package ai.saniou.thread.feature.chat

import androidx.compose.runtime.Immutable

/**
 * The two Chat ports bound to one source. The app builds both from one
 * `DomainChatDependencies`; shell tests pass fakes. Kept as a pair so the host
 * can resolve a source once and hand the same instance to the list and the
 * conversation route.
 */
@Immutable
data class ChatPorts(
    val list: ChatListDependencies = ChatListDependencies.Empty,
    val conversation: ChatConversationDependencies = ChatConversationDependencies.Empty,
)
