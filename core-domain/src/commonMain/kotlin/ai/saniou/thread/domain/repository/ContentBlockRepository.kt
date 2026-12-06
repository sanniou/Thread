package ai.saniou.thread.domain.repository

import ai.saniou.thread.domain.model.block.ContentBlock
import ai.saniou.thread.domain.model.block.ContentBlockScope
import kotlinx.coroutines.flow.Flow

/**
 * Local block rules.
 *
 * One store for both rule kinds and every scope: the reader manages them in one place and every
 * list surface asks the same store. [ContentBlockScope] decides where a rule applies; a rule added
 * without a scope is global, which is what every pre-scope rule already meant.
 */
interface ContentBlockRepository {
    fun observeBlocks(): Flow<List<ContentBlock>>

    suspend fun getBlocks(): List<ContentBlock>

    suspend fun addKeywordRule(
        keywords: List<String>,
        scope: ContentBlockScope = ContentBlockScope.Global,
    ): ContentBlock

    suspend fun addUserRule(
        userId: String?,
        userName: String?,
        scope: ContentBlockScope = ContentBlockScope.Global,
    ): ContentBlock

    suspend fun removeBlock(id: Long)

    suspend fun clearBlocks()
}
