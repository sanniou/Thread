package ai.saniou.thread.feature.compose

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
 * Split from `ComposeReducerTest` (catalog, validation and poll core) so each file stays a
 * readable unit; both drive the same reducer and the same shared fixtures.
 */
class ComposeReducerExtrasTest {

    @Test
    fun theWarningGateOpensTheNoticeOnTheFirstSendAndOnlySendsAfterConfirming() {
        val state = composeReadyWith(
            composeSourcesWith("tieba") {
                copy(requiresPostWarning = true, minPostLength = null)
            },
        ).let { composeBody("正文", it) }

        val blocked = ComposeReducer.reduce(state, ComposeEvent.Submit)
        assertTrue(blocked.state.warningOpen)
        assertTrue(blocked.effects.isEmpty(), "no submit effect before the notice is confirmed")

        val confirmed = ComposeReducer.reduce(
            blocked.state,
            ComposeEvent.WarningConfirmed,
        )
        assertEquals(1, confirmed.effects.count { it is ComposeEffect.Submit })
        assertTrue(confirmed.state.requiresPostWarning)
        assertTrue(confirmed.state.warningAcknowledged)
    }

    @Test
    fun dismissingTheWarningLeavesTheDraftAndBlocksTheNextSend() {
        val state = composeReadyWith(
            composeSourcesWith("tieba") { copy(requiresPostWarning = true) },
        ).let { composeBody("正文", it) }

        val blocked = ComposeReducer.reduce(state, ComposeEvent.Submit).state
        val dismissed = ComposeReducer.reduce(blocked, ComposeEvent.WarningDismissed).state
        val again = ComposeReducer.reduce(dismissed, ComposeEvent.Submit)

        assertFalse(dismissed.warningOpen)
        assertFalse(dismissed.warningAcknowledged)
        assertTrue(again.state.warningOpen)
        assertTrue(again.effects.isEmpty())
        assertEquals("正文", again.state.body)
    }

    @Test
    fun aWatermarkCapableSourceStartsWithTheReferenceDefault() {
        val capable = composeReadyWith(
            composeSourcesWith("tieba") { copy(supportsWatermark = true) },
            sourceId = "tieba",
        )
        assertTrue(capable.water)

        val plain = composeReadyWith(
            composeSourcesWith("discourse") { copy(supportsWatermark = false) },
            sourceId = "discourse",
        )
        assertFalse(plain.water)
    }

    @Test
    fun waterAndAuthorRideTheSubmitOnlyWhenTheSourceDeclaresThem() {
        val capable = composeReadyWith(
            composeSourcesWith("discourse") {
                copy(supportsWatermark = true, supportsAnonymousAuthor = true)
            },
            sourceId = "discourse",
        )
        val withOptions = ComposeReducer.reduce(
            composeBody("正文", composeTitled("标题", capable)),
            ComposeEvent.WaterChanged(true),
        ).state.let { ComposeReducer.reduce(it, ComposeEvent.AuthorChanged(" 路人甲 ")).state }
        val submitted = ComposeReducer.reduce(withOptions, ComposeEvent.Submit)
        val effect = submitted.effects.filterIsInstance<ComposeEffect.Submit>().single()

        assertTrue(effect.water)
        assertEquals("路人甲", effect.authorName)

        val plain = composeReadyWith(testComposeSources, sourceId = "tieba")
        val ignored = ComposeReducer.reduce(
            ComposeReducer.reduce(plain, ComposeEvent.WaterChanged(true)).state,
            ComposeEvent.AuthorChanged("名字"),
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
        val withOriginal = ComposeReducer.reduce(
            composeBody("正文", composeTitled("标题", capable)),
            ComposeEvent.OriginalChanged(true),
        ).state
        assertTrue(withOriginal.original)
        val effect = ComposeReducer.reduce(withOriginal, ComposeEvent.Submit)
            .effects.filterIsInstance<ComposeEffect.Submit>().single()
        assertTrue(effect.original)

        // A source without `saveOrigin` must not store the flag: the submit path would drop
        // it and the toggle would be a decoration.
        val plain = composeReadyWith(testComposeSources, sourceId = "discourse")
        val ignored = ComposeReducer.reduce(plain, ComposeEvent.OriginalChanged(true)).state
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

        val people = ComposeReducer.reduce(
            capable,
            ComposeEvent.PeopleQueryChanged("ali"),
        )
        assertEquals(listOf(ComposeEffect.SearchPeople("discourse", "ali")), people.effects)
        assertEquals("ali", people.state.peopleQuery)

        val tags = ComposeReducer.reduce(
            people.state,
            ComposeEvent.TagQueryChanged("kotlin"),
        )
        assertEquals(listOf(ComposeEffect.SearchTags("discourse", "kotlin")), tags.effects)

        val blank = ComposeReducer.reduce(
            tags.state,
            ComposeEvent.PeopleQueryChanged("  "),
        )
        assertTrue(blank.effects.isEmpty())
        assertTrue(blank.state.people.isEmpty())

        val plain = composeReady(sourceId = "tieba")
        val ignored = ComposeReducer.reduce(plain, ComposeEvent.PeopleQueryChanged("ali"))
        assertTrue(ignored.effects.isEmpty(), "a source without the search promise must not query")
    }

    @Test
    fun staleDirectoryAnswersDoNotOverwriteANewerQuery() {
        val capable = composeReadyWith(
            composeSourcesWith("discourse") { copy(supportsMentions = true) },
            sourceId = "discourse",
        )
        val newer = ComposeReducer.reduce(
            ComposeReducer.reduce(capable, ComposeEvent.PeopleQueryChanged("a")).state,
            ComposeEvent.PeopleQueryChanged("al"),
        ).state

        val stale = ComposeReducer.reduce(
            newer,
            ComposeEvent.PeopleLoaded(
                query = "a",
                people = listOf(ComposerPerson(username = "old")),
            ),
        ).state

        assertTrue(stale.people.isEmpty(), "a stale query's answer must be dropped")
    }

    @Test
    fun theDraftManagerLoadsRestoresAndDeletesThroughEffects() {
        val state = composeReady(sourceId = "discourse")
        val opened = ComposeReducer.reduce(state, ComposeEvent.OpenDraftList)
        assertEquals(listOf(ComposeEffect.LoadDraftList), opened.effects)
        assertTrue(opened.state.draftListOpen)

        val record = ComposeDraftRecord(
            sourceId = "discourse",
            sourceName = "Linux.do",
            channelId = "2",
            channelName = "技术版",
            draft = ComposeDraft(title = "标题", body = "正文"),
            updatedAtLabel = "刚刚",
        )
        val listed = ComposeReducer.reduce(
            opened.state,
            ComposeEvent.DraftListLoaded(listOf(record)),
        ).state
        assertEquals(1, listed.draftRecords.size)

        val restored = ComposeReducer.reduce(
            listed,
            ComposeEvent.DraftRestored(record),
        )
        assertEquals("标题", restored.state.title)
        assertEquals("2", restored.state.preferredChannelId)
        assertFalse(restored.state.draftListOpen)
        assertEquals(listOf(ComposeEffect.LoadChannels("discourse")), restored.effects)

        val deleted = ComposeReducer.reduce(
            listed,
            ComposeEvent.DraftDeleted("discourse", "2"),
        )
        assertTrue(deleted.state.draftRecords.isEmpty())
        assertEquals(
            listOf(ComposeEffect.DeleteDraftRecord("discourse", "2")),
            deleted.effects,
        )
    }

    @Test
    fun aDraftFromASourceThatNoLongerPostsIsRefusedWithAReason() {
        val state = composeReady(sourceId = "discourse")
        val record = ComposeDraftRecord(
            sourceId = "gone",
            sourceName = "已下线的来源",
            channelId = "1",
            channelName = "综合版",
        )

        val refused = ComposeReducer.reduce(state, ComposeEvent.DraftRestored(record))

        assertEquals("草稿的来源「已下线的来源」已不在可用列表", refused.state.draftListError)
        assertTrue(refused.effects.isEmpty())
    }

    @Test
    fun pollBoundsAndChartFlowIntoTheDraft() {
        val state = composeReady(sourceId = "discourse")
        val withPoll = ComposeReducer.reduce(state, ComposeEvent.TogglePoll).state
        val filled = ComposeReducer.reduce(
            composeTitled("标题", withPoll),
            ComposeEvent.PollQuestionChanged("Q"),
        ).state.let {
            ComposeReducer.reduce(it, ComposeEvent.PollOptionChanged(0, "A")).state
        }.let {
            ComposeReducer.reduce(it, ComposeEvent.PollOptionChanged(1, "B")).state
        }.let {
            ComposeReducer.reduce(it, ComposeEvent.PollMultipleChoiceChanged(true)).state
        }.let {
            ComposeReducer.reduce(it, ComposeEvent.PollMinChanged(1)).state
        }.let {
            ComposeReducer.reduce(it, ComposeEvent.PollMaxChanged(2)).state
        }.let {
            ComposeReducer.reduce(it, ComposeEvent.PollChartChanged(PollChartType.Donut)).state
        }.let { composeBody("正文", it) }

        val submitted = ComposeReducer.reduce(filled, ComposeEvent.Submit)
        val draft = submitted.effects.filterIsInstance<ComposeEffect.Submit>().single().poll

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

        val media = ComposeReducer.reduce(state, ComposeEvent.PickMedia)
        assertEquals(listOf(ComposeEffect.PickMedia), media.effects)

        val image = ComposeReducer.reduce(state, ComposeEvent.PickAttachment)
        assertEquals(listOf(ComposeEffect.PickAttachment), image.effects)
    }

    @Test
    fun aPhraseLibraryEditPersistsAndTheWholeLibrarySurvivesASubmit() {
        val state = composeReady()
        val library = ComposerPhraseLibrary.Default.add("晚上好")

        val changed = ComposeReducer.reduce(
            state,
            ComposeEvent.PhrasesChanged(library),
        )

        assertEquals(library, changed.state.phrases)
        assertEquals(listOf<ComposeEffect>(ComposeEffect.SavePhrases(library)), changed.effects)

        val submitted = ComposeReducer.reduce(
            composeBody("正文", changed.state),
            ComposeEvent.Submit,
        ).state
        assertEquals(library, submitted.phrases, "sending a post must not clear the library")
    }

    @Test
    fun aSourceDeclaredMinimumBlocksAShortBodyWithItsOwnMessage() {
        val state = composeReadyWith(
            composeSourcesWith("discourse") { copy(minPostLength = 10) },
            sourceId = "discourse",
        ).let { composeBody("太短", it) }

        val reduction = ComposeReducer.reduce(state, ComposeEvent.Submit)

        assertEquals("正文至少 10 字", reduction.state.validation.body)
        assertTrue(reduction.effects.isEmpty())
    }

    @Test
    fun fullscreenIsAPreferenceAndNeverDropsTheText() {
        val state = composeBody("正文", composeReady())

        val fullscreen = ComposeReducer.reduce(state, ComposeEvent.ToggleFullscreen).state
        val back = ComposeReducer.reduce(fullscreen, ComposeEvent.ToggleFullscreen).state

        assertTrue(fullscreen.fullscreen)
        assertFalse(back.fullscreen)
        assertEquals("正文", back.body)
    }
}
