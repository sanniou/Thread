package ai.saniou.thread.domain.usecase.block

import ai.saniou.thread.domain.model.block.ContentBlock
import ai.saniou.thread.domain.model.block.ContentBlockScope
import ai.saniou.thread.domain.repository.ContentBlockRepository

class AddContentBlockUseCase(
    private val repository: ContentBlockRepository,
) {
    suspend fun keyword(
        keywords: List<String>,
        scope: ContentBlockScope = ContentBlockScope.Global,
    ): ContentBlock = repository.addKeywordRule(keywords, scope)

    suspend fun user(
        userId: String?,
        userName: String?,
        scope: ContentBlockScope = ContentBlockScope.Global,
    ): ContentBlock = repository.addUserRule(userId, userName, scope)
}
