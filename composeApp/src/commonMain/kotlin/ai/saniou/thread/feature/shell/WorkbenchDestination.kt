package ai.saniou.thread.feature.shell

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Bookmarks
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.DynamicFeed
import androidx.compose.material.icons.outlined.Forum
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Inbox
import androidx.compose.ui.graphics.vector.ImageVector

/**
 * The five primary Thread 2.0 destinations plus the conditional Chat entry
 * (spec §4.2). Settings is deliberately **not** a destination: it is the rail
 * footer action and a reading-pane route (`WorkbenchRoutes.Settings`).
 *
 * [id] is a stable, human-readable semantic key (`home`, `channels`, …). It is
 * also the root route key of the destination stack, so it must never be renamed
 * without a migration. No generated hash resource keys are used anywhere in the
 * shell.
 */
enum class WorkbenchDestination(
    val id: String,
    val primary: Boolean,
    val shortcutOrdinal: Int?,
    val icon: ImageVector,
) {
    Home("home", primary = true, shortcutOrdinal = 1, icon = Icons.Outlined.Home),
    Channels("channels", primary = true, shortcutOrdinal = 2, icon = Icons.Outlined.Forum),
    Feed("feed", primary = true, shortcutOrdinal = 3, icon = Icons.Outlined.DynamicFeed),
    Library("library", primary = true, shortcutOrdinal = 4, icon = Icons.Outlined.Bookmarks),
    Inbox("inbox", primary = true, shortcutOrdinal = 5, icon = Icons.Outlined.Inbox),
    Chat("chat", primary = false, shortcutOrdinal = null, icon = Icons.Outlined.ChatBubbleOutline),
    ;

    companion object {
        /** Destinations rendered by the rail/bottom bar in order (Chat included only when supported). */
        val primaryDestinations: List<WorkbenchDestination> = entries.filter { it.primary }

        fun fromId(id: String?): WorkbenchDestination =
            entries.firstOrNull { it.id == id } ?: Home

        /**
         * The five primary destinations in the reader's persisted order.
         *
         * Unknown ids are dropped and missing ones are appended in the authored
         * order, so renaming or retiring a destination can never hide another one.
         * An empty [order] is the authored order.
         */
        fun orderedPrimary(order: List<String> = emptyList()): List<WorkbenchDestination> {
            val chosen = order.mapNotNull { id ->
                primaryDestinations.firstOrNull { it.id == id }
            }.distinct()
            return chosen + primaryDestinations.filterNot { it in chosen }
        }

        /** The rail list for a source: ordered primary entries plus Chat when supported. */
        fun railDestinations(
            chatSupported: Boolean,
            order: List<String> = emptyList(),
        ): List<WorkbenchDestination> =
            orderedPrimary(order).let { primary ->
                if (chatSupported) primary + Chat else primary
            }
    }
}
