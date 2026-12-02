package ai.saniou.forum.workflow.topic

import ai.saniou.coreui.state.UiStateWrapper
import ai.saniou.thread.domain.model.SourceCapabilities
import ai.saniou.thread.domain.model.forum.Channel
import ai.saniou.thread.domain.model.forum.ForumRuleDetail
import ai.saniou.thread.domain.model.forum.Topic
import androidx.paging.PagingData
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow

/**
 * The single immutable state of the Topic screen.
 *
 * @property channelName 板块名称
 * @property channelDetail 板块详情（Loading / Success / Error）
 * @property topics 帖子列表的分页数据流
 * @property page 当前请求的页码（分页编排元数据，UI 不直接渲染）
 */
data class TopicUiState(
    val channelName: String = "",
    val channelDetail: UiStateWrapper<Channel> = UiStateWrapper.Loading,
    val topics: Flow<PagingData<Topic>> = emptyFlow(),
    val capabilities: SourceCapabilities = SourceCapabilities.Default,
    val showInfoDialog: Boolean = false,
    val actionMessage: String? = null,
    val isSigning: Boolean = false,
    val forumRules: ForumRuleDetail? = null,
    val isLoadingRules: Boolean = false,
    val showRulesDialog: Boolean = false,
    val page: Int = 1,
)