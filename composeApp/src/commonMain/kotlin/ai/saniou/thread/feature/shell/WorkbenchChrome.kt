package ai.saniou.thread.feature.shell

import ai.saniou.coreui.components.patterns.ThreadBreadcrumbSegment
import ai.saniou.coreui.components.theme.ThreadSource
import ai.saniou.thread.feature.store.StoreEntry
import androidx.compose.runtime.Immutable

/** One switchable source in the rail/source column. */
@Immutable
data class WorkbenchSource(
    val id: String,
    val name: String,
    val kind: ThreadSource,
    val unread: Int = 0,
    val healthy: Boolean = true,
    val channelCount: Int? = null,
)

/** The signed-in account shown in the rail footer. */
@Immutable
data class WorkbenchAccount(
    val name: String,
    val detail: String? = null,
) {
    val initials: String get() = name.trim().take(1).uppercase().ifEmpty { "?" }
}

/** Status pill states from spec §4.4. */
enum class WorkbenchStatusKind { Ok, Stale, Offline, Degraded, Syncing }

/** Rail footer status: an 8dp dot plus an optional label (desktop shows it, phone hides it). */
@Immutable
data class WorkbenchStatus(
    val kind: WorkbenchStatusKind = WorkbenchStatusKind.Ok,
    /** Extra label for `stale` ("12m") or a source name for `degraded`. */
    val detail: String? = null,
)

/** Host effects emitted by account menu items; none of them mutate navigation state. */
enum class WorkbenchAccountCommand { Details, SwitchAccount, ManageAccounts, SignOut }

/**
 * Presentation data the shell needs but does not own: the source switcher,
 * account, status, list/reading titles and unread badges.
 *
 * It contains no business logic and no hardcoded preview content; the app (or
 * the preview host) maps repositories/state into this immutable object.
 */
@Immutable
data class WorkbenchChrome(
    val sourceId: String,
    val sourceName: String,
    val sourceKind: ThreadSource,
    val sources: List<WorkbenchSource> = emptyList(),
    val account: WorkbenchAccount? = null,
    val status: WorkbenchStatus = WorkbenchStatus(),
    val chatSupported: Boolean = false,
    /**
     * True when the viewed source advertises `supportsMiniApps`. The palette entry
     * is the keyboard route to the plaza; without this it would open a page that
     * immediately says "this source has no plaza".
     */
    val miniAppsSupported: Boolean = false,
    /**
     * 商城入口的三态。由探测驱动，不是一个布尔值：`Hidden` 不渲染入口，
     * `Retry` 渲染一个打开后可重试的入口，`Open` 才真的可进。见 `StoreEntry`。
     */
    val storeEntry: StoreEntry = StoreEntry.Hidden,
    val listTitle: String = "",
    val listCount: String? = null,
    val breadcrumb: List<ThreadBreadcrumbSegment> = emptyList(),
    val unreadCounts: Map<WorkbenchDestination, Int> = emptyMap(),
    val searchRecents: List<String> = emptyList(),
    val refreshing: Boolean = false,
)
