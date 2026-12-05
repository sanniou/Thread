package ai.saniou.thread.data.source.tieba

import ai.saniou.thread.data.source.tieba.model.ForumPageBean
import ai.saniou.thread.data.source.tieba.model.ForumRecommend
import ai.saniou.thread.data.source.tieba.model.SubFloorListBean
import ai.saniou.thread.data.source.tieba.model.ThreadContentBean
import ai.saniou.thread.domain.model.forum.Author
import ai.saniou.thread.domain.model.forum.Channel
import ai.saniou.thread.domain.model.forum.Comment
import ai.saniou.thread.domain.model.forum.Image
import ai.saniou.thread.domain.model.forum.Poll
import ai.saniou.thread.domain.model.forum.PollOption
import ai.saniou.thread.domain.model.Tag
import ai.saniou.thread.domain.model.TagType
import ai.saniou.thread.domain.model.forum.Topic
import com.huanchengfly.tieba.post.api.models.protos.forumRecommend.ForumRecommendResponse
import com.huanchengfly.tieba.post.api.models.protos.frsPage.FrsPageResponse
import com.huanchengfly.tieba.post.api.models.protos.hotThreadList.HotThreadListResponse
import com.huanchengfly.tieba.post.api.models.protos.pbPage.PbPageResponse
import com.huanchengfly.tieba.post.api.models.protos.personalized.PersonalizedResponse
import com.huanchengfly.tieba.post.api.models.protos.topicList.TopicListResponse
import com.huanchengfly.tieba.post.api.models.protos.pbFloor.PbFloorResponse
import com.huanchengfly.tieba.post.api.models.protos.userLike.UserLikeResponse
import kotlin.time.Clock
import kotlin.time.Instant

object TiebaMapper {

    const val SOURCE_ID = "tieba"
    const val SOURCE_NAME = "Tieba"
    private const val BASE_URL = "https://tieba.baidu.com"

    fun mapForumRecommendToChannels(response: ForumRecommend): List<Channel> {
        return response.likeForum.map { forum ->
            Channel(
                id = forum.forumId,
                name = forum.forumName,
                displayName = forum.forumName,
                description = "",
                descriptionText = null,
                groupId = "tieba_fav",
                groupName = "关注的吧",
                sourceName = SOURCE_NAME,
                sourceId = SOURCE_ID,
                sort = 0,
                topicCount = null,
                postCount = null,
                autoDelete = null,
                logoUrl = forum.avatar,
                icon = "font-awesome:fa-comments"
            )
        }
    }

    fun mapForumRecommendResponseToChannels(response: ForumRecommendResponse): List<Channel> {
        val likeForum = response.data_?.like_forum ?: emptyList()
        return likeForum.map { forum ->
            Channel(
                id = forum.forum_id.toString(),
                name = forum.forum_name,
                displayName = forum.forum_name,
                description = "",
                descriptionText = null,
                groupId = "tieba_fav",
                groupName = "关注的吧",
                sourceName = SOURCE_NAME,
                sourceId = SOURCE_ID,
                sort = 0,
                topicCount = null,
                postCount = null,
                autoDelete = null,
                logoUrl = forum.avatar,
                icon = "font-awesome:fa-comments"
            )
        }
    }

    fun mapEntityToChannel(entity: ai.saniou.thread.db.table.forum.Channel): Channel {
        return Channel(
            id = entity.id,
            name = entity.name,
            displayName = entity.displayName,
            description = entity.description,
            descriptionText = entity.descriptionText,
            groupId = entity.fGroup,
            groupName = "",
            sourceName = SOURCE_NAME,
            sourceId = SOURCE_ID,
            sort = entity.sort,
            topicCount = entity.topicCount,
            postCount = entity.postCount,
            autoDelete = entity.autoDelete,
            interval = entity.interval,
            safeMode = entity.safeMode,
            parentId = entity.parentId,
            color = entity.color,
            textColor = entity.textColor,
            icon = entity.icon,
            emoji = entity.emoji,
            styleType = entity.styleType,
            listViewStyle = entity.listViewStyle,
            logoUrl = entity.logoUrl,
            bannerUrl = entity.bannerUrl,
            slug = entity.slug,
            canCreateTopic = entity.canCreateTopic == 1L
        )
    }

    fun mapChannelToEntity(channel: Channel): ai.saniou.thread.db.table.forum.Channel {
        return ai.saniou.thread.db.table.forum.Channel(
            id = channel.id,
            sourceId = SOURCE_ID,
            fGroup = channel.groupId,
            sort = channel.sort,
            name = channel.name,
            displayName = channel.displayName,
            description = channel.description,
            descriptionText = channel.descriptionText,
            interval = channel.interval,
            safeMode = channel.safeMode,
            autoDelete = channel.autoDelete,
            topicCount = channel.topicCount,
            postCount = channel.postCount,
            permissionLevel = null,
            forumFuseId = null,
            status = null,
            parentId = channel.parentId,
            color = channel.color,
            textColor = channel.textColor,
            icon = channel.icon,
            emoji = channel.emoji,
            styleType = channel.styleType,
            listViewStyle = channel.listViewStyle,
            logoUrl = channel.logoUrl,
            bannerUrl = channel.bannerUrl,
            slug = channel.slug,
            canCreateTopic = if (channel.canCreateTopic == true) 1L else 0L
        )
    }

    fun mapForumPageToTopics(response: ForumPageBean): List<Topic> {
        val forumName = response.forum?.name ?: ""
        val forumId = response.forum?.id ?: ""

        return response.threadList?.mapNotNull { thread ->
            if (thread.tid == null) return@mapNotNull null

            val author = Author(
                id = thread.authorId ?: "0",
                name = response.userList?.find { it.id == thread.authorId }?.nameShow
                    ?: response.userList?.find { it.id == thread.authorId }?.name
                    ?: "Unknown",
                avatar = response.userList?.find { it.id == thread.authorId }?.portrait?.let {
                    "https://tb.himg.baidu.com/sys/portrait/item/$it"
                },
                sourceName = SOURCE_NAME
            )

            val images = thread.media?.mapNotNull { media ->
                if (media.type == "3") { // Image type
                    Image(
                        originalUrl = media.bigPic ?: media.originPic ?: media.srcPic ?: "",
                        thumbnailUrl = media.srcPic ?: media.bigPic ?: "",
                        width = null, // Width/Height not available in MediaInfoBean
                        height = null
                    )
                } else null
            } ?: emptyList()

            Topic(
                id = thread.tid,
                channelId = forumId,
                channelName = forumName,
                title = thread.title,
                content = thread.abstractBeans?.joinToString("\n") { it?.text ?: "" } ?: "",
                summary = thread.abstractBeans?.joinToString("") { it?.text ?: "" },
                author = author,
                createdAt = thread.createTime?.toLongOrNull()?.let { Instant.fromEpochSeconds(it) }
                    ?: Instant.fromEpochSeconds(0),
                commentCount = thread.replyNum?.toLongOrNull() ?: 0,
                images = images,
                isLocal = false,
                sourceName = SOURCE_NAME,
                sourceId = SOURCE_ID,
                sourceUrl = "$BASE_URL/p/${thread.tid}",
                tags = emptyList()
            )
        } ?: emptyList()
    }

    fun mapThreadContentToTopic(response: ThreadContentBean, threadId: String): Topic {
        val forumId = response.forum?.id ?: response.displayForum?.id ?: ""
        val forumName = response.forum?.name ?: response.displayForum?.name ?: ""

        val mainPost = response.postList?.firstOrNull { it.floor == "1" }
            ?: response.postList?.firstOrNull()

        val authorBean = mainPost?.author ?: response.thread?.author
        val author = Author(
            id = authorBean?.id ?: "0",
            name = authorBean?.nameShow ?: authorBean?.name ?: "Unknown",
            avatar = authorBean?.portrait?.let { "https://tb.himg.baidu.com/sys/portrait/item/$it" },
            sourceName = SOURCE_NAME
        )

        val threadTitle = response.thread?.title ?: mainPost?.title ?: ""

        // Extract content from first post
        val content =
            mainPost?.content?.joinToString("") { contentBean: ThreadContentBean.ContentBean ->
                when (contentBean.type) {
                    "0" -> contentBean.text ?: "" // Text
                    "1" -> "<a href=\"${contentBean.link}\">${contentBean.text}</a>" // Link
                    "2" -> if (contentBean.text == "#") "" else contentBean.text
                        ?: "" // Emoji/Smiley (simplified)
                    "3" -> "<img src=\"${contentBean.bigCdnSrc ?: contentBean.cdnSrc ?: contentBean.src}\" />" // Image
                    else -> contentBean.text ?: ""
                }
            } ?: ""

        val images = mainPost?.content?.filter { it.type == "3" }
            ?.map { contentBean: ThreadContentBean.ContentBean ->
                Image(
                    originalUrl = contentBean.bigCdnSrc ?: contentBean.cdnSrc ?: contentBean.src
                    ?: "",
                    thumbnailUrl = contentBean.cdnSrc ?: contentBean.src ?: "",
                    width = contentBean.width?.toIntOrNull(),
                    height = contentBean.height?.toIntOrNull()
                )
            } ?: emptyList()

        return Topic(
            id = threadId,
            channelId = forumId,
            channelName = forumName,
            title = threadTitle,
            content = content,
            summary = null,
            author = author,
            createdAt = mainPost?.time?.toLongOrNull()?.let { Instant.fromEpochSeconds(it) }
                ?: Instant.fromEpochSeconds(0),
            commentCount = response.thread?.replyNum?.toLongOrNull() ?: 0,
            images = images,
            isLocal = false,
            sourceName = SOURCE_NAME,
            sourceId = SOURCE_ID,
            sourceUrl = "$BASE_URL/p/$threadId",
            tags = if (authorBean?.isBawu == "1") listOf(
                Tag(
                    id = "admin",
                    name = "Admin",
                    type = TagType.SYSTEM
                )
            ) else emptyList()
        )
    }

    fun mapThreadContentToComments(response: ThreadContentBean, topicId: String): List<Comment> {
        return response.postList.orEmpty().map { post ->
            val parentId = post.id.orEmpty()
            val previews = post.subPostList?.subPostList.orEmpty().map { subPost ->
                subPost.toComment(topicId, replyToId = parentId)
            }
            post.toComment(topicId, replyToId = null).copy(
                subCommentCount = tiebaSubCommentCount(
                    serverTotal = post.subPostNumber?.toIntOrNull(),
                    previewSize = previews.size,
                ),
                subCommentsPreview = previews,
            )
        }
    }

    /**
     * Tieba caps the inline 楼中楼 preview at `floor_rn` (4).
     *
     * A short preview is complete, so its length *is* the total. A full preview may have been
     * truncated, so a missing `sub_post_number` means "unknown" (0) rather than the 4 rows on
     * screen — the reader must not be told the floor has exactly four replies when it may have
     * hundreds. The UI renders a count only when this is positive.
     */
    private fun tiebaSubCommentCount(serverTotal: Int?, previewSize: Int): Int = when {
        serverTotal != null && serverTotal > 0 -> serverTotal
        previewSize < TIEBA_SUB_COMMENT_PREVIEW_LIMIT -> previewSize
        else -> 0
    }

    private const val TIEBA_SUB_COMMENT_PREVIEW_LIMIT = 4

    private fun ThreadContentBean.PostListItemBean.toComment(
        topicId: String,
        replyToId: String?,
    ): Comment {
        val contentItems = content.orEmpty()
        return Comment(
            id = id.orEmpty(),
            topicId = topicId,
            author = Author(
                id = authorId ?: author?.id ?: "0",
                name = author?.nameShow ?: author?.name ?: "Unknown",
                avatar = author?.portrait?.let { "https://tb.himg.baidu.com/sys/portrait/item/$it" },
                sourceName = SOURCE_NAME,
            ),
            createdAt = time?.toLongOrNull()?.let(Instant::fromEpochSeconds)
                ?: Instant.fromEpochSeconds(0),
            title = title,
            content = contentItems.joinToString("") { item ->
                when (item.type) {
                    "0" -> item.text.orEmpty()
                    "1" -> "<a href=\"${item.link}\">${item.text}</a>"
                    "2" -> if (item.text == "#") "" else item.text.orEmpty()
                    "3" -> "<img src=\"${item.bigCdnSrc ?: item.cdnSrc ?: item.src}\" />"
                    else -> item.text.orEmpty()
                }
            },
            images = contentItems.filter { it.type == "3" }.map { item ->
                Image(
                    originalUrl = item.bigCdnSrc ?: item.cdnSrc ?: item.src.orEmpty(),
                    thumbnailUrl = item.cdnSrc ?: item.src.orEmpty(),
                    width = item.width?.toIntOrNull(),
                    height = item.height?.toIntOrNull(),
                )
            },
            isAdmin = author?.isBawu == "1",
            floor = floor?.toLongOrNull() ?: 0,
            replyToId = replyToId,
            sourceId = SOURCE_ID,
            agreeCount = agree?.agreeNum?.toLongOrNull(),
            disagreeCount = agree?.disagreeNum?.toLongOrNull(),
            authorLevel = author?.levelId?.toIntOrNull(),
        )
    }

    fun mapSubFloorListToComments(response: SubFloorListBean, topicId: String): List<Comment> {
        return response.subPostList?.map { post: SubFloorListBean.PostInfo ->
            val author = Author(
                id = post.author.id ?: "0",
                name = post.author.nameShow ?: post.author.name ?: "Unknown",
                avatar = post.author.portrait?.let { "https://tb.himg.baidu.com/sys/portrait/item/$it" },
                sourceName = SOURCE_NAME
            )

            val content =
                post.content.joinToString("") { contentBean: ThreadContentBean.ContentBean ->
                    when (contentBean.type) {
                        "0" -> contentBean.text ?: ""
                        "1" -> "<a href=\"${contentBean.link}\">${contentBean.text}</a>"
                        "2" -> if (contentBean.text == "#") "" else contentBean.text ?: ""
                        "3" -> "<img src=\"${contentBean.bigCdnSrc ?: contentBean.cdnSrc ?: contentBean.src}\" />"
                        else -> contentBean.text ?: ""
                    }
                }

            Comment(
                id = post.id,
                topicId = topicId,
                author = author,
                createdAt = post.time.toLongOrNull()?.let { Instant.fromEpochSeconds(it) }
                    ?: Instant.fromEpochSeconds(0),
                title = post.title,
                content = content,
                images = emptyList(), // Subposts rarely have images in this list view? Need check
                isAdmin = post.author.isBawu == "1",
                floor = post.floor.toLong(), // Subposts are within a floor
                replyToId = null // Could infer from content if it starts with "Reply to..."
            )
        } ?: emptyList()
    }

    fun mapFrsPageResponseToTopics(
        response: FrsPageResponse,
        defaultForumName: String,
        defaultForumId: String,
    ): List<Topic> {
        val data = response.data_ ?: return emptyList()
        val forumName = data.forum?.name ?: defaultForumName
        val forumId = data.forum?.id?.toString() ?: defaultForumId

        return data.thread_list.mapNotNull { thread ->
            // 非主题条目（广告 / 直播卡）不是可打开的帖子：参考客户端同样过滤掉
            // `ala_info != null` 的直播项，并把没有 tid 的卡片当无效项。
            // 判据只看 protobuf 自己的字段，不靠标题猜测：
            // - `id == 0`：广告卡片不携带主题 id
            // - `ala_info != null`：直播推荐卡（TiebaLite 明确过滤）
            if (thread.id <= 0L || thread.ala_info != null) return@mapNotNull null
            val tid = thread.id.toString()

            val authorUser = data.user_list.find { it.id == thread.authorId }
            val author = Author(
                id = thread.authorId.toString(),
                name = authorUser?.nameShow ?: authorUser?.name ?: "Unknown",
                avatar = authorUser?.portrait?.let { "https://tb.himg.baidu.com/sys/portrait/item/$it" },
                sourceName = SOURCE_NAME
            )

            val images = thread.media.mapNotNull { media ->
                if (media.type == 3) {
                    Image(
                        originalUrl = media.bigPic,
                        thumbnailUrl = media.srcPic,
                        width = media.width,
                        height = media.height
                    )
                } else null
            }

            Topic(
                id = tid,
                channelId = forumId,
                channelName = forumName,
                title = thread.title,
                content = thread._abstract.joinToString("\n") { it.text },
                summary = thread._abstract.joinToString("") { it.text },
                author = author,
                createdAt = thread.createTime.toLong().let { Instant.fromEpochSeconds(it) },
                commentCount = thread.replyNum.toLong(),
                images = images,
                isLocal = false,
                sourceName = SOURCE_NAME,
                sourceId = SOURCE_ID,
                sourceUrl = "$BASE_URL/p/$tid",
                tags = emptyList()
            )
        }
    }

    fun mapPersonalizedResponseToTopics(response: PersonalizedResponse): List<Topic> {
        val data = response.data_ ?: return emptyList()
        return data.thread_list.map { thread ->
            val tid = thread.id.toString()
            val author = Author(
                id = thread.author?.id?.toString() ?: thread.authorId.toString(),
                name = thread.author?.nameShow ?: thread.author?.name ?: "",
                avatar = thread.author?.portrait?.let { "https://tb.himg.baidu.com/sys/portrait/item/$it" },
                sourceName = SOURCE_NAME
            )

            val images = thread.media.mapNotNull { media ->
                if (media.type == 3) {
                    Image(
                        originalUrl = media.bigPic,
                        thumbnailUrl = media.srcPic,
                        width = media.width,
                        height = media.height
                    )
                } else null
            }

            Topic(
                id = tid,
                channelId = thread.forumId.toString(),
                channelName = thread.forumName,
                title = thread.title,
                content = thread._abstract.joinToString("\n") { it.text },
                summary = thread._abstract.joinToString("") { it.text },
                author = author,
                createdAt = thread.createTime.toLong().let { Instant.fromEpochSeconds(it) },
                commentCount = thread.replyNum.toLong(),
                images = images,
                isLocal = false,
                sourceName = SOURCE_NAME,
                sourceId = SOURCE_ID,
                sourceUrl = "$BASE_URL/p/$tid",
                tags = emptyList(),
                agreeCount = thread.agreeNum.toLong(),
            )
        }
    }

    fun mapUserLikeResponseToTopics(response: UserLikeResponse): List<Topic> {
        val data = response.data_ ?: return emptyList()
        // In Proto: repeated ConcernData threadInfo = 1;
        // ConcernData has ThreadInfo threadList = 1;
        return data.threadInfo.mapNotNull { concernData ->
            val thread = concernData.threadList ?: return@mapNotNull null
            val tid = thread.id.toString()
            val author = Author(
                id = thread.authorId.toString(),
                name = thread.author?.nameShow ?: thread.author?.name ?: "Unknown",
                avatar = thread.author?.portrait?.let { "https://tb.himg.baidu.com/sys/portrait/item/$it" },
                sourceName = SOURCE_NAME
            )

            val images = thread.media.mapNotNull { media ->
                if (media.type == 3) {
                    Image(
                        originalUrl = media.bigPic,
                        thumbnailUrl = media.srcPic,
                        width = media.width,
                        height = media.height
                    )
                } else null
            }

            Topic(
                id = tid,
                channelId = thread.forumId.toString(),
                channelName = thread.forumName,
                title = thread.title,
                content = thread._abstract.joinToString("\n") { it.text },
                summary = thread._abstract.joinToString("") { it.text },
                author = author,
                createdAt = thread.createTime.toLong().let { Instant.fromEpochSeconds(it) },
                commentCount = thread.replyNum.toLong(),
                images = images,
                isLocal = false,
                sourceName = SOURCE_NAME,
                sourceId = SOURCE_ID,
                sourceUrl = "$BASE_URL/p/$tid",
                tags = emptyList()
            )
        }
    }

    fun mapHotThreadListResponseToTopics(response: HotThreadListResponse): List<Topic> {
        val data = response.data_ ?: return emptyList()

        val threads = data.threadInfo.mapNotNull { thread ->
            val tid = thread.id.toString()
            val author = Author(
                id = thread.authorId.toString(),
                name = thread.author?.nameShow ?: thread.author?.name ?: "Unknown",
                avatar = thread.author?.portrait?.let { "https://tb.himg.baidu.com/sys/portrait/item/$it" },
                sourceName = SOURCE_NAME
            )

            val images = thread.media.mapNotNull { media ->
                if (media.type == 3) {
                    Image(
                        originalUrl = media.bigPic,
                        thumbnailUrl = media.srcPic,
                        width = media.width,
                        height = media.height
                    )
                } else null
            }

            Topic(
                id = tid,
                channelId = thread.forumId.toString(),
                channelName = thread.forumName,
                title = thread.title,
                content = thread._abstract.joinToString("\n") { it.text },
                summary = thread._abstract.joinToString("") { it.text },
                author = author,
                createdAt = thread.createTime.toLong().let { Instant.fromEpochSeconds(it) },
                commentCount = thread.replyNum.toLong(),
                images = images,
                isLocal = false,
                sourceName = SOURCE_NAME,
                sourceId = SOURCE_ID,
                sourceUrl = "$BASE_URL/p/$tid",
                tags = emptyList()
            )
        }

        val topics = data.topicList.map { topic ->
            Topic(
                id = topic.topicId.toString(),
                channelId = "",
                channelName = "话题",
                title = topic.topicName,
                content = topic.topicDesc,
                summary = topic.topicDesc,
                author = Author(id = "0", name = "话题", avatar = null, sourceName = SOURCE_NAME),
                createdAt = Instant.fromEpochSeconds(0), // No time in RecommendTopicList
                commentCount = topic.discussNum,
                images = if (topic.topicPic.isNotEmpty()) listOf(
                    Image(
                        topic.topicPic,
                        topic.topicPic,
                        null,
                        null
                    )
                ) else emptyList(),
                isLocal = false,
                sourceName = SOURCE_NAME,
                sourceId = SOURCE_ID,
                sourceUrl = "",
                tags = emptyList()
            )
        }

        return threads + topics
    }

    fun mapTopicListResponseToTopics(response: TopicListResponse): List<Topic> {
        val data = response.data_?.topic_bang ?: return emptyList()
        val moduleTitle = data.module_title
        val tips = data.tips
        return data.topic_list.map { topic ->
            Topic(
                tags = arrayListOf<Tag>().also {
                    when (topic.tag) {
                        1 -> it.add(
                            Tag(
                                id = "${topic.topic_id}ttag",
                                name = "New",
                                type = TagType.SYSTEM
                            )
                        )

                        2 -> it.add(
                            Tag(
                                id = "${topic.topic_id}ttag",
                                name = "Hot",
                                type = TagType.SYSTEM
                            )
                        )
                    }
                },
                id = topic.topic_id.toString(),
                channelId = "",
                channelName = "话题",
                title = topic.topic_name,
                content = topic.topic_desc,
                summary = topic.topic_desc,
                author = Author(id = "0", name = "话题", avatar = null, sourceName = SOURCE_NAME),
                createdAt = Instant.fromEpochSeconds(0),
                commentCount = topic.discuss_num,
                images = if (topic.topic_pic.isNotEmpty()) listOf(
                    Image(
                        topic.topic_pic,
                        topic.topic_pic,
                        null,
                        null
                    )
                ) else emptyList(),
                isLocal = false,
                sourceName = SOURCE_NAME,
                sourceId = SOURCE_ID,
                sourceUrl = ""
            )
        }
    }

    fun mapPbPageResponseToTopic(response: PbPageResponse, threadId: String): Topic? {
        val data = response.data_ ?: return null
        val thread = data.thread ?: return null
        val forum = data.forum

        val forumId = forum?.id?.toString() ?: ""
        val forumName = forum?.name ?: ""

        // The official client receives the OP separately in `first_floor_post`
        // on some page responses; `post_list` may contain only replies.
        val mainPost = data.post_list.firstOrNull { it.floor == 1 }
            ?: data.first_floor_post
            ?: data.post_list.firstOrNull()

        val authorUser = data.user_list.find { it.id == mainPost?.author_id }
        val author = Author(
            id = mainPost?.author_id?.toString() ?: thread.authorId.toString(),
            name = authorUser?.nameShow ?: authorUser?.name ?: "Unknown",
            avatar = authorUser?.portrait?.let { "https://tb.himg.baidu.com/sys/portrait/item/$it" },
            sourceName = SOURCE_NAME
        )

        val content = mainPost?.content?.joinToString("") { content ->
            when (content.type) {
                0 -> content.text
                1 -> "<a href=\"${content.link}\">${content.text}</a>"
                2 -> if (content.text == "#") "" else content.text
                3 -> "<img src=\"${content.bigCdnSrc}\" />"
                else -> content.text
            }
        } ?: ""

        val images = mainPost?.content?.filter { it.type == 3 }?.map { content ->
            Image(
                originalUrl = content.bigCdnSrc,
                thumbnailUrl = content.cdnSrc,
                width = content.width,
                height = content.height
            )
        } ?: emptyList()

        return Topic(
            id = threadId,
            channelId = forumId,
            channelName = forumName,
            title = thread.title,
            content = content,
            summary = null,
            author = author,
            createdAt = mainPost?.time?.toLong()?.let { Instant.fromEpochSeconds(it) }
                ?: Instant.fromEpochSeconds(0),
            commentCount = thread.replyNum.toLong(),
            agreeCount = thread.agree?.agreeNum,
            disagreeCount = thread.agree?.disagreeNum,
            isCollected = thread.collectStatus == 1,
            images = images,
            sourceName = SOURCE_NAME,
            sourceId = SOURCE_ID,
            sourceUrl = "$BASE_URL/p/$threadId",
            tags = emptyList(),
            poll = mapPbPageThreadPoll(thread, threadId),
        )
    }

    /**
     * 主题投票：字段号来自官方客户端 12.51.7.1 的 proto（`ThreadInfo.poll_info = 74`，
     * `ThreadInfo.OriginThreadInfo.poll_info = 21`）。
     *
     * 同一个 `c/f/pb/page` 响应里两处都可能出现：aiotieba 的 pb 页解码把普通帖的真实
     * 主题数据（正文、投票）从 `origin_thread_info` 取，Tieba-Remix 的投票模块也是只读
     * `origin_thread_info.poll_info`；Aur5411 的客户端先读这一处、取不到再回退
     * `thread.poll_info`，并记录游客请求不下发后者。这里按同样顺序取，两处都缺就没有
     * 投票可读，返回 null，页面不渲染投票卡片。
     */
    fun mapPbPageThreadPoll(
        thread: com.huanchengfly.tieba.post.api.models.protos.ThreadInfo,
        threadId: String,
    ): Poll? = mapPollInfoToPoll(
        pollInfo = thread.origin_thread_info?.poll_info ?: thread.pollInfo,
        threadId = threadId,
    )

    /**
     * Tieba 投票负载 -> 领域 [Poll]。
     *
     * 规则全部来自真实字段，没有猜测：
     * - 没有选项（例如未登录/非投票帖）就不算投票，返回 null。
     * - `id`：主题内稳定，`tieba:thread:{threadId}:poll`。负载本身没有投票 id。
     * - 票数：选项 `num`；总票数取 `total_poll`（总票数），它为 0 时回退 `total_num`
     *   （参与人数；单选时两者相等，多选时总票数更大，百分比因此不会被放大）。
     *   两个都是 0（全新投票）时百分比为 0，不伪造分母。
     * - 多选：`is_multi == 1`。
     * - 已结束：`end_time` 是截止时间的 Unix 秒（`-1`/0 表示没有截止）。只有"有截止且
     *   已过"才算结束。`status` 没有可验证的枚举定义（官方客户端、aiotieba、两个第三方
     *   客户端都不解释它），所以这里不使用它，避免用猜测隐藏一个仍在进行的投票。
     * - 自己投过的选项：`polled_value` 是"选项 id，逗号分隔"（提交接口也发
     *   `options=1,2`）。解析失败或指向不存在的选项就丢弃，宁可没有"已投"状态也不
     *   标错选项。
     *
     * @param nowEpochSeconds 判断截止用的当前时间，测试注入。
     */
    fun mapPollInfoToPoll(
        pollInfo: com.huanchengfly.tieba.post.api.models.protos.PollInfo?,
        threadId: String,
        nowEpochSeconds: Long = Clock.System.now().epochSeconds,
    ): Poll? {
        if (pollInfo == null) return null
        val options = pollInfo.options.filter { it.id > 0 }
        if (options.isEmpty()) return null

        val totalVotes = when {
            pollInfo.total_poll > 0 -> pollInfo.total_poll
            pollInfo.total_num > 0 -> pollInfo.total_num
            else -> 0L
        }
        val voted = parsePolledOptionIds(pollInfo.polled_value, options)
        return Poll(
            id = "$SOURCE_ID:thread:$threadId:poll",
            title = pollInfo.title.trim().ifBlank { null },
            options = options.map { option ->
                val id = option.id.toString()
                val votes = option.num.coerceAtLeast(0)
                PollOption(
                    id = id,
                    // A blank label is shown as the payload's own option id rather than
                    // invented text; Tieba always sends one in practice.
                    text = option.text.trim().ifBlank { id },
                    votes = votes,
                    percent = if (totalVotes > 0) (votes * 100f) / totalVotes else 0f,
                    imageUrl = option.image.takeIf { it.isNotBlank() },
                )
            },
            totalVotes = totalVotes,
            isMultiSelect = pollInfo.is_multi == 1,
            isExpired = pollInfo.end_time > 0 && pollInfo.end_time <= nowEpochSeconds,
            userVotedOptions = voted,
        )
    }

    /** `polled_value` 的"逗号分隔选项 id"编码；只保留真实存在的选项 id。 */
    private fun parsePolledOptionIds(
        raw: String,
        options: List<com.huanchengfly.tieba.post.api.models.protos.PollOption>,
    ): List<String> {
        if (raw.isBlank()) return emptyList()
        val known = options.map { it.id.toString() }.toSet()
        return raw.split(',')
            .mapNotNull { token -> token.trim().toIntOrNull() }
            .filter { it > 0 }
            .map { it.toString() }
            .filter { it in known }
            .distinct()
    }

    fun mapPbPageResponseToComments(response: PbPageResponse, topicId: String): List<Comment> {
        val data = response.data_ ?: return emptyList()
        val threadAuthorId = data.thread?.author?.id

        return data.post_list.map { post ->
            val parentId = post.id.toString()
            val authorUser = data.user_list.find { it.id == post.author_id }
                ?: post.author
            val author = Author(
                id = post.author_id.toString(),
                name = authorUser?.nameShow ?: authorUser?.name ?: "Unknown",
                avatar = authorUser?.portrait?.let { "https://tb.himg.baidu.com/sys/portrait/item/$it" },
                sourceName = SOURCE_NAME
            )

            val content = mapPbContentsToHtml(post.content)
            val images = mapPbContentsToImages(post.content)

            // 主帖每楼的部分楼中楼：对标 TiebaLite post.sub_post_list.sub_post_list
            val subPreview = post.sub_post_list?.sub_post_list.orEmpty().map { sub ->
                mapPbSubPostToComment(
                    sub = sub,
                    topicId = topicId,
                    parentId = parentId,
                    threadAuthorId = threadAuthorId,
                    userList = data.user_list,
                )
            }

            Comment(
                id = parentId,
                sourceId = SOURCE_ID,
                topicId = topicId,
                author = author,
                createdAt = post.time.toLong().let { Instant.fromEpochSeconds(it) },
                title = post.title,
                content = content,
                images = images,
                isAdmin = false,
                floor = post.floor.toLong(),
                replyToId = null,
                agreeCount = post.agree?.agreeNum,
                disagreeCount = post.agree?.disagreeNum,
                subCommentCount = tiebaSubCommentCount(
                    serverTotal = post.sub_post_number,
                    previewSize = subPreview.size,
                ),
                authorLevel = authorUser?.level_id,
                isPo = post.author_id == threadAuthorId,
                subCommentsPreview = subPreview,
            )
        }
    }

    fun mapPbFloorResponseToComments(response: PbFloorResponse, topicId: String): List<Comment> {
        val data = response.data_ ?: return emptyList()
        val threadAuthorId = data.thread?.author?.id
        val parentId = data.post?.id?.toString()
            ?: data.subpost_list.firstOrNull()?.let { null }
        return data.subpost_list.map { post ->
            val authorUser = post.author
            val author = Author(
                id = post.author_id.toString(),
                name = authorUser?.nameShow ?: authorUser?.name ?: "Unknown",
                avatar = authorUser?.portrait?.let { "https://tb.himg.baidu.com/sys/portrait/item/$it" },
                sourceName = SOURCE_NAME
            )

            val content = mapPbContentsToHtml(post.content)
            val images = mapPbContentsToImages(post.content)

            Comment(
                id = post.id.toString(),
                sourceId = SOURCE_ID,
                topicId = topicId,
                author = author,
                createdAt = post.time.toLong().let { Instant.fromEpochSeconds(it) },
                title = "",
                content = content,
                images = images,
                isAdmin = false,
                floor = post.floor.toLong(),
                replyToId = parentId,
                agreeCount = post.agree?.agreeNum,
                disagreeCount = post.agree?.disagreeNum,
                subCommentCount = 0,
                authorLevel = authorUser?.level_id,
                isPo = post.author_id == threadAuthorId
            )
        }
    }

    private fun mapPbSubPostToComment(
        sub: com.huanchengfly.tieba.post.api.models.protos.SubPostList,
        topicId: String,
        parentId: String,
        threadAuthorId: Long?,
        userList: List<com.huanchengfly.tieba.post.api.models.protos.User>,
    ): Comment {
        val authorUser = sub.author ?: userList.find { it.id == sub.author_id }
        val authorId = when {
            sub.author_id != 0L -> sub.author_id
            authorUser?.id != null && authorUser.id != 0L -> authorUser.id
            else -> 0L
        }
        return Comment(
            id = sub.id.toString(),
            sourceId = SOURCE_ID,
            topicId = topicId,
            author = Author(
                id = authorId.toString(),
                name = authorUser?.nameShow ?: authorUser?.name ?: "Unknown",
                avatar = authorUser?.portrait?.let { "https://tb.himg.baidu.com/sys/portrait/item/$it" },
                sourceName = SOURCE_NAME,
            ),
            createdAt = sub.time.toLong().let { Instant.fromEpochSeconds(it) },
            title = sub.title.takeIf { it.isNotBlank() },
            content = mapPbContentsToHtml(sub.content),
            images = mapPbContentsToImages(sub.content),
            isAdmin = false,
            floor = sub.floor.toLong(),
            replyToId = parentId,
            agreeCount = sub.agree?.agreeNum,
            disagreeCount = sub.agree?.disagreeNum,
            subCommentCount = 0,
            authorLevel = authorUser?.level_id,
            isPo = authorId != 0L && authorId == threadAuthorId,
        )
    }

    private fun mapPbContentsToHtml(
        contents: List<com.huanchengfly.tieba.post.api.models.protos.PbContent>,
    ): String = contents.joinToString("") { content ->
        when (content.type) {
            0 -> content.text
            1 -> "<a href=\"${content.link}\">${content.text}</a>"
            2 -> if (content.text == "#") "" else content.text
            3 -> "<img src=\"${content.bigCdnSrc.ifBlank { content.cdnSrc }}\" />"
            else -> content.text
        }
    }

    private fun mapPbContentsToImages(
        contents: List<com.huanchengfly.tieba.post.api.models.protos.PbContent>,
    ): List<Image> = contents.filter { it.type == 3 }.map { content ->
        Image(
            originalUrl = content.bigCdnSrc.ifBlank { content.cdnSrc },
            thumbnailUrl = content.cdnSrc.ifBlank { content.bigCdnSrc },
            width = content.width,
            height = content.height,
        )
    }
}
