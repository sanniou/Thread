package ai.saniou.thread.feature.channels

import ai.saniou.coreui.components.theme.ThreadSource
import ai.saniou.thread.domain.source.ChannelBrowseMeta
import ai.saniou.thread.domain.source.ChannelClassify
import ai.saniou.thread.domain.source.ChannelSignBatchResult
import ai.saniou.thread.domain.source.ChannelSignProgress
import ai.saniou.thread.domain.source.ChannelSignResult
import ai.saniou.thread.domain.source.ChannelTopicSort
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Reducer coverage for the forum family. Every test asserts the resulting [ChannelState]
 * *and* the effects the store must execute, so a control cannot become a no-op silently.
 */
class ChannelForumReducerTest {

    private val fullSource = ChannelSource(
        id = "nmb",
        name = "A岛",
        accent = ThreadSource.Nmbxd,
        supportsForumRules = true,
        supportsChannelSign = true,
        supportsChannelSort = true,
        supportsChannelRoster = true,
        supportsChannelNotifyLevel = true,
    )

    private val base = ChannelState(
        sources = listOf(fullSource),
        selectedSourceId = "nmb",
        groups = testChannels.toChannelGroups(),
        expandedGroupIds = setOf("综合", "技术", "时间线"),
        selectedChannelId = "2",
    )

    @Test
    fun rulesOpenLoadsTheConnectorAndCloseClearsTheSheet() {
        val opened = reduce(base, ChannelForumEvent.OpenRules)
        assertEquals("2", opened.state.forums.rules?.channelId)
        assertEquals(ChannelSheetPhase.Loading, opened.state.forums.rules?.phase)
        assertEquals(
            listOf(ChannelForumEffect.LoadRules("nmb", "2")),
            opened.effects,
        )

        val loaded = reduce(
            opened.state,
            ChannelForumEvent.RulesLoaded("2", testForumRules),
        )
        assertEquals(ChannelSheetPhase.Ready, loaded.state.forums.rules?.phase)
        assertEquals("技术版吧规", loaded.state.forums.rules?.detail?.title)

        val closed = reduce(loaded.state, ChannelForumEvent.CloseRules)
        assertNull(closed.state.forums.rules)
    }

    @Test
    fun rulesEntryIsAbsentWithoutTheConnector() {
        val source = fullSource.copy(supportsForumRules = false)
        val state = base.copy(sources = listOf(source))

        val reduction = reduce(state, ChannelForumEvent.OpenRules)

        assertNull(reduction.state.forums.rules)
        assertTrue(reduction.effects.isEmpty())
    }

    @Test
    fun signSendsOneRequestAndReadsTheServersStreak() {
        val signing = reduce(base, ChannelForumEvent.SignChannel)
        assertEquals(ChannelSignPhase.Signing, signing.state.forums.signPhase)
        assertEquals(
            listOf(ChannelForumEffect.SignOne("nmb", "2", "技术版")),
            signing.effects,
        )

        val done = reduce(
            signing.state,
            ChannelForumEvent.SignFinished(
                ChannelSignResult(streakDays = 6, bonusPoints = 8, rank = 12),
            ),
        )
        assertEquals(ChannelSignPhase.Idle, done.state.forums.signPhase)
        assertEquals(true, done.state.forums.signedIn)
        assertEquals(6, done.state.forums.signStreakDays)
        assertEquals("技术版 签到成功 · 连续 6 天 · +8 经验 · 排名 12", done.state.bannerMessage)

        val failed = reduce(
            done.state.copy(forums = done.state.forums.copy(signPhase = ChannelSignPhase.Signing)),
            ChannelForumEvent.SignFailed("需要验证码"),
        )
        assertEquals(ChannelSignPhase.Idle, failed.state.forums.signPhase)
        assertEquals("需要验证码", failed.state.bannerMessage)
    }

    @Test
    fun sortPersistsTheChannelChoiceAndReloadsThatChannel() {
        val reduction = reduce(base, ChannelForumEvent.SetSort(ChannelTopicSort.SendTime))

        assertEquals(ChannelTopicSort.SendTime, reduction.state.forums.sort)
        assertEquals(
            ChannelTopicSort.SendTime,
            reduction.state.forums.sorts["2"],
        )
        assertEquals(
            listOf(
                ChannelForumEffect.PersistSort("nmb", "2", ChannelTopicSort.SendTime),
                ai.saniou.thread.feature.channels.ChannelEffect.LoadTopics(
                    sourceId = "nmb",
                    channelId = "2",
                    token = null,
                    append = false,
                ),
            ),
            reduction.effects,
        )

        val unsupported = reduce(
            base.copy(sources = listOf(fullSource.copy(supportsChannelSort = false))),
            ChannelForumEvent.SetSort(ChannelTopicSort.SendTime),
        )
        assertEquals(ChannelTopicSort.ReplyTime, unsupported.state.forums.sort)
        assertTrue(unsupported.effects.isEmpty())
    }

    @Test
    fun classifyOnlyAcceptsBucketsTheSourceReportedAndRefreshesTheList() {
        val withMeta = reduce(
            base,
            ChannelForumEvent.MetaLoaded(
                channelId = "2",
                meta = ChannelBrowseMeta(
                    classifies = listOf(
                        ChannelClassify(id = "7", name = "攻略"),
                        ChannelClassify(id = "8", name = "同人"),
                    ),
                    signedIn = true,
                    signStreakDays = 3,
                ),
            ),
        )
        assertEquals(listOf("7", "8"), withMeta.state.forums.classifies.map { it.id })
        assertEquals(true, withMeta.state.forums.signedIn)
        assertEquals(3, withMeta.state.forums.signStreakDays)

        val selected = reduce(withMeta.state, ChannelForumEvent.SetClassify("7"))
        assertEquals("7", selected.state.forums.classifyId)
        assertEquals(1, selected.effects.size)
        assertTrue(selected.effects.single() is ChannelEffect.LoadTopics)

        val unknown = reduce(selected.state, ChannelForumEvent.SetClassify("99"))
        assertEquals("7", unknown.state.forums.classifyId)
        assertTrue(unknown.effects.isEmpty())

        val all = reduce(selected.state, ChannelForumEvent.SetClassify(null))
        assertNull(all.state.forums.classifyId)
    }

    @Test
    fun metaForAnotherChannelIsIgnored() {
        val reduction = reduce(
            base,
            ChannelForumEvent.MetaLoaded(
                channelId = "1",
                meta = ChannelBrowseMeta(classifies = listOf(ChannelClassify("7", "攻略"))),
            ),
        )
        assertTrue(reduction.state.forums.classifies.isEmpty())
    }

    @Test
    fun pinTogglesAndPersistsALocalPreference() {
        val pinned = reduce(base, ChannelForumEvent.TogglePin("1"))
        assertTrue(pinned.state.forums.isPinned("1"))
        assertEquals(
            listOf(ChannelForumEffect.PersistPin("nmb", "1", true)),
            pinned.effects,
        )

        val unpinned = reduce(pinned.state, ChannelForumEvent.TogglePin("1"))
        assertFalse(unpinned.state.forums.isPinned("1"))
        assertEquals(
            listOf(ChannelForumEffect.PersistPin("nmb", "1", false)),
            unpinned.effects,
        )
    }

    @Test
    fun notifyLevelWriteIsOnlyShownAfterTheServerConfirms() {
        val opened = reduce(base, ChannelForumEvent.OpenNotifyLevel)
        assertEquals(
            listOf(ChannelForumEffect.LoadNotifyLevel("nmb", "2")),
            opened.effects,
        )

        val loaded = reduce(
            opened.state,
            ChannelForumEvent.NotifyLevelLoaded("2", testNotifyLevel),
        )
        assertEquals(2, loaded.state.forums.notify?.level?.currentId)

        val saving = reduce(loaded.state, ChannelForumEvent.SelectNotifyLevel(3))
        assertEquals(3, saving.state.forums.notify?.pendingLevelId)
        assertEquals(2, saving.state.forums.notify?.level?.currentId)
        assertEquals(
            listOf(ChannelForumEffect.SaveNotifyLevel("nmb", "2", 3)),
            saving.effects,
        )

        val saved = reduce(
            saving.state,
            ChannelForumEvent.NotifyLevelSaved(
                "2",
                testNotifyLevel.copy(currentId = 3),
            ),
        )
        assertEquals(3, saved.state.forums.notify?.level?.currentId)
        assertNull(saved.state.forums.notify?.pendingLevelId)

        val failed = reduce(
            saving.state,
            ChannelForumEvent.NotifyLevelSaveFailed("无权限"),
        )
        assertEquals(2, failed.state.forums.notify?.level?.currentId)
        assertEquals("无权限", failed.state.forums.notify?.error)
    }

    @Test
    fun batchSignStartsWithTheChosenSlowModeAndTracksProgress() {
        val opened = reduce(base, ChannelForumEvent.OpenBatchSign)
        assertEquals(ChannelBatchSignPhase.Idle, opened.state.forums.batchSign?.phase)
        assertTrue(opened.state.forums.batchSign?.slowMode == true)

        val fast = reduce(opened.state, ChannelForumEvent.ToggleBatchSlowMode)
        assertFalse(fast.state.forums.batchSign?.slowMode == true)

        val started = reduce(fast.state, ChannelForumEvent.StartBatchSign)
        assertEquals(ChannelBatchSignPhase.Running, started.state.forums.batchSign?.phase)
        assertEquals(
            listOf(ChannelForumEffect.SignAll("nmb", slowMode = false)),
            started.effects,
        )

        val progress = ChannelSignProgress(
            done = 1,
            total = 3,
            channelName = "综合版",
            succeeded = true,
        )
        val running = reduce(started.state, ChannelForumEvent.BatchSignProgressEvent(progress))
        assertEquals(progress, running.state.forums.batchSign?.progress)

        val done = reduce(
            running.state,
            ChannelForumEvent.BatchSignFinished(
                ChannelSignBatchResult(signed = 2, failed = 1, total = 3),
            ),
        )
        assertEquals(ChannelBatchSignPhase.Done, done.state.forums.batchSign?.phase)
        assertEquals(2, done.state.forums.batchSign?.result?.signed)
    }

    @Test
    fun everyForumEntryPointIsGatedByItsCapability() {
        val bare = base.copy(sources = listOf(ChannelSource("nmb", "A岛", ThreadSource.Nmbxd)))
        listOf(
            ChannelForumEvent.OpenRules,
            ChannelForumEvent.OpenRoster,
            ChannelForumEvent.OpenNotifyLevel,
            ChannelForumEvent.SignChannel,
            ChannelForumEvent.OpenBatchSign,
        ).forEach { event ->
            val reduction = reduce(bare, event)
            assertTrue(reduction.effects.isEmpty(), "$event must be a no-op")
        }
        assertNull(bare.forums.rules)
        assertNull(bare.forums.roster)
        assertNull(bare.forums.notify)
        assertNull(bare.forums.batchSign)
    }

    @Test
    fun preferencesArrivingAfterTheFirstPageReloadThePersistedSortOnce() {
        val ready = base.copy(topicsPhase = ChannelTopicsPhase.Ready)

        val changed = reduce(
            ready,
            ChannelForumEvent.PreferencesLoaded(
                "nmb",
                ChannelPreferences(sorts = mapOf("2" to ChannelTopicSort.SendTime)),
            ),
        )
        assertEquals(ChannelTopicSort.SendTime, changed.state.forums.sort)
        assertEquals(
            listOf(ChannelEffect.LoadTopics("nmb", "2", token = null, append = false)),
            changed.effects,
        )

        val unchanged = reduce(
            changed.state.copy(topicsPhase = ChannelTopicsPhase.Ready),
            ChannelForumEvent.PreferencesLoaded(
                "nmb",
                ChannelPreferences(sorts = mapOf("2" to ChannelTopicSort.SendTime)),
            ),
        )
        assertTrue(unchanged.effects.isEmpty())
    }

    @Test
    fun autoSignToggleWritesTheSharedSettingAndIsAbsentWithoutASignConnector() {
        val on = reduce(base, ChannelForumEvent.ToggleAutoSign)
        assertTrue(on.state.forums.autoSignEnabled)
        assertEquals(
            listOf(ChannelForumEffect.PersistAutoSign("nmb", true)),
            on.effects,
        )

        val off = reduce(on.state, ChannelForumEvent.ToggleAutoSign)
        assertFalse(off.state.forums.autoSignEnabled)
        assertEquals(
            listOf(ChannelForumEffect.PersistAutoSign("nmb", false)),
            off.effects,
        )

        val noSignSource = fullSource.copy(supportsChannelSign = false)
        val unsupported = reduce(
            base.copy(sources = listOf(noSignSource)),
            ChannelForumEvent.ToggleAutoSign,
        )
        assertFalse(unsupported.state.forums.autoSignEnabled)
        assertTrue(unsupported.effects.isEmpty())
    }

    private fun reduce(state: ChannelState, event: ChannelForumEvent): ChannelReduction =
        ChannelForumReducer.reduce(state, event)
}
