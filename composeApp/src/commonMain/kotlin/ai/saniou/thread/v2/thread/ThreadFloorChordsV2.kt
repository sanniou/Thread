package ai.saniou.thread.v2.thread

import androidx.compose.ui.input.key.Key

/**
 * The focused floor's single-key actions.
 *
 * Extracted from [threadShortcutsV2] so "an unavailable action stays inert" is a pure
 * function of the state and a key, testable without a composed page. Every branch is gated by
 * the same condition that decides whether the matching button exists: a floor that cannot be
 * edited has no `E`, a source without boosts has no `B`, and a post the server refuses to
 * delete has no `D`/`Shift+1`.
 *
 * Returning `null` means "not this page's chord": the key bubbles to the shell untouched,
 * which is what inert means here (the alternative — swallowing the key and doing nothing —
 * would make the chord look broken).
 */
internal fun threadFloorChordV2(
    state: ThreadStateV2,
    key: Key,
    shift: Boolean = false,
    ctrl: Boolean = false,
    alt: Boolean = false,
): ThreadEventV2? {
    if (ctrl || alt) return null
    val post = state.focusPostId?.let(state::post) ?: return null
    // A deleted floor keeps its place in the stream but has no body to answer, quote or save.
    if (post.isDeleted) return null
    return when {
        key == Key.R && shift -> share(post, state)
        key == Key.R && !shift -> if (state.canCompose) ThreadEventV2.ReplyTo(post.id) else null
        key == Key.Q && !shift -> if (state.canCompose && state.dialect.supportsQuote) {
            ThreadEventV2.Quote(post.id)
        } else {
            null
        }

        key == Key.L && !shift -> if (state.dialect.supportsLike) ThreadEventV2.ToggleLike(post.id) else null
        key == Key.S && shift -> if (canShareV2(state, post)) ThreadEventV2.CopyPostLink(post.id) else null
        key == Key.S && !shift -> if (state.dialect.supportsSave) ThreadEventV2.ToggleSaved(post.id) else null
        key == Key.B && !shift -> if (state.canAddBoost(post)) ThreadEventV2.OpenBoostComposer(post.id) else null
        key == Key.E && !shift -> if (post.canEdit) ThreadEventV2.EditPost(post.id) else null
        key == Key.D && !shift -> if (post.canDelete) ThreadEventV2.RequestDeletePost(post.id) else null
        key == Key.One && shift -> if (post.canDelete) ThreadEventV2.RequestDeletePost(post.id) else null
        key == Key.F && !shift -> share(post, state)
        else -> null
    }
}

private fun share(post: ThreadPostV2, state: ThreadStateV2): ThreadEventV2? =
    if (canShareV2(state, post)) ThreadEventV2.SharePost(post.id) else null

/**
 * Share and 复制链接 need a real URL.
 *
 * The post's own permalink wins; a source that only delivered the topic link still gets a
 * usable share. When both are blank the chord is inert rather than sharing an empty string.
 */
internal fun canShareV2(state: ThreadStateV2, post: ThreadPostV2): Boolean =
    post.link.isNotBlank() || state.header?.link?.isNotBlank() == true
