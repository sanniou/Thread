package ai.saniou.thread.ui.pages.profile

import ai.saniou.thread.feature.profile.PendingPost

/**
 * What one signed-in staff account can really do with its own moderation queue.
 *
 * The only review surface the connectors expose is the **owner's** queue
 * (`UserProfileConnector.getPendingPosts` → `GET /posts/{u}/pending.json`) plus one write
 * (`withdrawPendingPost` → `DELETE /review/{id}`). No connector lists other people's
 * reviewables and none can approve, reject or edit one, so this contract deliberately has no
 * `approve`/`edit` member: a caller cannot offer a write the connector would refuse.
 *
 * An instance exists only when the server itself said this account is staff
 * (`UserProfile.moderator`/`admin`), the source declares `supportsPendingPosts`, and a
 * `UserProfileConnector` is registered. Anything less resolves to `null`, which is what keeps
 * 举报与审核 out of the settings index.
 */
data class ThreadModerationSupport(
    val sourceId: String,
    /** The identity the queue route is scoped to; the server refuses any other user's. */
    val username: String,
    /** The role the server reported, printed in the panel's own explanation. */
    val staffLabel: String,
    /** Reads the whole queue; the endpoint is unpaged and answers every row at once. */
    val load: suspend () -> Result<List<PendingPost>>,
    /** Withdraws one row by reviewable id. A 404 is already success in the connector. */
    val withdraw: suspend (reviewableId: String) -> Result<Unit>,
) {
    /**
     * False because `PendingPostSerializer` returns `id / raw_text / title / topic_id /
     * category_id / created_at` and nothing else: no author (the queue is self-scoped) and no
     * review reason. Kept as a named fact so the surface explains the gap instead of printing
     * an invented reason or author column.
     */
    val exposesReviewReason: Boolean get() = false
}
