package ai.saniou.forum.workflow.forumdetail

import ai.saniou.thread.domain.model.forum.ForumDetail
import ai.saniou.thread.domain.model.forum.ForumRuleDetail
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ForumDetailReducerTest {

    private val detail = ForumDetail(
        channelId = "42",
        forumName = "测试吧",
        displayName = "测试吧显示名",
    )
    private val rules = ForumRuleDetail(channelId = "42", title = "吧规")

    @Test
    fun loadStartedClearsPreviousError() {
        val state = ForumDetailUiState(isLoading = false, errorMessage = "旧错误")

        val next = ForumDetailReducer.reduce(state, ForumDetailAction.LoadStarted)

        assertEquals(true, next.isLoading)
        assertNull(next.errorMessage)
    }

    @Test
    fun loadedStoresDetailAndPrefersDisplayName() {
        val next = ForumDetailReducer.reduce(
            ForumDetailUiState(isLoading = true),
            ForumDetailAction.Loaded(detail),
        )

        assertEquals(detail, next.detail)
        assertEquals("测试吧显示名", next.forumName)
        assertEquals(false, next.isLoading)
        assertNull(next.errorMessage)
    }

    @Test
    fun loadedBlankDisplayNameKeepsForumName() {
        val blankDisplay = detail.copy(displayName = "  ")

        val next = ForumDetailReducer.reduce(
            ForumDetailUiState(forumName = "route"),
            ForumDetailAction.Loaded(blankDisplay),
        )

        assertEquals("测试吧", next.forumName)
    }

    @Test
    fun loadFailedKeepsOldDetailButRaisesMessage() {
        val next = ForumDetailReducer.reduce(
            ForumDetailUiState(isLoading = true, detail = detail),
            ForumDetailAction.LoadFailed("加载失败"),
        )

        assertEquals(detail, next.detail)
        assertEquals("加载失败", next.errorMessage)
        assertEquals(false, next.isLoading)
    }

    @Test
    fun unsupportedLoadFinishesWithoutError() {
        val next = ForumDetailReducer.reduce(
            ForumDetailUiState(isLoading = true, errorMessage = "旧错误", isSupported = false),
            ForumDetailAction.LoadSkippedUnsupported,
        )

        assertEquals(false, next.isLoading)
        assertNull(next.errorMessage)
    }

    @Test
    fun rulesLifecycleShowsSheetAndKeepsPreviousRulesOnFailure() {
        val loading = ForumDetailReducer.reduce(
            ForumDetailUiState(rules = rules),
            ForumDetailAction.RulesLoadStarted,
        )
        assertEquals(true, loading.isLoadingRules)
        assertEquals(true, loading.showRules)

        val failed = ForumDetailReducer.reduce(
            loading,
            ForumDetailAction.RulesLoadFinished(null),
        )
        assertEquals(false, failed.isLoadingRules)
        assertEquals(rules, failed.rules)
        assertEquals(true, failed.showRules)

        val dismissed = ForumDetailReducer.reduce(failed, ForumDetailAction.RulesDismissed)
        assertEquals(false, dismissed.showRules)
    }

    @Test
    fun rulesLoadedReplacesRules() {
        val next = ForumDetailReducer.reduce(
            ForumDetailUiState(rules = rules),
            ForumDetailAction.RulesLoadFinished(rules.copy(title = "新吧规")),
        )

        assertEquals("新吧规", next.rules?.title)
        assertEquals(false, next.isLoadingRules)
    }
}
