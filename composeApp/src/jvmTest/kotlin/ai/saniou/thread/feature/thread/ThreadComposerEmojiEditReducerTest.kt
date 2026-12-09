package ai.saniou.thread.feature.thread

import ai.saniou.thread.domain.model.SourceCapabilities
import ai.saniou.thread.domain.paging.JumpAccuracy
import ai.saniou.thread.domain.paging.JumpCapability
import ai.saniou.thread.domain.paging.JumpTarget
import ai.saniou.thread.feature.dialect.threadDialect
import ai.saniou.thread.feature.preview.PreviewDiscourseCapabilities
import ai.saniou.thread.feature.preview.PreviewTiebaCapabilities
import ai.saniou.thread.feature.preview.previewHeader
import ai.saniou.thread.feature.preview.previewPosts
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Composer emoji panel and in-place edit mode.
 *
 * Both were dead ends before this slice: 表情 emitted `ThreadEffect.OpenEmoji` into a
 * `Unit` dependency default, and 编辑 emitted `OpenEditor` into the same kind of lie. Neither
 * had a test, because a no-op looks exactly like success.
 */
class ThreadComposerEmojiEditReducerTest {

    private fun state(
        capabilities: SourceCapabilities = PreviewTiebaCapabilities,
        posts: List<ThreadPost> = previewPosts(),
    ): ThreadState = ThreadState(
        header = previewHeader(capabilities),
        dialect = threadDialect(capabilities),
        posts = posts,
        phase = ThreadPhase.Ready,
        pageIndex = 1,
        totalPages = 3,
        totalItems = 200,
        jumpCapability = JumpCapability(JumpTarget.POST_NUMBER, JumpAccuracy.NEAREST_PAGE),
        hasNext = true,
    )

    private fun editable(post: ThreadPost = previewPosts()[1]): ThreadPost =
        post.copy(canEdit = true)

    /**
     * Edit mode on a source that actually advertises `supportsPostEditing`.
     *
     * The Tieba preview deliberately does not: there is no Tieba edit endpoint, so a
     * Tieba state can never reach 保存 and must not be used to test it.
     */
    private fun editingState(post: ThreadPost): ThreadState =
        ThreadReducer.reduce(
            state(
                capabilities = PreviewDiscourseCapabilities,
                posts = listOf(previewPosts()[0], post),
            ),
            ThreadEvent.EditPost(post.id),
        ).state

    // ---- 表情 ---------------------------------------------------------------------

    @Test
    fun theEmojiPanelTogglesAndExpandsTheDock() {
        val collapsed = state()
        assertFalse(collapsed.composer.emojiOpen)

        val opened = ThreadReducer.reduce(collapsed, ThreadEvent.ToggleEmojiPicker).state
        assertTrue(opened.composer.emojiOpen, "表情 must open the panel, not emit an effect")
        assertTrue(opened.composer.expanded, "a collapsed dock has no room for the picker")

        val closed = ThreadReducer.reduce(opened, ThreadEvent.ToggleEmojiPicker).state
        assertFalse(closed.composer.emojiOpen)
        assertTrue(closed.composer.expanded, "closing the picker keeps the dock open")
    }

    @Test
    fun thePanelIsPageStateAndNeverAnEffect() {
        val reduction = ThreadReducer.reduce(state(), ThreadEvent.ToggleEmojiPicker)
        assertTrue(
            reduction.effects.isEmpty(),
            "the picker renders inside the dock; no dependency call may be needed",
        )
    }

    @Test
    fun sendingCollapsingAndClearingTheTargetAllCloseThePanel() {
        val open = ThreadReducer.reduce(state(), ThreadEvent.ToggleEmojiPicker).state

        val sent = ThreadReducer.reduce(
            open.copy(composer = open.composer.copy(text = "你好")),
            ThreadEvent.SendReply,
        ).state
        assertFalse(sent.composer.emojiOpen)

        val collapsed = ThreadReducer.reduce(open, ThreadEvent.CollapseComposer).state
        assertFalse(collapsed.composer.emojiOpen)

        val retargeted = ThreadReducer.reduce(
            open.copy(composer = open.composer.copy(replyToPostId = "r2", replyToName = "bob")),
            ThreadEvent.ClearComposerTarget,
        ).state
        assertFalse(retargeted.composer.emojiOpen)
    }

    @Test
    fun anEmojiInsertIsAnOrdinaryDraftChange() {
        val typed = ThreadReducer.reduce(state(), ThreadEvent.DraftChanged("你好 ")).state
        val inserted = ThreadReducer.reduce(
            typed,
            ThreadEvent.DraftChanged(typed.composer.text + "(๑•̀ㅂ•́)و✧"),
        )

        assertEquals("你好 (๑•̀ㅂ•́)و✧", inserted.state.composer.text)
        val save = inserted.effects.filterIsInstance<ThreadEffect.SaveDraft>().single()
        assertEquals(inserted.state.composer.text, save.text)
        assertEquals(DraftStatus.Saving, inserted.state.composer.draftStatus)
    }

    @Test
    fun aSourceWithoutEmoticonTokensStillOffersThePortableKaomojiTab() {
        val plain = SourceCapabilities(supportsReplies = true, supportsPagination = true)

        assertFalse(
            threadDialect(plain).supportsEmoticonTokens,
            "`#(name)` is Tieba's grammar; a generic source must not claim it",
        )
        assertTrue(
            threadDialect(PreviewTiebaCapabilities).supportsEmoticonTokens,
            "Tieba declares the capability",
        )
        // The flag used to be `capabilities.supportsAttachments`, so a site with uploads and
        // no emoticons advertised Tieba tokens (and vice versa). It must not track it.
        assertFalse(
            threadDialect(SourceCapabilities(supportsAttachments = true))
                .supportsEmoticonTokens,
        )
        assertTrue(
            threadDialect(SourceCapabilities(supportsEmoticonTokens = true))
                .supportsEmoticonTokens,
        )
    }

    // ---- 编辑 ---------------------------------------------------------------------

    @Test
    fun editModePrefillsThePostTextWithoutTouchingTheServer() {
        val post = editable()
        val reduction = ThreadReducer.reduce(
            state(
                capabilities = PreviewDiscourseCapabilities,
                posts = listOf(previewPosts()[0], post),
            ),
            ThreadEvent.EditPost(post.id),
        )

        assertEquals(post.id, reduction.state.composer.editingPostId)
        assertTrue(reduction.state.composer.expanded)
        assertEquals(post.body, reduction.state.composer.text)
        assertTrue(reduction.effects.isEmpty(), "entering edit mode is not a server call")
    }

    @Test
    fun anEditedDraftIsNeverPersistedAsAReplyDraft() {
        val post = editable()
        val typed = ThreadReducer.reduce(
            editingState(post),
            ThreadEvent.DraftChanged("改过的正文"),
        )

        assertEquals("改过的正文", typed.state.composer.text)
        assertTrue(
            typed.effects.none { it is ThreadEffect.SaveDraft },
            "the edited body must not be stored under the topic's reply-draft key",
        )
    }

    @Test
    fun savingAnEditEmitsTheEditEffectAndReplacesThePost() {
        val post = editable()
        val typed = ThreadReducer.reduce(
            editingState(post),
            ThreadEvent.DraftChanged("改过的正文"),
        ).state

        val saving = ThreadReducer.reduce(typed, ThreadEvent.SendReply)
        assertTrue(saving.state.composer.sending)
        val effect = saving.effects.filterIsInstance<ThreadEffect.EditPost>().single()
        assertEquals(post.id, effect.postId)
        assertEquals("改过的正文", effect.text)
        assertTrue(
            saving.effects.none { it is ThreadEffect.SendReply },
            "保存 must not create a reply",
        )

        val saved = ThreadReducer.reduce(
            saving.state,
            ThreadEvent.EditSucceeded(post.id, "改过的正文"),
        )
        val replaced = saved.state.post(post.id)
        assertNotNull(replaced)
        assertEquals("改过的正文", replaced.body)
        assertTrue(replaced.edited, "the row must say it was edited")
        assertNull(saved.state.composer.editingPostId)
        assertEquals("", saved.state.composer.text)
        assertTrue(saved.effects.any { it is ThreadEffect.Notify })
    }

    @Test
    fun aFailedEditKeepsTheDraftAndReportsTheServerMessage() {
        val post = editable()
        val typed = ThreadReducer.reduce(
            editingState(post),
            ThreadEvent.DraftChanged("改过的正文"),
        ).state
        val saving = ThreadReducer.reduce(typed, ThreadEvent.SendReply).state

        val failed = ThreadReducer.reduce(
            saving,
            ThreadEvent.EditFailed("您不能编辑该帖子的作者"),
        )

        assertEquals("您不能编辑该帖子的作者", failed.state.composer.error)
        assertEquals("改过的正文", failed.state.composer.text, "a failed save keeps the draft")
        assertEquals(post.id, failed.state.composer.editingPostId, "still in edit mode")
        assertFalse(failed.state.composer.sending)
        assertEquals(post.body, failed.state.post(post.id)!!.body, "the row is untouched")
    }

    @Test
    fun aPostThatIsNotEditableNeverEntersEditMode() {
        // `canEdit` already carries `supportsPostEditing` (see ThreadPresentationMapping),
        // so a source without the capability presents every post with canEdit = false.
        val post = previewPosts()[1].copy(canEdit = false)

        val reduction = ThreadReducer.reduce(
            state(
                capabilities = PreviewDiscourseCapabilities,
                posts = listOf(previewPosts()[0], post),
            ),
            ThreadEvent.EditPost(post.id),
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
        val editing = ThreadReducer.reduce(discourse, ThreadEvent.EditPost(post.id)).state
        val typed = ThreadReducer.reduce(editing, ThreadEvent.DraftChanged("x")).state
        val saving = ThreadReducer.reduce(typed, ThreadEvent.SendReply)

        assertTrue(saving.effects.any { it is ThreadEffect.EditPost })

        // The prefill is the post's body, so "empty" has to be typed away first.
        val cleared = ThreadReducer.reduce(editing, ThreadEvent.DraftChanged("")).state
        val blank = ThreadReducer.reduce(cleared, ThreadEvent.SendReply)
        assertTrue(blank.effects.isEmpty(), "an empty body is refused before the request")
    }

    @Test
    fun cancellingAnEditKeepsTheTypedTextAndLeavesEditMode() {
        val post = editable()
        val typed = ThreadReducer.reduce(
            editingState(post),
            ThreadEvent.DraftChanged("没保存的半截"),
        ).state

        val cancelled = ThreadReducer.reduce(typed, ThreadEvent.CancelEdit).state

        assertNull(cancelled.composer.editingPostId)
        assertEquals("没保存的半截", cancelled.composer.text)
        assertEquals(post.body, cancelled.post(post.id)!!.body)
    }

    @Test
    fun startingAReplyLeavesEditMode() {
        val editing = editingState(editable())

        val replying = ThreadReducer.reduce(editing, ThreadEvent.StartReply).state

        assertNull(replying.composer.editingPostId)
    }

    // ---- 楼中楼回复 ---------------------------------------------------------------

    private fun stateWithNestedReply(): ThreadState {
        val parent = previewPosts().first().copy(
            id = "floor-7",
            nestedReplies = listOf(
                ThreadNestedReply(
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
        val quoted = ThreadReducer.reduce(
            stateWithNestedReply(),
            ThreadEvent.Quote("sub-201"),
        ).state

        assertEquals("sub-201", quoted.composer.quotePostId)
        assertNull(quoted.composer.replyToPostId)
        assertTrue(quoted.composer.expanded)
        assertTrue(quoted.composer.quoteLabel?.contains("楼中楼用户") == true)
    }

    @Test
    fun quotingAnUnknownIdIsANoOp() {
        val before = stateWithNestedReply()

        val after = ThreadReducer.reduce(before, ThreadEvent.Quote("missing")).state

        assertEquals(before.composer, after.composer)
    }
}
