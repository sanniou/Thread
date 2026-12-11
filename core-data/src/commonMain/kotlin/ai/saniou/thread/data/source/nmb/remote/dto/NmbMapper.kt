package ai.saniou.thread.data.source.nmb.remote.dto

import ai.saniou.corecommon.utils.toTime
import ai.saniou.thread.data.mapper.toDomain
import ai.saniou.thread.db.table.forum.ImageQueries
import ai.saniou.thread.db.table.forum.SelectSubscriptionTopic
import ai.saniou.thread.db.table.forum.TimeLine
import ai.saniou.thread.domain.model.Tag
import ai.saniou.thread.domain.model.TagType
import ai.saniou.thread.domain.model.forum.*
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

fun nmbTimelineChannelId(fid: Long): String = "timeline:$fid"

/**
 * 把频道 id 还原成 `(fid, 是否时间线)`。
 *
 * `timeline:4` 是时间线 4；`4` 是版块 4（保持旧数据、深链和缓存里的裸数字可用）。
 */
fun parseNmbChannelId(raw: String): Pair<Long, Boolean>? {
    val timeline = raw.startsWith(TIMELINE_PREFIX)
    val number = if (timeline) raw.removePrefix(TIMELINE_PREFIX) else raw
    return number.toLongOrNull()?.let { it to timeline }
}

internal const val TIMELINE_PREFIX = "timeline:"

fun TimeLine.toDomain(): Channel = Channel(
    id = nmbTimelineChannelId(id),
    name = name,
    sourceName = "nmb",
    sourceId = "nmb",
    tag = "timeline",
    displayName = displayName,
    description = notice,
    descriptionText = null,
    groupId = "-1",
    groupName = "TimeLine",
    topicCount = null, // 服务端只给 maxPage（页数），由页数推条数只会编造数据
    postCount = null,
    autoDelete = null,
    interval = null,
    safeMode = null,
    parentId = null,
    color = null,
    textColor = null,
    icon = null,
    emoji = null,
    styleType = null,
    listViewStyle = null,
    logoUrl = null,
    bannerUrl = null,
    slug = null,
    canCreateTopic = null,
    sort = null
)

// Helper to create single Image list
private fun createImageList(img: String?, ext: String?, cdnUrl: String): List<Image> {
    return if (!img.isNullOrEmpty() && !ext.isNullOrEmpty()) {
        val baseUrl = cdnUrl.removeSuffix("/")
        listOf(
            Image(
                originalUrl = "$baseUrl/image/$img$ext",
                thumbnailUrl = "$baseUrl/thumb/$img$ext",
                extension = ext
            )
        )
    } else {
        emptyList()
    }
}

// Helper to create Author
private fun createAuthor(userHash: String?, name: String?): Author {
    return Author(
        id = userHash ?: "",
        name = name ?: "",
        sourceName = "nmb"
    )
}

@OptIn(ExperimentalTime::class)
fun SelectSubscriptionTopic.toDomain(imageQueries: ImageQueries? = null): Topic {
    val images = imageQueries?.getImagesByParent(
        sourceId = "nmb",
        parentId = id,
        parentType = ImageType.Topic
    )?.executeAsList()?.map { it.toDomain() }
        ?: emptyList()

    return Topic(
        id = id,
        sourceName = "nmb",
        sourceId = "nmb",
        sourceUrl = "https://nmb.ai/thread/$id",
        title = title ?: "",
        content = content ?: "",
        author = createAuthor(authorId, authorName),
        createdAt = Instant.fromEpochMilliseconds(createdAt),
        channelId = channelId,
        channelName = "", // DB doesn't store
        commentCount = commentCount,
        images = images,
        isLocal = isLocal == 1L,
        comments = emptyList(),
        tags = emptyList(),
        summary = null,
        lastViewedCommentId = null
    )
}

@OptIn(ExperimentalTime::class)
fun Thread.toDomain(
    cdnUrl: String,
    /**
     * The catalog id of the channel this page was read through. A timeline read must keep
     * its `timeline:` namespace, otherwise opening the channel from a topic resolves to the
     * same-numbered board instead.
     */
    channelId: String = fid.toString(),
    channelName: String = "",
): Topic = Topic(
    id = id.toString(),
    sourceName = "nmb",
    sourceId = "nmb",
    sourceUrl = "https://nmb.ai/thread/$id",
    title = title,
    content = content,
    author = createAuthor(userHash, name),
    createdAt = now.toTime(), // DTO uses 'now' string
    channelId = channelId,
    channelName = channelName,
    commentCount = replyCount,
    images = createImageList(img, ext, cdnUrl),
    isLocal = false,
    comments = replies
        .filter { it.id != 9999999L }
        // NMB has no floors; a page-relative `index + 2` disagreed with the site's post id the
        // moment a reply was deleted. The id is the display reference (`No.<id>`), never an
        // ordinal: floor stays 0.
        .map { reply ->
            reply.toDomain(
                id.toString(),
                cdnUrl,
                floor = 0L,
                opUserHash = userHash,
                postLabel = "No.${reply.id}",
            )
        },
    summary = null,
    tags = mutableListOf<Tag>().apply {
        // 回复的 `sage` 在参考实现里驱动每条回复的「已SAGE」标记（lightdao
        // `lib/ui/widget/reply_item.dart`），但 Thread 的 `Comment` 领域模型没有承载
        // 单条回复标签的通道；唯一现成的载体是串级别的 SAGE 标签，所以只要串本身
        // 或被展示的回复里有一条 SAGE，就把标签挂到串上（宁可多显示一个标记，也不静默丢弃）。
        if (sage > 0 || replies.any { it.sage > 0 }) {
            add(Tag(id = "sage", name = "SAGE", type = TagType.SYSTEM))
        }
        if (admin > 0) add(Tag(id = "admin", name = "Admin", type = TagType.SYSTEM))
        if (hide > 0) add(Tag(id = "hide", name = "Hide", type = TagType.SYSTEM))
    },
)

/**
 * One NMB reply as a [Comment].
 *
 * The payload carries no floor: a reply is identified by its post id, which the site
 * prints as `No.<id>`. [floor] therefore stays `0` (the "no ordinal" sentinel) and the
 * display reference travels in [Comment.postLabel]; overloading the floor with an 8-digit
 * id made every `#N` gutter, floor total and jump read the id as an ordinal position.
 */
@OptIn(ExperimentalTime::class)
fun ThreadReply.toDomain(
    topicId: String,
    cdnUrl: String,
    floor: Long,
    /** The thread author's hash: NMB identifies the 楼主 by hash, not by name or id. */
    opUserHash: String? = null,
    /** The source's own reference label (`No.<id>`); never parsed as a number. */
    postLabel: String? = null,
): Comment {
    return Comment(
        id = id.toString(),
        topicId = topicId,
        author = createAuthor(userHash, name),
        createdAt = now.toTime(),
        title = title,
        content = content,
        images = createImageList(img, ext, cdnUrl),
        isAdmin = admin > 0,
        isPo = opUserHash != null && userHash == opUserHash,
        // The payload itself carries no floor; `0` is the "not an ordinal" sentinel.
        floor = floor,
        replyToId = null,
        sourceId = "nmb",
        postLabel = postLabel,
    )
}

@OptIn(ExperimentalTime::class)
fun Thread.toDomainComment(sourceId: String, cdnUrl: String): Comment {
    return Comment(
        id = id.toString(),
        topicId = id.toString(), // 主楼的 topicId 就是它自己
        author = createAuthor(userHash, name),
        createdAt = now.toTime(),
        title = title,
        content = content,
        images = createImageList(img, ext, cdnUrl),
        isAdmin = admin > 0,
        floor = 1, // 主楼默认 1 楼
        replyToId = null,
        sourceId = sourceId
    )
}


@OptIn(ExperimentalTime::class)
fun ForumThread.toDomain(
    cdnUrl: String,
    channelId: String = fid.toString(),
    channelName: String = "",
): Topic {
    val author = Author(
        id = userHash,
        name = name,
        sourceName = "nmb"
    )
    val images = createImageList(img, ext, cdnUrl)

    return Topic(
        id = id.toString(),
        sourceName = "nmb",
        sourceId = "nmb",
        sourceUrl = "https://nmb.ai/thread/$id",
        title = title,
        content = content,
        summary = content,
        author = author,
        createdAt = now.toTime(),
        channelId = channelId, // channelId
        channelName = channelName,
        commentCount = replyCount, // commentCount
        images = images,
        isLocal = false,
        // fixme  后续处理 lastReadCommentId 和 comments
        lastViewedCommentId = null,
        tags = mutableListOf<Tag>().apply {
            if (sage > 0) add(Tag(id = "sage", name = "SAGE", type = TagType.SYSTEM))
            if (admin > 0) add(Tag(id = "admin", name = "Admin", type = TagType.SYSTEM))
            if (hide > 0) add(Tag(id = "hide", name = "Hide", type = TagType.SYSTEM))
        },
        lastReplyAt = (replies.maxOfOrNull { it.now.nowToEpochMilliseconds() }
            ?: now.nowToEpochMilliseconds()),
        comments = replies.map { reply ->
            // No floor is knowable here: NMB numbers posts, not floors, and a listing preview
            // has no page context. The post id is the reference (`No.<id>`), not an ordinal.
            reply.toDomain(
                id.toString(),
                cdnUrl,
                floor = 0L,
                opUserHash = userHash,
                postLabel = "No.${reply.id}",
            )
        },
    )
}
