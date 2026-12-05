package ai.saniou.thread.v2.social

import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow

/**
 * Carries a real interaction result from the surface that performed it to every
 * other surface showing the same post.
 *
 * The timeline row and the reading pane are two separate stores on two separate
 * routes; the repository already persists the server's answer, so the only thing
 * missing was a way for the other store to hear about it. Without this, liking a
 * post inside the reading pane left the timeline row showing the old count until
 * a refresh.
 *
 * Deliberately tiny: one payload type, no replay, and no state of its own — a
 * subscriber that is not mounted simply misses the event and re-reads the cache
 * when it mounts. Only *successful* repository results are published, so a
 * rollback never leaks into another surface.
 */
class SocialInteractionBusV2 {

    private val events = MutableSharedFlow<SocialPostV2>(
        replay = 0,
        extraBufferCapacity = 16,
    )

    val updates: SharedFlow<SocialPostV2> = events.asSharedFlow()

    /** Publishes one server-confirmed post. Never throws when nobody is listening. */
    fun publish(post: SocialPostV2) {
        events.tryEmit(post)
    }

    companion object {
        /**
         * A bus nobody else shares: previews and isolated screens stay
         * self-contained. Deliberately a *factory*, not a shared singleton — two
         * screens that each default to "detached" must not end up talking to each
         * other, which a single instance would silently do.
         */
        fun detached(): SocialInteractionBusV2 = SocialInteractionBusV2()
    }
}
