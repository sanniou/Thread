package ai.saniou.thread.v2.thread

import ai.saniou.thread.domain.model.forum.PollChartType
import ai.saniou.thread.domain.model.forum.PostAttachment
import ai.saniou.thread.domain.model.forum.PostPollDraft
import ai.saniou.thread.v2.compose.ComposeAttachmentV2
import ai.saniou.thread.v2.compose.ComposePollV2
import ai.saniou.thread.v2.compose.ComposerPhraseLibraryV2
import ai.saniou.thread.v2.preview.PreviewDiscourseCapabilities
import ai.saniou.thread.domain.model.ComposerMarkup
import ai.saniou.thread.v2.preview.PreviewTiebaCapabilities
import ai.saniou.thread.v2.preview.previewPosts
import ai.saniou.thread.domain.model.SearchCapabilities
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The reply dock's rules: attachments, retry, the risk gate, water/author/poll, preview,
 * fullscreen, autocomplete and phrases.
 *
 * Split from `ThreadReducerV2Test` (reads, slicing, jumps, nesting) so each suite stays a
 * readable unit; both drive the same reducer.
 */
class ThreadComposerReducerV2Test {

    @Test
    fun anAttachmentIsPickedRemovedAndCarriedIntoTheReply() {
        val attachment = PostAttachment("pic.png", byteArrayOf(1), "image/png")
        val empty = threadState().copy(composer = ComposerStateV2(expanded = true, text = "看图"))
        val open = ThreadReducerV2.reduce(empty, ThreadEventV2.OpenAttachments)
        assertEquals(listOf(ThreadEffectV2.PickAttachment), open.effects)

        val picked = ThreadReducerV2.reduce(
            open.state,
            ThreadEventV2.AttachmentPicked(attachment),
        ).state
        assertEquals(attachment, picked.composer.attachment)

        val sent = ThreadReducerV2.reduce(picked, ThreadEventV2.SendReply)
        val draft = sent.effects.filterIsInstance<ThreadEffectV2.SendReply>().single()
        assertEquals(attachment, draft.draft.attachment)

        val removed = ThreadReducerV2.reduce(picked, ThreadEventV2.AttachmentRemoved(0)).state
        assertEquals(null, removed.composer.attachment)
    }

    @Test
    fun anImageOnlyReplyIsSendable() {
        val imageOnly = threadState().copy(
            composer = ComposerStateV2(
                expanded = true,
                attachments = listOf(
                    ComposeAttachmentV2(PostAttachment("pic.png", byteArrayOf(1), "image/png")),
                ),
            ),
        )

        val reduction = ThreadReducerV2.reduce(imageOnly, ThreadEventV2.SendReply)

        assertTrue(reduction.effects.any { it is ThreadEffectV2.SendReply })
        assertTrue(reduction.state.composer.sending)
    }

    private fun deletedFloor() = ThreadPostV2(
        id = "p9",
        topicId = "1001",
        kind = PostKindV2.Reply,
        floor = 9,
        authorName = "alice",
        body = "gone",
        isDeleted = true,
        canRecover = true,
    )

    @Test
    fun aDeletedFloorOffersRecoverAndClearsTheFlagWhenTheServerAccepts() {
        val base = threadState(posts = previewPosts() + deletedFloor())
        val requested = ThreadReducerV2.reduce(base, ThreadEventV2.RecoverPost("p9"))

        assertEquals(setOf("p9"), requested.state.recoveringPostIds)
        assertEquals(
            ThreadEffectV2.RecoverPost("p9"),
            requested.effects.filterIsInstance<ThreadEffectV2.RecoverPost>().single(),
        )

        val settled = ThreadReducerV2.reduce(
            requested.state,
            ThreadEventV2.RecoverSettled("p9"),
        )
        assertTrue(settled.state.recoveringPostIds.isEmpty())
        val restored = settled.state.post("p9")
        assertFalse(restored!!.isDeleted)
        assertFalse(restored.canRecover, "a restored floor cannot be restored twice")
    }

    @Test
    fun aFailedRecoverKeepsTheFloorDeleted() {
        val base = threadState(posts = previewPosts() + deletedFloor())
        val requested = ThreadReducerV2.reduce(base, ThreadEventV2.RecoverPost("p9"))
        val failed = ThreadReducerV2.reduce(
            requested.state,
            ThreadEventV2.RecoverSettled("p9", "没有权限"),
        )

        assertTrue(failed.state.recoveringPostIds.isEmpty())
        assertTrue(failed.state.post("p9")!!.isDeleted)
        assertEquals("没有权限", failed.effects.filterIsInstance<ThreadEffectV2.Notify>().single().message)
    }

    @Test
    fun recoverIsRefusedForAFloorTheServerDidNotMarkRecoverable() {
        val plain = deletedFloor().copy(canRecover = false)
        val reduction = ThreadReducerV2.reduce(
            threadState(posts = previewPosts() + plain),
            ThreadEventV2.RecoverPost("p9"),
        )
        assertTrue(reduction.effects.none { it is ThreadEffectV2.RecoverPost })
        assertTrue(reduction.state.recoveringPostIds.isEmpty())
    }

    @Test
    fun sendSuccessDiscardsTheStoredDraft() {
        val state = threadState().copy(composer = ComposerStateV2(expanded = true, text = "hello"))
        val reduction = ThreadReducerV2.reduce(state, ThreadEventV2.SendSucceeded(null))

        assertEquals("", reduction.state.composer.text)
        val discard = reduction.effects.filterIsInstance<ThreadEffectV2.DiscardDraft>().single()
        assertEquals(state.header!!.topicId, discard.topicId)
    }

    @Test
    fun aSingleFileSourceRefusesTheSecondPickWithTheRealLimit() {
        val first = PostAttachment("a.png", byteArrayOf(1), "image/png")
        val second = PostAttachment("b.png", byteArrayOf(2), "image/png")
        val state = threadState().copy(composer = ComposerStateV2(expanded = true, text = "看图"))

        val picked = ThreadReducerV2.reduce(state, ThreadEventV2.AttachmentPicked(first)).state
        val refused = ThreadReducerV2.reduce(picked, ThreadEventV2.AttachmentPicked(second)).state

        assertEquals(1, refused.composer.attachments.size)
        assertEquals("最多附加 1 个文件", refused.composer.error)
        assertEquals("看图", refused.composer.text)
    }

    @Test
    fun aMultiFileSourceAppendsAndRefusesAByteIdenticalDuplicate() {
        val capabilities = PreviewDiscourseCapabilities.copy(
            supportsMultipleAttachments = true,
            maxAttachmentsPerPost = 3,
        )
        val a = PostAttachment("a.png", byteArrayOf(1), "image/png")
        val b = PostAttachment("b.png", byteArrayOf(2), "image/png")
        val base = threadState(capabilities = capabilities)
            .copy(composer = ComposerStateV2(expanded = true, text = "看图"))

        val two = ThreadReducerV2.reduce(
            ThreadReducerV2.reduce(base, ThreadEventV2.AttachmentPicked(a)).state,
            ThreadEventV2.AttachmentPicked(b),
        ).state
        assertEquals(listOf(a, b), two.composer.attachments.map { it.attachment })

        val duplicate = ThreadReducerV2.reduce(
            two,
            ThreadEventV2.AttachmentPicked(
                PostAttachment("a.png", byteArrayOf(1), "image/png"),
            ),
        )
        assertEquals(2, duplicate.state.composer.attachments.size)
        assertEquals("「a.png」已在附件列表里", duplicate.state.composer.error)
    }

    @Test
    fun aRetryClearsOnlyItsOwnChipAndAFailedSendMarksThemAll() {
        val a = PostAttachment("a.png", byteArrayOf(1), "image/png")
        val b = PostAttachment("b.png", byteArrayOf(2), "image/png")
        val base = threadState(capabilities = multiFileThreadCapabilities).copy(
            composer = ComposerStateV2(
                expanded = true,
                text = "看图",
                attachments = listOf(
                    ComposeAttachmentV2(a, failed = true),
                    ComposeAttachmentV2(b),
                ),
            ),
        )

        val retried = ThreadReducerV2.reduce(base, ThreadEventV2.AttachmentRetried(0)).state
        assertFalse(retried.composer.attachments[0].failed)
        assertFalse(retried.composer.attachments[1].failed, "the healthy chip is untouched")

        val failed = ThreadReducerV2.reduce(retried, ThreadEventV2.SendFailed("上传失败：413")).state
        assertTrue(failed.composer.attachments.all { it.failed })
        assertEquals("上传失败：413", failed.composer.error)
        assertEquals("看图", failed.composer.text, "a failed upload must keep the draft")
        assertFalse(failed.composer.sending)
    }

    @Test
    fun theWarningGateStopsTheReplyAndConfirmingSendsItOnce() {
        val capabilities = PreviewTiebaCapabilities.copy(requiresPostWarning = true)
        val base = threadState(capabilities = capabilities)
            .copy(composer = ComposerStateV2(expanded = true, text = "正文"))

        val blocked = ThreadReducerV2.reduce(base, ThreadEventV2.SendReply)
        assertTrue(blocked.state.composer.warningOpen)
        assertTrue(blocked.effects.none { it is ThreadEffectV2.SendReply })

        val confirmed = ThreadReducerV2.reduce(
            blocked.state,
            ThreadEventV2.ComposerWarningConfirmed,
        )
        assertTrue(confirmed.state.composer.warningAcknowledged)
        assertFalse(confirmed.state.composer.warningOpen)
        assertEquals(
            1,
            confirmed.effects.count { it is ThreadEffectV2.SendReply },
        )

        val dismissed = ThreadReducerV2.reduce(
            blocked.state,
            ThreadEventV2.ComposerWarningDismissed,
        ).state
        assertFalse(dismissed.composer.warningOpen)
        assertFalse(dismissed.composer.warningAcknowledged)
    }

    @Test
    fun waterAndAnonymousAuthorRideTheReplyWhereTheDialectDeclaresThem() {
        val capabilities = PreviewTiebaCapabilities.copy(
            supportsWatermark = true,
            supportsAnonymousAuthor = true,
        )
        val base = threadState(capabilities = capabilities)
            .copy(composer = ComposerStateV2(expanded = true, text = "正文"))

        val withOptions = ThreadReducerV2.reduce(
            ThreadReducerV2.reduce(base, ThreadEventV2.ComposerWaterChanged(true)).state,
            ThreadEventV2.ComposerAuthorChanged(" 路人甲 "),
        ).state
        val sent = ThreadReducerV2.reduce(withOptions, ThreadEventV2.SendReply)
        val draft = sent.effects.filterIsInstance<ThreadEffectV2.SendReply>().single().draft

        assertTrue(draft.water)
        assertEquals("路人甲", draft.authorName)

        val plain = threadState().copy(composer = ComposerStateV2(expanded = true, text = "正文"))
        val ignored = ThreadReducerV2.reduce(
            ThreadReducerV2.reduce(plain, ThreadEventV2.ComposerWaterChanged(true)).state,
            ThreadEventV2.ComposerAuthorChanged("名字"),
        ).state
        assertFalse(ignored.composer.water)
        assertEquals("", ignored.composer.authorName)
    }

    @Test
    fun aReplyPollIsForwardedOnlyWhereTheDialectAllowsIt() {
        val poll = ComposePollV2(
            question = "Q",
            options = listOf("A", "B"),
            multiple = true,
            minSelections = 1,
            maxSelections = 2,
            chartType = PollChartType.Pie,
        )
        val capable = threadState(capabilities = PreviewDiscourseCapabilities)
            .copy(composer = ComposerStateV2(expanded = true, text = "正文"))
        val withPoll = ThreadReducerV2.reduce(
            capable,
            ThreadEventV2.ComposerPollChanged(poll),
        ).state
        val sent = ThreadReducerV2.reduce(withPoll, ThreadEventV2.SendReply)
        val draft = sent.effects.filterIsInstance<ThreadEffectV2.SendReply>().single().draft

        assertEquals("Q", draft.poll?.question)
        assertEquals(1, draft.poll?.minSelections)
        assertEquals(2, draft.poll?.maxSelections)
        assertEquals(PollChartType.Pie, draft.poll?.chartType)

        val tieba = threadState().copy(composer = ComposerStateV2(expanded = true, text = "正文"))
        val refused = ThreadReducerV2.reduce(
            tieba,
            ThreadEventV2.ComposerPollChanged(PostPollDraft("Q", listOf("A", "B")).let {
                ComposePollV2(question = it.question, options = it.options)
            }),
        ).state
        assertNull(refused.composer.poll)
    }

    @Test
    fun previewAndFullscreenAreDisplayOnlyAndFrozenWhileSending() {
        val base = threadState().copy(composer = ComposerStateV2(expanded = true, text = "正文"))

        val preview = ThreadReducerV2.reduce(base, ThreadEventV2.ToggleComposerPreview).state
        val fullscreen = ThreadReducerV2.reduce(preview, ThreadEventV2.ToggleComposerFullscreen).state
        assertEquals("正文", fullscreen.composer.text)
        assertTrue(fullscreen.composer.previewOpen && fullscreen.composer.fullscreen)

        val sending = base.copy(composer = base.composer.copy(sending = true))
        val frozen = ThreadReducerV2.reduce(sending, ThreadEventV2.ToggleComposerPreview).state
        assertFalse(frozen.composer.previewOpen)

        // Preview never posts: neither the button nor Ctrl+Enter may send the rendered draft.
        val previewing = base.copy(composer = base.composer.copy(previewOpen = true))
        val refused = ThreadReducerV2.reduce(
            ThreadReducerV2.reduce(previewing, ThreadEventV2.SendReply).state,
            ThreadEventV2.SendReply,
        )
        assertTrue(refused.effects.none { it is ThreadEffectV2.SendReply })
        assertFalse(refused.state.composer.sending)
        assertEquals("正文", refused.state.composer.text)
    }

    @Test
    fun peopleAndTagsQueryOnlyWhereTheDialectDeclaresThem() {
        val capable = threadState(
            capabilities = PreviewDiscourseCapabilities.copy(
                composerMarkup = ComposerMarkup.Markdown,
                search = SearchCapabilities(remote = true, mentionValidation = true, tagAutocomplete = true),
            ),
        )
        val people = ThreadReducerV2.reduce(
            capable,
            ThreadEventV2.ComposerPeopleQueryChanged("ali"),
        )
        assertEquals("ali", people.state.composer.peopleQuery)
        assertTrue(people.effects.any { it is ThreadEffectV2.SearchComposerPeople })

        val tags = ThreadReducerV2.reduce(
            capable,
            ThreadEventV2.ComposerTagQueryChanged("kotlin"),
        )
        assertTrue(tags.effects.any { it is ThreadEffectV2.SearchComposerTags })

        val plain = ThreadReducerV2.reduce(
            threadState(),
            ThreadEventV2.ComposerPeopleQueryChanged("ali"),
        )
        assertTrue(plain.effects.isEmpty())
        assertEquals("", plain.state.composer.peopleQuery)
    }

    @Test
    fun phrasesLoadEditAndSurviveASentReply() {
        val library = ComposerPhraseLibraryV2.Default.add("晚上好")
        val base = threadState().copy(composer = ComposerStateV2(expanded = true, text = "正文"))

        val changed = ThreadReducerV2.reduce(
            base,
            ThreadEventV2.ComposerPhrasesChanged(library),
        )
        assertEquals(library, changed.state.composer.phrases)
        assertEquals(
            listOf<ThreadEffectV2>(ThreadEffectV2.SaveComposerPhrases(library)),
            changed.effects,
        )

        val sent = ThreadReducerV2.reduce(changed.state, ThreadEventV2.SendSucceeded(null)).state
        assertEquals(library, sent.composer.phrases, "the reader's phrases outlive one reply")
        assertEquals("", sent.composer.text)
    }
}
