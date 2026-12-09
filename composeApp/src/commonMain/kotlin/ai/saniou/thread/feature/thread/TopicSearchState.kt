package ai.saniou.thread.feature.thread

import androidx.compose.runtime.Immutable

/**
 * 话题内搜索的状态（`TopicSearchConnector`）。
 *
 * [submittedTerm] 才是"正在展示结果"的依据：输入框里的文字只是草稿，回车之前不请求；
 * 清空（[submittedTerm] 回到 null）即回到正常楼层流。[hits] 只保存服务端返回的命中，
 * 不把整段正文当摘要塞进来。
 */
@Immutable
data class TopicSearchState(
    val query: String = "",
    val submittedTerm: String? = null,
    val hits: List<TopicSearchHitV2> = emptyList(),
    val nextToken: ai.saniou.thread.domain.paging.PageToken? = null,
    val loading: Boolean = false,
    val error: String? = null,
) {
    /** 结果页是否取代普通楼层流。 */
    val active: Boolean get() = submittedTerm != null

    /** The term the current result page belongs to; null when no result page is open. */
    val shownTerm: String? get() = submittedTerm
}