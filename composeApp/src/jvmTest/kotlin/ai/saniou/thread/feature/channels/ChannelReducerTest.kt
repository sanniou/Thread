package ai.saniou.thread.feature.channels

import ai.saniou.coreui.components.primitives.ThreadEmptyReason
import ai.saniou.coreui.components.theme.ThreadSource
import ai.saniou.thread.domain.paging.PageToken
import ai.saniou.thread.feature.feed.FeedItem
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ChannelReducerTest {

    private val nmb = ChannelSource(
        id = "nmb",
        name = "A岛",
        accent = ThreadSource.Nmbxd,
    )
    private val tieba = ChannelSource(
        id = "tieba",
        name = "贴吧",
        accent = ThreadSource.Tieba,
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
        topics: List<ChannelTopic> = emptyList(),
        nextToken: PageToken? = null,
        hasMore: Boolean = false,
        filter: String = "",
        supportsForumDetail: Boolean = false,
        source: ChannelSource = nmb,
    ): ChannelState {
        val groups = catalog.toChannelGroups()
        val selectedSource = if (supportsForumDetail) {
            source.copy(supportsForumDetail = true)
        } else {
            source
        }
        return ChannelState(
            sources = listOf(selectedSource, tieba),
            selectedSourceId = "nmb",
            groups = groups,
            expandedGroupIds = groups.mapTo(HashSet()) { it.id },
            selectedChannelId = selectedChannelId,
            filter = filter,
            catalogPhase = ChannelCatalogPhase.Ready,
            topics = topics,
            topicsPhase = if (topics.isEmpty()) {
                ChannelTopicsPhase.Idle
            } else {
                ChannelTopicsPhase.Ready
            },
            nextToken = nextToken,
            hasMore = hasMore,
        )
    }

    @Test
    fun sourcesLoadedUsesPreferredSourceAndStartsObserving() {
        val reduction = ChannelReducer.reduce(
            ChannelState(),
            ChannelEvent.SourcesLoaded(listOf(nmb, tieba), preferredSourceId = "tieba"),
        )

        assertEquals("tieba", reduction.state.selectedSourceId)
        assertEquals(ChannelCatalogPhase.Loading, reduction.state.catalogPhase)
        assertEquals(
            listOf(ChannelEffect.ObserveChannels("tieba")),
            reduction.effects,
        )
    }

    @Test
    fun sourcesLoadedFallsBackToFirstWhenPreferredIsUnknown() {
        val reduction = ChannelReducer.reduce(
            ChannelState(),
            ChannelEvent.SourcesLoaded(listOf(nmb, tieba), preferredSourceId = "gone"),
        )

        assertEquals("nmb", reduction.state.selectedSourceId)
        assertEquals(listOf(ChannelEffect.ObserveChannels("nmb")), reduction.effects)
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

        val reduction = ChannelReducer.reduce(state, ChannelEvent.SelectSource("tieba"))

        assertEquals("tieba", reduction.state.selectedSourceId)
        assertTrue(reduction.state.groups.isEmpty())
        assertTrue(reduction.state.topics.isEmpty())
        assertNull(reduction.state.selectedChannelId)
        assertEquals("", reduction.state.filter)
        assertEquals(ChannelCatalogPhase.Loading, reduction.state.catalogPhase)
        assertEquals(ChannelTopicsPhase.Idle, reduction.state.topicsPhase)
        assertFalse(reduction.state.mobileShowsTopics)
        assertNull(reduction.state.bannerMessage)
        assertEquals(listOf(ChannelEffect.ObserveChannels("tieba")), reduction.effects)
    }

    @Test
    fun selectingUnknownOrCurrentSourceIsANoOp() {
        val state = loadedState()

        assertEquals(state, ChannelReducer.reduce(state, ChannelEvent.SelectSource("gone")).state)
        assertEquals(
            state,
            ChannelReducer.reduce(state, ChannelEvent.SelectSource("nmb")).state,
        )
        assertTrue(ChannelReducer.reduce(state, ChannelEvent.SelectSource("nmb")).effects.isEmpty())
    }

    @Test
    fun channelsObservedBuildsGroupsAndExpandsFirstLoad() {
        val state = ChannelState(
            sources = listOf(nmb, tieba),
            selectedSourceId = "nmb",
            catalogPhase = ChannelCatalogPhase.Loading,
        )

        val reduction = ChannelReducer.reduce(
            state,
            ChannelEvent.ChannelsObserved("nmb", catalog),
        )

        assertEquals(listOf("综合", "技术", "时间线"), reduction.state.groups.map { it.id })
        assertEquals(
            reduction.state.groups.mapTo(HashSet()) { it.id },
            reduction.state.expandedGroupIds,
        )
        assertEquals(ChannelCatalogPhase.Ready, reduction.state.catalogPhase)
        assertEquals(2, reduction.state.groups[1].channelCount)
        assertTrue(reduction.effects.isEmpty())
    }

    @Test
    fun aRouteChannelSelectedBeforeTheCatalogLoadsItOnceTheCatalogArrives() {
        val cold = ChannelState(
            sources = listOf(nmb, tieba),
            selectedSourceId = "nmb",
            catalogPhase = ChannelCatalogPhase.Loading,
        )

        val pending = ChannelReducer.reduce(
            cold,
            ChannelEvent.SelectChannelById("2"),
        )

        assertEquals("2", pending.state.pendingChannelId)
        assertNull(pending.state.selectedChannelId)
        assertTrue(pending.effects.isEmpty())

        val arrived = ChannelReducer.reduce(
            pending.state,
            ChannelEvent.ChannelsObserved("nmb", catalog),
        )

        assertEquals("2", arrived.state.selectedChannelId)
        assertNull(arrived.state.pendingChannelId)
        assertEquals(ChannelTopicsPhase.Loading, arrived.state.topicsPhase)
        assertEquals(
            listOf(ChannelEffect.LoadTopics("nmb", "2", token = null, append = false)),
            arrived.effects,
        )
    }

    @Test
    fun aConsumedRouteChannelDoesNotHijackTheNextCatalogRefresh() {
        val arrived = ChannelReducer.reduce(
            ChannelReducer.reduce(
                ChannelState(
                    sources = listOf(nmb, tieba),
                    selectedSourceId = "nmb",
                    catalogPhase = ChannelCatalogPhase.Loading,
                ),
                ChannelEvent.SelectChannelById("2"),
            ).state,
            ChannelEvent.ChannelsObserved("nmb", catalog),
        )
        val browsed = ChannelReducer.reduce(arrived.state, ChannelEvent.SelectChannel("1")).state

        val refreshed = ChannelReducer.reduce(
            browsed,
            ChannelEvent.ChannelsObserved("nmb", catalog),
        )

        assertEquals("1", refreshed.state.selectedChannelId)
        assertTrue(refreshed.effects.isEmpty())
    }

    @Test
    fun aRouteChannelThatNeverAppearsStaysPendingWithoutASelection() {
        val pending = ChannelReducer.reduce(
            ChannelState(
                sources = listOf(nmb, tieba),
                selectedSourceId = "nmb",
                catalogPhase = ChannelCatalogPhase.Loading,
            ),
            ChannelEvent.SelectChannelById("missing"),
        )

        val arrived = ChannelReducer.reduce(
            pending.state,
            ChannelEvent.ChannelsObserved("nmb", catalog),
        )

        assertEquals("missing", arrived.state.pendingChannelId)
        assertNull(arrived.state.selectedChannelId)
        assertTrue(arrived.effects.isEmpty())
    }

    @Test
    fun aRouteChannelAlreadyInTheCatalogIsSelectedImmediately() {
        val reduction = ChannelReducer.reduce(
            loadedState(),
            ChannelEvent.SelectChannelById("1"),
        )

        assertEquals("1", reduction.state.selectedChannelId)
        assertNull(reduction.state.pendingChannelId)
        assertEquals(
            listOf(ChannelEffect.LoadTopics("nmb", "1", token = null, append = false)),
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

        val reduction = ChannelReducer.reduce(
            loaded,
            ChannelEvent.ChannelsObserved("nmb", observed),
        )

        assertEquals(setOf("综合", "新分组"), reduction.state.expandedGroupIds)
    }

    @Test
    fun togglingGroupAndChannelChildrenIsStateOnly() {
        val collapsed = ChannelReducer.reduce(
            loadedState(),
            ChannelEvent.ToggleGroup("技术"),
        )
        assertFalse("技术" in collapsed.state.expandedGroupIds)
        assertTrue(collapsed.effects.isEmpty())

        val expandedAgain = ChannelReducer.reduce(
            collapsed.state,
            ChannelEvent.ToggleGroup("技术"),
        )
        assertTrue("技术" in expandedAgain.state.expandedGroupIds)

        val children = ChannelReducer.reduce(
            expandedAgain.state,
            ChannelEvent.ToggleChannelChildren("2"),
        )
        assertTrue("2" in children.state.expandedChannelIds)
        assertTrue(children.effects.isEmpty())

        val leaf = ChannelReducer.reduce(
            children.state,
            ChannelEvent.ToggleChannelChildren("1"),
        )
        assertEquals(children.state, leaf.state)
    }

    @Test
    fun selectingChannelLoadsItsFirstTopicPage() {
        val reduction = ChannelReducer.reduce(
            loadedState(),
            ChannelEvent.SelectChannel("2"),
        )

        assertEquals("2", reduction.state.selectedChannelId)
        assertTrue(reduction.state.mobileShowsTopics)
        assertEquals(ChannelTopicsPhase.Loading, reduction.state.topicsPhase)
        assertEquals(
            listOf(ChannelEffect.LoadTopics("nmb", "2", token = null, append = false)),
            reduction.effects,
        )
    }

    @Test
    fun reselectingLoadedChannelOnlyReopensItOnPhone() {
        val state = loadedState(selectedChannelId = "2", topics = listOf(topic("t1")))
            .copy(mobileShowsTopics = false)

        val reduction = ChannelReducer.reduce(state, ChannelEvent.SelectChannel("2"))

        assertEquals("2", reduction.state.selectedChannelId)
        assertTrue(reduction.state.mobileShowsTopics)
        assertEquals(listOf("t1"), reduction.state.topics.map { it.topicId })
        assertTrue(reduction.effects.isEmpty())

        val hidden = ChannelReducer.reduce(
            reduction.state,
            ChannelEvent.ShowChannelList,
        )
        assertFalse(hidden.state.mobileShowsTopics)
        assertEquals(listOf("t1"), hidden.state.topics.map { it.topicId })
    }

    @Test
    fun firstPageReplacesRowsAndAppendDedupesAgainstKnownTopics() {
        val selected = loadedState(selectedChannelId = "2").copy(
            topicsPhase = ChannelTopicsPhase.Loading,
        )

        val first = ChannelReducer.reduce(
            selected,
            ChannelEvent.TopicsLoaded(
                sourceId = "nmb",
                channelId = "2",
                token = null,
                append = false,
                page = ChannelTopicPage(listOf(topic("t1"), topic("t2")), nextToken = PageToken("2")),
            ),
        )
        assertEquals(listOf("t1", "t2"), first.state.topics.map { it.topicId })
        assertEquals("2", first.state.nextToken?.value)
        assertTrue(first.state.hasMore)
        assertEquals(ChannelTopicsPhase.Ready, first.state.topicsPhase)

        val loadingMore = ChannelReducer.reduce(first.state, ChannelEvent.LoadMore)
        assertEquals(ChannelTopicsPhase.LoadingMore, loadingMore.state.topicsPhase)
        assertEquals(
            listOf(ChannelEffect.LoadTopics("nmb", "2", token = PageToken("2"), append = true)),
            loadingMore.effects,
        )

        val appended = ChannelReducer.reduce(
            loadingMore.state,
            ChannelEvent.TopicsLoaded(
                sourceId = "nmb",
                channelId = "2",
                token = PageToken("2"),
                append = true,
                page = ChannelTopicPage(listOf(topic("t2"), topic("t3"))),
            ),
        )
        assertEquals(listOf("t1", "t2", "t3"), appended.state.topics.map { it.topicId })
        assertNull(appended.state.nextToken)
        assertFalse(appended.state.hasMore)
        assertEquals(ChannelTopicsPhase.Ready, appended.state.topicsPhase)
    }

    @Test
    fun loadMoreWithoutCursorOrRowsIsIgnored() {
        val withoutCursor = loadedState(
            selectedChannelId = "2",
            topics = listOf(topic("t1")),
            nextToken = null,
            hasMore = false,
        )
        assertTrue(ChannelReducer.reduce(withoutCursor, ChannelEvent.LoadMore).effects.isEmpty())

        val withoutRows = loadedState(selectedChannelId = "2", nextToken = PageToken("2"), hasMore = true)
        assertTrue(ChannelReducer.reduce(withoutRows, ChannelEvent.LoadMore).effects.isEmpty())
    }

    @Test
    fun staleAppendTokenRestartsAtTheFirstPage() {
        val state = loadedState(
            selectedChannelId = "2",
            topics = listOf(topic("t1")),
            nextToken = PageToken("stale"),
            hasMore = true,
        ).copy(topicsPhase = ChannelTopicsPhase.LoadingMore)

        val reduction = ChannelReducer.reduce(
            state,
            ChannelEvent.TopicsFailed(
                sourceId = "nmb",
                channelId = "2",
                append = true,
                message = "stale token",
                staleToken = true,
            ),
        )

        assertTrue(reduction.state.topics.isEmpty())
        assertNull(reduction.state.nextToken)
        assertEquals(ChannelTopicsPhase.Loading, reduction.state.topicsPhase)
        assertEquals(
            listOf(ChannelEffect.LoadTopics("nmb", "2", token = null, append = false)),
            reduction.effects,
        )
    }

    @Test
    fun exactlyFullLastPageDoesNotFabricateMore() {
        val state = loadedState(selectedChannelId = "2").copy(
            topicsPhase = ChannelTopicsPhase.Loading,
        )
        val page = ChannelTopicPage(
            items = listOf(topic("t1"), topic("t2")),
            nextToken = null,
            hasMore = false,
        )

        val loaded = ChannelReducer.reduce(
            state,
            ChannelEvent.TopicsLoaded("nmb", "2", token = null, append = false, page = page),
        )

        assertEquals(2, loaded.state.topics.size)
        assertFalse(loaded.state.hasMore)
        assertNull(loaded.state.nextToken)
    }

    @Test
    fun refreshFailureKeepsRowsAndRaisesBanner() {
        val state = loadedState(selectedChannelId = "2", topics = listOf(topic("t1")))
            .copy(topicsPhase = ChannelTopicsPhase.Refreshing)

        val reduction = ChannelReducer.reduce(
            state,
            ChannelEvent.TopicsFailed("nmb", "2", append = false, message = "网络错误"),
        )

        assertEquals(listOf("t1"), reduction.state.topics.map { it.topicId })
        assertEquals(ChannelTopicsPhase.Ready, reduction.state.topicsPhase)
        assertNull(reduction.state.topicsError)
        assertEquals("网络错误", reduction.state.bannerMessage)
    }

    @Test
    fun initialTopicFailureShowsTheErrorPane() {
        val state = loadedState(selectedChannelId = "2").copy(
            topicsPhase = ChannelTopicsPhase.Loading,
        )

        val reduction = ChannelReducer.reduce(
            state,
            ChannelEvent.TopicsFailed("nmb", "2", append = false, message = "加载失败"),
        )

        assertEquals("加载失败", reduction.state.topicsError)
        assertNull(reduction.state.bannerMessage)
        assertEquals(ChannelTopicsPhase.Ready, reduction.state.topicsPhase)
        assertEquals(ThreadEmptyReason.Error, reduction.state.topicsEmptyReason())
    }

    @Test
    fun appendFailureKeepsRowsAndShowsFooterError() {
        val state = loadedState(
            selectedChannelId = "2",
            topics = listOf(topic("t1")),
            nextToken = PageToken("2"),
            hasMore = true,
        ).copy(topicsPhase = ChannelTopicsPhase.LoadingMore)

        val reduction = ChannelReducer.reduce(
            state,
            ChannelEvent.TopicsFailed("nmb", "2", append = true, message = "下一页失败"),
        )

        assertEquals(listOf("t1"), reduction.state.topics.map { it.topicId })
        assertEquals("下一页失败", reduction.state.loadMoreError)
        assertEquals(ChannelTopicsPhase.Ready, reduction.state.topicsPhase)
    }

    @Test
    fun staleTopicPagesForAnotherChannelOrSourceAreDropped() {
        val state = loadedState(selectedChannelId = "2").copy(
            topicsPhase = ChannelTopicsPhase.Loading,
        )
        val page = ChannelTopicPage(listOf(topic("t1")))

        assertEquals(
            state,
            ChannelReducer.reduce(
                state,
                ChannelEvent.TopicsLoaded("nmb", "1", null, append = false, page = page),
            ).state,
        )
        assertEquals(
            state,
            ChannelReducer.reduce(
                state,
                ChannelEvent.TopicsLoaded("tieba", "2", null, append = false, page = page),
            ).state,
        )
    }

    @Test
    fun filterNarrowsGroupsByTitleAndKeepsMatchingChildren() {
        val state = loadedState()

        val filtered = ChannelReducer.reduce(
            state,
            ChannelEvent.FilterChanged("Kotlin"),
        )
        assertEquals(1, filtered.state.visibleGroups.size)
        val technical = filtered.state.visibleGroups.single()
        assertEquals("技术", technical.id)
        assertEquals(listOf("2"), technical.channels.map { it.id })
        assertEquals(listOf("2-1"), technical.channels.single().children.map { it.id })

        val byGroup = ChannelReducer.reduce(
            filtered.state,
            ChannelEvent.FilterChanged("综合"),
        )
        assertEquals(listOf("综合"), byGroup.state.visibleGroups.map { it.id })
        assertEquals(listOf("1"), byGroup.state.visibleGroups.single().channels.map { it.id })
    }

    @Test
    fun filterWithNoMatchesReportsFilteredEmpty() {
        val state = loadedState()

        val reduction = ChannelReducer.reduce(
            state,
            ChannelEvent.FilterChanged("不存在的板块"),
        )

        assertTrue(reduction.state.visibleGroups.isEmpty())
        assertEquals(
            ThreadEmptyReason.FilteredEmpty,
            reduction.state.catalogEmptyReason(),
        )
    }

    @Test
    fun emptyCatalogAutoRefreshesExactlyOnce() {
        val state = ChannelState(
            sources = listOf(nmb),
            selectedSourceId = "nmb",
            catalogPhase = ChannelCatalogPhase.Loading,
        )

        val first = ChannelReducer.reduce(
            state,
            ChannelEvent.ChannelsObserved("nmb", emptyList()),
        )
        assertEquals(
            listOf(ChannelEffect.RefreshChannels("nmb")),
            first.effects,
        )
        assertTrue(first.state.autoRefreshTried)
        assertEquals(ChannelCatalogPhase.Ready, first.state.catalogPhase)
        assertEquals(ThreadEmptyReason.NoContent, first.state.catalogEmptyReason())

        val second = ChannelReducer.reduce(
            first.state,
            ChannelEvent.ChannelsObserved("nmb", emptyList()),
        )
        assertTrue(second.effects.isEmpty())
    }

    @Test
    fun catalogRefreshFailureKeepsCachedGroups() {
        val state = loadedState()

        val reduction = ChannelReducer.reduce(
            state,
            ChannelEvent.ChannelsRefreshFailed("nmb", "刷新失败"),
        )

        assertEquals(3, reduction.state.groups.size)
        assertEquals(ChannelCatalogPhase.Ready, reduction.state.catalogPhase)
        assertEquals("刷新失败", reduction.state.bannerMessage)
        assertNull(reduction.state.catalogError)
    }

    @Test
    fun openingATopicEmitsOnlyTheOpenEffect() {
        val state = loadedState(
            selectedChannelId = "2",
            topics = listOf(topic("t1"), topic("t2")),
        )

        val reduction = ChannelReducer.reduce(state, ChannelEvent.OpenTopic("t2"))

        assertEquals(listOf("t1", "t2"), reduction.state.topics.map { it.topicId })
        assertEquals(
            listOf(ChannelEffect.OpenThread(reduction.state.topics.last())),
            reduction.effects,
        )
    }

    @Test
    fun openingChannelDetailRequiresARealConnectorAndKnownChannel() {
        val withoutConnector = loadedState(selectedChannelId = "2")
        val blocked = ChannelReducer.reduce(
            withoutConnector,
            ChannelEvent.OpenChannelDetail("2"),
        )
        assertEquals(withoutConnector, blocked.state)
        assertTrue(blocked.effects.isEmpty())

        val withConnector = loadedState(selectedChannelId = "2", supportsForumDetail = true)
        val unknown = ChannelReducer.reduce(
            withConnector,
            ChannelEvent.OpenChannelDetail("missing"),
        )
        assertEquals(withConnector, unknown.state)
        assertTrue(unknown.effects.isEmpty())
    }

    @Test
    fun openingChannelDetailStartsLoadingAndRequestsThePayload() {
        val state = loadedState(selectedChannelId = "2", supportsForumDetail = true)

        val reduction = ChannelReducer.reduce(
            state,
            ChannelEvent.OpenChannelDetail("2"),
        )

        assertEquals("2", reduction.state.detailChannelId)
        assertEquals(ChannelDetailPhase.Loading, reduction.state.detailPhase)
        assertTrue(reduction.state.isDetailOpen)
        assertNull(reduction.state.detail)
        assertEquals(
            listOf(ChannelEffect.LoadChannelDetail("nmb", "2")),
            reduction.effects,
        )
    }

    @Test
    fun reopeningAReadyDetailSheetDoesNotRefetch() {
        val opened = loadedState(selectedChannelId = "2", supportsForumDetail = true)
            .let { ChannelReducer.reduce(it, ChannelEvent.OpenChannelDetail("2")).state }
        val ready = ChannelReducer.reduce(
            opened,
            ChannelEvent.ChannelDetailLoaded("2", testForumDetailLite()),
        ).state

        val again = ChannelReducer.reduce(ready, ChannelEvent.OpenChannelDetail("2"))

        assertEquals(ready, again.state)
        assertTrue(again.effects.isEmpty())
    }

    @Test
    fun channelDetailLoadedKeepsOnlyTheOpenChannelsPayload() {
        val opened = loadedState(selectedChannelId = "2", supportsForumDetail = true)
            .let { ChannelReducer.reduce(it, ChannelEvent.OpenChannelDetail("2")).state }

        val stale = ChannelReducer.reduce(
            opened,
            ChannelEvent.ChannelDetailLoaded("1", testForumDetailLite()),
        )
        assertEquals(ChannelDetailPhase.Loading, stale.state.detailPhase)
        assertNull(stale.state.detail)

        val loaded = ChannelReducer.reduce(
            opened,
            ChannelEvent.ChannelDetailLoaded("2", testForumDetailLite()),
        )
        assertEquals(ChannelDetailPhase.Ready, loaded.state.detailPhase)
        assertEquals("技术吧", loaded.state.detail?.title)
        assertTrue(loaded.state.hasDetailRows)
        assertTrue(loaded.effects.isEmpty())
    }

    @Test
    fun aNullDetailPayloadIsHonestInsteadOfInvented() {
        val opened = loadedState(selectedChannelId = "2", supportsForumDetail = true)
            .let { ChannelReducer.reduce(it, ChannelEvent.OpenChannelDetail("2")).state }

        val loaded = ChannelReducer.reduce(
            opened,
            ChannelEvent.ChannelDetailLoaded("2", null),
        )

        assertEquals(ChannelDetailPhase.Ready, loaded.state.detailPhase)
        assertNull(loaded.state.detail)
        assertFalse(loaded.state.hasDetailRows)
    }

    @Test
    fun channelDetailFailureShowsAnErrorAndRetryRefetches() {
        val opened = loadedState(selectedChannelId = "2", supportsForumDetail = true)
            .let { ChannelReducer.reduce(it, ChannelEvent.OpenChannelDetail("2")).state }

        val failed = ChannelReducer.reduce(
            opened,
            ChannelEvent.ChannelDetailFailed("2", "详情读取失败"),
        )
        assertEquals(ChannelDetailPhase.Error, failed.state.detailPhase)
        assertEquals("详情读取失败", failed.state.detailError)
        assertNull(failed.state.detail)

        val retried = ChannelReducer.reduce(failed.state, ChannelEvent.RetryChannelDetail)
        assertEquals(ChannelDetailPhase.Loading, retried.state.detailPhase)
        assertNull(retried.state.detailError)
        assertEquals(
            listOf(ChannelEffect.LoadChannelDetail("nmb", "2")),
            retried.effects,
        )
    }

    @Test
    fun closingTheDetailSheetClearsEverything() {
        val ready = loadedState(selectedChannelId = "2", supportsForumDetail = true)
            .let { ChannelReducer.reduce(it, ChannelEvent.OpenChannelDetail("2")).state }
            .let {
                ChannelReducer.reduce(
                    it,
                    ChannelEvent.ChannelDetailLoaded("2", testForumDetailLite()),
                ).state
            }

        val closed = ChannelReducer.reduce(ready, ChannelEvent.CloseChannelDetail)

        assertFalse(closed.state.isDetailOpen)
        assertNull(closed.state.detail)
        assertNull(closed.state.detailError)
        assertEquals(ChannelDetailPhase.Idle, closed.state.detailPhase)
        assertTrue(closed.effects.isEmpty())
    }

    @Test
    fun openingAHotThreadFromTheDetailEmitsTheThreadEffect() {
        val ready = loadedState(selectedChannelId = "2", supportsForumDetail = true)
            .let { ChannelReducer.reduce(it, ChannelEvent.OpenChannelDetail("2")).state }
            .let {
                ChannelReducer.reduce(
                    it,
                    ChannelEvent.ChannelDetailLoaded("2", testForumDetailLite()),
                ).state
            }

        val opened = ChannelReducer.reduce(
            ready,
            ChannelEvent.OpenChannelDetailThread("hot1"),
        )

        assertEquals(
            listOf(ChannelEffect.OpenThread(ready.detail!!.threads.first())),
            opened.effects,
        )
        assertTrue(
            ChannelReducer.reduce(ready, ChannelEvent.OpenChannelDetailThread("missing"))
                .effects.isEmpty(),
        )
    }

    @Test
    fun selectingAnotherChannelClosesTheOpenDetailSheet() {
        val ready = loadedState(selectedChannelId = "2", supportsForumDetail = true)
            .let { ChannelReducer.reduce(it, ChannelEvent.OpenChannelDetail("2")).state }
            .let {
                ChannelReducer.reduce(
                    it,
                    ChannelEvent.ChannelDetailLoaded("2", testForumDetailLite()),
                ).state
            }

        val switched = ChannelReducer.reduce(ready, ChannelEvent.SelectChannel("1"))

        assertNull(switched.state.detailChannelId)
        assertNull(switched.state.detail)
        assertEquals(ChannelDetailPhase.Idle, switched.state.detailPhase)
    }

    @Test
    fun switchingSourceResetsTheDetailSheet() {
        val ready = loadedState(selectedChannelId = "2", supportsForumDetail = true)
            .let { ChannelReducer.reduce(it, ChannelEvent.OpenChannelDetail("2")).state }

        val switched = ChannelReducer.reduce(ready, ChannelEvent.SelectSource("tieba"))

        assertNull(switched.state.detailChannelId)
        assertNull(switched.state.detail)
        assertEquals(ChannelDetailPhase.Idle, switched.state.detailPhase)
    }

    private fun testForumDetailLite(): ChannelDetail = ChannelDetail(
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
        children: List<ChannelItem> = emptyList(),
    ): ChannelItem = ChannelItem(
        id = id,
        name = name,
        groupId = group,
        groupName = group,
        topicCount = 12,
        parentId = parentId,
        tag = tag,
        children = children,
    )

    private fun topic(id: String, title: String = "主题 $id"): ChannelTopic = ChannelTopic(
        topicId = id,
        feed = FeedItem(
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

        val typed = ChannelReducer.reduce(state, ChannelEvent.SearchQueryChanged(" kotlin ")).state
        val reduction = ChannelReducer.reduce(typed, ChannelEvent.SubmitSearch)

        assertEquals("kotlin", reduction.state.searchSubmitted)
        assertEquals(ChannelSearchPhase.Loading, reduction.state.searchPhase)
        assertTrue(reduction.state.isSearching)
        val effect = reduction.effects.filterIsInstance<ChannelEffect.SearchChannel>().single()
        assertEquals("1", effect.channelId)
        assertEquals("综合版", effect.channelName)
        assertEquals("kotlin", effect.query)
        assertNull(effect.token)
        assertFalse(effect.append)
    }

    @Test
    fun aSourceWithoutInForumSearchIgnoresTheSubmit() {
        val state = loadedState(selectedChannelId = "1")

        val reduction = ChannelReducer.reduce(
            state.copy(searchQuery = "kotlin"),
            ChannelEvent.SubmitSearch,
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

        val reduction = ChannelReducer.reduce(
            state.copy(searchQuery = "   "),
            ChannelEvent.SubmitSearch,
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
        val searching = ChannelReducer.reduce(
            ChannelReducer.reduce(state, ChannelEvent.SearchQueryChanged("kotlin")).state,
            ChannelEvent.SubmitSearch,
        ).state

        val withHits = ChannelReducer.reduce(
            searching,
            ChannelEvent.SearchLoaded(
                sourceId = "nmb",
                channelId = "1",
                token = null,
                append = false,
                page = ChannelTopicPage(
                    items = listOf(topic("s1"), topic("s2")),
                    nextToken = PageToken("2"),
                ),
            ),
        ).state

        assertEquals(ChannelSearchPhase.Ready, withHits.searchPhase)
        assertEquals(listOf("nmb:s1", "nmb:s2"), withHits.searchResults.map { it.id })
        // The channel's own pager is untouched: clearing search must restore it intact.
        assertEquals(state.topics, withHits.topics)
        assertEquals(listOf("nmb:s1", "nmb:s2"), withHits.paneTopics.map { it.id })

        val cleared = ChannelReducer.reduce(withHits, ChannelEvent.ClearSearch).state
        assertFalse(cleared.isSearching)
        assertTrue(cleared.searchResults.isEmpty())
        assertEquals(state.topics, cleared.paneTopics)
    }

    @Test
    fun inForumSearchPagesWithItsOwnCursorAndKeepsEarlierHits() {
        val searching = ChannelReducer.reduce(
            ChannelReducer.reduce(
                loadedState(
                    source = testChannelSource.copy(supportsInChannelSearch = true),
                    selectedChannelId = "1",
                ),
                ChannelEvent.SearchQueryChanged("kotlin"),
            ).state,
            ChannelEvent.SubmitSearch,
        ).state
        val first = ChannelReducer.reduce(
            searching,
            ChannelEvent.SearchLoaded(
                sourceId = "nmb",
                channelId = "1",
                token = null,
                append = false,
                page = ChannelTopicPage(items = listOf(topic("s1")), nextToken = PageToken("2")),
            ),
        ).state

        val more = ChannelReducer.reduce(first, ChannelEvent.LoadMoreSearch)
        assertEquals(
            listOf("kotlin" to PageToken("2")),
            more.effects.filterIsInstance<ChannelEffect.SearchChannel>().map { it.query to it.token },
        )

        val appended = ChannelReducer.reduce(
            more.state,
            ChannelEvent.SearchLoaded(
                sourceId = "nmb",
                channelId = "1",
                token = PageToken("2"),
                append = true,
                page = ChannelTopicPage(items = listOf(topic("s1"), topic("s2"))),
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
        val searching = ChannelReducer.reduce(
            ChannelReducer.reduce(state, ChannelEvent.SearchQueryChanged("kotlin")).state,
            ChannelEvent.SubmitSearch,
        ).state

        val failed = ChannelReducer.reduce(
            searching,
            ChannelEvent.SearchFailed(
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

/** Follow/unfollow transitions live in [ChannelFollowReducer]; these lock the page contract. */
class ChannelFollowReducerTest {

    private fun state(
        followed: Boolean? = null,
        pending: String? = null,
        confirm: String? = null,
        supports: Boolean = true,
    ): ChannelState {
        val channel = ChannelItem(
            id = "2",
            name = "技术版",
            groupId = "技术",
            groupName = "技术",
            isFollowed = followed,
        )
        return ChannelState(
            sources = listOf(
                ChannelSource(
                    id = "tieba",
                    name = "贴吧",
                    accent = ThreadSource.Tieba,
                    supportsChannelFollow = supports,
                ),
            ),
            selectedSourceId = "tieba",
            groups = listOf(ChannelGroup(id = "技术", name = "技术", channels = listOf(channel))),
            selectedChannelId = "2",
            catalogPhase = ChannelCatalogPhase.Ready,
            followPendingChannelId = pending,
            followConfirmChannelId = confirm,
        )
    }

    @Test
    fun followStartsARealRequestAndMarksPending() {
        val reduction = ChannelFollowReducer.toggle(state(followed = false), "2")

        assertEquals("2", reduction.state.followPendingChannelId)
        assertEquals(
            listOf(
                ChannelEffect.SetChannelFollow(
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
        val confirm = ChannelFollowReducer.toggle(state(followed = true), "2")

        assertEquals("2", confirm.state.followConfirmChannelId)
        assertTrue(confirm.effects.isEmpty())

        val reduction = ChannelFollowReducer.confirm(confirm.state)

        assertEquals("2", reduction.state.followPendingChannelId)
        assertEquals(null, reduction.state.followConfirmChannelId)
        assertEquals(
            listOf(
                ChannelEffect.SetChannelFollow(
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
            ChannelFollowReducer.cancel(confirm.state).state,
        )
    }

    @Test
    fun successUpdatesTheCatalogRowAndTheOpenDetail() {
        val base = state(followed = false, pending = "2").copy(
            detailChannelId = "2",
            detail = ChannelDetail(
                channelId = "2",
                forumName = "tech",
                displayName = "技术吧",
                isFollowed = false,
            ),
            detailPhase = ChannelDetailPhase.Ready,
        )

        val reduction = ChannelFollowReducer.succeeded(
            base,
            ChannelEvent.ChannelFollowSucceeded(channelId = "2", followed = true),
        )

        assertEquals(null, reduction.state.followPendingChannelId)
        assertEquals(true, reduction.state.channel("2")?.isFollowed)
        assertEquals(true, reduction.state.detail?.isFollowed)
        assertEquals("已关注该板块", reduction.state.bannerMessage)
    }

    @Test
    fun failureClearsPendingAndKeepsThePreviousState() {
        val base = state(followed = false, pending = "2")

        val reduction = ChannelFollowReducer.failed(
            base,
            ChannelEvent.ChannelFollowFailed(channelId = "2", message = "关注接口超时"),
        )

        assertEquals(null, reduction.state.followPendingChannelId)
        assertEquals(false, reduction.state.channel("2")?.isFollowed)
        assertEquals("关注接口超时", reduction.state.followError)
        assertEquals("关注接口超时", reduction.state.bannerMessage)
    }

    @Test
    fun sourcesWithoutTheConnectorCannotToggle() {
        val unsupported = state(followed = false, supports = false)

        val reduction = ChannelFollowReducer.toggle(unsupported, "2")

        assertEquals(unsupported, reduction.state)
        assertTrue(reduction.effects.isEmpty())
    }
}
