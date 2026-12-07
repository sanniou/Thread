package ai.saniou.thread.v2.app

import ai.saniou.coreui.v2.primitives.ThreadAvatar
import ai.saniou.coreui.v2.primitives.ThreadAvatarSizeV2
import ai.saniou.coreui.v2.primitives.ThreadIconButton
import ai.saniou.coreui.v2.primitives.ThreadIconButtonSizeV2
import ai.saniou.coreui.v2.primitives.ThreadToastHostState
import ai.saniou.coreui.v2.theme.ReadingMeasureV2
import ai.saniou.coreui.v2.theme.ThreadWidthClassV2
import ai.saniou.thread.domain.repository.ProductActionExecutor
import ai.saniou.thread.feature.challenge.UiChallengeHandler
import ai.saniou.thread.v2.account.AccountFocusV2
import ai.saniou.thread.v2.account.AccountStateV2
import ai.saniou.thread.v2.article.ArticleDependenciesV2
import ai.saniou.thread.v2.compose.ComposeBackGuardV2
import ai.saniou.thread.v2.compose.ComposeDependenciesV2
import ai.saniou.thread.v2.compose.ComposeResultV2
import ai.saniou.thread.v2.crash.CrashBoundaryV2
import ai.saniou.thread.v2.crash.CrashStateHolderV2
import ai.saniou.thread.v2.home.WorkbenchHomeUiState
import ai.saniou.thread.v2.inbox.InboxBellV2
import ai.saniou.thread.v2.intake.ClipboardIntakeStateV2
import ai.saniou.thread.v2.intake.ClipboardIntakeStoreV2
import ai.saniou.thread.v2.invites.InvitesDependenciesV2
import ai.saniou.thread.v2.library.LibrarySectionV2
import ai.saniou.thread.v2.links.LinkPolicyControllerV2
import ai.saniou.thread.v2.perf.ShellDiagnosticsStateV2
import ai.saniou.thread.v2.perf.ShellDiagnosticsStoreV2
import ai.saniou.thread.v2.readlater.ReadLaterBubbleV2
import ai.saniou.thread.v2.search.SearchScreenV2
import ai.saniou.thread.v2.settings.SettingsAppearanceV2
import ai.saniou.thread.v2.settings.SettingsDependenciesV2
import ai.saniou.thread.v2.settings.SettingsStoreV2
import ai.saniou.thread.v2.shell.ShellDiagnosticsMenuV2
import ai.saniou.thread.v2.shell.ThreadChallengeOverlayV2
import ai.saniou.thread.v2.shell.WorkbenchAccountCommand
import ai.saniou.thread.v2.shell.WorkbenchAction
import ai.saniou.thread.v2.shell.WorkbenchChrome
import ai.saniou.thread.v2.shell.WorkbenchDestination
import ai.saniou.thread.v2.shell.WorkbenchNavState
import ai.saniou.thread.v2.shell.WorkbenchRoutes
import ai.saniou.thread.v2.shell.WorkbenchShell
import ai.saniou.thread.v2.shell.WorkbenchStrings
import ai.saniou.thread.v2.thread.ThreadDependenciesV2
import ai.saniou.thread.v2.topichub.TopicHubDependenciesV2
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import kotlinx.coroutines.CoroutineScope

/**
 * The workbench frame the shell host places: the crash boundary around the shell, the
 * challenge overlay, the app-level surfaces (link confirm / clipboard offer / browser
 * hand-off / frame diagnostics) and the 稍后读 bubble.
 *
 * The list and reading panes arrive as slots, so this file owns overlay order and the
 * header rules while the route dispatch stays in the host.
 */

@Composable
internal fun ThreadV2ShellFrame(
    nav: WorkbenchNavState,
    chrome: WorkbenchChrome,
    strings: WorkbenchStrings,
    appearance: SettingsAppearanceV2,
    crashHolder: CrashStateHolderV2?,
    toastHost: ThreadToastHostState,
    diagnostics: ShellDiagnosticsStoreV2?,
    diagnosticsState: ShellDiagnosticsStateV2?,
    linkPolicy: LinkPolicyControllerV2?,
    clipboardIntake: ClipboardIntakeStoreV2?,
    clipboardState: ClipboardIntakeStateV2?,
    readLaterCount: Long,
    challenge: UiChallengeHandler.ChallengeRequest?,
    onDismissChallenge: () -> Unit,
    onChallengeSuccess: (String) -> Unit,
    maxWidth: Dp,
    dispatch: (WorkbenchAction) -> Unit,
    accountState: AccountStateV2?,
    widthClass: ThreadWidthClassV2,
    firstSourceId: String?,
    homeState: WorkbenchHomeUiState,
    onHomeRefresh: () -> Unit,
    productActionExecutor: ProductActionExecutor?,
    clearCompletedActivities: (suspend () -> Unit)?,
    shellScope: CoroutineScope,
    librarySection: LibrarySectionV2,
    socialScope: Boolean,
    sources: List<ThreadV2Source>,
    openExternal: (String) -> Unit,
    composeBackGuard: ComposeBackGuardV2,
    finishCompose: (ComposeResultV2?) -> Unit,
    updateDependencies: ai.saniou.thread.v2.update.UpdateDependenciesV2?,
    threadDependencies: ThreadDependenciesV2,
    topicHubDependencies: TopicHubDependenciesV2,
    composeDependencies: ComposeDependenciesV2,
    articleDependencies: ArticleDependenciesV2,
    invitesDependencies: InvitesDependenciesV2?,
    settingsDependencies: SettingsDependenciesV2?,
    settingsStore: SettingsStoreV2?,
    wiring: ThreadV2ShellWiring,
    openCompose: () -> Unit,
    openAccount: (AccountFocusV2) -> Unit,
    inboxQuickPanelOpen: Boolean,
    onToggleInboxQuickPanel: () -> Unit,
    list: @Composable () -> Unit,
    reading: @Composable () -> Unit,
) {
    Box(Modifier.fillMaxSize()) {
        // The render-failure boundary wraps the whole workbench area — shell,
        // challenge overlay, link confirm, clipboard offer, perf overlay — because
        // all of them compose against the same page state. The app-level account
        // sheet below stays outside it, so 重试 is reachable from a crashed shell.
        // A host without a holder composes the shell directly.
        val boundary = crashHolder
        val shellContent: @Composable () -> Unit = {
            WorkbenchShell(
                state = nav,
                chrome = chrome,
                strings = strings,
                // 导航布局 / 顺序 / 快捷键: the same persisted object the Settings
                // page writes, read on every composition so the rail, bottom bar,
                // palette and dispatcher change together.
                navLayout = appearance.navLayout,
                navOrder = appearance.navOrder,
                shortcutOverrides = appearance.shortcutOverrides,
                themeMode = appearance.themeMode,
                density = appearance.density,
                // The one store drives the whole shell, so a font-scale step repaints
                // the shell in the same frame the stepper's optimistic state lands.
                typeScale = appearance.fontScale,
                reducedMotion = appearance.reducedMotion,
                readingMeasure = ReadingMeasureV2.of(
                    maxWidthDp = appearance.readerWidthDp,
                    lineHeightMultiplier = appearance.readerLineHeight,
                ),
                onAction = dispatch,
                onRefresh = onHomeRefresh,
                onCompose = openCompose,
                // `⌘⇧N` calls the bell's own toggle (see the listHeaderActions bell below).
                onToggleInboxQuickPanel = onToggleInboxQuickPanel,
                onSearchSubmit = { query ->
                    // Leave the overlay and push the real Search route with the query;
                    // SearchScreenV2 reads the `q` argument and starts the connector read.
                    dispatch(WorkbenchAction.OpenRoute(WorkbenchRoutes.search(query)))
                },
                onAccount = { command ->
                    openAccount(
                        if (command == WorkbenchAccountCommand.SignOut) {
                            AccountFocusV2.SignOut
                        } else {
                            AccountFocusV2.Accounts
                        },
                    )
                },
                // The shell has no account affordance in its phone chrome and hides
                // the rail avatar when no account exists. The list header slot is the
                // existing extension point for one 44dp entry in both cases.
                listHeaderActions = {
                    InboxBellV2(
                        unread = chrome.unreadCounts[WorkbenchDestination.Inbox] ?: 0,
                        onClick = onToggleInboxQuickPanel,
                    )
                    val account = accountState?.chromeAccountFor(nav.sourceId)
                    if (accountState != null &&
                        (widthClass == ThreadWidthClassV2.Phone || account == null)
                    ) {
                        ThreadIconButton(
                            contentDescription = account?.let { "${strings.account}: ${it.displayName}" }
                            ?: strings.account,
                            onClick = { openAccount(AccountFocusV2.Accounts) },
                            size = ThreadIconButtonSizeV2.Regular,
                        ) {
                            if (account != null) {
                                ThreadAvatar(
                                    name = account.displayName,
                                    size = ThreadAvatarSizeV2.Xs,
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Outlined.AccountCircle,
                                    contentDescription = null,
                                )
                            }
                        }
                    }
                },
                toastHost = toastHost,
                // Only a host with a diagnostics store gets the 帧诊断 menu item.
                diagnostics = diagnostics?.let { store ->
                    ShellDiagnosticsMenuV2(
                        enabled = diagnosticsState?.perfOverlayEnabled == true,
                        onToggle = store::togglePerfOverlay,
                    )
                },
                showListHeader = nav.destination !in setOf(
                    WorkbenchDestination.Feed,
                    WorkbenchDestination.Library,
                    WorkbenchDestination.Inbox,
                ),
                showReadingHeader = nav.topRoute.name != WorkbenchRoutes.Thread &&
                nav.topRoute.name != WorkbenchRoutes.Article &&
                nav.topRoute.name != WorkbenchRoutes.Reader &&
                nav.topRoute.name != WorkbenchRoutes.Search &&
                nav.topRoute.name != WorkbenchRoutes.User &&
                nav.topRoute.name != WorkbenchRoutes.Chat &&
                nav.topRoute.name != WorkbenchRoutes.Social &&
                nav.topRoute.name != WorkbenchRoutes.SocialPost &&
                nav.topRoute.name != WorkbenchRoutes.History &&
                nav.topRoute.name != WorkbenchRoutes.ReadLater &&
                nav.topRoute.name != WorkbenchRoutes.TopicHub &&
                nav.topRoute.name != WorkbenchRoutes.MiniApps &&
                nav.topRoute.name != WorkbenchRoutes.MiniApp &&
                // 商城页自带标题栏与返回，再套一层阅读头会出现两个返回按钮。
                nav.topRoute.name != WorkbenchRoutes.Store &&
                nav.topRoute.name != WorkbenchRoutes.StoreProduct,
    list = list,
    reading = reading,
            )
            // Above the shell and below the sheets: a challenge can arrive while any page
            // is open, and answering it is what resumes the suspended request.
            ThreadChallengeOverlayV2(
                challenge = challenge,
                onDismiss = onDismissChallenge,
                onSuccess = onChallengeSuccess,
            )
            // App-level surfaces (link confirm, clipboard offer, in-app browser
            // hand-off, frame diagnostics) live in their own file so this one does
            // not grow with them.
            AppLevelOverlaysV2(
                linkPolicy = linkPolicy,
                clipboardIntake = clipboardIntake,
                clipboardState = clipboardState,
                diagnosticsState = diagnosticsState,
                onOpenInBrowser = { url ->
                    dispatch(WorkbenchAction.OpenRoute(WorkbenchRoutes.browser(url)))
                    Unit
                },
                onOpenExternal = { url -> openExternal(url) },
            )
            ReadLaterBubbleV2(
                count = readLaterCount,
                // The Library destination owns the queue page; the bubble is for the
                // rest of the app, and never for the page it points at.
                visible = nav.destination != WorkbenchDestination.Library,
                onClick = {
                    dispatch(WorkbenchAction.SelectDestination(WorkbenchDestination.Library))
                    dispatch(WorkbenchAction.OpenRoute(WorkbenchRoutes.readLater))
                },
                modifier = Modifier.align(Alignment.BottomEnd),
            )
        }
        if (boundary != null) {
            CrashBoundaryV2(holder = boundary) { shellContent() }
        } else {
            shellContent()
        }
    }
}
