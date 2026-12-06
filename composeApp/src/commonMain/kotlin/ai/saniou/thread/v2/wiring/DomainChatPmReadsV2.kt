package ai.saniou.thread.v2.wiring

import ai.saniou.thread.domain.paging.PageAnchor
import ai.saniou.thread.domain.source.PrivateMessageConnector
import ai.saniou.thread.v2.chat.ChatPmFolderV2
import ai.saniou.thread.v2.chat.ChatPrivateMessagePageV2
import kotlinx.coroutines.CancellationException

/**
 * Private-message reads for [DomainChatDependenciesV2], kept in their own file so the adapter
 * stays readable.
 *
 * The connector is looked up per call (it can be swapped when the source reconnects) and a missing
 * connector is a loud failure, never an empty mailbox. The page-token bookkeeping is the only place
 * that knows Discourse pages are zero-based.
 */
internal class DomainChatPmReadsV2(
    private val connector: () -> PrivateMessageConnector?,
    private val sourceId: String,
    private val sourceName: () -> String,
    private val nowMs: () -> Long,
) {
    suspend fun list(
        folder: ChatPmFolderV2,
        anchor: PageAnchor,
    ): Result<ChatPrivateMessagePageV2> {
        val messages = connector() ?: return unavailable()
        return try {
            val tokens = chatPmTokens(sourceId, folder)
            // 页码基准（Discourse 站内信零基）只在这里出现；连接器签名不变。
            val nativePage = tokens.nativePageOf(tokens.request(anchor))
            messages.list(folder.toDomain(), nativePage).map { result ->
                val page = tokens.page(
                    items = result.data.map { it.toPrivateMessageV2(nowMs()) },
                    nativePage = nativePage,
                    // `more_topics_url` 是连接器自己的“还有下一页”信号，不是满页推断。
                    hasMore = result.nextCursor != null,
                )
                ChatPrivateMessagePageV2(items = page.items, nextToken = page.next)
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Throwable) {
            Result.failure(error)
        }
    }

    suspend fun compose(
        recipients: List<String>,
        title: String,
        body: String,
        draftKey: String?,
    ): Result<String?> {
        val messages = connector() ?: return unavailable()
        return messages.compose(recipients, title, body, draftKey).map { it.topicId }
    }

    suspend fun currentUsername(): String? =
        connector()?.currentUsername()?.getOrNull()?.takeIf(String::isNotBlank)

    suspend fun archive(topicId: String, archive: Boolean): Result<Unit> {
        val messages = connector() ?: return unavailable()
        return messages.archive(topicId, archive)
    }

    private fun <T> unavailable(): Result<T> = Result.failure(
        UnsupportedOperationException("来源「${sourceName()}」未接入站内信"),
    )
}
