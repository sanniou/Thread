package ai.saniou.thread.app

import ai.saniou.thread.domain.model.workspace.WorkspaceDestination
import ai.saniou.thread.feature.activity.ActivityCenterPage
import ai.saniou.thread.feature.bookmark.BookmarkPage
import ai.saniou.thread.feature.history.HistoryPage
import ai.saniou.thread.feature.inbox.InboxPage
import ai.saniou.thread.feature.operations.OperationsPage
import ai.saniou.thread.feature.search.GlobalSearchPage
import ai.saniou.thread.feature.settings.SyncSettingsPage
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.DynamicFeed
import androidx.compose.material.icons.filled.Forum
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Inbox
import androidx.compose.material.icons.filled.MonitorHeart
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.RssFeed
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.vector.ImageVector
import cafe.adriel.voyager.core.screen.Screen
import org.jetbrains.compose.resources.stringResource
import thread.composeapp.generated.resources.Res
import thread.composeapp.generated.resources.action_bookmark
import thread.composeapp.generated.resources.label_activity
import thread.composeapp.generated.resources.label_activity_short
import thread.composeapp.generated.resources.label_browse_history
import thread.composeapp.generated.resources.label_community
import thread.composeapp.generated.resources.label_inbox
import thread.composeapp.generated.resources.label_reading
import thread.composeapp.generated.resources.s_523e40a074
import thread.composeapp.generated.resources.s_57bd58e6ff
import thread.composeapp.generated.resources.s_7debf9cb03

/** Where a destination sits in the navigation rail; secondary entries render in the rail footer. */
enum class DestinationPlacement { Primary, Secondary }

/**
 * The single navigation contract of the application shell.
 *
 * [entries] order is the navigation order and is intentionally kept stable:
 * the navigation suite derives its positional Ctrl/Cmd+1..9 bindings from the
 * item index, so reordering entries rebinds shortcuts. [shortcutOrdinal] makes
 * that contract explicit and mirrors the labels shown by the command palette.
 * [HISTORY] has no digit binding (the palette shows none either) and therefore
 * stays last in the list; on phones it still appears in the overflow sheet. It
 * used to be reachable only from the palette.
 */
enum class Destination(
    val workspace: WorkspaceDestination,
    val icon: ImageVector,
    val placement: DestinationPlacement,
    val shortcutOrdinal: Int?,
) {
    FORUM(WorkspaceDestination.FORUM, Icons.Default.Forum, DestinationPlacement.Primary, 1),
    READER(WorkspaceDestination.READER, Icons.Default.RssFeed, DestinationPlacement.Primary, 2),
    FEED(WorkspaceDestination.FEED, Icons.Default.DynamicFeed, DestinationPlacement.Primary, 3),
    SEARCH(WorkspaceDestination.SEARCH, Icons.Default.Search, DestinationPlacement.Primary, 4),
    BOOKMARKS(WorkspaceDestination.BOOKMARKS, Icons.Default.Bookmark, DestinationPlacement.Primary, 5),
    INBOX(WorkspaceDestination.INBOX, Icons.Default.Inbox, DestinationPlacement.Primary, 6),
    ACTIVITY(
        WorkspaceDestination.ACTIVITY,
        Icons.Default.NotificationsActive,
        DestinationPlacement.Secondary,
        7,
    ),
    OPERATIONS(
        WorkspaceDestination.OPERATIONS,
        Icons.Default.MonitorHeart,
        DestinationPlacement.Secondary,
        8,
    ),
    SETTINGS(WorkspaceDestination.SETTINGS, Icons.Default.Settings, DestinationPlacement.Secondary, 9),
    HISTORY(
        WorkspaceDestination.HISTORY,
        Icons.Default.History,
        DestinationPlacement.Primary,
        null,
    );

    /** Stable identifier, identical to the persisted [WorkspaceDestination.key]. */
    val id: String get() = workspace.key

    @Composable
    fun title(): String = stringResource(
        when (this) {
            FORUM -> Res.string.label_community
            READER -> Res.string.label_reading
            FEED -> Res.string.label_activity
            SEARCH -> Res.string.s_523e40a074
            BOOKMARKS -> Res.string.action_bookmark
            INBOX -> Res.string.label_inbox
            ACTIVITY -> Res.string.label_activity_short
            OPERATIONS -> Res.string.s_57bd58e6ff
            SETTINGS -> Res.string.s_7debf9cb03
            HISTORY -> Res.string.label_browse_history
        },
    )

    /** Root screen of the destination; detail routes remain pushed by the shell on top of it. */
    fun screen(): Screen = when (this) {
        FORUM -> ForumRoute
        READER -> ReaderRoute
        FEED -> FeedRoute
        SEARCH -> GlobalSearchPage
        BOOKMARKS -> BookmarkPage
        INBOX -> InboxPage
        HISTORY -> HistoryPage()
        ACTIVITY -> ActivityCenterPage
        OPERATIONS -> OperationsPage
        SETTINGS -> SyncSettingsPage()
    }

    companion object {
        /** Total mapping: every persisted workspace destination has exactly one shell entry. */
        fun fromWorkspace(workspace: WorkspaceDestination): Destination =
            entries.first { it.workspace == workspace }

        fun fromId(id: String?): Destination = fromWorkspace(WorkspaceDestination.fromKey(id))
    }
}
