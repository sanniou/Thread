package ai.saniou.thread.data.source.tieba

import ai.saniou.thread.data.source.tieba.model.UserPostBean
import ai.saniou.thread.data.source.tieba.remote.ClientVersion
import ai.saniou.thread.data.source.tieba.remote.MiniTiebaApi
import ai.saniou.thread.data.source.tieba.remote.OfficialProtobufTiebaApi
import ai.saniou.thread.data.source.tieba.remote.OfficialTiebaApi
import ai.saniou.thread.data.source.tieba.remote.TiebaProtoBuilder
import ai.saniou.thread.data.source.tieba.remote.WebTiebaApi
import ai.saniou.thread.db.Database
import ai.saniou.thread.data.source.requireAttachmentsWithinLimit
import ai.saniou.thread.domain.model.forum.Author
import ai.saniou.thread.domain.model.forum.Comment
import ai.saniou.thread.domain.model.forum.PostDraft
import ai.saniou.thread.domain.model.forum.Topic
import ai.saniou.thread.domain.model.forum.UploadProgress
import ai.saniou.thread.domain.paging.threadPagingConfig
import ai.saniou.thread.domain.repository.PostResult
import ai.saniou.thread.domain.source.PostingConnector
import ai.saniou.thread.domain.source.ProgressAwarePostingConnector
import ai.saniou.thread.domain.source.UserContentConnector
import androidx.paging.Pager
import androidx.paging.PagingData
import androidx.paging.PagingSource
import androidx.paging.PagingState
import com.huanchengfly.tieba.post.api.models.protos.addPost.AddPostRequest
import com.huanchengfly.tieba.post.api.models.protos.addPost.AddPostRequestData
import kotlinx.coroutines.flow.Flow
import kotlin.time.Instant

class TiebaUserContentConnector(
    private val source: TiebaSource,
    private val api: MiniTiebaApi,
) : UserContentConnector {
    override val sourceId: String = source.id

    override fun getUserTopics(userId: String): Flow<PagingData<Topic>> = pager { page ->
        api.userPost(uid = userId, page = page, is_thread = 1).postsOrThrow()
            .map { it.toTopic() }
    }

    override fun getUserComments(userId: String): Flow<PagingData<Comment>> = pager { page ->
        api.userPost(uid = userId, page = page, is_thread = 0).postsOrThrow()
            .map { it.toComment() }
    }

    private fun <T : Any> pager(loadPage: suspend (Int) -> List<T>): Flow<PagingData<T>> = Pager(
        config = threadPagingConfig(PAGE_SIZE),
        pagingSourceFactory = { TiebaUserContentPagingSource(loadPage) },
    ).flow

    private companion object {
        const val PAGE_SIZE = 20
    }
}

class TiebaPostingConnector internal constructor(
    override val sourceId: String,
    private val api: OfficialTiebaApi,
    private val webApi: WebTiebaApi,
    private val database: Database,
    private val parameterProvider: TiebaParameterProvider,
    private val imageUploader: TiebaImageUploader,
    private val protobufApi: OfficialProtobufTiebaApi,
) : ProgressAwarePostingConnector {
    constructor(
        source: TiebaSource,
        api: OfficialTiebaApi,
        webApi: WebTiebaApi,
        database: Database,
        parameterProvider: TiebaParameterProvider,
        protobufApi: OfficialProtobufTiebaApi,
    ) : this(
        sourceId = source.id,
        api = api,
        webApi = webApi,
        database = database,
        parameterProvider = parameterProvider,
        protobufApi = protobufApi,
        imageUploader = TiebaImageUploader(
            client = TiebaPictureUploadClient { body ->
                api.uploadPicture(body = body, cookie = "ka=open")
            },
        ),
    )

    override suspend fun createThread(channelId: String, draft: PostDraft): PostResult =
        createThread(channelId, draft) { }

    override suspend fun createThread(
        channelId: String,
        draft: PostDraft,
        onUploadProgress: (UploadProgress) -> Unit,
    ): PostResult {
        require(draft.poll == null) { "贴吧不支持投票" }
        require(draft.tags.isEmpty()) { "贴吧不支持话题标签" }
        // Tieba's addPost carries one inline image markup; a longer list must fail loudly.
        val files = draft.requireAttachmentsWithinLimit(DRAFT_LABEL, limit = 1)
        require(draft.content.isNotBlank() || files.isNotEmpty() || !draft.title.isNullOrBlank()) {
            "发帖标题、正文和图片不能同时为空"
        }
        val channel = database.channelQueries.getChannel(sourceId, channelId).executeAsOneOrNull()
            ?: throw IllegalStateException("本地未找到贴吧版块 $channelId，请先刷新关注吧列表")
        // Official JSON addPost has no separate title field; Tieba clients prepend title into content.
        val content = buildList {
            draft.title?.trim()?.takeIf(String::isNotBlank)?.let(::add)
            draft.content.trim().takeIf(String::isNotBlank)?.let(::add)
            files.singleOrNull()?.let { attachment ->
                add(
                    imageUploader.upload(
                        attachment = attachment,
                        forumName = channel.name,
                        onProgress = onUploadProgress,
                        watermark = draft.water,
                        saveOriginal = draft.original,
                    ).markup,
                )
            }
        }.joinToString("\n")
        return submitAddPost(
            content = content,
            forumId = channelId,
            forumName = channel.name,
            threadId = "",
            nameShow = draft.name,
            failureLabel = "贴吧发主题失败",
        )
    }

    override suspend fun createReply(topicId: String, draft: PostDraft): PostResult =
        createReply(topicId, draft) { }

    override suspend fun createReply(
        topicId: String,
        draft: PostDraft,
        onUploadProgress: (UploadProgress) -> Unit,
    ): PostResult {
        require(draft.poll == null) { "贴吧不支持投票" }
        require(draft.tags.isEmpty()) { "贴吧不支持话题标签" }
        val files = draft.requireAttachmentsWithinLimit(DRAFT_LABEL, limit = 1)
        require(draft.content.isNotBlank() || files.isNotEmpty()) { "回复内容和图片不能同时为空" }

        val topic = database.topicQueries.getTopic(sourceId, topicId).executeAsOneOrNull()
            ?: throw IllegalStateException("本地未找到贴吧主题 $topicId，请先打开主题详情")
        val channel = database.channelQueries.getChannel(sourceId, topic.channelId).executeAsOneOrNull()
            ?: throw IllegalStateException("本地未找到贴吧版块 ${topic.channelId}")
        val content = buildList {
            draft.content.trim().takeIf(String::isNotBlank)?.let(::add)
            files.singleOrNull()?.let { attachment ->
                add(
                    imageUploader.upload(
                        attachment = attachment,
                        forumName = channel.name,
                        onProgress = onUploadProgress,
                        watermark = draft.water,
                        saveOriginal = draft.original,
                    ).markup,
                )
            }
        }.joinToString("\n")
        val quoteId = draft.quotePostId?.takeIf(String::isNotBlank)
        val subPostId = draft.subPostId?.takeIf(String::isNotBlank)
        // The JSON form (`c/c/post/add`) has no sub-post field — verified against the reference,
        // whose only posting path is the protobuf endpoint — so a 楼中楼 target has to travel
        // there. A plain or quoted reply keeps the JSON shape it already had.
        if (subPostId != null) {
            return submitAddPostFlow(
                content = content,
                forumId = topic.channelId,
                forumName = channel.name,
                threadId = topicId,
                nameShow = draft.name,
                failureLabel = "贴吧楼中楼回复失败",
                fallbackTopicId = topicId,
                quoteId = quoteId,
                subPostId = subPostId,
                replyUserId = draft.replyUserId?.takeIf(String::isNotBlank),
            )
        }
        return submitAddPost(
            content = content,
            forumId = topic.channelId,
            forumName = channel.name,
            threadId = topicId,
            nameShow = draft.name,
            failureLabel = if (quoteId != null) "贴吧楼中楼回复失败" else "贴吧回复失败",
            fallbackTopicId = topicId,
            quoteId = quoteId,
            repostId = quoteId,
            replyUserId = draft.replyUserId?.takeIf(String::isNotBlank),
        )
    }

    private suspend fun submitAddPost(
        content: String,
        forumId: String,
        forumName: String,
        threadId: String,
        nameShow: String?,
        failureLabel: String,
        fallbackTopicId: String? = null,
        quoteId: String? = null,
        repostId: String? = null,
        replyUserId: String? = null,
    ): PostResult {
        val tbs = ensureTbs()
        val response = api.addPost(
            content = content,
            forumId = forumId,
            forumName = forumName,
            tbs = tbs,
            threadId = threadId,
            quoteId = quoteId,
            repostId = repostId,
            replyUserId = replyUserId ?: "null",
            nameShow = nameShow,
            sToken = parameterProvider.getSToken().takeIf(String::isNotBlank),
            client_user_token = parameterProvider.getUid().takeIf(String::isNotBlank),
        )
        if (response.errorCode.isNotBlank() && response.errorCode != "0") {
            throw IllegalStateException(response.msg.ifBlank { "$failureLabel (${response.errorCode})" })
        }
        return PostResult(
            sourceId = sourceId,
            postId = response.pid.takeIf(String::isNotBlank),
            topicId = response.tid.takeIf(String::isNotBlank) ?: fallbackTopicId,
            message = response.msg.takeIf(String::isNotBlank),
        )
    }

    /**
     * Posts through the protobuf endpoint (cmd=309731, V12 client).
     *
     * This is the shape `MixedTiebaApiImpl` posts every reply with, and the only one that carries
     * `sub_post_id`: the legacy form has no way to say "under that 楼中楼", which is how a targeted
     * answer used to land as an unanchored top-level reply.
     */
    private suspend fun submitAddPostFlow(
        content: String,
        forumId: String,
        forumName: String,
        threadId: String,
        nameShow: String?,
        failureLabel: String,
        fallbackTopicId: String? = null,
        quoteId: String? = null,
        subPostId: String? = null,
        replyUserId: String? = null,
    ): PostResult {
        val tbs = ensureTbs()
        val hasQuotedFloor = !quoteId.isNullOrEmpty()
        val request = AddPostRequest(
            AddPostRequestData(
                anonymous = "1",
                // The reference omits these when the target has no quoted floor above it.
                barrage_time = "0".takeIf { !hasQuotedFloor },
                can_no_forum = "0",
                common = TiebaProtoBuilder.buildCommonRequest(
                    parameterProvider,
                    ClientVersion.TIEBA_V12_POST,
                    tbs = tbs,
                ),
                content = content,
                entrance_type = "0",
                fid = forumId,
                floor_num = "0",
                is_ad = "0",
                is_addition = "0",
                is_barrage = "0",
                is_feedback = "0",
                is_giftpost = "0",
                is_pictxt = "0",
                is_show_bless = 0,
                is_twzhibo_thread = "0",
                kw = forumName,
                name_show = nameShow.orEmpty(),
                new_vcode = "1",
                post_from = "0".takeIf { hasQuotedFloor },
                quote_id = quoteId,
                reply_uid = replyUserId.takeIf { hasQuotedFloor },
                repostid = quoteId,
                show_custom_figure = 0,
                sub_post_id = subPostId,
                takephoto_num = "0",
                tid = threadId,
                v_fid = "".takeIf { !hasQuotedFloor },
                v_fname = "".takeIf { !hasQuotedFloor },
                vcode_tag = "12",
            ),
        )
        val body = TiebaProtoBuilder.buildProtobufFormBody(
            data = request,
            clientVersion = ClientVersion.TIEBA_V12_POST,
            parameterProvider = parameterProvider,
        )
        val response = protobufApi.addPostFlow(body)
        response.error?.takeIf { it.error_code != 0 }?.let { error ->
            throw IllegalStateException(
                error.error_msg.ifBlank { "$failureLabel (${error.error_code})" },
            )
        }
        val data = response.data_
        return PostResult(
            sourceId = sourceId,
            postId = data?.pid?.takeIf(String::isNotBlank),
            topicId = data?.tid?.takeIf(String::isNotBlank) ?: fallbackTopicId,
            message = data?.msg?.takeIf(String::isNotBlank),
        )
    }

    private suspend fun ensureTbs(): String = parameterProvider.ensureTbs(webApi)

    private companion object {
        /** Label used by the shared single-attachment policy error. */
        const val DRAFT_LABEL = "贴吧"
    }
}

private class TiebaUserContentPagingSource<T : Any>(
    private val loadPage: suspend (Int) -> List<T>,
) : PagingSource<Int, T>() {
    override suspend fun load(params: LoadParams<Int>): LoadResult<Int, T> = try {
        val page = params.key ?: 1
        val items = loadPage(page)
        LoadResult.Page(
            data = items,
            prevKey = if (page > 1) page - 1 else null,
            nextKey = if (items.isEmpty()) null else page + 1,
        )
    } catch (error: Throwable) {
        LoadResult.Error(error)
    }

    override fun getRefreshKey(state: PagingState<Int, T>): Int? = state.anchorPosition?.let { anchor ->
        state.closestPageToPosition(anchor)?.let { page ->
            page.prevKey?.plus(1) ?: page.nextKey?.minus(1)
        }
    }
}

private fun UserPostBean.postsOrThrow(): List<UserPostBean.PostBean> {
    if (!errorCode.isNullOrBlank() && errorCode != "0") {
        throw IllegalStateException(errorMsg ?: "贴吧用户内容加载失败 ($errorCode)")
    }
    return postList.orEmpty()
}

internal fun UserPostBean.PostBean.toTopic(): Topic = Topic(
    id = threadId.orEmpty(),
    channelId = forumId.orEmpty(),
    channelName = forumName.orEmpty(),
    title = title?.takeIf(String::isNotBlank),
    content = textContent(),
    summary = textContent().takeIf(String::isNotBlank),
    author = toAuthor(),
    createdAt = createdInstant(),
    commentCount = replyNum?.toLongOrNull() ?: 0,
    agreeCount = agree?.agreeNum?.toLongOrNull(),
    disagreeCount = agree?.disagreeNum?.toLongOrNull(),
    sourceId = TiebaMapper.SOURCE_ID,
    sourceName = TiebaMapper.SOURCE_NAME,
    sourceUrl = "https://tieba.baidu.com/p/${threadId.orEmpty()}",
)

internal fun UserPostBean.PostBean.toComment(): Comment = Comment(
    id = postId.orEmpty(),
    topicId = threadId.orEmpty(),
    author = toAuthor(),
    createdAt = createdInstant(),
    title = title?.takeIf(String::isNotBlank),
    content = textContent(),
    isAdmin = false,
    floor = 0,
    sourceId = TiebaMapper.SOURCE_ID,
    agreeCount = agree?.agreeNum?.toLongOrNull(),
    disagreeCount = agree?.disagreeNum?.toLongOrNull(),
)

private fun UserPostBean.PostBean.toAuthor(): Author = Author(
    id = userId.orEmpty(),
    name = nameShow?.takeIf(String::isNotBlank) ?: userName.orEmpty().ifBlank { "贴吧用户" },
    avatar = userPortrait?.takeIf(String::isNotBlank)
        ?.let { "https://tb.himg.baidu.com/sys/portrait/item/$it" },
    sourceName = TiebaMapper.SOURCE_NAME,
)

private fun UserPostBean.PostBean.textContent(): String = buildList {
    abstracts.orEmpty().mapNotNullTo(this) { it.text?.takeIf(String::isNotBlank) }
    content.orEmpty().flatMap { it.postContent.orEmpty() }
        .mapNotNullTo(this) { it.text?.takeIf(String::isNotBlank) }
}.distinct().joinToString("\n")

private fun UserPostBean.PostBean.createdInstant(): Instant =
    Instant.fromEpochSeconds(createTime?.toLongOrNull() ?: 0)
