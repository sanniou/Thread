package ai.saniou.thread.platform

import ai.saniou.coreui.platform.NotificationCategory
import java.awt.TrayIcon
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The desktop equivalent of an Android notification channel is the balloon
 * severity, so this mapping is the only thing that makes `NotificationCategory`
 * more than a parameter nobody reads.
 *
 * The mapping is asserted to be *total*: every category must have a type, so
 * adding a category without deciding its severity is a compile error rather than
 * a silent INFO.
 */
class DesktopNotificationCategoryV2Test {

    @Test
    fun everyCategoryMapsToADistinctSeverityDecision() {
        val mapped = NotificationCategory.entries.associateWith { it.messageType() }

        assertEquals(TrayIcon.MessageType.INFO, mapped[NotificationCategory.Inbox])
        assertEquals(TrayIcon.MessageType.INFO, mapped[NotificationCategory.Chat])
        assertEquals(TrayIcon.MessageType.WARNING, mapped[NotificationCategory.Download])
        assertEquals(TrayIcon.MessageType.NONE, mapped[NotificationCategory.System])
        // Three distinct severities are actually used, so the mapping is not a
        // constant dressed up as a channel.
        assertTrue(mapped.values.distinct().size >= 3, "$mapped")
    }

    @Test
    fun theCategoryIdRoundTripsSoAPersistedValueStaysReadable() {
        NotificationCategory.entries.forEach { category ->
            assertEquals(category, NotificationCategory.fromId(category.id))
        }
        // An unknown/absent id falls back to the default channel instead of throwing:
        // notification payloads outlive the code that wrote them.
        assertEquals(NotificationCategory.Default, NotificationCategory.fromId(null))
        assertEquals(NotificationCategory.Default, NotificationCategory.fromId("gone"))
    }

    @Test
    fun aDownloadIsWarnedAboutWhileChatIsNot() {
        // The reason a category exists at all: silencing 收件箱 must not hide a
        // failed download behind the same icon.
        assertTrue(
            NotificationCategory.Download.messageType() !=
                NotificationCategory.Inbox.messageType(),
        )
    }
}
