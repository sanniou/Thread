package ai.saniou.thread.data.source.discourse

import ai.saniou.thread.domain.model.PagedResult
import ai.saniou.thread.domain.model.forum.FeedRequest
import ai.saniou.thread.domain.model.forum.Topic
import androidx.paging.PagingSource
import androidx.paging.PagingState

/**
 * Paging 3 bridge for Discourse feeds. Discourse pages are zero-based, so [FeedRequest.page] is
 * the paging key and the source-reported cursors decide whether another page exists.
 */
internal class DiscourseFeedPagingSource(
    private val request: FeedRequest,
    private val loader: suspend (FeedRequest) -> Result<PagedResult<Topic>>,
) : PagingSource<Int, Topic>() {
    override suspend fun load(params: LoadParams<Int>): LoadResult<Int, Topic> = try {
        val page = params.key ?: request.page
        val result = loader(request.copy(page = page))
        val pageData = result.getOrNull()
        if (pageData == null) {
            LoadResult.Error(result.exceptionOrNull() ?: IllegalStateException("Feed load failed"))
        } else {
            LoadResult.Page(
                data = pageData.data,
                prevKey = pageData.prevCursor?.toIntOrNull(),
                nextKey = pageData.nextCursor?.toIntOrNull(),
            )
        }
    } catch (error: Throwable) {
        LoadResult.Error(error)
    }

    override fun getRefreshKey(state: PagingState<Int, Topic>): Int? =
        state.anchorPosition?.let { anchor ->
            state.closestPageToPosition(anchor)?.let { page ->
                page.prevKey?.plus(1) ?: page.nextKey?.minus(1)
            }
        }
}

/**
 * One-based page source used by capability pagers (search, user content). A page is terminal when
 * the loader returns fewer items than [pageSize].
 */
internal class DiscourseCapabilityPagingSource<T : Any>(
    private val pageSize: Int = DISCOURSE_PAGE_SIZE,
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

internal const val DISCOURSE_PAGE_SIZE = 30
