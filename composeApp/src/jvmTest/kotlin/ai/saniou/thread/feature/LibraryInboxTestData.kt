package ai.saniou.thread.feature

import ai.saniou.coreui.components.theme.ThreadSource
import ai.saniou.thread.domain.model.Tag
import ai.saniou.thread.domain.model.bookmark.Bookmark
import ai.saniou.thread.domain.model.content.ContentReference
import ai.saniou.thread.domain.model.content.ContentReferenceKind
import ai.saniou.thread.domain.model.inbox.InboxEvent
import ai.saniou.thread.domain.model.inbox.InboxFilterCounts
import ai.saniou.thread.domain.model.inbox.InboxKind
import ai.saniou.thread.feature.inbox.InboxItem
import ai.saniou.thread.feature.inbox.InboxState
import ai.saniou.thread.feature.library.LibraryItem
import ai.saniou.thread.feature.library.LibraryState
import ai.saniou.thread.feature.library.LibraryType
import kotlin.time.Instant

private const val FIXTURE_CREATED_AT_MS = 1_700_000_000_000

/** Deterministic Library fixtures shared by reducer, smoke and screenshot tests. */
fun libraryItem(
    id: String,
    type: LibraryType,
    title: String,
    tags: List<String> = emptyList(),
    topicId: String? = null,
    topicSourceId: String? = null,
    articleId: String? = null,
    read: Boolean = false,
): LibraryItem {
    val tagModels = tags.mapIndexed { index, name -> Tag(id = "tag-$index-$name", name = name) }
    val createdAt = Instant.fromEpochMilliseconds(FIXTURE_CREATED_AT_MS)
    val bookmark: Bookmark = when (type) {
        LibraryType.Quote -> Bookmark.Quote(
            id = id,
            createdAt = createdAt,
            tags = tagModels,
            content = "$title 的摘录内容",
            sourceId = articleId ?: topicId ?: "t-$id",
            sourceType = if (articleId != null) "article" else "${topicSourceId ?: "tieba"}.Topic",
        )

        LibraryType.Text -> Bookmark.Text(
            id = id,
            createdAt = createdAt,
            tags = tagModels,
            content = "$title 的笔记正文",
        )

        LibraryType.Link -> Bookmark.Link(
            id = id,
            createdAt = createdAt,
            tags = tagModels,
            url = "https://example.test/$id",
            title = title,
            description = "关于 $title 的描述",
            favicon = null,
        )

        LibraryType.Image -> Bookmark.Image(
            id = id,
            createdAt = createdAt,
            tags = tagModels,
            url = "https://example.test/$id.png",
            width = 1200,
            height = 800,
        )

        LibraryType.Media -> Bookmark.Media(
            id = id,
            createdAt = createdAt,
            tags = tagModels,
            url = "https://example.test/$id.mp4",
            mimeType = "video/mp4",
            duration = 42,
        )

        LibraryType.All -> error("fixture needs a concrete type")
    }
    val payloadUrl = when (bookmark) {
        is Bookmark.Link -> bookmark.url
        is Bookmark.Image -> bookmark.url
        is Bookmark.Media -> bookmark.url
        else -> null
    }
    return LibraryItem(
        bookmark = bookmark,
        type = type,
        title = title,
        snippet = "摘要 $id",
        meta = "2 小时前",
        tags = tags,
        url = payloadUrl,
        topicSourceId = topicSourceId,
        topicId = topicId,
        articleId = articleId,
        read = read,
        source = if (topicSourceId != null) ThreadSource.Tieba else ThreadSource.Feed,
    )
}

fun libraryPreviewState(): LibraryState = LibraryState(
    items = listOf(
        libraryItem("q1", LibraryType.Quote, "帖子收藏：第一条", tags = listOf("技术"), topicId = "1024", topicSourceId = "tieba"),
        libraryItem("q2", LibraryType.Quote, "帖子收藏：第二条", tags = listOf("日常"), topicId = "2048", topicSourceId = "tieba"),
        libraryItem("t1", LibraryType.Text, "笔记：阅读摘录", tags = listOf("摘录")),
        libraryItem("l1", LibraryType.Link, "链接收藏：Kotlin"),
        libraryItem("i1", LibraryType.Image, "图片收藏"),
    ),
    knownTags = listOf("技术", "日常", "摘录"),
    phase = ai.saniou.thread.feature.library.LibraryLoadPhase.Ready,
    nextToken = null,
    hasMore = false,
    totalCount = 5,
    typeCounts = mapOf(
        LibraryType.Quote to 2,
        LibraryType.Text to 1,
        LibraryType.Link to 1,
        LibraryType.Image to 1,
    ),
)

fun inboxEvent(
    id: String,
    kind: InboxKind,
    title: String,
    occurredAtMs: Long,
    read: Boolean = false,
    sourceId: String = "nmb",
    reference: ContentReference? = null,
    actorName: String? = null,
) = InboxEvent(
    id = id,
    kind = kind,
    sourceId = sourceId,
    title = title,
    summary = "摘要 $id",
    reference = reference,
    occurredAt = Instant.fromEpochMilliseconds(occurredAtMs),
    readAt = if (read) Instant.fromEpochMilliseconds(occurredAtMs + 1) else null,
    actorName = actorName,
)

fun inboxItem(
    id: String,
    kind: InboxKind,
    title: String,
    timeLabel: String,
    read: Boolean = false,
    sourceId: String = "nmb",
    reference: ContentReference? = null,
    actorName: String? = null,
    dayBucket: ai.saniou.thread.feature.inbox.InboxDayBucket =
        ai.saniou.thread.feature.inbox.InboxDayBucket.Earlier,
): InboxItem {
    val event = inboxEvent(
        id = id,
        kind = kind,
        title = title,
        occurredAtMs = 1_000,
        read = read,
        sourceId = sourceId,
        reference = reference,
        actorName = actorName,
    )
    return InboxItem(
        event = event,
        sourceName = "A岛",
        timeLabel = timeLabel,
        absoluteTimeLabel = "2023-11-14 22:13",
        read = read,
        source = ThreadSource.Nmbxd,
        dayBucket = dayBucket,
    )
}

fun inboxPreviewState(): InboxState = InboxState(
    items = listOf(
        inboxItem(
            id = "m1",
            kind = InboxKind.MENTION,
            title = "有人在帖子里提到了你",
            timeLabel = "5 分钟前",
            reference = ContentReference(kind = ContentReferenceKind.TOPIC, id = "1024", sourceId = "nmb"),
            actorName = "岛民甲",
        ),
        inboxItem(
            id = "r1",
            kind = InboxKind.REPLY,
            title = "你的帖子收到一条回复",
            timeLabel = "1 小时前",
            read = true,
            reference = ContentReference(kind = ContentReferenceKind.TOPIC, id = "2048", sourceId = "nmb"),
        ),
        inboxItem(
            id = "s1",
            kind = InboxKind.SYSTEM,
            title = "系统维护通知",
            timeLabel = "昨天",
            sourceId = "system",
        ),
    ),
    phase = ai.saniou.thread.feature.inbox.InboxLoadPhase.Ready,
    counts = InboxFilterCounts(all = 3, unread = 2, mentions = 1, system = 1),
    totalCount = 3,
    nextToken = null,
    hasMore = false,
)

/** Named constructors so reducer tests read by intent, not by enum wiring. */
object LibraryFixtures {
    fun quote(id: String, title: String, tags: List<String> = emptyList()) =
        libraryItem(id, LibraryType.Quote, title, tags, topicId = "t-$id", topicSourceId = "tieba")

    fun text(id: String, title: String, tags: List<String> = emptyList()) =
        libraryItem(id, LibraryType.Text, title, tags)

    fun link(id: String, title: String) = libraryItem(id, LibraryType.Link, title)
}
