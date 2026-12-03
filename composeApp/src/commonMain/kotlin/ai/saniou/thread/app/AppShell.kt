package ai.saniou.thread.app

import ai.saniou.coreui.composition.LocalContentLinkHandler
import ai.saniou.coreui.composition.LocalForumSourceId
import ai.saniou.coreui.interaction.rememberThreadClipboard
import ai.saniou.coreui.layout.ThreadAdaptiveWindow
import ai.saniou.coreui.platform.AppEntryController
import ai.saniou.coreui.platform.AppEntrySource
import ai.saniou.coreui.platform.BackgroundRefreshBridge
import ai.saniou.coreui.platform.LocalAppEntryController
import ai.saniou.coreui.platform.LocalBackgroundRefreshBridge
import ai.saniou.coreui.platform.LocalShareService
import ai.saniou.coreui.platform.LocalSystemNotificationService
import ai.saniou.coreui.platform.LocalUserDataFileService
import ai.saniou.coreui.platform.ShareService
import ai.saniou.coreui.platform.SystemNotificationService
import ai.saniou.coreui.platform.UserDataFileService
import ai.saniou.coreui.theme.ThreadInterfaceDensity
import ai.saniou.coreui.theme.ThreadTheme
import ai.saniou.coreui.widgets.ThreadLoadingState
import ai.saniou.coreui.widgets.WorkspaceNavigationItem
import ai.saniou.coreui.widgets.WorkspaceNavigationSuite
import ai.saniou.forum.workflow.post.AttachmentPicker
import ai.saniou.forum.workflow.post.LocalAttachmentPicker
import ai.saniou.reader.workflow.articledetail.ArticleDetailPage
import ai.saniou.thread.domain.model.settings.InterfaceDensity
import ai.saniou.thread.domain.model.settings.MotionMode
import ai.saniou.thread.domain.model.settings.ThemeMode
import ai.saniou.thread.domain.model.source.DEFAULT_FORUM_SOURCE_ID
import ai.saniou.thread.domain.model.workspace.RestorableContentKind
import ai.saniou.thread.domain.model.workspace.WorkspaceDestination
import ai.saniou.thread.domain.model.workspace.WorkspaceSession
import ai.saniou.thread.domain.repository.ContentLinkRepository
import ai.saniou.thread.domain.usecase.activity.ExecuteProductActionUseCase
import ai.saniou.thread.domain.usecase.operations.BuildProductCommandsUseCase
import ai.saniou.thread.domain.usecase.search.SearchLocalContentUseCase
import ai.saniou.thread.domain.usecase.workspace.ValidateRestorableContentUseCase
import ai.saniou.thread.feature.commands.ProductCommand
import ai.saniou.thread.feature.settings.SyncSettingsPage
import androidx.compose.foundation.focusable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp
import cafe.adriel.voyager.navigator.Navigator
import cafe.adriel.voyager.navigator.NavigatorDisposeBehavior
import kotlinx.coroutines.launch

/** Platform boundaries forwarded into the composition by the shell. */
data class AppPlatformServices(
    val attachmentPicker: AttachmentPicker?,
    val appEntryController: AppEntryController,
    val shareService: ShareService?,
    val userDataFileService: UserDataFileService?,
    val systemNotificationService: SystemNotificationService?,
    val backgroundRefreshBridge: BackgroundRefreshBridge?,
)

/** Domain use cases the shell needs for navigation, palette search and product commands. */
data class AppShellServices(
    val platform: AppPlatformServices,
    val searchLocalContent: SearchLocalContentUseCase,
    val validateRestorableContent: ValidateRestorableContentUseCase,
    val buildProductCommands: BuildProductCommandsUseCase,
    val executeProductAction: ExecuteProductActionUseCase,
    val contentLinkRepository: ContentLinkRepository,
)

/**
 * The application shell: theme, adaptive window, workspace navigation, the
 * session-scoped navigator and the modal host. It renders immutable
 * [AppShellState] and reports back through [AppShellEvent], so no repository,
 * notification or challenge wiring lives in the composable tree anymore.
 */
@Composable
fun AppShell(
    state: AppShellState,
    services: AppShellServices,
    onEvent: (AppShellEvent) -> Unit,
) {
    val appearance = state.appearance
    val systemDark = isSystemInDarkTheme()
    ThreadTheme(
        darkTheme = when (appearance.themeMode) {
            ThemeMode.SYSTEM -> systemDark
            ThemeMode.LIGHT -> false
            ThemeMode.DARK -> true
            // The legacy theme stack has no pure-black palette; AMOLED is dark.
            ThemeMode.AMOLED -> true
        },
        interfaceDensity = when (appearance.density) {
            InterfaceDensity.COMPACT -> ThreadInterfaceDensity.COMPACT
            InterfaceDensity.COMFORTABLE -> ThreadInterfaceDensity.COMFORTABLE
            InterfaceDensity.SPACIOUS -> ThreadInterfaceDensity.SPACIOUS
        },
        fontScale = appearance.fontScale,
        reducedMotion = appearance.motionMode == MotionMode.REDUCED,
        readerWidth = appearance.readerWidthDp.dp,
        readerLineHeightMultiplier = appearance.readerLineHeight,
    ) {
        val session = state.session
        if (session == null) {
            ThreadLoadingState(modifier = Modifier.fillMaxSize())
            // A challenge can arrive while the workspace session is still loading.
            ChallengeOverlay(
                challenge = state.challenge,
                onDismiss = { onEvent(AppShellEvent.DismissChallenge) },
                onSuccess = { cookies -> onEvent(AppShellEvent.CompleteChallenge(cookies)) },
            )
            return@ThreadTheme
        }
        WorkspaceShell(
            state = state,
            session = session,
            services = services,
            onEvent = onEvent,
        )
    }
}

@Composable
private fun WorkspaceShell(
    state: AppShellState,
    session: WorkspaceSession,
    services: AppShellServices,
    onEvent: (AppShellEvent) -> Unit,
) {
    val initialDestination = remember { session.destination }
    val initialContentReference = remember { session.lastContent }
    Navigator(
        screen = Destination.fromWorkspace(initialDestination).screen(),
        disposeBehavior = NavigatorDisposeBehavior(disposeSteps = false),
    ) { navigator ->
        val scope = rememberCoroutineScope()
        val snackbarHostState = remember { SnackbarHostState() }
        val clipboard = rememberThreadClipboard()
        val uriHandler = LocalUriHandler.current
        val shellFocusRequester = remember { FocusRequester() }
        val overlayHostState = rememberOverlayHostState { shellFocusRequester.requestFocus() }

        var selectedWorkspaceKey by rememberSaveable { mutableStateOf(initialDestination.key) }
        val selectedWorkspace = WorkspaceDestination.fromKey(selectedWorkspaceKey)

        val shellNavigator = ShellNavigator(
            navigator = navigator,
            scope = scope,
            contentLinks = services.contentLinkRepository,
            executeProductAction = services.executeProductAction,
            clipboard = clipboard,
            onDestinationSelected = { destination ->
                selectedWorkspaceKey = destination.key
                onEvent(AppShellEvent.DestinationChanged(destination))
            },
            openExternalUrl = uriHandler::openUri,
            showMessage = { message -> scope.launch { snackbarHostState.showSnackbar(message) } },
            requestConfirmation = overlayHostState::requestConfirmation,
        )

        val productCommands = remember(state.activity) {
            services.buildProductCommands(state.activity).map(::ProductCommand)
        }

        LaunchedEffect(navigator, initialContentReference) {
            val reference = initialContentReference ?: return@LaunchedEffect
            if (reference.workspace != initialDestination || !services.validateRestorableContent(reference)) {
                onEvent(AppShellEvent.RestoredContentDropped(reference))
                return@LaunchedEffect
            }
            when (reference.kind) {
                RestorableContentKind.ARTICLE -> navigator.push(ArticleDetailPage(reference.id))
                RestorableContentKind.TOPIC -> navigator.push(
                    FeedTopicRoute(checkNotNull(reference.sourceId), reference.id),
                )
            }
        }

        // Child features may request shell navigation by updating the workspace session
        // destination (e.g. Forum cache banner -> Operations, empty workspace -> Settings import).
        LaunchedEffect(state.session?.destination, state.session?.updatedAtEpochMillis) {
            val destination = state.session?.destination ?: return@LaunchedEffect
            if (destination.key == selectedWorkspaceKey) return@LaunchedEffect
            selectedWorkspaceKey = destination.key
            navigator.replaceAll(Destination.fromWorkspace(destination).screen())
        }

        LaunchedEffect(services.platform.appEntryController, navigator) {
            services.platform.appEntryController.entries.collect { entry ->
                when (entry.source) {
                    AppEntrySource.FILE_IMPORT -> shellNavigator.open(
                        WorkspaceDestination.SETTINGS,
                        SyncSettingsPage(showImportOnOpen = true, initialImportPayload = entry.url),
                    )

                    else -> shellNavigator.openContentUrl(entry.url)
                }
            }
        }

        /** Escape/back: close the topmost shell modal, otherwise let the page handle it. */
        fun dismissShellOverlay(): Boolean {
            if (overlayHostState.dismissTopmost()) return true
            if (state.challenge != null) {
                onEvent(AppShellEvent.DismissChallenge)
                return true
            }
            return false
        }

        val shortcuts = buildList {
            add(
                AppShortcut(key = Key.Escape, command = false) {
                    dismissShellOverlay()
                },
            )
            // The palette stays on Ctrl/Cmd+Shift+P: Ctrl/Cmd+K belongs to reader search,
            // and the shell must not shadow a shortcut a page already owns.
            add(
                AppShortcut(key = Key.P, shift = true) {
                    if (overlayHostState.isPaletteVisible) false else {
                        overlayHostState.openPalette()
                        true
                    }
                },
            )
            Destination.entries.forEach { destination ->
                val ordinal = destination.shortcutOrdinal ?: return@forEach
                add(
                    AppShortcut(
                        key = workspaceDigitKeys[ordinal - 1],
                        enabled = !overlayHostState.hasOverlay,
                    ) {
                        shellNavigator.open(destination.workspace)
                        true
                    },
                )
            }
        }

        val currentScreen = navigator.lastItem
        val navigationItems = destinationNavigationItems(
            selected = selectedWorkspace,
            onSelect = { destination -> shellNavigator.open(destination.workspace) },
        )

        Box(Modifier.fillMaxSize()) {
            AppShortcutHost(
                shortcuts = shortcuts,
                modifier = Modifier
                    .focusRequester(shellFocusRequester)
                    .focusable(),
            ) {
                ThreadAdaptiveWindow {
                    WorkspaceNavigationSuite(
                        items = navigationItems,
                        onOpenCommandPalette = overlayHostState::openPalette,
                    ) {
                        CompositionLocalProvider(
                            LocalForumSourceId provides (
                                state.forumSourceId ?: session.forumSourceId ?: DEFAULT_FORUM_SOURCE_ID
                            ),
                            LocalAttachmentPicker provides services.platform.attachmentPicker,
                            LocalContentLinkHandler provides shellNavigator::openContentUrl,
                            LocalAppEntryController provides services.platform.appEntryController,
                            LocalShareService provides services.platform.shareService,
                            LocalUserDataFileService provides services.platform.userDataFileService,
                            LocalSystemNotificationService provides services.platform.systemNotificationService,
                            LocalBackgroundRefreshBridge provides services.platform.backgroundRefreshBridge,
                        ) {
                            navigator.saveableState("currentScreen") {
                                currentScreen.Content()
                            }
                        }
                    }
                    // Inside ThreadAdaptiveWindow so AdaptiveModal can pick the phone
                    // bottom sheet or the wide-window dialog from the real window class.
                    OverlayHost(
                        hostState = overlayHostState,
                        challenge = state.challenge,
                        productCommands = productCommands,
                        searchLocalContent = services.searchLocalContent,
                        onDismissChallenge = { onEvent(AppShellEvent.DismissChallenge) },
                        onChallengeSuccess = { cookies ->
                            onEvent(AppShellEvent.CompleteChallenge(cookies))
                        },
                        onWorkspaceCommand = { destination -> shellNavigator.open(destination) },
                        onProductCommand = { command -> shellNavigator.performProductCommand(command) },
                        onConfirmProductCommand = { command ->
                            shellNavigator.performProductCommand(command, confirmed = true)
                        },
                        onSearchResult = shellNavigator::openSearchResult,
                    )
                }
            }
            SnackbarHost(snackbarHostState, Modifier.align(Alignment.BottomCenter))
        }
    }
}

@Composable
private fun destinationNavigationItems(
    selected: WorkspaceDestination,
    onSelect: (Destination) -> Unit,
): List<WorkspaceNavigationItem> = Destination.entries.map { destination ->
    WorkspaceNavigationItem(
        icon = destination.icon,
        label = destination.title(),
        selected = selected == destination.workspace,
        bottom = destination.placement == DestinationPlacement.Secondary,
        onClick = { onSelect(destination) },
    )
}
