package ai.saniou.reader.workflow.articledetail

/** One-shot article detail outcomes the UI consumes exactly once. */
interface ArticleDetailContract {
    sealed interface Event {
        object OnToggleBookmark : Event
        object OnRetry : Event
        data class OnChangeFontSize(val scale: Float) : Event
        data class OnToggleMenu(val expanded: Boolean) : Event

        /** The reader leaves the screen; workspace bookkeeping finishes before the pop. */
        object OnClose : Event
    }

    sealed interface Effect {
        /** Emitted after the workspace no longer points at this article. */
        object NavigateBack : Effect
    }
}
