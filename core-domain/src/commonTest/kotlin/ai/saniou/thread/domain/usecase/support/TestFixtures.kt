package ai.saniou.thread.domain.usecase.support

import ai.saniou.thread.domain.model.Tag
import ai.saniou.thread.domain.model.TagType
import ai.saniou.thread.domain.model.bookmark.Bookmark
import ai.saniou.thread.domain.model.forum.Account
import ai.saniou.thread.domain.model.forum.Author
import ai.saniou.thread.domain.model.forum.Channel
import ai.saniou.thread.domain.model.forum.Comment
import ai.saniou.thread.domain.model.forum.Image
import ai.saniou.thread.domain.model.forum.Notice
import ai.saniou.thread.domain.model.forum.PostDraft
import ai.saniou.thread.domain.model.forum.PostDraftKey
import ai.saniou.thread.domain.model.forum.PostDraftTargetKind
import ai.saniou.thread.domain.model.forum.SavedPostDraft
import ai.saniou.thread.domain.model.forum.Topic
import ai.saniou.thread.domain.model.forum.TopicMetadata
import ai.saniou.thread.domain.model.reader.Article
import ai.saniou.thread.domain.model.reader.FeedSource
import ai.saniou.thread.domain.model.reader.FeedType
import ai.saniou.thread.domain.model.social.SocialIdentity
import ai.saniou.thread.domain.model.social.SocialPost
import ai.saniou.thread.domain.model.social.SocialSourceDescriptor
import kotlin.time.Instant

/** One fixed instant keeps fixture comparisons stable across platforms. */
val testInstant: Instant = Instant.fromEpochMilliseconds(1_700_000_000_000L)

fun author(
    id: String = "u1",
    name: String = "阿宅",
    avatar: String? = null,
): Author = Author(id = id, name = name, avatar = avatar)

fun image(url: String = "https://example.com/a.png"): Image =
    Image(originalUrl = url, thumbnailUrl = "$url?thumb")

fun topic(
    id: String = "t1",
    sourceId: String = "nmb",
    channelId: String = "c1",
    channelName: String = "综合",
    title: String? = "标题",
    content: String = "正文",
    author: Author = author(),
    commentCount: Long = 3,
): Topic = Topic(
    id = id,
    channelId = channelId,
    channelName = channelName,
    title = title,
    content = content,
    summary = null,
    author = author,
    createdAt = testInstant,
    commentCount = commentCount,
    sourceId = sourceId,
    sourceName = sourceId.uppercase(),
    sourceUrl = "https://example.com/t/$id",
)

fun comment(
    id: String = "r1",
    topicId: String = "t1",
    content: String = "评论",
    floor: Long = 1,
    author: Author = author(),
): Comment = Comment(
    id = id,
    topicId = topicId,
    author = author,
    createdAt = testInstant,
    title = null,
    content = content,
    isAdmin = false,
    floor = floor,
)

fun topicMetadata(
    id: String = "t1",
    sourceName: String = "NMB",
    commentCount: Long = 3,
): TopicMetadata = TopicMetadata(
    id = id,
    channelId = "c1",
    channelName = "综合",
    title = "标题",
    author = author(),
    createdAt = testInstant,
    commentCount = commentCount,
    sourceName = sourceName,
    sourceUrl = "https://example.com/t/$id",
)

fun channel(
    id: String = "c1",
    name: String = "综合",
    sourceId: String = "nmb",
    tag: String? = null,
    children: List<Channel> = emptyList(),
): Channel = Channel(
    id = id,
    name = name,
    displayName = "综合版",
    description = "",
    descriptionText = null,
    groupId = "g1",
    groupName = "默认",
    sourceName = sourceId,
    sort = 0L,
    tag = tag,
    topicCount = 10L,
    postCount = 100L,
    autoDelete = null,
    children = children,
    sourceId = sourceId,
)

fun account(
    id: String = "acc1",
    sourceId: String = "nmb",
    alias: String? = "小号",
): Account = Account(
    id = id,
    sourceId = sourceId,
    alias = alias,
    value = "cookie-value",
    uid = "42",
    avatar = null,
    extraData = null,
    sort = 0L,
    isCurrent = true,
    lastUsedAt = testInstant,
    createdAt = testInstant,
)

fun notice(id: String = "n1", isRead: Boolean = false): Notice = Notice(
    id = id,
    content = "公告内容",
    date = testInstant,
    enable = true,
    isRead = isRead,
)

fun article(
    id: String = "a1",
    feedSourceId: String = "f1",
    title: String = "文章标题",
    isRead: Boolean = false,
    isBookmarked: Boolean = false,
): Article = Article(
    id = id,
    feedSourceId = feedSourceId,
    title = title,
    description = "摘要",
    content = "正文",
    link = "https://example.com/a/$id",
    publishDate = testInstant,
    isRead = isRead,
    isBookmarked = isBookmarked,
)

fun feedSource(id: String = "f1", name: String = "示例订阅"): FeedSource = FeedSource(
    id = id,
    name = name,
    url = "https://example.com/feed.xml",
    type = FeedType.RSS,
)

fun tag(id: String = "tag1", name: String = "稍后读"): Tag =
    Tag(id = id, name = name, type = TagType.USER)

fun textBookmark(id: String = "b1"): Bookmark = Bookmark.Text(
    id = id,
    createdAt = testInstant,
    tags = emptyList(),
    content = "收藏内容",
)

fun draftKey(
    sourceId: String = "nmb",
    targetKind: PostDraftTargetKind = PostDraftTargetKind.CHANNEL,
    targetId: String = "c1",
): PostDraftKey = PostDraftKey(
    sourceId = sourceId,
    targetKind = targetKind,
    targetId = targetId,
)

fun savedDraft(
    key: PostDraftKey = draftKey(),
    draft: PostDraft = PostDraft(content = "草稿"),
): SavedPostDraft = SavedPostDraft(
    key = key,
    draft = draft,
    updatedAtEpochMillis = testInstant.toEpochMilliseconds(),
)

fun socialSource(
    id: String = "mastodon",
    displayName: String = "Mastodon",
): SocialSourceDescriptor = SocialSourceDescriptor(
    id = id,
    displayName = displayName,
    baseUrl = "https://example.social",
)

fun socialPost(
    id: String = "sp1",
    sourceId: String = "mastodon",
    body: String = "动态",
): SocialPost = SocialPost(
    id = id,
    sourceId = sourceId,
    author = SocialIdentity(id = "u1", displayName = "阿宅"),
    body = body,
    createdAtEpochMillis = testInstant.toEpochMilliseconds(),
)
