package ai.saniou.thread.feature.thread

import ai.saniou.thread.domain.model.forum.PollChartType
import ai.saniou.thread.domain.model.forum.PostAttachment
import ai.saniou.thread.domain.model.forum.PostPollDraft
import ai.saniou.thread.feature.compose.ComposeAttachment
import ai.saniou.thread.feature.compose.ComposePoll
import ai.saniou.thread.feature.compose.ComposerPhraseLibrary
import ai.saniou.thread.feature.preview.PreviewDiscourseCapabilities
import ai.saniou.thread.domain.model.ComposerMarkup
import ai.saniou.thread.feature.preview.PreviewTiebaCapabilities
import ai.saniou.thread.feature.preview.previewPosts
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
 * Split from `ThreadReducerTest` (reads, slicing, jumps, nesting) so each suite stays a
 * readable unit; both drive the same reducer.
 */
class ThreadComposerReducerTest {

    @Test
    fun aNestedReplyTargetIsTheSubReplyAndItsFloorIsTheAnchor() {
        val parent = previewPosts()[1]
        val nested = ThreadNestedReply(
            id = "r2-1",
            authorName = "alice",
            body = "楼中楼",
            depth = 0,
        )
        val state = threadState(
            capabilities = PreviewTiebaCapabilities.copy(supportsReplies = true),
            posts = listOf(
                previewPosts()[0],
                parent.copy(nestedReplies = listOf(nested)),
            ),
        )

        val targeted = ThreadReducer.reduce(state, ThreadEvent.ReplyTo(nested.id)).state
        assertEquals(nested.id, targeted.composer.replyToPostId)
        assertEquals("alice", targeted.composer.replyToName)
        // Tieba needs the pair: the 楼中楼 target plus the floor it hangs under.
        assertEquals(parent.id, targeted.composer.quotePostId)

        val sending = ThreadReducer.reduce(
            targeted.copy(composer = targeted.composer.copy(text = "收到")),
            ThreadEvent.SendReply,
        )
        val draft = sending.effects.filterIsInstance<ThreadEffect.SendReply>().single().draft
        assertEquals(nested.id, draft.replyToPostId)
        assertEquals(parent.id, draft.quotePostId)
    }

    /**
     * A reply to a floor is not a 楼中楼: the floor itself is the anchor the connectors thread
     * by, so it must not travel in the sub-reply slot (which would send its id as `sub_post_id`).
     */
    @Test
    fun aFloorReplyAnchorsOnThatFloorAndSendsNoSubReplyTarget() {
        val floor = previewPosts()[1]
        val state = threadState(
            capabilities = PreviewTiebaCapabilities.copy(supportsReplies = true),
            posts = previewPosts(),
        )

        val targeted = ThreadReducer.reduce(state, ThreadEvent.ReplyTo(floor.id)).state
        assertEquals(floor.id, targeted.composer.quotePostId)
        assertNull(targeted.composer.replyToPostId)
        assertEquals(floor.authorName, targeted.composer.replyToName)

        val sending = ThreadReducer.reduce(
            targeted.copy(composer = targeted.composer.copy(text = "回复这层")),
            ThreadEvent.SendReply,
        )
        val draft = sending.effects.filterIsInstance<ThreadEffect.SendReply>().single().draft
        assertEquals(floor.id, draft.quotePostId)
        assertNull(draft.replyToPostId)
    }

    @Test
    fun aWatermarkCapableThreadStartsWithTheReferenceDefault() {
        val on = ai.saniou.thread.feature.threadInitialState(
            topicId = "t1",
            sourceId = "nmb",
            sourceName = "NMB",
            accent = ai.saniou.coreui.components.theme.ThreadSource.Nmbxd,
            capabilities = ai.saniou.thread.domain.model.SourceCapabilities(
                supportsWatermark = true,
            ),
        )
        assertTrue(on.composer.water)

        val off = ai.saniou.thread.feature.threadInitialState(
            topicId = "t1",
            sourceId = "discourse",
            sourceName = "Linux.do",
            accent = ai.saniou.coreui.components.theme.ThreadSource.Discourse,
            capabilities = PreviewDiscourseCapabilities,
        )
        assertFalse(off.composer.water)
    }

    @Test
    fun anAttachmentIsPickedRemovedAndCarriedIntoTheReply() {
        val attachment = PostAttachment("pic.png", byteArrayOf(1), "image/png")
        val empty = threadState().copy(composer = ComposerState(expanded = true, text = "看图"))
        val open = ThreadReducer.reduce(empty, ThreadEvent.OpenAttachments)
        assertEquals(listOf(ThreadEffect.PickAttachment), open.effects)

        val picked = ThreadReducer.reduce(
            open.state,
            ThreadEvent.AttachmentPicked(attachment),
        ).state
        assertEquals(attachment, picked.composer.attachment)

        val sent = ThreadReducer.reduce(picked, ThreadEvent.SendReply)
        val draft = sent.effects.filterIsInstance<ThreadEffect.SendReply>().single()
        assertEquals(attachment, draft.draft.attachment)

        val removed = ThreadReducer.reduce(picked, ThreadEvent.AttachmentRemoved(0)).state
        assertEquals(null, removed.composer.attachment)
    }

    @Test
    fun anImageOnlyReplyIsSendable() {
        val imageOnly = threadState().copy(
            composer = ComposerState(
                expanded = true,
                attachments = listOf(
                    ComposeAttachment(PostAttachment("pic.png", byteArrayOf(1), "image/png")),
                ),
            ),
        )

        val reduction = ThreadReducer.reduce(imageOnly, ThreadEvent.SendReply)

        assertTrue(reduction.effects.any { it is ThreadEffect.SendReply })
        assertTrue(reduction.state.composer.sending)
    }

    private fun deletedFloor() = ThreadPost(
        id = "p9",
        topicId = "1001",
        kind = PostKind.Reply,
        floor = 9,
        authorName = "alice",
        body = "gone",
        isDeleted = true,
        canRecover = true,
    )

    @Test
    fun aDeletedFloorOffersRecoverAndClearsTheFlagWhenTheServerAccepts() {
        val base = threadState(posts = previewPosts() + deletedFloor())
        val requested = ThreadReducer.reduce(base, ThreadEvent.RecoverPost("p9"))

        assertEquals(setOf("p9"), requested.state.recoveringPostIds)
        assertEquals(
            ThreadEffect.RecoverPost("p9"),
            requested.effects.filterIsInstance<ThreadEffect.RecoverPost>().single(),
        )

        val settled = ThreadReducer.reduce(
            requested.state,
            ThreadEvent.RecoverSettled("p9"),
        )
        assertTrue(settled.state.recoveringPostIds.isEmpty())
        val restored = settled.state.post("p9")
        assertFalse(restored!!.isDeleted)
        assertFalse(restored.canRecover, "a restored floor cannot be restored twice")
    }

    @Test
    fun aFailedRecoverKeepsTheFloorDeleted() {
        val base = threadState(posts = previewPosts() + deletedFloor())
        val requested = ThreadReducer.reduce(base, ThreadEvent.RecoverPost("p9"))
        val failed = ThreadReducer.reduce(
            requested.state,
            ThreadEvent.RecoverSettled("p9", "没有权限"),
        )

        assertTrue(failed.state.recoveringPostIds.isEmpty())
        assertTrue(failed.state.post("p9")!!.isDeleted)
        assertEquals("没有权限", failed.effects.filterIsInstance<ThreadEffect.Notify>().single().message)
    }

    @Test
    fun recoverIsRefusedForAFloorTheServerDidNotMarkRecoverable() {
        val plain = deletedFloor().copy(canRecover = false)
        val reduction = ThreadReducer.reduce(
            threadState(posts = previewPosts() + plain),
            ThreadEvent.RecoverPost("p9"),
        )
        assertTrue(reduction.effects.none { it is ThreadEffect.RecoverPost })
        assertTrue(reduction.state.recoveringPostIds.isEmpty())
    }

    @Test
    fun sendSuccessDiscardsTheStoredDraft() {
        val state = threadState().copy(composer = ComposerState(expanded = true, text = "hello"))
        val reduction = ThreadReducer.reduce(state, ThreadEvent.SendSucceeded(null))

        assertEquals("", reduction.state.composer.text)
        val discard = reduction.effects.filterIsInstance<ThreadEffect.DiscardDraft>().single()
        assertEquals(state.header!!.topicId, discard.topicId)
    }

    @Test
    fun aSingleFileSourceRefusesTheSecondPickWithTheRealLimit() {
        val first = PostAttachment("a.png", byteArrayOf(1), "image/png")
        val second = PostAttachment("b.png", byteArrayOf(2), "image/png")
        val state = threadState().copy(composer = ComposerState(expanded = true, text = "看图"))

        val picked = ThreadReducer.reduce(state, ThreadEvent.AttachmentPicked(first)).state
        val refused = ThreadReducer.reduce(picked, ThreadEvent.AttachmentPicked(second)).state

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
            .copy(composer = ComposerState(expanded = true, text = "看图"))

        val two = ThreadReducer.reduce(
            ThreadReducer.reduce(base, ThreadEvent.AttachmentPicked(a)).state,
            ThreadEvent.AttachmentPicked(b),
        ).state
        assertEquals(listOf(a, b), two.composer.attachments.map { it.attachment })

        val duplicate = ThreadReducer.reduce(
            two,
            ThreadEvent.AttachmentPicked(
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
            composer = ComposerState(
                expanded = true,
                text = "看图",
                attachments = listOf(
                    ComposeAttachment(a, failed = true),
                    ComposeAttachment(b),
                ),
            ),
        )

        val retried = ThreadReducer.reduce(base, ThreadEvent.AttachmentRetried(0)).state
        assertFalse(retried.composer.attachments[0].failed)
        assertFalse(retried.composer.attachments[1].failed, "the healthy chip is untouched")

        val failed = ThreadReducer.reduce(retried, ThreadEvent.SendFailed("上传失败：413")).state
        assertTrue(failed.composer.attachments.all { it.failed })
        assertEquals("上传失败：413", failed.composer.error)
        assertEquals("看图", failed.composer.text, "a failed upload must keep the draft")
        assertFalse(failed.composer.sending)
    }

    @Test
    fun theWarningGateStopsTheReplyAndConfirmingSendsItOnce() {
        val capabilities = PreviewTiebaCapabilities.copy(requiresPostWarning = true)
        val base = threadState(capabilities = capabilities)
            .copy(composer = ComposerState(expanded = true, text = "正文"))

        val blocked = ThreadReducer.reduce(base, ThreadEvent.SendReply)
        assertTrue(blocked.state.composer.warningOpen)
        assertTrue(blocked.effects.none { it is ThreadEffect.SendReply })

        val confirmed = ThreadReducer.reduce(
            blocked.state,
            ThreadEvent.ComposerWarningConfirmed,
        )
        assertTrue(confirmed.state.composer.warningAcknowledged)
        assertFalse(confirmed.state.composer.warningOpen)
        assertEquals(
            1,
            confirmed.effects.count { it is ThreadEffect.SendReply },
        )

        val dismissed = ThreadReducer.reduce(
            blocked.state,
            ThreadEvent.ComposerWarningDismissed,
        ).state
        assertFalse(dismissed.composer.warningOpen)
        assertFalse(dismissed.composer.warningAcknowledged)
    }

    @Test
    fun waterAndAnonymousAuthorRideTheReplyWhereTheDialectDeclaresThem() {
        val capabilities = PreviewTiebaCapabilities.copy(
            supportsWatermark = true,
            supportsOriginalImage = true,
            supportsAnonymousAuthor = true,
        )
        val base = threadState(capabilities = capabilities)
            .copy(composer = ComposerState(expanded = true, text = "正文"))

        val withOptions = ThreadReducer.reduce(
            ThreadReducer.reduce(
                ThreadReducer.reduce(base, ThreadEvent.ComposerWaterChanged(true)).state,
                ThreadEvent.ComposerOriginalChanged(true),
            ).state,
            ThreadEvent.ComposerAuthorChanged(" 路人甲 "),
        ).state
        val sent = ThreadReducer.reduce(withOptions, ThreadEvent.SendReply)
        val draft = sent.effects.filterIsInstance<ThreadEffect.SendReply>().single().draft

        assertTrue(draft.water)
        assertTrue(draft.original)
        assertEquals("路人甲", draft.authorName)

        val plain = threadState().copy(composer = ComposerState(expanded = true, text = "正文"))
        val ignored = ThreadReducer.reduce(
            ThreadReducer.reduce(
                ThreadReducer.reduce(plain, ThreadEvent.ComposerWaterChanged(true)).state,
                ThreadEvent.ComposerOriginalChanged(true),
            ).state,
            ThreadEvent.ComposerAuthorChanged("名字"),
        ).state
        assertFalse(ignored.composer.water)
        assertFalse(ignored.composer.original)
        assertEquals("", ignored.composer.authorName)
    }

    @Test
    fun aReplyPollIsForwardedOnlyWhereTheDialectAllowsIt() {
        val poll = ComposePoll(
            question = "Q",
            options = listOf("A", "B"),
            multiple = true,
            minSelections = 1,
            maxSelections = 2,
            chartType = PollChartType.Pie,
        )
        val capable = threadState(capabilities = PreviewDiscourseCapabilities)
            .copy(composer = ComposerState(expanded = true, text = "正文"))
        val withPoll = ThreadReducer.reduce(
            capable,
            ThreadEvent.ComposerPollChanged(poll),
        ).state
        val sent = ThreadReducer.reduce(withPoll, ThreadEvent.SendReply)
        val draft = sent.effects.filterIsInstance<ThreadEffect.SendReply>().single().draft

        assertEquals("Q", draft.poll?.question)
        assertEquals(1, draft.poll?.minSelections)
        assertEquals(2, draft.poll?.maxSelections)
        assertEquals(PollChartType.Pie, draft.poll?.chartType)

        val tieba = threadState().copy(composer = ComposerState(expanded = true, text = "正文"))
        val refused = ThreadReducer.reduce(
            tieba,
            ThreadEvent.ComposerPollChanged(PostPollDraft("Q", listOf("A", "B")).let {
                ComposePoll(question = it.question, options = it.options)
            }),
        ).state
        assertNull(refused.composer.poll)
    }

    @Test
    fun previewAndFullscreenAreDisplayOnlyAndFrozenWhileSending() {
        val base = threadState().copy(composer = ComposerState(expanded = true, text = "正文"))

        val preview = ThreadReducer.reduce(base, ThreadEvent.ToggleComposerPreview).state
        val fullscreen = ThreadReducer.reduce(preview, ThreadEvent.ToggleComposerFullscreen).state
        assertEquals("正文", fullscreen.composer.text)
        assertTrue(fullscreen.composer.previewOpen && fullscreen.composer.fullscreen)

        val sending = base.copy(composer = base.composer.copy(sending = true))
        val frozen = ThreadReducer.reduce(sending, ThreadEvent.ToggleComposerPreview).state
        assertFalse(frozen.composer.previewOpen)

        // Preview never posts: neither the button nor Ctrl+Enter may send the rendered draft.
        val previewing = base.copy(composer = base.composer.copy(previewOpen = true))
        val refused = ThreadReducer.reduce(
            ThreadReducer.reduce(previewing, ThreadEvent.SendReply).state,
            ThreadEvent.SendReply,
        )
        assertTrue(refused.effects.none { it is ThreadEffect.SendReply })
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
        val people = ThreadReducer.reduce(
            capable,
            ThreadEvent.ComposerPeopleQueryChanged("ali"),
        )
        assertEquals("ali", people.state.composer.peopleQuery)
        assertTrue(people.effects.any { it is ThreadEffect.SearchComposerPeople })

        val tags = ThreadReducer.reduce(
            capable,
            ThreadEvent.ComposerTagQueryChanged("kotlin"),
        )
        assertTrue(tags.effects.any { it is ThreadEffect.SearchComposerTags })

        val plain = ThreadReducer.reduce(
            threadState(),
            ThreadEvent.ComposerPeopleQueryChanged("ali"),
        )
        assertTrue(plain.effects.isEmpty())
        assertEquals("", plain.state.composer.peopleQuery)
    }

    @Test
    fun phrasesLoadEditAndSurviveASentReply() {
        val library = ComposerPhraseLibrary.Default.add("晚上好")
        val base = threadState().copy(composer = ComposerState(expanded = true, text = "正文"))

        val changed = ThreadReducer.reduce(
            base,
            ThreadEvent.ComposerPhrasesChanged(library),
        )
        assertEquals(library, changed.state.composer.phrases)
        assertEquals(
            listOf<ThreadEffect>(ThreadEffect.SaveComposerPhrases(library)),
            changed.effects,
        )

        val sent = ThreadReducer.reduce(changed.state, ThreadEvent.SendSucceeded(null)).state
        assertEquals(library, sent.composer.phrases, "the reader's phrases outlive one reply")
        assertEquals("", sent.composer.text)
    }
}
