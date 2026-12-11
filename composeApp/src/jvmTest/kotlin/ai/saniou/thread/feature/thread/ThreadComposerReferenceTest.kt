package ai.saniou.thread.feature.thread

import ai.saniou.coreui.components.theme.ThreadSource
import ai.saniou.thread.domain.model.SourceCapabilities
import ai.saniou.thread.feature.dialect.threadDialect
import ai.saniou.thread.feature.preview.PreviewTiebaCapabilities
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * G5a: a reference dialect (NMB) has no per-post reply field and no `@` mention. Answering or
 * quoting a post must anchor the `>>No.<id>` reference in the body (the connector writes the
 * prefix from `quotePostId`), and the dock chip names that reference instead of a placeholder
 * author name. Tieba keeps `@name` and its `#N` quote caption.
 */
class ThreadComposerReferenceTest {

    private val nmbCapabilities = SourceCapabilities(
        supportsReplies = true,
        supportsPagination = true,
        hasPageJump = true,
        authorIdentityIsId = true,
        supportsAuthorAvatars = false,
        quotesByReference = true,
        usesPlaceholderSentinels = true,
    )

    private val nmbHeader = ThreadHeader(
        topicId = "1001",
        sourceId = "nmb",
        sourceName = "A岛",
        accent = ThreadSource.Nmbxd,
    )

    private fun nmbPost(
        id: String = "12345",
        kind: PostKind = PostKind.Reply,
        floor: Long = 0,
        postLabel: String? = "No.12345",
    ) = ThreadPost(
        id = id,
        topicId = "1001",
        kind = kind,
        floor = floor,
        postLabel = postLabel,
        authorId = "hash-12345",
        authorName = "hash-12345",
        body = "正文",
    )

    private fun nmbState(vararg posts: ThreadPost) = ThreadState(
        header = nmbHeader,
        dialect = threadDialect(nmbCapabilities),
        posts = posts.toList(),
    )

    @Test
    fun replyingToAnNmbPostAnchorsTheReferenceAndNamesIt() {
        val state = nmbState(nmbPost())
        val composer = ThreadReducer.reduce(state, ThreadEvent.ReplyTo("12345")).state.composer

        assertEquals("12345", composer.quotePostId, "the connector writes >>No.12345 from this id")
        assertNull(composer.replyToName, "NMB has no @mention to carry a name")
        assertEquals("引用 No.12345", composer.quoteLabel)
    }

    @Test
    fun quotingAnNmbPostUsesTheReferenceCaption() {
        val state = nmbState(nmbPost())
        val composer = ThreadReducer.reduce(state, ThreadEvent.Quote("12345")).state.composer

        assertEquals("12345", composer.quotePostId)
        assertNull(composer.replyToName)
        assertEquals("引用 No.12345", composer.quoteLabel)
    }

    @Test
    fun quotingTheNmbOpReferencesTheThreadIdNotThePresentedRowId() {
        val op = nmbPost(id = "op-1001", kind = PostKind.Original, postLabel = "No.1001")
        val composer = ThreadReducer.reduce(nmbState(op), ThreadEvent.Quote("op-1001")).state.composer

        assertEquals("引用 No.1001", composer.quoteLabel)
        assertEquals("op-1001", composer.quotePostId)
        // The send adapter resolves `op-<topicId>` to the server thread id before the
        // connector prefixes `>>No.<id>`; a plain reply to the OP carries no reference.
        val plain = ThreadReducer.reduce(nmbState(op), ThreadEvent.ReplyTo("op-1001")).state.composer
        assertNull(plain.quotePostId)
        assertNull(plain.quoteLabel)
    }

    @Test
    fun sendingAnNmbQuoteCarriesTheReferenceInTheDraftBodyTarget() {
        val state = nmbState(nmbPost()).copy(
            composer = ComposerState(text = "回复内容"),
        )
        val composer = ThreadReducer.reduce(state, ThreadEvent.Quote("12345")).state.composer
        val sent = ThreadReducer.reduce(
            state.copy(composer = composer),
            ThreadEvent.SendReply,
        )
        val effect = sent.effects.filterIsInstance<ThreadEffect.SendReply>().single()

        assertEquals("12345", effect.draft.quotePostId)
        assertNull(effect.draft.replyToPostId, "NMB has no sub-reply field, so nothing may be sent there")
        assertNull(effect.draft.authorName.takeIf { it.isNotBlank() }, "no @name field is sent")
        assertTrue(effect.draft.text.isNotBlank())
    }

    @Test
    fun tiebaReplyingAndQuotingKeepTheNameMention() {
        val post = ThreadPost(
            id = "r2",
            topicId = "2002",
            kind = PostKind.Reply,
            floor = 2,
            authorId = "uid-2",
            authorName = "吧友乙",
            body = "正文",
        )
        val state = ThreadState(
            header = ThreadHeader(
                topicId = "2002",
                sourceId = "tieba",
                sourceName = "贴吧",
                accent = ThreadSource.Tieba,
            ),
            dialect = threadDialect(PreviewTiebaCapabilities),
            posts = listOf(post),
        )

        val replying = ThreadReducer.reduce(state, ThreadEvent.ReplyTo("r2")).state.composer
        assertEquals("吧友乙", replying.replyToName)
        assertEquals("r2", replying.quotePostId)
        assertNull(replying.quoteLabel)

        val quoting = ThreadReducer.reduce(state, ThreadEvent.Quote("r2")).state.composer
        assertEquals("吧友乙", quoting.replyToName)
        assertEquals("吧友乙 · #2", quoting.quoteLabel)
    }
}
