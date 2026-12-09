package ai.saniou.thread.feature.wiring

import ai.saniou.thread.domain.model.block.ContentBlock
import ai.saniou.thread.domain.model.block.ContentBlockMatch
import ai.saniou.thread.domain.model.block.ContentBlockMatcher
import ai.saniou.thread.domain.model.block.ContentBlockTarget
import ai.saniou.thread.domain.repository.ContentBlockRepository
import kotlinx.coroutines.CancellationException

/**
 * The one place that asks "is this row hidden, and why".
 *
 * Every surface that can render a row (thread floors, 楼中楼, feed rows, search hits, social
 * posts, inbox events) goes through [hiddenReason]; the rule store, the matcher and the
 * scoping live behind it. There is deliberately no second predicate: a surface that wants a
 * different rule set would have to come here and change this file.
 *
 * A repository failure is not an excuse to hide content: an unreadable rule list means the
 * rules are unknown, and unknown rules hide nothing.
 */
class DomainContentBlockFilter(
    private val repository: ContentBlockRepository?,
) {
    private var cache: List<ContentBlock>? = null

    /** The rule list as last read; `null` until [refresh] succeeded at least once. */
    val rules: List<ContentBlock>? get() = cache

    /**
     * Reloads the rules and returns whether the read succeeded.
     *
     * A failed read keeps the previous list instead of clearing it, so a transient database
     * error cannot silently un-hide rows mid-session.
     */
    suspend fun refresh(): Boolean {
        val repo = repository ?: return false
        return try {
            cache = repo.getBlocks()
            true
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Throwable) {
            false
        }
    }

    /**
     * The rule hiding [target], or `null` when the row is visible.
     *
     * [refresh] is the caller's decision (one read per page load, not one per row), so a page
     * that renders 200 floors still reads the rule table once.
     */
    fun hiddenReason(target: ContentBlockTarget): ContentBlockMatch? {
        val rules = cache ?: return null
        if (rules.isEmpty()) return null
        return ContentBlockMatcher.firstMatch(target, rules)
    }

    /** Convenience for a row whose only identity is its author and body. */
    fun hiddenReason(
        text: String?,
        userId: String? = null,
        userName: String? = null,
        sourceId: String? = null,
        channelId: String? = null,
        topicId: String? = null,
    ): ContentBlockMatch? = hiddenReason(
        ContentBlockTarget(
            text = text,
            userId = userId,
            userName = userName,
            sourceId = sourceId,
            channelId = channelId,
            topicId = topicId,
        ),
    )

    /** Adds a rule through the one repository and keeps the cache in step. */
    suspend fun addUserRule(userId: String?, userName: String?): Boolean =
        mutate { it.addUserRule(userId = userId, userName = userName) }

    suspend fun addKeywordRule(keywords: List<String>): Boolean =
        mutate { it.addKeywordRule(keywords) }

    suspend fun removeBlock(id: Long): Boolean = mutate { it.removeBlock(id) }

    private suspend fun mutate(write: suspend (ContentBlockRepository) -> Unit): Boolean {
        val repo = repository ?: return false
        return try {
            write(repo)
            cache = repo.getBlocks()
            true
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Throwable) {
            false
        }
    }

    companion object {
        /** A filter with no store: every row stays visible and every write fails honestly. */
        val Unsupported: DomainContentBlockFilter = DomainContentBlockFilter(null)
    }
}
