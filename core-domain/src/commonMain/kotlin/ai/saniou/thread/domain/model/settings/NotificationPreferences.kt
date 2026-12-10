package ai.saniou.thread.domain.model.settings

import ai.saniou.thread.domain.model.inbox.InboxKind
import kotlinx.serialization.Serializable

/**
 * The reader-facing notification kinds.
 *
 * They mirror the board's six switches. [SYSTEM] is the fallback for a source kind the
 * app does not classify; it also carries announcements and reader-update rows.
 */
@Serializable
enum class NotificationPreferenceCategory { REPLY, MENTION, LIKE, FOLLOW, DIRECT_MESSAGE, SYSTEM }

/**
 * Where a permitted notification is delivered.
 *
 * [IN_APP] keeps the inbox row and the rail badge but never asks the OS to paint a tray
 * bubble; [OFF] suppresses the OS surface as well. Inbox rows are written by the sync
 * regardless of this value — delivery is a presentation choice, not a sync switch.
 */
@Serializable
enum class NotificationDelivery { IN_APP, SYSTEM_NOTIFICATION, OFF }

/**
 * Per-category notification preferences.
 *
 * [disabledCategories] is a deny-list, so a category added in a later release is enabled
 * for an existing document instead of silently disappearing. Default delivery is the OS
 * surface, matching the pre-preference behavior of the inbox notification.
 */
@Serializable
data class NotificationPreferences(
    val disabledCategories: Set<NotificationPreferenceCategory> = emptySet(),
    val delivery: NotificationDelivery = NotificationDelivery.SYSTEM_NOTIFICATION,
) {
    fun isCategoryEnabled(category: NotificationPreferenceCategory): Boolean =
        category !in disabledCategories

    /**
     * True only when the OS may paint a tray notification for [category].
     *
     * A null category means the source could not classify the delta (an aggregate-only
     * summary); delivery still gates it, but no category deny-list applies.
     */
    fun allowsSystemNotification(category: NotificationPreferenceCategory? = null): Boolean =
        delivery == NotificationDelivery.SYSTEM_NOTIFICATION &&
            (category == null || isCategoryEnabled(category))

    fun withCategory(category: NotificationPreferenceCategory, enabled: Boolean): NotificationPreferences =
        copy(
            disabledCategories = if (enabled) {
                disabledCategories - category
            } else {
                disabledCategories + category
            },
        )

    companion object {
        const val SETTINGS_KEY = "notification_preferences_v1"

        val Default = NotificationPreferences()
    }
}

/** Maps one stored inbox row kind onto the switch the reader sees in Settings. */
fun notificationPreferenceCategoryOf(kind: InboxKind): NotificationPreferenceCategory = when (kind) {
    InboxKind.REPLY, InboxKind.BOOKMARK_REMINDER -> NotificationPreferenceCategory.REPLY
    InboxKind.MENTION -> NotificationPreferenceCategory.MENTION
    InboxKind.LIKE, InboxKind.REACTION, InboxKind.BOOST -> NotificationPreferenceCategory.LIKE
    InboxKind.SUBSCRIPTION_UPDATE -> NotificationPreferenceCategory.FOLLOW
    InboxKind.CHAT -> NotificationPreferenceCategory.DIRECT_MESSAGE
    InboxKind.ANNOUNCEMENT, InboxKind.READER_UPDATE, InboxKind.SYSTEM ->
        NotificationPreferenceCategory.SYSTEM
}
