package ai.saniou.thread.v2.compose

import ai.saniou.thread.domain.model.ComposerMarkup
import ai.saniou.thread.domain.model.forum.PollChartType
import ai.saniou.thread.domain.model.forum.PostAttachment
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The composer's option, autocomplete, draft-manager and submit-failure rules.
 *
 * Split from `ComposeReducerV2Test` (catalog, validation and poll core) so each file stays a
 * readable unit; both drive the same reducer and the same shared fixtures.
 */
class ComposeReducerExtrasV2Test {

    @Test
    fun theWarningGateOpensTheNoticeOnTheFirstSendAndOnlySendsAfterConfirming() {
        val state = composeReadyWith(
            composeSourcesWith("tieba") {
                copy(requiresPostWarning = true, minPostLength = null)
            },
        ).let { composeBody("正文", it) }

        val blocked = ComposeReducerV2.reduce(state, ComposeEventV2.Submit)
        assertTrue(blocked.state.warningOpen)
        assertTrue(blocked.effects.isEmpty(), "no submit effect before the notice is confirmed")

        val confirmed = ComposeReducerV2.reduce(
            blocked.state,
            ComposeEventV2.WarningConfirmed,
        )
        assertEquals(1, confirmed.effects.count { it is ComposeEffectV2.Submit })
        assertTrue(confirmed.state.requiresPostWarning)
        assertTrue(confirmed.state.warningAcknowledged)
    }

    @Test
    fun dismissingTheWarningLeavesTheDraftAndBlocksTheNextSend() {
        val state = composeReadyWith(
            composeSourcesWith("tieba") { copy(requiresPostWarning = true) },
        ).let { composeBody("正文", it) }

        val blocked = ComposeReducerV2.reduce(state, ComposeEventV2.Submit).state
        val dismissed = ComposeReducerV2.reduce(blocked, ComposeEventV2.WarningDismissed).state
        val again = ComposeReducerV2.reduce(dismissed, ComposeEventV2.Submit)

        assertFalse(dismissed.warningOpen)
        assertFalse(dismissed.warningAcknowledged)
        assertTrue(again.state.warningOpen)
        assertTrue(again.effects.isEmpty())
        assertEquals("正文", again.state.body)
    }

    @Test
    fun waterAndAuthorRideTheSubmitOnlyWhenTheSourceDeclaresThem() {
        val capable = composeReadyWith(
            composeSourcesWith("discourse") {
                copy(supportsWatermark = true, supportsAnonymousAuthor = true)
            },
            sourceId = "discourse",
        )
        val withOptions = ComposeReducerV2.reduce(
            composeBody("正文", composeTitled("标题", capable)),
            ComposeEventV2.WaterChanged(true),
        ).state.let { ComposeReducerV2.reduce(it, ComposeEventV2.AuthorChanged(" 路人甲 ")).state }
        val submitted = ComposeReducerV2.reduce(withOptions, ComposeEventV2.Submit)
        val effect = submitted.effects.filterIsInstance<ComposeEffectV2.Submit>().single()

        assertTrue(effect.water)
        assertEquals("路人甲", effect.authorName)

        val plain = composeReadyWith(testComposeSources, sourceId = "tieba")
        val ignored = ComposeReducerV2.reduce(
            ComposeReducerV2.reduce(plain, ComposeEventV2.WaterChanged(true)).state,
            ComposeEventV2.AuthorChanged("名字"),
        ).state
        assertFalse(ignored.water)
        assertEquals("", ignored.authorName)
    }

    @Test
    fun originalImageRidesTheSubmitOnlyWhereTheUploadFormCarriesIt() {
        val capable = composeReadyWith(
            composeSourcesWith("tieba") { copy(supportsOriginalImage = true) },
            sourceId = "tieba",
        )
        val withOriginal = ComposeReducerV2.reduce(
            composeBody("正文", composeTitled("标题", capable)),
            ComposeEventV2.OriginalChanged(true),
        ).state
        assertTrue(withOriginal.original)
        val effect = ComposeReducerV2.reduce(withOriginal, ComposeEventV2.Submit)
            .effects.filterIsInstance<ComposeEffectV2.Submit>().single()
        assertTrue(effect.original)

        // A source without `saveOrigin` must not store the flag: the submit path would drop
        // it and the toggle would be a decoration.
        val plain = composeReadyWith(testComposeSources, sourceId = "discourse")
        val ignored = ComposeReducerV2.reduce(plain, ComposeEventV2.OriginalChanged(true)).state
        assertFalse(ignored.original)
    }

    @Test
    fun peopleAndTagsOnlyQueryWhenTheCatalogPushSaysSo() {
        val capable = composeReadyWith(
            composeSourcesWith("discourse") {
                copy(supportsMentions = true, supportsHashtags = true, markup = ComposerMarkup.Markdown)
            },
            sourceId = "discourse",
        )

        val people = ComposeReducerV2.reduce(
            capable,
            ComposeEventV2.PeopleQueryChanged("ali"),
        )
        assertEquals(listOf(ComposeEffectV2.SearchPeople("discourse", "ali")), people.effects)
        assertEquals("ali", people.state.peopleQuery)

        val tags = ComposeReducerV2.reduce(
            people.state,
            ComposeEventV2.TagQueryChanged("kotlin"),
        )
        assertEquals(listOf(ComposeEffectV2.SearchTags("discourse", "kotlin")), tags.effects)

        val blank = ComposeReducerV2.reduce(
            tags.state,
            ComposeEventV2.PeopleQueryChanged("  "),
        )
        assertTrue(blank.effects.isEmpty())
        assertTrue(blank.state.people.isEmpty())

        val plain = composeReady(sourceId = "tieba")
        val ignored = ComposeReducerV2.reduce(plain, ComposeEventV2.PeopleQueryChanged("ali"))
        assertTrue(ignored.effects.isEmpty(), "a source without the search promise must not query")
    }

    @Test
    fun staleDirectoryAnswersDoNotOverwriteANewerQuery() {
        val capable = composeReadyWith(
            composeSourcesWith("discourse") { copy(supportsMentions = true) },
            sourceId = "discourse",
        )
        val newer = ComposeReducerV2.reduce(
            ComposeReducerV2.reduce(capable, ComposeEventV2.PeopleQueryChanged("a")).state,
            ComposeEventV2.PeopleQueryChanged("al"),
        ).state

        val stale = ComposeReducerV2.reduce(
            newer,
            ComposeEventV2.PeopleLoaded(
                query = "a",
                people = listOf(ComposerPersonV2(username = "old")),
            ),
        ).state

        assertTrue(stale.people.isEmpty(), "a stale query's answer must be dropped")
    }

    @Test
    fun theDraftManagerLoadsRestoresAndDeletesThroughEffects() {
        val state = composeReady(sourceId = "discourse")
        val opened = ComposeReducerV2.reduce(state, ComposeEventV2.OpenDraftList)
        assertEquals(listOf(ComposeEffectV2.LoadDraftList), opened.effects)
        assertTrue(opened.state.draftListOpen)

        val record = ComposeDraftRecordV2(
            sourceId = "discourse",
            sourceName = "Linux.do",
            channelId = "2",
            channelName = "技术版",
            draft = ComposeDraftV2(title = "标题", body = "正文"),
            updatedAtLabel = "刚刚",
        )
        val listed = ComposeReducerV2.reduce(
            opened.state,
            ComposeEventV2.DraftListLoaded(listOf(record)),
        ).state
        assertEquals(1, listed.draftRecords.size)

        val restored = ComposeReducerV2.reduce(
            listed,
            ComposeEventV2.DraftRestored(record),
        )
        assertEquals("标题", restored.state.title)
        assertEquals("2", restored.state.preferredChannelId)
        assertFalse(restored.state.draftListOpen)
        assertEquals(listOf(ComposeEffectV2.LoadChannels("discourse")), restored.effects)

        val deleted = ComposeReducerV2.reduce(
            listed,
            ComposeEventV2.DraftDeleted("discourse", "2"),
        )
        assertTrue(deleted.state.draftRecords.isEmpty())
        assertEquals(
            listOf(ComposeEffectV2.DeleteDraftRecord("discourse", "2")),
            deleted.effects,
        )
    }

    @Test
    fun aDraftFromASourceThatNoLongerPostsIsRefusedWithAReason() {
        val state = composeReady(sourceId = "discourse")
        val record = ComposeDraftRecordV2(
            sourceId = "gone",
            sourceName = "已下线的来源",
            channelId = "1",
            channelName = "综合版",
        )

        val refused = ComposeReducerV2.reduce(state, ComposeEventV2.DraftRestored(record))

        assertEquals("草稿的来源「已下线的来源」已不在可用列表", refused.state.draftListError)
        assertTrue(refused.effects.isEmpty())
    }

    @Test
    fun pollBoundsAndChartFlowIntoTheDraft() {
        val state = composeReady(sourceId = "discourse")
        val withPoll = ComposeReducerV2.reduce(state, ComposeEventV2.TogglePoll).state
        val filled = ComposeReducerV2.reduce(
            composeTitled("标题", withPoll),
            ComposeEventV2.PollQuestionChanged("Q"),
        ).state.let {
            ComposeReducerV2.reduce(it, ComposeEventV2.PollOptionChanged(0, "A")).state
        }.let {
            ComposeReducerV2.reduce(it, ComposeEventV2.PollOptionChanged(1, "B")).state
        }.let {
            ComposeReducerV2.reduce(it, ComposeEventV2.PollMultipleChoiceChanged(true)).state
        }.let {
            ComposeReducerV2.reduce(it, ComposeEventV2.PollMinChanged(1)).state
        }.let {
            ComposeReducerV2.reduce(it, ComposeEventV2.PollMaxChanged(2)).state
        }.let {
            ComposeReducerV2.reduce(it, ComposeEventV2.PollChartChanged(PollChartType.Donut)).state
        }.let { composeBody("正文", it) }

        val submitted = ComposeReducerV2.reduce(filled, ComposeEventV2.Submit)
        val draft = submitted.effects.filterIsInstance<ComposeEffectV2.Submit>().single().poll

        assertNotNull(draft)
        assertEquals(1, draft.minSelections)
        assertEquals(2, draft.maxSelections)
        assertEquals(PollChartType.Donut, draft.chartType)
        assertTrue(draft.multiple)
    }

    @Test
    fun mediaPickingIsADistinctEffectFromTheImagePicker() {
        val state = composeReadyWith(
            composeSourcesWith("discourse") { copy(supportsMedia = true) },
            sourceId = "discourse",
        )

        val media = ComposeReducerV2.reduce(state, ComposeEventV2.PickMedia)
        assertEquals(listOf(ComposeEffectV2.PickMedia), media.effects)

        val image = ComposeReducerV2.reduce(state, ComposeEventV2.PickAttachment)
        assertEquals(listOf(ComposeEffectV2.PickAttachment), image.effects)
    }

    @Test
    fun aPhraseLibraryEditPersistsAndTheWholeLibrarySurvivesASubmit() {
        val state = composeReady()
        val library = ComposerPhraseLibraryV2.Default.add("晚上好")

        val changed = ComposeReducerV2.reduce(
            state,
            ComposeEventV2.PhrasesChanged(library),
        )

        assertEquals(library, changed.state.phrases)
        assertEquals(listOf<ComposeEffectV2>(ComposeEffectV2.SavePhrases(library)), changed.effects)

        val submitted = ComposeReducerV2.reduce(
            composeBody("正文", changed.state),
            ComposeEventV2.Submit,
        ).state
        assertEquals(library, submitted.phrases, "sending a post must not clear the library")
    }

    @Test
    fun aSourceDeclaredMinimumBlocksAShortBodyWithItsOwnMessage() {
        val state = composeReadyWith(
            composeSourcesWith("discourse") { copy(minPostLength = 10) },
            sourceId = "discourse",
        ).let { composeBody("太短", it) }

        val reduction = ComposeReducerV2.reduce(state, ComposeEventV2.Submit)

        assertEquals("正文至少 10 字", reduction.state.validation.body)
        assertTrue(reduction.effects.isEmpty())
    }

    @Test
    fun fullscreenIsAPreferenceAndNeverDropsTheText() {
        val state = composeBody("正文", composeReady())

        val fullscreen = ComposeReducerV2.reduce(state, ComposeEventV2.ToggleFullscreen).state
        val back = ComposeReducerV2.reduce(fullscreen, ComposeEventV2.ToggleFullscreen).state

        assertTrue(fullscreen.fullscreen)
        assertFalse(back.fullscreen)
        assertEquals("正文", back.body)
    }
}
