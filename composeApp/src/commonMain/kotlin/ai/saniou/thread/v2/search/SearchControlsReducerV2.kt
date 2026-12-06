package ai.saniou.thread.v2.search

import ai.saniou.thread.domain.model.search.SearchFilters
import ai.saniou.thread.domain.model.search.SearchMode
import ai.saniou.thread.domain.model.search.SearchSort

/**
 * The reducer slice for the controls above the results: ordering, result mode, the
 * advanced filter panel, tag autocomplete and the 「跳转到 No.x」 offer.
 *
 * It lives beside [SearchReducerV2] rather than inside it because those transitions share
 * one rule — *a control the scope does not declare is refused with a banner, never sent as
 * a fake parameter* — and keeping them together makes that rule reviewable in one place.
 * Every transition still returns a [SearchReductionV2]; none of them touches I/O.
 */
internal object SearchControlsReducerV2 {

    fun onSelectSort(state: SearchStateV2, sort: SearchSort): SearchReductionV2 {
        if (sort == state.sort) return state.reduction()
        if (sort !in state.availableSorts) {
            return state.copy(
                bannerMessage = "当前来源不支持按${sort.label}排序",
            ).reduction()
        }
        val next = state.copy(sort = sort, selectedIndex = -1)
        if (state.submittedQuery.isBlank()) return next.reduction()
        return resetFor(next).reduction(
            SearchEffectV2.Load(firstPageRequest(next), append = false),
        )
    }

    fun onSelectMode(state: SearchStateV2, mode: SearchMode): SearchReductionV2 {
        if (mode == state.mode) return state.reduction()
        if (mode !in state.availableModes) {
            return state.copy(
                bannerMessage = when (mode) {
                    SearchMode.Semantic -> "该来源未启用语义搜索"
                    SearchMode.Local -> "本地检索未接入"
                    SearchMode.Remote -> "该来源只有本地缓存"
                },
            ).reduction()
        }
        val next = state.copy(mode = mode, selectedIndex = -1)
        if (state.submittedQuery.isBlank()) return next.reduction()
        return resetFor(next).reduction(
            SearchEffectV2.Load(firstPageRequest(next), append = false),
        )
    }

    /**
     * Applies a filter set and restarts the search.
     *
     * The panel closes because the values were committed: leaving it open would look
     * like the change is still pending while the first page is already loading.
     */
    fun onFiltersChanged(state: SearchStateV2, filters: SearchFilters): SearchReductionV2 {
        val next = state.copy(filters = filters, filtersOpen = false, selectedIndex = -1)
        if (state.submittedQuery.isBlank()) return next.reduction()
        return resetFor(next).reduction(
            SearchEffectV2.Load(firstPageRequest(next), append = false),
        )
    }

    fun onTagQueryChanged(state: SearchStateV2, query: String): SearchReductionV2 {
        if (query.isBlank()) return state.copy(tagSuggestions = emptyList()).reduction()
        return state.reduction(
            SearchEffectV2.LoadTagSuggestions(
                sourceId = state.selectedSourceId,
                query = query,
                categorySlug = state.filters.categorySlug,
            ),
        )
    }

    fun onTagSuggestionsLoaded(state: SearchStateV2, tags: List<String>): SearchReductionV2 =
        state.copy(tagSuggestions = tags.distinct().take(TAG_SUGGESTION_LIMIT)).reduction()

    /**
     * A purely numeric draft becomes a jump offer for the first scope source that declares
     * a post-number jump. The offer never replaces the search: pressing Enter still
     * searches, and the offer is a separate, explicit action.
     */
    fun jumpOfferFor(state: SearchStateV2, text: String): SearchJumpOfferV2? {
        val floor = text.toLongOrNull() ?: return null
        if (floor < 1 || text != floor.toString()) return null
        val scope = state.selectedSource?.let(::listOf) ?: state.sources
        val source = scope.firstOrNull { it.canJump } ?: return null
        return SearchJumpOfferV2(floor = floor, sourceId = source.id, sourceName = source.name)
    }

    /**
     * Accepts the 「跳转到 No.x」 offer.
     *
     * Two honest shapes, chosen by whether the page knows a topic:
     * - thread-scoped (a [SearchStateV2.jumpTopicId] is set): the number is a floor, and
     *   the jump reuses the thread's own [ai.saniou.thread.domain.paging.JumpRequest] path,
     *   so the source's declared [ai.saniou.thread.domain.paging.JumpCapability] decides
     *   whether it lands exactly (Discourse) or on the nearest page (Tieba, NMB);
     * - page-scoped: the number is a thread id, which is what the reference clients call
     *   串号 (`lightdao/lib/ui/page/forum_page.dart` opens the thread by that number).
     */
    fun onActivateJump(state: SearchStateV2): SearchReductionV2 {
        val offer = state.jumpOffer ?: return state.reduction()
        val topicId = state.jumpTopicId
        return if (topicId != null) {
            state.reduction(SearchEffectV2.OpenFloor(offer.sourceId, topicId, offer.floor))
        } else {
            state.reduction(SearchEffectV2.OpenThread(offer.sourceId, offer.floor.toString()))
        }
    }

    /** Clears every paged section and cursor but keeps scope, sort, mode and filters. */
    fun resetFor(state: SearchStateV2): SearchStateV2 = state.copy(
        sourceTokens = emptyMap(),
        tabTokens = emptyMap(),
        tabsWithMore = emptySet(),
        hasMore = false,
        topics = emptyList(),
        posts = emptyList(),
        users = emptyList(),
        channels = emptyList(),
        tags = emptyList(),
        issues = emptyList(),
        errorMessage = null,
        bannerMessage = null,
        selectedIndex = -1,
    )

    fun firstPageRequest(state: SearchStateV2): SearchRequestV2 = SearchRequestV2(
        sourceId = state.selectedSourceId,
        query = state.submittedQuery,
        tab = state.tab,
        sort = state.sort,
        mode = state.mode,
        filters = state.filters,
        tokens = emptyMap(),
    )

    private const val TAG_SUGGESTION_LIMIT = 12
}
