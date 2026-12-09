package ai.saniou.thread.feature.app

import ai.saniou.coreui.platform.AppEntryController
import ai.saniou.thread.domain.repository.ContentLinkRepository
import ai.saniou.thread.feature.shell.WorkbenchAction
import ai.saniou.thread.feature.shell.WorkbenchStrings
import ai.saniou.thread.feature.shell.WorkbenchEntryTarget
import ai.saniou.thread.feature.shell.resolveWorkbenchEntry
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberUpdatedState

/**
 * Routes the app-entry bus (launch args, notification clicks, external opens).
 *
 * Extracted from the shell host so the shell file does not grow, and so the
 * session gate below has one implementation.
 *
 * The gate is the whole point of the extraction: while [sessionReady] is false
 * nothing is collected, and because [AppEntryController] is a buffered channel the
 * entries wait in the queue instead of being applied to a half-restored shell. A
 * link that arrives before the account store has loaded therefore opens *after*
 * the session is known, which is what makes a "this topic needs login" link land
 * on the topic rather than on a login wall that then loses it.
 */
@Composable
fun WorkbenchEntryHost(
    controller: AppEntryController?,
    contentLinks: ContentLinkRepository?,
    strings: WorkbenchStrings,
    sessionReady: Boolean,
    onDispatch: (WorkbenchAction) -> Unit,
    onOpenExternal: (String) -> Unit,
    onUnsupported: (String) -> Unit,
) {
    val currentDispatch = rememberUpdatedState(onDispatch)
    val currentOpenExternal = rememberUpdatedState(onOpenExternal)
    val currentStrings = rememberUpdatedState(strings)
    val currentUnsupported = rememberUpdatedState(onUnsupported)

    LaunchedEffect(controller, contentLinks, sessionReady) {
        val bus = controller ?: return@LaunchedEffect
        if (!sessionReady) return@LaunchedEffect
        // One collector for the app's whole lifetime: entries are consumed exactly
        // once (the controller is a buffered one-shot queue, not a replaying flow),
        // so a recomposition or a recreated window never re-applies an old launch
        // argument. Cancelling this effect (host leaves composition) stops routing.
        bus.entries.collect { entry ->
            when (val target = resolveWorkbenchEntry(entry, contentLinks)) {
                is WorkbenchEntryTarget.Navigate -> {
                    target.sourceId?.let { sourceId ->
                        currentDispatch.value(WorkbenchAction.SelectSource(sourceId))
                    }
                    val destination = target.destination
                    currentDispatch.value(
                        if (destination == null) {
                            WorkbenchAction.OpenRoute(target.route)
                        } else {
                            WorkbenchAction.DeepLink(
                                route = target.route,
                                destination = destination,
                                replaceStack = true,
                            )
                        },
                    )
                }

                is WorkbenchEntryTarget.External -> currentOpenExternal.value(target.url)

                is WorkbenchEntryTarget.OpenInBrowser -> currentDispatch.value(
                    WorkbenchAction.OpenRoute(
                        ai.saniou.thread.feature.shell.WorkbenchRoutes.browser(target.url),
                    ),
                )

                is WorkbenchEntryTarget.Ignored -> currentUnsupported.value(
                    "${currentStrings.value.entryUnsupported}：${target.reason}",
                )
            }
        }
    }
}
