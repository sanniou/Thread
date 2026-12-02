package ai.saniou.thread.domain.usecase.block

import ai.saniou.thread.domain.model.block.ContentBlock
import ai.saniou.thread.domain.model.block.ContentBlockType
import ai.saniou.thread.domain.usecase.support.FakeContentBlockRepository
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame

class ContentBlockUseCasesTest {
    @Test
    fun observeReturnsRepositoryFlow() = runTest {
        val expected = listOf(ContentBlock(id = 1L, type = ContentBlockType.KEYWORD, keywords = listOf("广告")))
        val repository = FakeContentBlockRepository().apply { blocksFlow = flowOf(expected) }

        val result = ObserveContentBlocksUseCase(repository)().toList()

        assertEquals(listOf(expected), result)
    }

    @Test
    fun observeExposesRepositoryFlowInstance() = runTest {
        val repository = FakeContentBlockRepository()

        assertSame(repository.blocksFlow, ObserveContentBlocksUseCase(repository)())
    }

    @Test
    fun addKeywordRuleForwardsKeywords() = runTest {
        val repository = FakeContentBlockRepository()
        val expected = ContentBlock(id = 3L, type = ContentBlockType.KEYWORD, keywords = listOf("a", "b"))
        repository.keywordResult = expected

        val result = AddContentBlockUseCase(repository).keyword(listOf("a", "b"))

        assertSame(expected, result)
        assertEquals(listOf(listOf("a", "b")), repository.keywordCalls)
    }

    @Test
    fun addUserRuleForwardsIdOrName() = runTest {
        val repository = FakeContentBlockRepository()

        AddContentBlockUseCase(repository).user(userId = "u1", userName = null)

        assertEquals(listOf<Pair<String?, String?>>("u1" to null), repository.userCalls)
    }

    @Test
    fun addUserRuleAllowsNameOnly() = runTest {
        val repository = FakeContentBlockRepository()

        AddContentBlockUseCase(repository).user(userId = null, userName = "广告哥")

        assertEquals(listOf<Pair<String?, String?>>(null to "广告哥"), repository.userCalls)
    }

    @Test
    fun removeForwardsRuleId() = runTest {
        val repository = FakeContentBlockRepository()

        RemoveContentBlockUseCase(repository)(42L)

        assertEquals(listOf(42L), repository.removedIds)
    }
}
