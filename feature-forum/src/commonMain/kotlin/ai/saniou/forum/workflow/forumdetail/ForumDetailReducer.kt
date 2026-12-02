package ai.saniou.forum.workflow.forumdetail

import ai.saniou.thread.domain.model.forum.ForumDetail
import ai.saniou.thread.domain.model.forum.ForumRuleDetail

/** Everything that can happen to the forum profile, including async completions. */
sealed interface ForumDetailAction {
    data object LoadStarted : ForumDetailAction
    data object LoadSkippedUnsupported : ForumDetailAction
    data class Loaded(val detail: ForumDetail) : ForumDetailAction
    data class LoadFailed(val message: String) : ForumDetailAction
    data object RulesLoadStarted : ForumDetailAction
    data class RulesLoadFinished(val rules: ForumRuleDetail?) : ForumDetailAction
    data object RulesDismissed : ForumDetailAction
}

/**
 * Pure, synchronous transitions for the forum profile. Retries reuse the same actions, so
 * tests can construct every reachable state without fakes.
 */
object ForumDetailReducer {
    fun reduce(state: ForumDetailUiState, action: ForumDetailAction): ForumDetailUiState =
        when (action) {
            ForumDetailAction.LoadStarted -> state.copy(
                isLoading = true,
                errorMessage = null,
            )

            ForumDetailAction.LoadSkippedUnsupported -> state.copy(
                isLoading = false,
                errorMessage = null,
            )

            is ForumDetailAction.Loaded -> state.copy(
                isLoading = false,
                detail = action.detail,
                forumName = action.detail.displayName?.takeIf(String::isNotBlank)
                    ?: action.detail.forumName,
                errorMessage = null,
            )

            is ForumDetailAction.LoadFailed -> state.copy(
                isLoading = false,
                errorMessage = action.message,
            )

            ForumDetailAction.RulesLoadStarted -> state.copy(
                isLoadingRules = true,
                showRules = true,
            )

            is ForumDetailAction.RulesLoadFinished -> state.copy(
                isLoadingRules = false,
                // A failed fetch keeps whatever rules were already loaded.
                rules = action.rules ?: state.rules,
            )

            ForumDetailAction.RulesDismissed -> state.copy(showRules = false)
        }
}
