package ai.saniou.thread.v2.shell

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
 * v2 shell.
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

        /** The rail list for a source: 5 primary entries plus Chat when the source supports it. */
        fun railDestinations(chatSupported: Boolean): List<WorkbenchDestination> =
            entries.filter { it.primary || (it == Chat && chatSupported) }
    }
}
