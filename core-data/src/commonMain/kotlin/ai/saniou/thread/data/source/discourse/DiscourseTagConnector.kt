package ai.saniou.thread.data.source.discourse

import ai.saniou.thread.data.source.discourse.remote.dto.DiscourseCurrentSessionResponse
import ai.saniou.thread.domain.model.forum.TopicNotificationLevel
import ai.saniou.thread.domain.source.TagConnector
import ai.saniou.thread.network.SaniouResult

/**
 * Discourse tag subscription and the signed-in account's staff flag.
 *
 * Both come from the reference's own routes:
 * - `GET /tag/{tag}/notifications.json` → `{tag_notification: {notification_level}}`
 *   (CFluxDo `lib/services/discourse/_categories.dart:151-158`);
 * - `PUT /tag/{tag}/notifications.json` with `tag_notification[notification_level]`
 *   (`_categories.dart:162-174`, `TagsController#update_notifications`);
 * - staff from `GET /session/current.json` (`CurrentUserSerializer` serializes `admin`/`moderator`;
 *   Discourse's composer sets `canWhisper = currentUser.staff`).
 */
internal class DiscourseTagConnector(
    private val context: DiscourseConnectorContext,
) : TagConnector {
    override val sourceId: String get() = context.sourceId

    /** One session read per connector, so a thread load does not probe staff per page. */
    private var staff: Boolean? = null

    override suspend fun notificationLevel(tag: String): Result<TopicNotificationLevel> =
        discourseCall { context.api.getTagNotification(tag) }.mapCatching { response ->
            TopicNotificationLevel.fromApiValue(response.tagNotification.notificationLevel)
                ?: TopicNotificationLevel.REGULAR
        }

    override suspend fun setNotificationLevel(
        tag: String,
        level: TopicNotificationLevel,
    ): Result<Unit> = discourseCall {
        context.api.setTagNotificationLevel(tag, level.apiValue)
    }.map { }

    override suspend fun isCurrentUserStaff(): Result<Boolean> {
        staff?.let { return Result.success(it) }
        return discourseCall { context.api.getCurrentSession() }
            .map { session -> session.staff() }
            .onSuccess { resolved -> staff = resolved }
    }

    private fun DiscourseCurrentSessionResponse.staff(): Boolean {
        val user = currentUser ?: return false
        return user.admin || user.moderator
    }
}
