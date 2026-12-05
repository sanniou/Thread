package ai.saniou.thread.data.source.tieba

import ai.saniou.thread.data.source.tieba.model.SearchForumBean
import ai.saniou.thread.data.source.tieba.model.SearchPostBean
import ai.saniou.thread.data.source.tieba.model.SearchThreadBean
import ai.saniou.thread.data.source.tieba.model.SearchUserBean
import ai.saniou.thread.data.source.tieba.remote.AppHybridTiebaApi
import ai.saniou.thread.data.source.tieba.remote.ClientVersion
import ai.saniou.thread.data.source.tieba.remote.MiniTiebaApi
import ai.saniou.thread.data.source.tieba.remote.OfficialProtobufTiebaApi
import ai.saniou.thread.data.source.tieba.remote.TiebaProtoBuilder
import ai.saniou.thread.domain.model.forum.Author
import ai.saniou.thread.domain.model.forum.Channel
import ai.saniou.thread.domain.model.forum.Comment
import ai.saniou.thread.domain.model.forum.Topic
import ai.saniou.thread.domain.paging.threadPagingConfig
import ai.saniou.thread.domain.source.ForumSearchConnector
import ai.saniou.thread.domain.source.SearchSuggestion
import com.huanchengfly.tieba.post.api.models.protos.searchSug.SearchSugRequest
import com.huanchengfly.tieba.post.api.models.protos.searchSug.SearchSugRequestData
import com.huanchengfly.tieba.post.api.models.protos.searchSug.SearchSugResponse
import androidx.paging.Pager
import androidx.paging.PagingData
import androidx.paging.PagingSource
import androidx.paging.PagingState
import io.ktor.http.encodeURLQueryComponent
import kotlinx.coroutines.flow.Flow
import kotlin.time.Clock
import kotlin.time.Instant

/**
 * Hybrid search endpoints from TiebaLite AppHybridTiebaApi.
 * THREAD/REPLY map searchThread; CHANNEL/USER map searchForum/searchUser (single page).
 */
class TiebaSearchConnector(
    private val source: TiebaSource,
    private val api: AppHybridTiebaApi,
    private val miniApi: MiniTiebaApi,
    private val protobufApi: OfficialProtobufTiebaApi,
    private val parameterProvider: TiebaParameterProvider,
) : ForumSearchConnector {
    override val sourceId: String = source.id

    override fun searchTopics(query: String): Flow<PagingData<Topic>> =
        pager { page -> searchTopicsPage(query, page) }

    override fun searchComments(query: String): Flow<PagingData<Comment>> =
        pager { page -> searchCommentsPage(query, page) }

    /** 帖子搜索的单页请求（`tt=1`：只看主题）。 */
    internal suspend fun searchTopicsPage(query: String, page: Int): List<Topic> {
        val response = api.searchThread(
            keyword = query,
            page = page,
            sort = SORT_RELEVANCE,
            filter = FILTER_ONLY_THREAD,
            pageSize = PAGE_SIZE,
            referer = hybridSearchReferer(query),
        )
        response.ensureOk()
        return response.data.postList.map { it.toTopic() }
    }

    /**
     * 评论搜索的单页请求（`tt=2`：主题 + 回复）。
     *
     * 以前复用 `tt=1`，服务端只回主题首楼，所以“评论”结果和“帖子”结果几乎一样。
     * 参考 `SearchThreadFilter.ALL = 2`。
     */
    internal suspend fun searchCommentsPage(query: String, page: Int): List<Comment> {
        val response = api.searchThread(
            keyword = query,
            page = page,
            sort = SORT_RELEVANCE,
            filter = FILTER_ALL,
            pageSize = PAGE_SIZE,
            referer = hybridSearchReferer(query),
        )
        response.ensureOk()
        return response.data.postList.map { it.toComment() }
    }

    override fun searchChannels(query: String): Flow<PagingData<Channel>> = pager { page ->
        if (page > 1) return@pager emptyList()
        val response = api.searchForum(
            keyword = query,
            referer = hybridSearchReferer(query),
        )
        response.ensureOk()
        val exact = response.data?.exactMatch?.toChannel()
        val fuzzy = response.data?.fuzzyMatch.orEmpty().mapNotNull { it.toChannel() }
        buildList {
            exact?.let(::add)
            addAll(fuzzy.filterNot { it.id == exact?.id })
        }
    }

    override fun searchUsers(query: String): Flow<PagingData<Author>> = pager { page ->
        if (page > 1) return@pager emptyList()
        val response = api.searchUser(
            keyword = query,
            referer = hybridSearchReferer(query),
        )
        response.ensureOk()
        val exact = response.data?.exactMatch?.toAuthor()
        val fuzzy = response.data?.fuzzyMatch.orEmpty().mapNotNull { it.toAuthor() }
        buildList {
            exact?.let(::add)
            addAll(fuzzy.filterNot { it.id == exact?.id })
        }
    }

    /**
     * In-forum search via Mini `c/s/searchpost`.
     * [channelName] is the forum kw (吧名); [channelId] is used to fill Topic.channelId.
     */
    override fun searchChannelTopics(
        channelId: String,
        channelName: String,
        query: String,
    ): Flow<PagingData<Topic>> = pager { page ->
        val forumKw = channelName.ifBlank { channelId }
        val response = miniApi.searchPost(
            keyword = query,
            forumName = forumKw,
            page = page,
            pageSize = PAGE_SIZE,
            only_thread = 0,
            sortMode = SORT_RELEVANCE,
        )
        response.ensureOk()
        response.postList.orEmpty().map { it.toTopic(channelId = channelId, channelName = forumKw) }
    }

    /**
     * Keyword suggestions (Tieba `searchSug`, protobuf, cmd=309438).
     * [isForum] switches the endpoint between thread keywords and forum names.
     */
    override suspend fun suggest(
        query: String,
        isForum: Boolean,
    ): Result<List<SearchSuggestion>> = runCatching {
        val keyword = query.trim()
        if (keyword.isEmpty()) return@runCatching emptyList()
        val request = buildSearchSugRequest(
            common = TiebaProtoBuilder.buildCommonRequest(
                parameterProvider,
                ClientVersion.TIEBA_V12,
            ),
            word = keyword,
            isForum = isForum,
        )
        val body = TiebaProtoBuilder.buildProtobufFormBody(
            data = request,
            clientVersion = ClientVersion.TIEBA_V12,
            parameterProvider = parameterProvider,
        )
        val response = protobufApi.searchSugFlow(body)
        mapSearchSugResponse(response, source.id)
    }

    private fun <T : Any> pager(loadPage: suspend (Int) -> List<T>): Flow<PagingData<T>> = Pager(
        config = threadPagingConfig(PAGE_SIZE),
        pagingSourceFactory = { TiebaSearchPagingSource(loadPage) },
    ).flow

    internal companion object {
        const val PAGE_SIZE = 20

        /**
         * Tieba hybrid sort `st`：2 = 相关度。
         *
         * 参考 `SearchThreadOrder`（`api/Enums.kt:35-38`）：NEW=1、OLD=0、RELEVANT=2。
         * Thread 以前发 1，那是“最新”，不是相关度。
         */
        const val SORT_RELEVANCE = 2

        /** `tt` 过滤器：1 = 只看主题（参考 `SearchThreadFilter.ONLY_THREAD`）。 */
        const val FILTER_ONLY_THREAD = 1

        /** `tt` 过滤器：2 = 主题 + 回复（参考 `SearchThreadFilter.ALL`）。 */
        const val FILTER_ALL = 2
    }
}

private class TiebaSearchPagingSource<T : Any>(
    private val loadPage: suspend (Int) -> List<T>,
) : PagingSource<Int, T>() {
    override suspend fun load(params: LoadParams<Int>): LoadResult<Int, T> = try {
        val page = params.key ?: 1
        val data = loadPage(page)
        LoadResult.Page(
            data = data,
            prevKey = if (page > 1) page - 1 else null,
            nextKey = if (data.isEmpty()) null else page + 1,
        )
    } catch (error: Throwable) {
        LoadResult.Error(error)
    }

    override fun getRefreshKey(state: PagingState<Int, T>): Int? =
        state.anchorPosition?.let { anchor ->
            state.closestPageToPosition(anchor)?.let { page ->
                page.prevKey?.plus(1) ?: page.nextKey?.minus(1)
            }
        }
}

internal fun hybridSearchReferer(keyword: String): String {
    val raw =
        "https://tieba.baidu.com/mo/q/hybrid/search?keyword=$keyword&_webview_time=${Clock.System.now().toEpochMilliseconds()}"
    return raw.encodeURLQueryComponent()
}

internal fun SearchThreadBean.ensureOk() {
    if (errorCode != 0) {
        throw IllegalStateException(errorMsg.ifBlank { "贴吧搜索失败 ($errorCode)" })
    }
}

internal fun SearchForumBean.ensureOk() {
    if (errorCode != null && errorCode != 0) {
        throw IllegalStateException(errorMsg?.takeIf(String::isNotBlank) ?: "贴吧搜吧失败 ($errorCode)")
    }
}

internal fun SearchUserBean.ensureOk() {
    if (errorCode != null && errorCode != 0) {
        throw IllegalStateException(errorMsg?.takeIf(String::isNotBlank) ?: "贴吧搜人失败 ($errorCode)")
    }
}

internal fun SearchForumBean.ForumInfoBean.toChannel(): Channel? {
    val id = forumId?.toString()?.takeIf(String::isNotBlank) ?: return null
    val name = forumName?.takeIf(String::isNotBlank)
        ?: forumNameShow?.takeIf(String::isNotBlank)
        ?: return null
    return Channel(
        id = id,
        name = name,
        displayName = forumNameShow?.takeIf(String::isNotBlank) ?: name,
        description = intro.orEmpty().ifBlank { slogan.orEmpty() },
        descriptionText = slogan ?: intro,
        groupId = "tieba_search",
        groupName = "搜索结果",
        sourceName = TiebaMapper.SOURCE_NAME,
        sourceId = TiebaMapper.SOURCE_ID,
        sort = 0,
        topicCount = null,
        postCount = postNum.toLongOrNull(),
        autoDelete = null,
        logoUrl = avatar,
        icon = "font-awesome:fa-comments",
    )
}

internal fun SearchUserBean.UserBean.toAuthor(): Author? {
    val id = this.id?.takeIf(String::isNotBlank) ?: return null
    val display = showNickname?.takeIf(String::isNotBlank)
        ?: userNickname?.takeIf(String::isNotBlank)
        ?: name?.takeIf(String::isNotBlank)
        ?: "贴吧用户"
    return Author(
        id = id,
        name = display,
        avatar = portrait?.takeIf(String::isNotBlank)?.let { portraitUrl(it) },
        sourceName = TiebaMapper.SOURCE_NAME,
    )
}

internal fun SearchThreadBean.ThreadInfoBean.toTopic(): Topic {
    val displayName = user.showNickname?.takeIf(String::isNotBlank)
        ?: user.userName?.takeIf(String::isNotBlank)
        ?: "贴吧用户"
    val body = content.takeIf(String::isNotBlank) ?: title
    return Topic(
        id = tid,
        channelId = forumId,
        channelName = forumName.ifBlank { forumInfo.forumName },
        title = title.takeIf(String::isNotBlank),
        content = body,
        summary = body.takeIf(String::isNotBlank),
        author = Author(
            id = user.userId,
            name = displayName,
            avatar = user.portrait?.takeIf(String::isNotBlank)?.let { portraitUrl(it) },
            sourceName = TiebaMapper.SOURCE_NAME,
        ),
        createdAt = parseSearchTime(time, modifiedTime),
        commentCount = postNum.toLongOrNull() ?: 0,
        agreeCount = likeNum.toLongOrNull(),
        sourceId = TiebaMapper.SOURCE_ID,
        sourceName = TiebaMapper.SOURCE_NAME,
        sourceUrl = "https://tieba.baidu.com/p/$tid",
    )
}

internal fun SearchThreadBean.ThreadInfoBean.toComment(): Comment {
    val displayName = user.showNickname?.takeIf(String::isNotBlank)
        ?: user.userName?.takeIf(String::isNotBlank)
        ?: "贴吧用户"
    val body = content.takeIf(String::isNotBlank) ?: title
    val commentId = pid.takeIf { it.isNotBlank() && it != "0" } ?: tid
    return Comment(
        id = commentId,
        topicId = tid,
        author = Author(
            id = user.userId,
            name = displayName,
            avatar = user.portrait?.takeIf(String::isNotBlank)?.let { portraitUrl(it) },
            sourceName = TiebaMapper.SOURCE_NAME,
        ),
        createdAt = parseSearchTime(time, modifiedTime),
        title = title.takeIf(String::isNotBlank),
        content = body,
        isAdmin = false,
        floor = 0,
        sourceId = TiebaMapper.SOURCE_ID,
        agreeCount = likeNum.toLongOrNull(),
    )
}

private fun portraitUrl(portrait: String): String =
    if (portrait.startsWith("http")) portrait
    else "https://tb.himg.baidu.com/sys/portrait/item/$portrait"

private fun parseSearchTime(time: String, modifiedTime: Long): Instant {
    time.toLongOrNull()?.let { return Instant.fromEpochSeconds(it) }
    if (modifiedTime > 0L) return Instant.fromEpochSeconds(modifiedTime)
    return Instant.fromEpochSeconds(0)
}

internal fun SearchPostBean.ensureOk() {
    val code = errorCode?.toIntOrNull() ?: 0
    if (code != 0) {
        throw IllegalStateException(errorMsg?.takeIf(String::isNotBlank) ?: "贴吧吧内搜索失败 ($errorCode)")
    }
}

internal fun SearchPostBean.ThreadInfoBean.toTopic(
    channelId: String,
    channelName: String,
): Topic {
    val tid = tid?.takeIf(String::isNotBlank) ?: error("searchPost hit missing tid")
    val displayName = author?.nameShow?.takeIf(String::isNotBlank)
        ?: author?.name?.takeIf(String::isNotBlank)
        ?: "贴吧用户"
    val body = content?.takeIf(String::isNotBlank) ?: title.orEmpty()
    return Topic(
        id = tid,
        channelId = channelId,
        channelName = forumName?.takeIf(String::isNotBlank) ?: channelName,
        title = title?.takeIf(String::isNotBlank),
        content = body,
        summary = body.takeIf(String::isNotBlank),
        author = Author(
            id = "0",
            name = displayName,
            avatar = null,
            sourceName = TiebaMapper.SOURCE_NAME,
        ),
        createdAt = parseSearchPostTime(time),
        commentCount = 0,
        sourceId = TiebaMapper.SOURCE_ID,
        sourceName = TiebaMapper.SOURCE_NAME,
        sourceUrl = "https://tieba.baidu.com/p/$tid",
    )
}

private fun parseSearchPostTime(time: String?): Instant {
    val raw = time?.trim().orEmpty()
    raw.toLongOrNull()?.let { secs ->
        // Mini may return seconds or milliseconds
        return if (secs > 10_000_000_000L) Instant.fromEpochMilliseconds(secs)
        else Instant.fromEpochSeconds(secs)
    }
    return Instant.fromEpochSeconds(0)
}

/**
 * Maps `searchSug` protobuf data into source-neutral suggestions.
 *
 * The endpoint returns plain keyword strings plus forum cards; forum entries are
 * flagged so the UI can hint「进吧」instead of running a thread search.
 */internal fun mapSearchSugResponse(
    response: SearchSugResponse,
    sourceId: String,
): List<SearchSuggestion> {
    response.error?.let { error ->
        if (error.error_code != 0) {
            throw IllegalStateException(
                error.error_msg.takeIf(String::isNotBlank)
                    ?: "贴吧搜索建议失败 (${error.error_code})",
            )
        }
    }
    val data = response.data_ ?: return emptyList()
    val keywords = data.list.mapNotNull { keyword ->
        keyword.trim().takeIf(String::isNotBlank)?.let { text ->
            SearchSuggestion(
                text = text,
                sourceId = sourceId,
                sourceName = TiebaMapper.SOURCE_NAME,
            )
        }
    }
    val forums = buildList {
        data.forum_card?.let { card ->
            card.forum_name.trim().takeIf(String::isNotBlank)?.let { name ->
                add(
                    SearchSuggestion(
                        text = name,
                        sourceId = sourceId,
                        sourceName = TiebaMapper.SOURCE_NAME,
                        isForum = true,
                        channelId = card.forum_id.takeIf { it > 0 }?.toString(),
                    ),
                )
            }
        }
        data.forum_list.forEach { forum ->
            val name = forum.forum_name.trim().takeIf(String::isNotBlank) ?: return@forEach
            add(
                SearchSuggestion(
                    text = name,
                    sourceId = sourceId,
                    sourceName = TiebaMapper.SOURCE_NAME,
                    isForum = true,
                    channelId = forum.forum_id.takeIf { it > 0 }?.toString(),
                ),
            )
        }
    }
    return (keywords + forums).distinctBy { it.text to it.isForum }
}

/** Request mapping for `searchSug`: keywords are trimmed, `isforum` is "1"/"0". */
internal fun buildSearchSugRequest(
    common: com.huanchengfly.tieba.post.api.models.protos.CommonRequest,
    word: String,
    isForum: Boolean,
): SearchSugRequest = SearchSugRequest(
    SearchSugRequestData(
        common = common,
        word = word.trim(),
        isforum = if (isForum) "1" else "0",
    ),
)
