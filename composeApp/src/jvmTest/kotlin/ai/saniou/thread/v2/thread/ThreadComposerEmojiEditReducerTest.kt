package ai.saniou.thread.v2.thread

import ai.saniou.thread.domain.model.SourceCapabilities
import ai.saniou.thread.domain.paging.JumpAccuracy
import ai.saniou.thread.domain.paging.JumpCapability
import ai.saniou.thread.domain.paging.JumpTarget
import ai.saniou.thread.v2.dialect.threadDialectV2
import ai.saniou.thread.v2.preview.PreviewDiscourseCapabilities
import ai.saniou.thread.v2.preview.PreviewTiebaCapabilities
import ai.saniou.thread.v2.preview.previewHeader
import ai.saniou.thread.v2.preview.previewPosts
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Composer emoji panel and in-place edit mode.
 *
 * Both were dead ends before this slice: 表情 emitted `ThreadEffectV2.OpenEmoji` into a
 * `Unit` dependency default, and 编辑 emitted `OpenEditor` into the same kind of lie. Neither
 * had a test, because a no-op looks exactly like success.
 */
class ThreadComposerEmojiEditReducerTest {

    private fun state(
        capabilities: SourceCapabilities = PreviewTiebaCapabilities,
        posts: List<ThreadPostV2> = previewPosts(),
    ): ThreadStateV2 = ThreadStateV2(
        header = previewHeader(capabilities),
        dialect = threadDialectV2(capabilities),
        posts = posts,
        phase = ThreadPhaseV2.Ready,
        pageIndex = 1,
        totalPages = 3,
        totalItems = 200,
        jumpCapability = JumpCapability(JumpTarget.POST_NUMBER, JumpAccuracy.NEAREST_PAGE),
        hasNext = true,
    )

    private fun editable(post: ThreadPostV2 = previewPosts()[1]): ThreadPostV2 =
        post.copy(canEdit = true)

    /**
     * Edit mode on a source that actually advertises `supportsPostEditing`.
     *
     * The Tieba preview deliberately does not: there is no Tieba edit endpoint, so a
     * Tieba state can never reach 保存 and must not be used to test it.
     */
    private fun editingState(post: ThreadPostV2): ThreadStateV2 =
        ThreadReducerV2.reduce(
            state(
                capabilities = PreviewDiscourseCapabilities,
                posts = listOf(previewPosts()[0], post),
            ),
            ThreadEventV2.EditPost(post.id),
        ).state

    // ---- 表情 ---------------------------------------------------------------------

    @Test
    fun theEmojiPanelTogglesAndExpandsTheDock() {
        val collapsed = state()
        assertFalse(collapsed.composer.emojiOpen)

        val opened = ThreadReducerV2.reduce(collapsed, ThreadEventV2.ToggleEmojiPicker).state
        assertTrue(opened.composer.emojiOpen, "表情 must open the panel, not emit an effect")
        assertTrue(opened.composer.expanded, "a collapsed dock has no room for the picker")

        val closed = ThreadReducerV2.reduce(opened, ThreadEventV2.ToggleEmojiPicker).state
        assertFalse(closed.composer.emojiOpen)
        assertTrue(closed.composer.expanded, "closing the picker keeps the dock open")
    }

    @Test
    fun thePanelIsPageStateAndNeverAnEffect() {
        val reduction = ThreadReducerV2.reduce(state(), ThreadEventV2.ToggleEmojiPicker)
        assertTrue(
            reduction.effects.isEmpty(),
            "the picker renders inside the dock; no dependency call may be needed",
        )
    }

    @Test
    fun sendingCollapsingAndClearingTheTargetAllCloseThePanel() {
        val open = ThreadReducerV2.reduce(state(), ThreadEventV2.ToggleEmojiPicker).state

        val sent = ThreadReducerV2.reduce(
            open.copy(composer = open.composer.copy(text = "你好")),
            ThreadEventV2.SendReply,
        ).state
        assertFalse(sent.composer.emojiOpen)

        val collapsed = ThreadReducerV2.reduce(open, ThreadEventV2.CollapseComposer).state
        assertFalse(collapsed.composer.emojiOpen)

        val retargeted = ThreadReducerV2.reduce(
            open.copy(composer = open.composer.copy(replyToPostId = "r2", replyToName = "bob")),
            ThreadEventV2.ClearComposerTarget,
        ).state
        assertFalse(retargeted.composer.emojiOpen)
    }

    @Test
    fun anEmojiInsertIsAnOrdinaryDraftChange() {
        val typed = ThreadReducerV2.reduce(state(), ThreadEventV2.DraftChanged("你好 ")).state
        val inserted = ThreadReducerV2.reduce(
            typed,
            ThreadEventV2.DraftChanged(typed.composer.text + "(๑•̀ㅂ•́)و✧"),
        )

        assertEquals("你好 (๑•̀ㅂ•́)و✧", inserted.state.composer.text)
        val save = inserted.effects.filterIsInstance<ThreadEffectV2.SaveDraft>().single()
        assertEquals(inserted.state.composer.text, save.text)
        assertEquals(DraftStatusV2.Saving, inserted.state.composer.draftStatus)
    }

    @Test
    fun aSourceWithoutEmoticonTokensStillOffersThePortableKaomojiTab() {
        val plain = SourceCapabilities(supportsReplies = true, supportsPagination = true)

        assertFalse(
            threadDialectV2(plain).supportsEmoticonTokens,
            "`#(name)` is Tieba's grammar; a generic source must not claim it",
        )
        assertTrue(
            threadDialectV2(PreviewTiebaCapabilities).supportsEmoticonTokens,
            "Tieba declares the capability",
        )
        // The flag used to be `capabilities.supportsAttachments`, so a site with uploads and
        // no emoticons advertised Tieba tokens (and vice versa). It must not track it.
        assertFalse(
            threadDialectV2(SourceCapabilities(supportsAttachments = true))
                .supportsEmoticonTokens,
        )
        assertTrue(
            threadDialectV2(SourceCapabilities(supportsEmoticonTokens = true))
                .supportsEmoticonTokens,
        )
    }

    // ---- 编辑 ---------------------------------------------------------------------

    @Test
    fun editModePrefillsThePostTextWithoutTouchingTheServer() {
        val post = editable()
        val reduction = ThreadReducerV2.reduce(
            state(
                capabilities = PreviewDiscourseCapabilities,
                posts = listOf(previewPosts()[0], post),
            ),
            ThreadEventV2.EditPost(post.id),
        )

        assertEquals(post.id, reduction.state.composer.editingPostId)
        assertTrue(reduction.state.composer.expanded)
        assertEquals(post.body, reduction.state.composer.text)
        assertTrue(reduction.effects.isEmpty(), "entering edit mode is not a server call")
    }

    @Test
    fun anEditedDraftIsNeverPersistedAsAReplyDraft() {
        val post = editable()
        val typed = ThreadReducerV2.reduce(
            editingState(post),
            ThreadEventV2.DraftChanged("改过的正文"),
        )

        assertEquals("改过的正文", typed.state.composer.text)
        assertTrue(
            typed.effects.none { it is ThreadEffectV2.SaveDraft },
            "the edited body must not be stored under the topic's reply-draft key",
        )
    }

    @Test
    fun savingAnEditEmitsTheEditEffectAndReplacesThePost() {
        val post = editable()
        val typed = ThreadReducerV2.reduce(
            editingState(post),
            ThreadEventV2.DraftChanged("改过的正文"),
        ).state

        val saving = ThreadReducerV2.reduce(typed, ThreadEventV2.SendReply)
        assertTrue(saving.state.composer.sending)
        val effect = saving.effects.filterIsInstance<ThreadEffectV2.EditPost>().single()
        assertEquals(post.id, effect.postId)
        assertEquals("改过的正文", effect.text)
        assertTrue(
            saving.effects.none { it is ThreadEffectV2.SendReply },
            "保存 must not create a reply",
        )

        val saved = ThreadReducerV2.reduce(
            saving.state,
            ThreadEventV2.EditSucceeded(post.id, "改过的正文"),
        )
        val replaced = saved.state.post(post.id)
        assertNotNull(replaced)
        assertEquals("改过的正文", replaced.body)
        assertTrue(replaced.edited, "the row must say it was edited")
        assertNull(saved.state.composer.editingPostId)
        assertEquals("", saved.state.composer.text)
        assertTrue(saved.effects.any { it is ThreadEffectV2.Notify })
    }

    @Test
    fun aFailedEditKeepsTheDraftAndReportsTheServerMessage() {
        val post = editable()
        val typed = ThreadReducerV2.reduce(
            editingState(post),
            ThreadEventV2.DraftChanged("改过的正文"),
        ).state
        val saving = ThreadReducerV2.reduce(typed, ThreadEventV2.SendReply).state

        val failed = ThreadReducerV2.reduce(
            saving,
            ThreadEventV2.EditFailed("您不能编辑该帖子的作者"),
        )

        assertEquals("您不能编辑该帖子的作者", failed.state.composer.error)
        assertEquals("改过的正文", failed.state.composer.text, "a failed save keeps the draft")
        assertEquals(post.id, failed.state.composer.editingPostId, "still in edit mode")
        assertFalse(failed.state.composer.sending)
        assertEquals(post.body, failed.state.post(post.id)!!.body, "the row is untouched")
    }

    @Test
    fun aPostThatIsNotEditableNeverEntersEditMode() {
        // `canEdit` already carries `supportsPostEditing` (see ThreadPresentationMappingV2),
        // so a source without the capability presents every post with canEdit = false.
        val post = previewPosts()[1].copy(canEdit = false)

        val reduction = ThreadReducerV2.reduce(
            state(
                capabilities = PreviewDiscourseCapabilities,
                posts = listOf(previewPosts()[0], post),
            ),
            ThreadEventV2.EditPost(post.id),
        )

        assertNull(reduction.state.composer.editingPostId)
        assertFalse(reduction.state.composer.expanded)
    }

    @Test
    fun theSaveGateIsTheEditCapabilityNotTheComposerCapability() {
        val post = editable()
        val discourse = state(
            capabilities = PreviewDiscourseCapabilities,
            posts = listOf(previewPosts()[0], post),
        )
        val editing = ThreadReducerV2.reduce(discourse, ThreadEventV2.EditPost(post.id)).state
        val typed = ThreadReducerV2.reduce(editing, ThreadEventV2.DraftChanged("x")).state
        val saving = ThreadReducerV2.reduce(typed, ThreadEventV2.SendReply)

        assertTrue(saving.effects.any { it is ThreadEffectV2.EditPost })

        // The prefill is the post's body, so "empty" has to be typed away first.
        val cleared = ThreadReducerV2.reduce(editing, ThreadEventV2.DraftChanged("")).state
        val blank = ThreadReducerV2.reduce(cleared, ThreadEventV2.SendReply)
        assertTrue(blank.effects.isEmpty(), "an empty body is refused before the request")
    }

    @Test
    fun cancellingAnEditKeepsTheTypedTextAndLeavesEditMode() {
        val post = editable()
        val typed = ThreadReducerV2.reduce(
            editingState(post),
            ThreadEventV2.DraftChanged("没保存的半截"),
        ).state

        val cancelled = ThreadReducerV2.reduce(typed, ThreadEventV2.CancelEdit).state

        assertNull(cancelled.composer.editingPostId)
        assertEquals("没保存的半截", cancelled.composer.text)
        assertEquals(post.body, cancelled.post(post.id)!!.body)
    }

    @Test
    fun startingAReplyLeavesEditMode() {
        val editing = editingState(editable())

        val replying = ThreadReducerV2.reduce(editing, ThreadEventV2.StartReply).state

        assertNull(replying.composer.editingPostId)
    }

    // ---- 楼中楼回复 ---------------------------------------------------------------

    private fun stateWithNestedReply(): ThreadStateV2 {
        val parent = previewPosts().first().copy(
            id = "floor-7",
            nestedReplies = listOf(
                ThreadNestedReplyV2(
                    id = "sub-201",
                    authorName = "楼中楼用户",
                    body = "楼中楼内容",
                    depth = 0,
                ),
            ),
            nestedTotal = 1,
            nestedTotalKnown = true,
        )
        return state(posts = listOf(parent))
    }

    @Test
    fun quotingANestedReplyTargetsTheSubPostRatherThanTheFloor() {
        // Tieba addresses a reply to another reply by its sub-post id (`quote_id`/`repostid`);
        // a lookup that only searched `state.posts` would silently do nothing here.
        val quoted = ThreadReducerV2.reduce(
            stateWithNestedReply(),
            ThreadEventV2.Quote("sub-201"),
        ).state

        assertEquals("sub-201", quoted.composer.quotePostId)
        assertNull(quoted.composer.replyToPostId)
        assertTrue(quoted.composer.expanded)
        assertTrue(quoted.composer.quoteLabel?.contains("楼中楼用户") == true)
    }

    @Test
    fun quotingAnUnknownIdIsANoOp() {
        val before = stateWithNestedReply()

        val after = ThreadReducerV2.reduce(before, ThreadEventV2.Quote("missing")).state

        assertEquals(before.composer, after.composer)
    }
}
