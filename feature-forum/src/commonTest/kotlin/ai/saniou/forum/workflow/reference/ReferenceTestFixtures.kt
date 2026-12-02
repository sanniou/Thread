package ai.saniou.forum.workflow.reference

import ai.saniou.thread.domain.model.forum.Author
import ai.saniou.thread.domain.model.forum.Comment
import ai.saniou.thread.domain.repository.ReferenceRepository
import ai.saniou.thread.domain.usecase.post.GetReferenceUseCase
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlin.time.Instant

internal fun testComment(id: String = "1", content: String = "quoted"): Comment = Comment(
    id = id,
    topicId = "topic-1",
    author = Author(id = "author-1", name = "alice"),
    createdAt = Instant.fromEpochMilliseconds(0),
    title = null,
    content = content,
    isAdmin = false,
    floor = 1,
)

internal class FakeReferenceRepository(
    var handler: (Long) -> Flow<Comment> = { flowOf(testComment(it.toString())) },
) : ReferenceRepository {
    val requests = mutableListOf<Long>()

    override fun getReference(id: Long): Flow<Comment> {
        requests += id
        return handler(id)
    }
}

internal fun referenceDependencies(
    repository: FakeReferenceRepository = FakeReferenceRepository(),
    failureMessage: suspend (String?) -> String = { detail -> "failed:$detail" },
): ReferenceDependencies = ReferenceDependencies(
    getReference = GetReferenceUseCase(repository),
    failureMessage = failureMessage,
)
