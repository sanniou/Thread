package ai.saniou.thread.v2.channels

import ai.saniou.coreui.v2.primitives.ThreadEmptyReasonV2
import ai.saniou.coreui.v2.theme.ThreadSourceV2
import ai.saniou.thread.domain.paging.PageToken
import ai.saniou.thread.v2.feed.FeedItemV2
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ChannelReducerV2Test {

    private val nmb = ChannelSourceV2(
        id = "nmb",
        name = "A岛",
        accent = ThreadSourceV2.Nmbxd,
    )
    private val tieba = ChannelSourceV2(
        id = "tieba",
        name = "贴吧",
        accent = ThreadSourceV2.Tieba,
    )

    private val catalog = listOf(
        channel(id = "1", name = "综合版", group = "综合"),
        channel(
            id = "2",
            name = "技术版",
            group = "技术",
            children = listOf(channel(id = "2-1", name = "Kotlin", group = "技术", parentId = "2")),
        ),
        channel(id = "3", name = "时间线", group = "时间线", tag = "timeline"),
    )

    private fun loadedState(
        selectedChannelId: String? = null,
        topics: List<ChannelTopicV2> = emptyList(),
        nextToken: PageToken? = null,
        hasMore: Boolean = false,
        filter: String = "",
        supportsForumDetail: Boolean = false,
        source: ChannelSourceV2 = nmb,
    ): ChannelStateV2 {
        val groups = catalog.toChannelGroupsV2()
        val selectedSource = if (supportsForumDetail) {
            source.copy(supportsForumDetail = true)
        } else {
            source
        }
        return ChannelStateV2(
            sources = listOf(selectedSource, tieba),
            selectedSourceId = "nmb",
            groups = groups,
            expandedGroupIds = groups.mapTo(HashSet()) { it.id },
            selectedChannelId = selectedChannelId,
            filter = filter,
            catalogPhase = ChannelCatalogPhaseV2.Ready,
            topics = topics,
            topicsPhase = if (topics.isEmpty()) {
                ChannelTopicsPhaseV2.Idle
            } else {
                ChannelTopicsPhaseV2.Ready
            },
            nextToken = nextToken,
            hasMore = hasMore,
        )
    }

    @Test
    fun sourcesLoadedUsesPreferredSourceAndStartsObserving() {
        val reduction = ChannelReducerV2.reduce(
            ChannelStateV2(),
            ChannelEventV2.SourcesLoaded(listOf(nmb, tieba), preferredSourceId = "tieba"),
        )

        assertEquals("tieba", reduction.state.selectedSourceId)
        assertEquals(ChannelCatalogPhaseV2.Loading, reduction.state.catalogPhase)
        assertEquals(
            listOf(ChannelEffectV2.ObserveChannels("tieba")),
            reduction.effects,
        )
    }

    @Test
    fun sourcesLoadedFallsBackToFirstWhenPreferredIsUnknown() {
        val reduction = ChannelReducerV2.reduce(
            ChannelStateV2(),
            ChannelEventV2.SourcesLoaded(listOf(nmb, tieba), preferredSourceId = "gone"),
        )

        assertEquals("nmb", reduction.state.selectedSourceId)
        assertEquals(listOf(ChannelEffectV2.ObserveChannels("nmb")), reduction.effects)
    }

    @Test
    fun selectingAnotherSourceResetsCatalogTopicsAndFilter() {
        val state = loadedState(
            selectedChannelId = "2",
            topics = listOf(topic("t1")),
            nextToken = PageToken("2"),
            hasMore = true,
            filter = "技术",
        ).copy(mobileShowsTopics = true, bannerMessage = "旧提示")

        val reduction = ChannelReducerV2.reduce(state, ChannelEventV2.SelectSource("tieba"))

        assertEquals("tieba", reduction.state.selectedSourceId)
        assertTrue(reduction.state.groups.isEmpty())
        assertTrue(reduction.state.topics.isEmpty())
        assertNull(reduction.state.selectedChannelId)
        assertEquals("", reduction.state.filter)
        assertEquals(ChannelCatalogPhaseV2.Loading, reduction.state.catalogPhase)
        assertEquals(ChannelTopicsPhaseV2.Idle, reduction.state.topicsPhase)
        assertFalse(reduction.state.mobileShowsTopics)
        assertNull(reduction.state.bannerMessage)
        assertEquals(listOf(ChannelEffectV2.ObserveChannels("tieba")), reduction.effects)
    }

    @Test
    fun selectingUnknownOrCurrentSourceIsANoOp() {
        val state = loadedState()

        assertEquals(state, ChannelReducerV2.reduce(state, ChannelEventV2.SelectSource("gone")).state)
        assertEquals(
            state,
            ChannelReducerV2.reduce(state, ChannelEventV2.SelectSource("nmb")).state,
        )
        assertTrue(ChannelReducerV2.reduce(state, ChannelEventV2.SelectSource("nmb")).effects.isEmpty())
    }

    @Test
    fun channelsObservedBuildsGroupsAndExpandsFirstLoad() {
        val state = ChannelStateV2(
            sources = listOf(nmb, tieba),
            selectedSourceId = "nmb",
            catalogPhase = ChannelCatalogPhaseV2.Loading,
        )

        val reduction = ChannelReducerV2.reduce(
            state,
            ChannelEventV2.ChannelsObserved("nmb", catalog),
        )

        assertEquals(listOf("综合", "技术", "时间线"), reduction.state.groups.map { it.id })
        assertEquals(
            reduction.state.groups.mapTo(HashSet()) { it.id },
            reduction.state.expandedGroupIds,
        )
        assertEquals(ChannelCatalogPhaseV2.Ready, reduction.state.catalogPhase)
        assertEquals(2, reduction.state.groups[1].channelCount)
        assertTrue(reduction.effects.isEmpty())
    }

    @Test
    fun aRouteChannelSelectedBeforeTheCatalogLoadsItOnceTheCatalogArrives() {
        val cold = ChannelStateV2(
            sources = listOf(nmb, tieba),
            selectedSourceId = "nmb",
            catalogPhase = ChannelCatalogPhaseV2.Loading,
        )

        val pending = ChannelReducerV2.reduce(
            cold,
            ChannelEventV2.SelectChannelById("2"),
        )

        assertEquals("2", pending.state.pendingChannelId)
        assertNull(pending.state.selectedChannelId)
        assertTrue(pending.effects.isEmpty())

        val arrived = ChannelReducerV2.reduce(
            pending.state,
            ChannelEventV2.ChannelsObserved("nmb", catalog),
        )

        assertEquals("2", arrived.state.selectedChannelId)
        assertNull(arrived.state.pendingChannelId)
        assertEquals(ChannelTopicsPhaseV2.Loading, arrived.state.topicsPhase)
        assertEquals(
            listOf(ChannelEffectV2.LoadTopics("nmb", "2", token = null, append = false)),
            arrived.effects,
        )
    }

    @Test
    fun aConsumedRouteChannelDoesNotHijackTheNextCatalogRefresh() {
        val arrived = ChannelReducerV2.reduce(
            ChannelReducerV2.reduce(
                ChannelStateV2(
                    sources = listOf(nmb, tieba),
                    selectedSourceId = "nmb",
                    catalogPhase = ChannelCatalogPhaseV2.Loading,
                ),
                ChannelEventV2.SelectChannelById("2"),
            ).state,
            ChannelEventV2.ChannelsObserved("nmb", catalog),
        )
        val browsed = ChannelReducerV2.reduce(arrived.state, ChannelEventV2.SelectChannel("1")).state

        val refreshed = ChannelReducerV2.reduce(
            browsed,
            ChannelEventV2.ChannelsObserved("nmb", catalog),
        )

        assertEquals("1", refreshed.state.selectedChannelId)
        assertTrue(refreshed.effects.isEmpty())
    }

    @Test
    fun aRouteChannelThatNeverAppearsStaysPendingWithoutASelection() {
        val pending = ChannelReducerV2.reduce(
            ChannelStateV2(
                sources = listOf(nmb, tieba),
                selectedSourceId = "nmb",
                catalogPhase = ChannelCatalogPhaseV2.Loading,
            ),
            ChannelEventV2.SelectChannelById("missing"),
        )

        val arrived = ChannelReducerV2.reduce(
            pending.state,
            ChannelEventV2.ChannelsObserved("nmb", catalog),
        )

        assertEquals("missing", arrived.state.pendingChannelId)
        assertNull(arrived.state.selectedChannelId)
        assertTrue(arrived.effects.isEmpty())
    }

    @Test
    fun aRouteChannelAlreadyInTheCatalogIsSelectedImmediately() {
        val reduction = ChannelReducerV2.reduce(
            loadedState(),
            ChannelEventV2.SelectChannelById("1"),
        )

        assertEquals("1", reduction.state.selectedChannelId)
        assertNull(reduction.state.pendingChannelId)
        assertEquals(
            listOf(ChannelEffectV2.LoadTopics("nmb", "1", token = null, append = false)),
            reduction.effects,
        )
    }

    @Test
    fun newerSnapshotKeepsCollapsedGroupsCollapsed() {
        val loaded = loadedState().copy(expandedGroupIds = setOf("综合"))
        val observed = listOf(
            channel(id = "1", name = "综合版", group = "综合"),
            channel(id = "4", name = "新分组版", group = "新分组"),
        )

        val reduction = ChannelReducerV2.reduce(
            loaded,
            ChannelEventV2.ChannelsObserved("nmb", observed),
        )

        assertEquals(setOf("综合", "新分组"), reduction.state.expandedGroupIds)
    }

    @Test
    fun togglingGroupAndChannelChildrenIsStateOnly() {
        val collapsed = ChannelReducerV2.reduce(
            loadedState(),
            ChannelEventV2.ToggleGroup("技术"),
        )
        assertFalse("技术" in collapsed.state.expandedGroupIds)
        assertTrue(collapsed.effects.isEmpty())

        val expandedAgain = ChannelReducerV2.reduce(
            collapsed.state,
            ChannelEventV2.ToggleGroup("技术"),
        )
        assertTrue("技术" in expandedAgain.state.expandedGroupIds)

        val children = ChannelReducerV2.reduce(
            expandedAgain.state,
            ChannelEventV2.ToggleChannelChildren("2"),
        )
        assertTrue("2" in children.state.expandedChannelIds)
        assertTrue(children.effects.isEmpty())

        val leaf = ChannelReducerV2.reduce(
            children.state,
            ChannelEventV2.ToggleChannelChildren("1"),
        )
        assertEquals(children.state, leaf.state)
    }

    @Test
    fun selectingChannelLoadsItsFirstTopicPage() {
        val reduction = ChannelReducerV2.reduce(
            loadedState(),
            ChannelEventV2.SelectChannel("2"),
        )

        assertEquals("2", reduction.state.selectedChannelId)
        assertTrue(reduction.state.mobileShowsTopics)
        assertEquals(ChannelTopicsPhaseV2.Loading, reduction.state.topicsPhase)
        assertEquals(
            listOf(ChannelEffectV2.LoadTopics("nmb", "2", token = null, append = false)),
            reduction.effects,
        )
    }

    @Test
    fun reselectingLoadedChannelOnlyReopensItOnPhone() {
        val state = loadedState(selectedChannelId = "2", topics = listOf(topic("t1")))
            .copy(mobileShowsTopics = false)

        val reduction = ChannelReducerV2.reduce(state, ChannelEventV2.SelectChannel("2"))

        assertEquals("2", reduction.state.selectedChannelId)
        assertTrue(reduction.state.mobileShowsTopics)
        assertEquals(listOf("t1"), reduction.state.topics.map { it.topicId })
        assertTrue(reduction.effects.isEmpty())

        val hidden = ChannelReducerV2.reduce(
            reduction.state,
            ChannelEventV2.ShowChannelList,
        )
        assertFalse(hidden.state.mobileShowsTopics)
        assertEquals(listOf("t1"), hidden.state.topics.map { it.topicId })
    }

    @Test
    fun firstPageReplacesRowsAndAppendDedupesAgainstKnownTopics() {
        val selected = loadedState(selectedChannelId = "2").copy(
            topicsPhase = ChannelTopicsPhaseV2.Loading,
        )

        val first = ChannelReducerV2.reduce(
            selected,
            ChannelEventV2.TopicsLoaded(
                sourceId = "nmb",
                channelId = "2",
                token = null,
                append = false,
                page = ChannelTopicPageV2(listOf(topic("t1"), topic("t2")), nextToken = PageToken("2")),
            ),
        )
        assertEquals(listOf("t1", "t2"), first.state.topics.map { it.topicId })
        assertEquals("2", first.state.nextToken?.value)
        assertTrue(first.state.hasMore)
        assertEquals(ChannelTopicsPhaseV2.Ready, first.state.topicsPhase)

        val loadingMore = ChannelReducerV2.reduce(first.state, ChannelEventV2.LoadMore)
        assertEquals(ChannelTopicsPhaseV2.LoadingMore, loadingMore.state.topicsPhase)
        assertEquals(
            listOf(ChannelEffectV2.LoadTopics("nmb", "2", token = PageToken("2"), append = true)),
            loadingMore.effects,
        )

        val appended = ChannelReducerV2.reduce(
            loadingMore.state,
            ChannelEventV2.TopicsLoaded(
                sourceId = "nmb",
                channelId = "2",
                token = PageToken("2"),
                append = true,
                page = ChannelTopicPageV2(listOf(topic("t2"), topic("t3"))),
            ),
        )
        assertEquals(listOf("t1", "t2", "t3"), appended.state.topics.map { it.topicId })
        assertNull(appended.state.nextToken)
        assertFalse(appended.state.hasMore)
        assertEquals(ChannelTopicsPhaseV2.Ready, appended.state.topicsPhase)
    }

    @Test
    fun loadMoreWithoutCursorOrRowsIsIgnored() {
        val withoutCursor = loadedState(
            selectedChannelId = "2",
            topics = listOf(topic("t1")),
            nextToken = null,
            hasMore = false,
        )
        assertTrue(ChannelReducerV2.reduce(withoutCursor, ChannelEventV2.LoadMore).effects.isEmpty())

        val withoutRows = loadedState(selectedChannelId = "2", nextToken = PageToken("2"), hasMore = true)
        assertTrue(ChannelReducerV2.reduce(withoutRows, ChannelEventV2.LoadMore).effects.isEmpty())
    }

    @Test
    fun staleAppendTokenRestartsAtTheFirstPage() {
        val state = loadedState(
            selectedChannelId = "2",
            topics = listOf(topic("t1")),
            nextToken = PageToken("stale"),
            hasMore = true,
        ).copy(topicsPhase = ChannelTopicsPhaseV2.LoadingMore)

        val reduction = ChannelReducerV2.reduce(
            state,
            ChannelEventV2.TopicsFailed(
                sourceId = "nmb",
                channelId = "2",
                append = true,
                message = "stale token",
                staleToken = true,
            ),
        )

        assertTrue(reduction.state.topics.isEmpty())
        assertNull(reduction.state.nextToken)
        assertEquals(ChannelTopicsPhaseV2.Loading, reduction.state.topicsPhase)
        assertEquals(
            listOf(ChannelEffectV2.LoadTopics("nmb", "2", token = null, append = false)),
            reduction.effects,
        )
    }

    @Test
    fun exactlyFullLastPageDoesNotFabricateMore() {
        val state = loadedState(selectedChannelId = "2").copy(
            topicsPhase = ChannelTopicsPhaseV2.Loading,
        )
        val page = ChannelTopicPageV2(
            items = listOf(topic("t1"), topic("t2")),
            nextToken = null,
            hasMore = false,
        )

        val loaded = ChannelReducerV2.reduce(
            state,
            ChannelEventV2.TopicsLoaded("nmb", "2", token = null, append = false, page = page),
        )

        assertEquals(2, loaded.state.topics.size)
        assertFalse(loaded.state.hasMore)
        assertNull(loaded.state.nextToken)
    }

    @Test
    fun refreshFailureKeepsRowsAndRaisesBanner() {
        val state = loadedState(selectedChannelId = "2", topics = listOf(topic("t1")))
            .copy(topicsPhase = ChannelTopicsPhaseV2.Refreshing)

        val reduction = ChannelReducerV2.reduce(
            state,
            ChannelEventV2.TopicsFailed("nmb", "2", append = false, message = "网络错误"),
        )

        assertEquals(listOf("t1"), reduction.state.topics.map { it.topicId })
        assertEquals(ChannelTopicsPhaseV2.Ready, reduction.state.topicsPhase)
        assertNull(reduction.state.topicsError)
        assertEquals("网络错误", reduction.state.bannerMessage)
    }

    @Test
    fun initialTopicFailureShowsTheErrorPane() {
        val state = loadedState(selectedChannelId = "2").copy(
            topicsPhase = ChannelTopicsPhaseV2.Loading,
        )

        val reduction = ChannelReducerV2.reduce(
            state,
            ChannelEventV2.TopicsFailed("nmb", "2", append = false, message = "加载失败"),
        )

        assertEquals("加载失败", reduction.state.topicsError)
        assertNull(reduction.state.bannerMessage)
        assertEquals(ChannelTopicsPhaseV2.Ready, reduction.state.topicsPhase)
        assertEquals(ThreadEmptyReasonV2.Error, reduction.state.topicsEmptyReason())
    }

    @Test
    fun appendFailureKeepsRowsAndShowsFooterError() {
        val state = loadedState(
            selectedChannelId = "2",
            topics = listOf(topic("t1")),
            nextToken = PageToken("2"),
            hasMore = true,
        ).copy(topicsPhase = ChannelTopicsPhaseV2.LoadingMore)

        val reduction = ChannelReducerV2.reduce(
            state,
            ChannelEventV2.TopicsFailed("nmb", "2", append = true, message = "下一页失败"),
        )

        assertEquals(listOf("t1"), reduction.state.topics.map { it.topicId })
        assertEquals("下一页失败", reduction.state.loadMoreError)
        assertEquals(ChannelTopicsPhaseV2.Ready, reduction.state.topicsPhase)
    }

    @Test
    fun staleTopicPagesForAnotherChannelOrSourceAreDropped() {
        val state = loadedState(selectedChannelId = "2").copy(
            topicsPhase = ChannelTopicsPhaseV2.Loading,
        )
        val page = ChannelTopicPageV2(listOf(topic("t1")))

        assertEquals(
            state,
            ChannelReducerV2.reduce(
                state,
                ChannelEventV2.TopicsLoaded("nmb", "1", null, append = false, page = page),
            ).state,
        )
        assertEquals(
            state,
            ChannelReducerV2.reduce(
                state,
                ChannelEventV2.TopicsLoaded("tieba", "2", null, append = false, page = page),
            ).state,
        )
    }

    @Test
    fun filterNarrowsGroupsByTitleAndKeepsMatchingChildren() {
        val state = loadedState()

        val filtered = ChannelReducerV2.reduce(
            state,
            ChannelEventV2.FilterChanged("Kotlin"),
        )
        assertEquals(1, filtered.state.visibleGroups.size)
        val technical = filtered.state.visibleGroups.single()
        assertEquals("技术", technical.id)
        assertEquals(listOf("2"), technical.channels.map { it.id })
        assertEquals(listOf("2-1"), technical.channels.single().children.map { it.id })

        val byGroup = ChannelReducerV2.reduce(
            filtered.state,
            ChannelEventV2.FilterChanged("综合"),
        )
        assertEquals(listOf("综合"), byGroup.state.visibleGroups.map { it.id })
        assertEquals(listOf("1"), byGroup.state.visibleGroups.single().channels.map { it.id })
    }

    @Test
    fun filterWithNoMatchesReportsFilteredEmpty() {
        val state = loadedState()

        val reduction = ChannelReducerV2.reduce(
            state,
            ChannelEventV2.FilterChanged("不存在的板块"),
        )

        assertTrue(reduction.state.visibleGroups.isEmpty())
        assertEquals(
            ThreadEmptyReasonV2.FilteredEmpty,
            reduction.state.catalogEmptyReason(),
        )
    }

    @Test
    fun emptyCatalogAutoRefreshesExactlyOnce() {
        val state = ChannelStateV2(
            sources = listOf(nmb),
            selectedSourceId = "nmb",
            catalogPhase = ChannelCatalogPhaseV2.Loading,
        )

        val first = ChannelReducerV2.reduce(
            state,
            ChannelEventV2.ChannelsObserved("nmb", emptyList()),
        )
        assertEquals(
            listOf(ChannelEffectV2.RefreshChannels("nmb")),
            first.effects,
        )
        assertTrue(first.state.autoRefreshTried)
        assertEquals(ChannelCatalogPhaseV2.Ready, first.state.catalogPhase)
        assertEquals(ThreadEmptyReasonV2.NoContent, first.state.catalogEmptyReason())

        val second = ChannelReducerV2.reduce(
            first.state,
            ChannelEventV2.ChannelsObserved("nmb", emptyList()),
        )
        assertTrue(second.effects.isEmpty())
    }

    @Test
    fun catalogRefreshFailureKeepsCachedGroups() {
        val state = loadedState()

        val reduction = ChannelReducerV2.reduce(
            state,
            ChannelEventV2.ChannelsRefreshFailed("nmb", "刷新失败"),
        )

        assertEquals(3, reduction.state.groups.size)
        assertEquals(ChannelCatalogPhaseV2.Ready, reduction.state.catalogPhase)
        assertEquals("刷新失败", reduction.state.bannerMessage)
        assertNull(reduction.state.catalogError)
    }

    @Test
    fun openingATopicEmitsOnlyTheOpenEffect() {
        val state = loadedState(
            selectedChannelId = "2",
            topics = listOf(topic("t1"), topic("t2")),
        )

        val reduction = ChannelReducerV2.reduce(state, ChannelEventV2.OpenTopic("t2"))

        assertEquals(listOf("t1", "t2"), reduction.state.topics.map { it.topicId })
        assertEquals(
            listOf(ChannelEffectV2.OpenThread(reduction.state.topics.last())),
            reduction.effects,
        )
    }

    @Test
    fun openingChannelDetailRequiresARealConnectorAndKnownChannel() {
        val withoutConnector = loadedState(selectedChannelId = "2")
        val blocked = ChannelReducerV2.reduce(
            withoutConnector,
            ChannelEventV2.OpenChannelDetail("2"),
        )
        assertEquals(withoutConnector, blocked.state)
        assertTrue(blocked.effects.isEmpty())

        val withConnector = loadedState(selectedChannelId = "2", supportsForumDetail = true)
        val unknown = ChannelReducerV2.reduce(
            withConnector,
            ChannelEventV2.OpenChannelDetail("missing"),
        )
        assertEquals(withConnector, unknown.state)
        assertTrue(unknown.effects.isEmpty())
    }

    @Test
    fun openingChannelDetailStartsLoadingAndRequestsThePayload() {
        val state = loadedState(selectedChannelId = "2", supportsForumDetail = true)

        val reduction = ChannelReducerV2.reduce(
            state,
            ChannelEventV2.OpenChannelDetail("2"),
        )

        assertEquals("2", reduction.state.detailChannelId)
        assertEquals(ChannelDetailPhaseV2.Loading, reduction.state.detailPhase)
        assertTrue(reduction.state.isDetailOpen)
        assertNull(reduction.state.detail)
        assertEquals(
            listOf(ChannelEffectV2.LoadChannelDetail("nmb", "2")),
            reduction.effects,
        )
    }

    @Test
    fun reopeningAReadyDetailSheetDoesNotRefetch() {
        val opened = loadedState(selectedChannelId = "2", supportsForumDetail = true)
            .let { ChannelReducerV2.reduce(it, ChannelEventV2.OpenChannelDetail("2")).state }
        val ready = ChannelReducerV2.reduce(
            opened,
            ChannelEventV2.ChannelDetailLoaded("2", testForumDetailLite()),
        ).state

        val again = ChannelReducerV2.reduce(ready, ChannelEventV2.OpenChannelDetail("2"))

        assertEquals(ready, again.state)
        assertTrue(again.effects.isEmpty())
    }

    @Test
    fun channelDetailLoadedKeepsOnlyTheOpenChannelsPayload() {
        val opened = loadedState(selectedChannelId = "2", supportsForumDetail = true)
            .let { ChannelReducerV2.reduce(it, ChannelEventV2.OpenChannelDetail("2")).state }

        val stale = ChannelReducerV2.reduce(
            opened,
            ChannelEventV2.ChannelDetailLoaded("1", testForumDetailLite()),
        )
        assertEquals(ChannelDetailPhaseV2.Loading, stale.state.detailPhase)
        assertNull(stale.state.detail)

        val loaded = ChannelReducerV2.reduce(
            opened,
            ChannelEventV2.ChannelDetailLoaded("2", testForumDetailLite()),
        )
        assertEquals(ChannelDetailPhaseV2.Ready, loaded.state.detailPhase)
        assertEquals("技术吧", loaded.state.detail?.title)
        assertTrue(loaded.state.hasDetailRows)
        assertTrue(loaded.effects.isEmpty())
    }

    @Test
    fun aNullDetailPayloadIsHonestInsteadOfInvented() {
        val opened = loadedState(selectedChannelId = "2", supportsForumDetail = true)
            .let { ChannelReducerV2.reduce(it, ChannelEventV2.OpenChannelDetail("2")).state }

        val loaded = ChannelReducerV2.reduce(
            opened,
            ChannelEventV2.ChannelDetailLoaded("2", null),
        )

        assertEquals(ChannelDetailPhaseV2.Ready, loaded.state.detailPhase)
        assertNull(loaded.state.detail)
        assertFalse(loaded.state.hasDetailRows)
    }

    @Test
    fun channelDetailFailureShowsAnErrorAndRetryRefetches() {
        val opened = loadedState(selectedChannelId = "2", supportsForumDetail = true)
            .let { ChannelReducerV2.reduce(it, ChannelEventV2.OpenChannelDetail("2")).state }

        val failed = ChannelReducerV2.reduce(
            opened,
            ChannelEventV2.ChannelDetailFailed("2", "详情读取失败"),
        )
        assertEquals(ChannelDetailPhaseV2.Error, failed.state.detailPhase)
        assertEquals("详情读取失败", failed.state.detailError)
        assertNull(failed.state.detail)

        val retried = ChannelReducerV2.reduce(failed.state, ChannelEventV2.RetryChannelDetail)
        assertEquals(ChannelDetailPhaseV2.Loading, retried.state.detailPhase)
        assertNull(retried.state.detailError)
        assertEquals(
            listOf(ChannelEffectV2.LoadChannelDetail("nmb", "2")),
            retried.effects,
        )
    }

    @Test
    fun closingTheDetailSheetClearsEverything() {
        val ready = loadedState(selectedChannelId = "2", supportsForumDetail = true)
            .let { ChannelReducerV2.reduce(it, ChannelEventV2.OpenChannelDetail("2")).state }
            .let {
                ChannelReducerV2.reduce(
                    it,
                    ChannelEventV2.ChannelDetailLoaded("2", testForumDetailLite()),
                ).state
            }

        val closed = ChannelReducerV2.reduce(ready, ChannelEventV2.CloseChannelDetail)

        assertFalse(closed.state.isDetailOpen)
        assertNull(closed.state.detail)
        assertNull(closed.state.detailError)
        assertEquals(ChannelDetailPhaseV2.Idle, closed.state.detailPhase)
        assertTrue(closed.effects.isEmpty())
    }

    @Test
    fun openingAHotThreadFromTheDetailEmitsTheThreadEffect() {
        val ready = loadedState(selectedChannelId = "2", supportsForumDetail = true)
            .let { ChannelReducerV2.reduce(it, ChannelEventV2.OpenChannelDetail("2")).state }
            .let {
                ChannelReducerV2.reduce(
                    it,
                    ChannelEventV2.ChannelDetailLoaded("2", testForumDetailLite()),
                ).state
            }

        val opened = ChannelReducerV2.reduce(
            ready,
            ChannelEventV2.OpenChannelDetailThread("hot1"),
        )

        assertEquals(
            listOf(ChannelEffectV2.OpenThread(ready.detail!!.threads.first())),
            opened.effects,
        )
        assertTrue(
            ChannelReducerV2.reduce(ready, ChannelEventV2.OpenChannelDetailThread("missing"))
                .effects.isEmpty(),
        )
    }

    @Test
    fun selectingAnotherChannelClosesTheOpenDetailSheet() {
        val ready = loadedState(selectedChannelId = "2", supportsForumDetail = true)
            .let { ChannelReducerV2.reduce(it, ChannelEventV2.OpenChannelDetail("2")).state }
            .let {
                ChannelReducerV2.reduce(
                    it,
                    ChannelEventV2.ChannelDetailLoaded("2", testForumDetailLite()),
                ).state
            }

        val switched = ChannelReducerV2.reduce(ready, ChannelEventV2.SelectChannel("1"))

        assertNull(switched.state.detailChannelId)
        assertNull(switched.state.detail)
        assertEquals(ChannelDetailPhaseV2.Idle, switched.state.detailPhase)
    }

    @Test
    fun switchingSourceResetsTheDetailSheet() {
        val ready = loadedState(selectedChannelId = "2", supportsForumDetail = true)
            .let { ChannelReducerV2.reduce(it, ChannelEventV2.OpenChannelDetail("2")).state }

        val switched = ChannelReducerV2.reduce(ready, ChannelEventV2.SelectSource("tieba"))

        assertNull(switched.state.detailChannelId)
        assertNull(switched.state.detail)
        assertEquals(ChannelDetailPhaseV2.Idle, switched.state.detailPhase)
    }

    private fun testForumDetailLite(): ChannelDetailV2 = ChannelDetailV2(
        channelId = "2",
        forumName = "tech",
        displayName = "技术吧",
        intro = "板块简介",
        memberCount = 10,
        threads = listOf(topic("hot1", title = "热门主题")),
    )

    private fun channel(
        id: String,
        name: String,
        group: String,
        tag: String? = null,
        parentId: String? = null,
        children: List<ChannelItemV2> = emptyList(),
    ): ChannelItemV2 = ChannelItemV2(
        id = id,
        name = name,
        groupId = group,
        groupName = group,
        topicCount = 12,
        parentId = parentId,
        tag = tag,
        children = children,
    )

    private fun topic(id: String, title: String = "主题 $id"): ChannelTopicV2 = ChannelTopicV2(
        topicId = id,
        feed = FeedItemV2(
            id = "nmb:$id",
            sourceId = "nmb",
            sourceName = "A岛",
            channelName = "技术版",
            title = title,
            excerpt = "摘要",
            authorName = "作者",
            replyCount = 3,
            timeLabel = "1 小时前",
        ),
    )

    // --- 吧内搜索 (`search.inChannel`) ------------------------------------------------

    @Test
    fun submittingAnInForumQueryLoadsOnlyWithinTheOpenChannel() {
        val state = loadedState(
            source = testChannelSource.copy(supportsInChannelSearch = true),
            selectedChannelId = "1",
        )

        val typed = ChannelReducerV2.reduce(state, ChannelEventV2.SearchQueryChanged(" kotlin ")).state
        val reduction = ChannelReducerV2.reduce(typed, ChannelEventV2.SubmitSearch)

        assertEquals("kotlin", reduction.state.searchSubmitted)
        assertEquals(ChannelSearchPhaseV2.Loading, reduction.state.searchPhase)
        assertTrue(reduction.state.isSearching)
        val effect = reduction.effects.filterIsInstance<ChannelEffectV2.SearchChannel>().single()
        assertEquals("1", effect.channelId)
        assertEquals("综合版", effect.channelName)
        assertEquals("kotlin", effect.query)
        assertNull(effect.token)
        assertFalse(effect.append)
    }

    @Test
    fun aSourceWithoutInForumSearchIgnoresTheSubmit() {
        val state = loadedState(selectedChannelId = "1")

        val reduction = ChannelReducerV2.reduce(
            state.copy(searchQuery = "kotlin"),
            ChannelEventV2.SubmitSearch,
        )

        assertTrue(reduction.effects.isEmpty())
        assertFalse(reduction.state.isSearching)
    }

    @Test
    fun blankQueryNeverStartsAnInForumRead() {
        val state = loadedState(
            source = testChannelSource.copy(supportsInChannelSearch = true),
            selectedChannelId = "1",
        )

        val reduction = ChannelReducerV2.reduce(
            state.copy(searchQuery = "   "),
            ChannelEventV2.SubmitSearch,
        )

        assertTrue(reduction.effects.isEmpty())
        assertFalse(reduction.state.isSearching)
    }

    @Test
    fun searchResultsReplaceTheChannelRowsAndClearingRestoresThem() {
        val state = loadedState(
            source = testChannelSource.copy(supportsInChannelSearch = true),
            selectedChannelId = "1",
        )
        val searching = ChannelReducerV2.reduce(
            ChannelReducerV2.reduce(state, ChannelEventV2.SearchQueryChanged("kotlin")).state,
            ChannelEventV2.SubmitSearch,
        ).state

        val withHits = ChannelReducerV2.reduce(
            searching,
            ChannelEventV2.SearchLoaded(
                sourceId = "nmb",
                channelId = "1",
                token = null,
                append = false,
                page = ChannelTopicPageV2(
                    items = listOf(topic("s1"), topic("s2")),
                    nextToken = PageToken("2"),
                ),
            ),
        ).state

        assertEquals(ChannelSearchPhaseV2.Ready, withHits.searchPhase)
        assertEquals(listOf("nmb:s1", "nmb:s2"), withHits.searchResults.map { it.id })
        // The channel's own pager is untouched: clearing search must restore it intact.
        assertEquals(state.topics, withHits.topics)
        assertEquals(listOf("nmb:s1", "nmb:s2"), withHits.paneTopics.map { it.id })

        val cleared = ChannelReducerV2.reduce(withHits, ChannelEventV2.ClearSearch).state
        assertFalse(cleared.isSearching)
        assertTrue(cleared.searchResults.isEmpty())
        assertEquals(state.topics, cleared.paneTopics)
    }

    @Test
    fun inForumSearchPagesWithItsOwnCursorAndKeepsEarlierHits() {
        val searching = ChannelReducerV2.reduce(
            ChannelReducerV2.reduce(
                loadedState(
                    source = testChannelSource.copy(supportsInChannelSearch = true),
                    selectedChannelId = "1",
                ),
                ChannelEventV2.SearchQueryChanged("kotlin"),
            ).state,
            ChannelEventV2.SubmitSearch,
        ).state
        val first = ChannelReducerV2.reduce(
            searching,
            ChannelEventV2.SearchLoaded(
                sourceId = "nmb",
                channelId = "1",
                token = null,
                append = false,
                page = ChannelTopicPageV2(items = listOf(topic("s1")), nextToken = PageToken("2")),
            ),
        ).state

        val more = ChannelReducerV2.reduce(first, ChannelEventV2.LoadMoreSearch)
        assertEquals(
            listOf("kotlin" to PageToken("2")),
            more.effects.filterIsInstance<ChannelEffectV2.SearchChannel>().map { it.query to it.token },
        )

        val appended = ChannelReducerV2.reduce(
            more.state,
            ChannelEventV2.SearchLoaded(
                sourceId = "nmb",
                channelId = "1",
                token = PageToken("2"),
                append = true,
                page = ChannelTopicPageV2(items = listOf(topic("s1"), topic("s2"))),
            ),
        ).state
        assertEquals(listOf("nmb:s1", "nmb:s2"), appended.searchResults.map { it.id })
        assertFalse(appended.searchHasMore)
    }

    @Test
    fun anInForumSearchFailureNeverBlanksTheChannelTopics() {
        val state = loadedState(
            source = testChannelSource.copy(supportsInChannelSearch = true),
            selectedChannelId = "1",
        )
        val searching = ChannelReducerV2.reduce(
            ChannelReducerV2.reduce(state, ChannelEventV2.SearchQueryChanged("kotlin")).state,
            ChannelEventV2.SubmitSearch,
        ).state

        val failed = ChannelReducerV2.reduce(
            searching,
            ChannelEventV2.SearchFailed(
                sourceId = "nmb",
                channelId = "1",
                append = false,
                message = "网络超时",
            ),
        ).state

        assertEquals("网络超时", failed.searchError)
        assertEquals(state.topics, failed.topics)
        assertTrue(failed.searchResults.isEmpty())
    }
}

/** Follow/unfollow transitions live in [ChannelFollowReducerV2]; these lock the page contract. */
class ChannelFollowReducerV2Test {

    private fun state(
        followed: Boolean? = null,
        pending: String? = null,
        confirm: String? = null,
        supports: Boolean = true,
    ): ChannelStateV2 {
        val channel = ChannelItemV2(
            id = "2",
            name = "技术版",
            groupId = "技术",
            groupName = "技术",
            isFollowed = followed,
        )
        return ChannelStateV2(
            sources = listOf(
                ChannelSourceV2(
                    id = "tieba",
                    name = "贴吧",
                    accent = ThreadSourceV2.Tieba,
                    supportsChannelFollow = supports,
                ),
            ),
            selectedSourceId = "tieba",
            groups = listOf(ChannelGroupV2(id = "技术", name = "技术", channels = listOf(channel))),
            selectedChannelId = "2",
            catalogPhase = ChannelCatalogPhaseV2.Ready,
            followPendingChannelId = pending,
            followConfirmChannelId = confirm,
        )
    }

    @Test
    fun followStartsARealRequestAndMarksPending() {
        val reduction = ChannelFollowReducerV2.toggle(state(followed = false), "2")

        assertEquals("2", reduction.state.followPendingChannelId)
        assertEquals(
            listOf(
                ChannelEffectV2.SetChannelFollow(
                    sourceId = "tieba",
                    channelId = "2",
                    channelName = "技术版",
                    follow = true,
                ),
            ),
            reduction.effects,
        )
    }

    @Test
    fun unfollowRequiresConfirmationThenRequestsTheReverse() {
        val confirm = ChannelFollowReducerV2.toggle(state(followed = true), "2")

        assertEquals("2", confirm.state.followConfirmChannelId)
        assertTrue(confirm.effects.isEmpty())

        val reduction = ChannelFollowReducerV2.confirm(confirm.state)

        assertEquals("2", reduction.state.followPendingChannelId)
        assertEquals(null, reduction.state.followConfirmChannelId)
        assertEquals(
            listOf(
                ChannelEffectV2.SetChannelFollow(
                    sourceId = "tieba",
                    channelId = "2",
                    channelName = "技术版",
                    follow = false,
                ),
            ),
            reduction.effects,
        )
        assertEquals(
            confirm.state.copy(followConfirmChannelId = null),
            ChannelFollowReducerV2.cancel(confirm.state).state,
        )
    }

    @Test
    fun successUpdatesTheCatalogRowAndTheOpenDetail() {
        val base = state(followed = false, pending = "2").copy(
            detailChannelId = "2",
            detail = ChannelDetailV2(
                channelId = "2",
                forumName = "tech",
                displayName = "技术吧",
                isFollowed = false,
            ),
            detailPhase = ChannelDetailPhaseV2.Ready,
        )

        val reduction = ChannelFollowReducerV2.succeeded(
            base,
            ChannelEventV2.ChannelFollowSucceeded(channelId = "2", followed = true),
        )

        assertEquals(null, reduction.state.followPendingChannelId)
        assertEquals(true, reduction.state.channel("2")?.isFollowed)
        assertEquals(true, reduction.state.detail?.isFollowed)
        assertEquals("已关注该板块", reduction.state.bannerMessage)
    }

    @Test
    fun failureClearsPendingAndKeepsThePreviousState() {
        val base = state(followed = false, pending = "2")

        val reduction = ChannelFollowReducerV2.failed(
            base,
            ChannelEventV2.ChannelFollowFailed(channelId = "2", message = "关注接口超时"),
        )

        assertEquals(null, reduction.state.followPendingChannelId)
        assertEquals(false, reduction.state.channel("2")?.isFollowed)
        assertEquals("关注接口超时", reduction.state.followError)
        assertEquals("关注接口超时", reduction.state.bannerMessage)
    }

    @Test
    fun sourcesWithoutTheConnectorCannotToggle() {
        val unsupported = state(followed = false, supports = false)

        val reduction = ChannelFollowReducerV2.toggle(unsupported, "2")

        assertEquals(unsupported, reduction.state)
        assertTrue(reduction.effects.isEmpty())
    }
}
