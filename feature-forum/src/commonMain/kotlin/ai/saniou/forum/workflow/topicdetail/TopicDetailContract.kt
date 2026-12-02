package ai.saniou.forum.workflow.topicdetail

import ai.saniou.thread.domain.model.forum.Image
import ai.saniou.thread.domain.model.forum.Comment

/**
 * 定义 TopicDetail 功能模块的 UI 状态和事件
 */
interface TopicDetailContract {
    /** Compatibility alias: the screen state is [TopicDetailUiState]. */
    typealias State = TopicDetailUiState

    /**
     * UI 事件，代表所有用户交互或生命周期事件
     */
    sealed interface Event {
        /**
         * 刷新当前帖子
         */
        object Refresh : Event

        /**
         * 跳转到指定页码
         * @param page 目标页码
         */
        data class JumpToPage(val page: Int) : Event

        /**
         * 切换“只看PO”模式
         */
        object TogglePoOnlyMode : Event

        /**
         * 切换倒序看帖
         */
        object ToggleReverseOrder : Event

        /**
         * 楼中楼加载更多
         */
        object LoadMoreSubComments : Event

        /**
         * 切换订阅状态
         */
        object ToggleSubscription : Event

        /**
         * 复制帖子链接
         */
        object CopyLink : Event

        /**
         * 更新最后阅读的回复ID
         * @param id 回复 ID
         */
        data class UpdateLastReadReplyId(val id: String) : Event

        /**
         * 复制内容到剪贴板
         * @param content 要复制的内容
         */
        data class CopyContent(val content: String) : Event

        /**
         * 收藏主楼
         */
        object BookmarkTopic : Event

        /**
         * 收藏回复
         * @param reply 回复
         */
        data class BookmarkReply(val reply: Comment) : Event

        /**
         * 收藏图片
         * @param image 图片
         */
        data class BookmarkImage(val image: Image) : Event

        /**
         * 点赞主贴
         */
        object UpvoteTopic : Event

        /**
         * 点踩主贴
         */
        object DownvoteTopic : Event

        /**
         * 显示楼中楼弹窗
         * @param commentId 评论ID
         */
        data class ShowSubComments(val commentId: String) : Event

        /**
         * 隐藏楼中楼弹窗
         */
        object HideSubComments : Event

        /**
         * 重试加载主贴
         */
        object RetryTopicLoad : Event

        /**
         * 重试加载楼中楼
         */
        object RetrySubCommentsLoad : Event

        /** Open the report reason chooser for a post (non-admin). */
        data class ReportPost(val postId: String) : Event

        data class SubmitReport(val reasonId: String) : Event

        object DismissReport : Event

        /** The reader leaves the screen; workspace bookkeeping finishes before the pop. */
        object Back : Event
    }

    /**
     * 单次副作用事件，用于处理如 Snackbar、Toast、导航等一次性操作
     */
    sealed interface Effect {
        /**
         * 显示 Snackbar 消息
         * @param message 要显示的消息
         */
        data class ShowSnackbar(val message: String) : Effect

        /**
         * 将文本复制到剪贴板
         * @param text 要复制的文本
         */
        data class CopyToClipboard(val text: String) : Effect

        /** Official report page that must be finished outside the app. */
        data class OpenReportUrl(val url: String) : Effect

        /** Emitted after the workspace no longer points at this topic. */
        object NavigateBack : Effect
    }
}
