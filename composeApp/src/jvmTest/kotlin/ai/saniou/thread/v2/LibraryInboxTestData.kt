package ai.saniou.thread.v2

import ai.saniou.coreui.v2.theme.ThreadSourceV2
import ai.saniou.thread.domain.model.content.ContentReference
import ai.saniou.thread.domain.model.content.ContentReferenceKind
import ai.saniou.thread.domain.model.inbox.InboxEvent
import ai.saniou.thread.domain.model.inbox.InboxKind
import ai.saniou.thread.v2.inbox.InboxItemV2
import ai.saniou.thread.v2.inbox.InboxStateV2
import ai.saniou.thread.v2.library.LibraryItemV2
import ai.saniou.thread.v2.library.LibraryStateV2
import ai.saniou.thread.v2.library.LibraryTypeV2
import kotlin.time.Instant

/** Deterministic Library fixtures shared by reducer, smoke and screenshot tests. */
fun libraryItem(
    id: String,
    type: LibraryTypeV2,
    title: String,
    tags: List<String> = emptyList(),
    topicId: String? = null,
    topicSourceId: String? = null,
    articleId: String? = null,
) = LibraryItemV2(
    id = id,
    type = type,
    title = title,
    snippet = "摘要 $id",
    meta = "2 小时前",
    tags = tags,
    topicSourceId = topicSourceId,
    topicId = topicId,
    articleId = articleId,
    source = if (topicSourceId != null) ThreadSourceV2.Tieba else ThreadSourceV2.Feed,
)

fun libraryPreviewState(): LibraryStateV2 = LibraryStateV2(
    items = listOf(
        libraryItem("q1", LibraryTypeV2.Quote, "帖子收藏：第一条", tags = listOf("技术"), topicId = "1024", topicSourceId = "tieba"),
        libraryItem("q2", LibraryTypeV2.Quote, "帖子收藏：第二条", tags = listOf("日常"), topicId = "2048", topicSourceId = "tieba"),
        libraryItem("t1", LibraryTypeV2.Text, "笔记：阅读摘录", tags = listOf("摘录")),
        libraryItem("l1", LibraryTypeV2.Link, "链接收藏：Kotlin"),
        libraryItem("i1", LibraryTypeV2.Image, "图片收藏"),
    ),
    knownTags = listOf("技术", "日常", "摘录"),
    phase = ai.saniou.thread.v2.library.LibraryLoadPhaseV2.Ready,
    nextOffset = null,
)

fun inboxEvent(
    id: String,
    kind: InboxKind,
    title: String,
    occurredAtMs: Long,
    read: Boolean = false,
    sourceId: String = "nmb",
    reference: ContentReference? = null,
) = InboxEvent(
    id = id,
    kind = kind,
    sourceId = sourceId,
    title = title,
    summary = "摘要 $id",
    reference = reference,
    occurredAt = Instant.fromEpochMilliseconds(occurredAtMs),
    readAt = if (read) Instant.fromEpochMilliseconds(occurredAtMs + 1) else null,
)

fun inboxItem(
    id: String,
    kind: InboxKind,
    title: String,
    timeLabel: String,
    read: Boolean = false,
    sourceId: String = "nmb",
    reference: ContentReference? = null,
): InboxItemV2 {
    val event = inboxEvent(id, kind, title, occurredAtMs = 1_000, read = read, sourceId = sourceId, reference = reference)
    return InboxItemV2(
        event = event,
        sourceName = "A岛",
        timeLabel = timeLabel,
        read = read,
        source = ThreadSourceV2.Nmbxd,
    )
}

fun inboxPreviewState(): InboxStateV2 = InboxStateV2(
    items = listOf(
        inboxItem(
            id = "m1",
            kind = InboxKind.MENTION,
            title = "有人在帖子里提到了你",
            timeLabel = "5 分钟前",
            reference = ContentReference(kind = ContentReferenceKind.TOPIC, id = "1024", sourceId = "nmb"),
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
    phase = ai.saniou.thread.v2.inbox.InboxLoadPhaseV2.Ready,
)

/** Named constructors so reducer tests read by intent, not by enum wiring. */
object V2LibraryFixtures {
    fun quote(id: String, title: String, tags: List<String> = emptyList()) =
        libraryItem(id, LibraryTypeV2.Quote, title, tags, topicId = "t-$id", topicSourceId = "tieba")

    fun text(id: String, title: String, tags: List<String> = emptyList()) =
        libraryItem(id, LibraryTypeV2.Text, title, tags)

    fun link(id: String, title: String) = libraryItem(id, LibraryTypeV2.Link, title)
}
