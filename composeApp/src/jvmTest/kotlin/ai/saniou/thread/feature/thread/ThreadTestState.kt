package ai.saniou.thread.feature.thread

import ai.saniou.thread.domain.model.SourceCapabilities
import ai.saniou.thread.domain.paging.JumpAccuracy
import ai.saniou.thread.domain.paging.JumpCapability
import ai.saniou.thread.domain.paging.JumpTarget
import ai.saniou.thread.feature.dialect.threadDialect
import ai.saniou.thread.feature.preview.PreviewTiebaCapabilities
import ai.saniou.thread.feature.preview.previewHeader
import ai.saniou.thread.feature.preview.previewPosts

/**
 * The thread state every reducer test starts from.
 *
 * Shared by the read/slice suite and the composer suite so a capability change is made in
 * one place instead of drifting between two copies of the fixture.
 */
internal fun threadState(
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
    firstUnreadPostId = posts.getOrNull(1)?.id,
)

/** Tieba/NMB take exactly one file; Discourse takes a bounded list. */
internal val multiFileThreadCapabilities: SourceCapabilities = PreviewTiebaCapabilities.copy(
    supportsMultipleAttachments = true,
    maxAttachmentsPerPost = 3,
)
