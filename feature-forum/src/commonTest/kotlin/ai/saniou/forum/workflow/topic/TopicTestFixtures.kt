package ai.saniou.forum.workflow.topic

import ai.saniou.thread.domain.model.block.ContentBlock
import ai.saniou.thread.domain.model.forum.Topic
import androidx.paging.PagingData
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf

internal class FakeTopicFeedSource : TopicFeedSource {
    val pageCalls = mutableListOf<Int>()
    var blockCollections = 0

    override fun topics(page: Int): Flow<PagingData<Topic>> {
        pageCalls += page
        return flowOf(PagingData.empty())
    }

    override fun contentBlocks(): Flow<List<ContentBlock>> = flow {
        blockCollections++
        emit(emptyList())
    }
}

internal class FakeTopicText : TopicText {
    override suspend fun missingChannelDetail(): String = "missing-detail"

    override suspend fun actionFailed(error: String): String = "failed:$error"
}