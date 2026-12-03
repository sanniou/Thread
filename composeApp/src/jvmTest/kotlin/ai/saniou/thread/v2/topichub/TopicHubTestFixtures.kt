package ai.saniou.thread.v2.topichub

internal val testTopicHub = TopicHubV2(
    id = "hub-1",
    name = "秋季摄影",
    description = "记录城市里的秋天。",
    discussCount = 1_200,
    relatedForums = listOf(
        TopicHubForumV2(channelId = "42", name = "摄影吧", description = "拍照与器材"),
    ),
    relatedThreads = listOf(
        TopicHubThreadV2(
            topicId = "t1",
            title = "街角的银杏",
            excerpt = "下午四点的光线最好。",
            channelName = "摄影吧",
            authorName = "阿岛",
            replyCount = 18,
            timeLabel = "2 小时前",
        ),
    ),
)

internal class FakeTopicHubDependencies(
    var result: Result<TopicHubV2?> = Result.success(testTopicHub),
) : TopicHubDependenciesV2 {
    val openedThreads = mutableListOf<Pair<String, String>>()
    val openedForums = mutableListOf<Pair<String, String>>()
    var loadCalls = 0

    override suspend fun load(
        sourceId: String,
        topicId: String,
        topicName: String,
    ): Result<TopicHubV2?> {
        loadCalls += 1
        return result
    }

    override fun openThread(sourceId: String, topicId: String) {
        openedThreads += sourceId to topicId
    }

    override fun openForum(sourceId: String, channelId: String) {
        openedForums += sourceId to channelId
    }
}
