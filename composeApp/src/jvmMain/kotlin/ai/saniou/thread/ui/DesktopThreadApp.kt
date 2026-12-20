package ai.saniou.thread.ui

import ai.saniou.coreui.platform.AppEntryController
import ai.saniou.coreui.platform.LocalAppEntryController
import ai.saniou.coreui.platform.LocalSystemNotificationService
import ai.saniou.thread.DesktopAttachmentPicker
import ai.saniou.thread.createAppDi
import ai.saniou.thread.feature.media.DesktopImageCompressor
import ai.saniou.thread.feature.media.DesktopMediaFileService
import ai.saniou.thread.feature.media.DesktopVoiceRecorder
import ai.saniou.thread.feature.media.downloads.DesktopMediaDownloadStore
import ai.saniou.thread.feature.media.downloads.MediaDownloadQueue
import ai.saniou.thread.network.NetworkPolicyProvider
import ai.saniou.thread.platform.DesktopCustomFontPort
import ai.saniou.thread.platform.DesktopSystemNotificationService
import ai.saniou.thread.platform.DesktopUserDataFileService
import ai.saniou.thread.platform.DesktopShareService
import ai.saniou.thread.ui.app.ThreadApp
import ai.saniou.thread.ui.shell.ThreadWindowActions
import ai.saniou.thread.feature.crash.CrashStateHolder
import ai.saniou.thread.feature.crash.DesktopCrashHandler
import ai.saniou.thread.feature.app.shareLink
import ai.saniou.thread.feature.app.rememberShellBootstrapCoordinator
import ai.saniou.thread.feature.app.resolveThreadRepositories
import ai.saniou.thread.feature.desktop.AwtResizeTarget
import ai.saniou.thread.feature.desktop.DesktopWindowGeometry
import ai.saniou.thread.feature.desktop.DesktopWindowResizer
import ai.saniou.thread.feature.desktop.DesktopWindowStateStore
import ai.saniou.thread.feature.desktop.DesktopWindowTranslucency
import ai.saniou.thread.feature.settings.LocalWindowTranslucency
import ai.saniou.thread.feature.desktop.desktopScreenAreaPixels
import ai.saniou.thread.feature.desktop.desktopScreenAreas
import ai.saniou.thread.feature.desktop.desktopWindowDensity
import ai.saniou.thread.feature.desktop.runExitStorageCleanup
import ai.saniou.thread.feature.desktop.threadWindowPlacement
import ai.saniou.thread.feature.desktop.windowPlacementForStore
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowPlacement
import androidx.compose.ui.window.WindowPosition
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import java.awt.Frame
import org.kodein.di.direct
import org.kodein.di.instance
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlin.math.roundToInt

/**
 * Desktop host: the undecorated window frame, its resize affordances and the three
 * window buttons.
 *
 * Everything inside the frame is [ThreadApp]; this file owns only what is genuinely
 * desktop (AWT drag/resize, minimize/maximize/close, geometry persistence) and nothing
 * about the product.
 */
fun runThreadAppWindow(args: Array<String>) = application {
    // ⌘T opens a second window. Every window is a full product shell over the same DI, so a
    // second window is a second view of the same repositories, not a duplicated backend.
    // Kept in one small list because `application` owns the window set: closing the last
    // window has to end the process, and each window's close path already does.
    val extraWindows = remember { mutableStateListOf<Int>() }
    // Monotonic, so closing window 2 and opening another cannot reuse its key.
    val nextWindowId = remember { intArrayOf(1) }
    val di = remember { createAppDi() }
    val shareService = remember { DesktopShareService() }
    val attachmentPicker = remember { DesktopAttachmentPicker() }
    val customFontPort = remember { DesktopCustomFontPort() }
    val imageCompressor = remember { DesktopImageCompressor() }
    val voiceRecorder = remember { DesktopVoiceRecorder() }
    // A dedicated scope keeps download jobs independent of any one window; ⌘T windows share
    // the same queue and therefore the same persisted jobs.
    val downloadScope = remember { CoroutineScope(SupervisorJob() + Dispatchers.IO) }
    val mediaDownloads = remember(di, downloadScope) {
        val networkPolicy = runCatching { di.direct.instance<NetworkPolicyProvider>() }.getOrNull()
        MediaDownloadQueue(
            store = DesktopMediaDownloadStore(),
            transport = DesktopMediaFileService(
                networkPolicy = networkPolicy,
                files = DesktopUserDataFileService(),
            ),
            scope = downloadScope,
        )
    }
    val density = remember { desktopWindowDensity() }
    val store = remember { DesktopWindowStateStore() }
    // The process has one tray/notification surface and one app-entry queue: a second
    // window is another view of the same app, not a second notifier.
    val entryController = remember { AppEntryController() }
    val systemNotifications = remember { DesktopSystemNotificationService(entryController) }
    // ⌘T windows share one background coordinator: two would run two refresh loops and
    // two inbox collectors over the same repositories. The host therefore owns its
    // start/stop and passes the instance to every window below.
    val bootstrapScope = remember { CoroutineScope(SupervisorJob() + Dispatchers.Default) }
    val shellBootstrap = rememberShellBootstrapCoordinator(
        repositories = remember(di) { resolveThreadRepositories(di) },
        systemNotificationService = systemNotifications,
        backgroundRefreshBridge = null,
        scope = bootstrapScope,
    )
    DisposableEffect(shellBootstrap) {
        shellBootstrap.start()
        onDispose { shellBootstrap.stop() }
    }
    DisposableEffect(systemNotifications) {
        // Creates the tray icon this process owns; a platform without a tray reports
        // false and keeps the window's normal close-to-exit path. Balloons only appear
        // when the inbox delta passes the notification preferences gate.
        systemNotifications.startTray()
        onDispose { systemNotifications.stopTray() }
    }
    // Clamp before measuring: a monitor unplugged since the last run must not open the
    // window offscreen, and a corrupt document falls back to the centered default.
    val restored = remember(store, density) {
        DesktopWindowGeometry.clamp(
            store.read() ?: DesktopWindowGeometry.Default,
            desktopScreenAreas(density),
        )
    }
    val windowState = rememberWindowState(
        placement = if (restored.maximized) WindowPlacement.Maximized else WindowPlacement.Floating,
        position = if (restored.x != null && restored.y != null) {
            WindowPosition(restored.x.dp, restored.y.dp)
        } else {
            WindowPosition(Alignment.Center)
        },
        size = DpSize(restored.width.dp, restored.height.dp),
    )
    // The AWT frame only exists inside the Window content; the close callback needs it.
    val frame = remember { java.util.concurrent.atomic.AtomicReference<java.awt.Window?>(null) }
    fun persistGeometry() {
        val live = frame.get() ?: return
        store.write(windowPlacementForStore(live.threadWindowPlacement(density), store.read()))
    }

    Window(
        onCloseRequest = {
            persistGeometry()
            // Clear-on-exit may still block on the delete, so it runs before teardown.
            runExitStorageCleanup(di)
            exitApplication()
        },
        title = "Thread",
        state = windowState,
        undecorated = true,
        resizable = true,
    ) {
        frame.set(window)
        // The tray menu drives this window; bound per window so "显示/隐藏到托盘" always
        // names the window the user is looking at, and "退出" runs the same teardown as
        // the title-bar close.
        SideEffect {
            systemNotifications.trayActions.show = {
                window.isVisible = true
                window.toFront()
            }
            systemNotifications.trayActions.hide = { window.isVisible = false }
            systemNotifications.trayActions.quit = {
                persistGeometry()
                runExitStorageCleanup(di)
                exitApplication()
            }
        }
        val resizer = remember(window, density, store) {
            DesktopWindowResizer(
                target = AwtResizeTarget(window),
                // The AWT frame is in device pixels; the clamp expects the same unit.
                screens = { desktopScreenAreaPixels() },
                minWidth = (DesktopWindowGeometry.MinWidth * density).roundToInt(),
                minHeight = (DesktopWindowGeometry.MinHeight * density).roundToInt(),
                onFinished = { bounds ->
                    store.write(
                        windowPlacementForStore(window.threadWindowPlacement(density), store.read()),
                    )
                    // Keep Compose's own window state in step with the frame the drag
                    // just produced, so a later density/state change cannot snap it back.
                    windowState.size = DpSize(
                        (bounds.width / density).dp,
                        (bounds.height / density).dp,
                    )
                    windowState.position = WindowPosition(
                        (bounds.x / density).dp,
                        (bounds.y / density).dp,
                    )
                },
            )
        }

        val crashHolder = remember { CrashStateHolder() }
        val translucency = remember { DesktopWindowTranslucency() }
        DisposableEffect(window, translucency) {
            translucency.attach(window)
            onDispose { translucency.detach() }
        }
        DesktopCrashHandler(holder = crashHolder) {
        Box(modifier = Modifier.fillMaxSize()) {
            CompositionLocalProvider(
                LocalSystemNotificationService provides systemNotifications,
                LocalAppEntryController provides entryController,
                LocalWindowTranslucency provides translucency,
            ) {
                ThreadApp(
                    di = di,
                    attachmentPicker = attachmentPicker,
                    customFontPort = customFontPort,
                    imageCompressor = imageCompressor,
                    voiceRecorder = voiceRecorder,
                    mediaDownloads = mediaDownloads,
                    onShare = { title, link -> shareService.shareLink(title, link) },
                    titleBarModifier = Modifier.threadWindowDrag(window),
                    windowActions = ThreadWindowActions(
                        close = {
                            persistGeometry()
                            runExitStorageCleanup(di)
                            exitApplication()
                        },
                        minimize = { window.minimize() },
                        // Only the flag is stored at once; the live bounds of a maximized
                        // frame are the screen's, so close/resize keeps the floating rect.
                        maximize = { window.toggleMaximized() },
                    ),
                    onNewWindow = { extraWindows.add(nextWindowId[0]++) },
                    shellBootstrap = shellBootstrap,
                    crashHolder = crashHolder,
                )
            }
            DesktopResizeZones(resizer = resizer)
        }
        }
    }
    // ⌘T: a second undecorated window over the same DI, so it is another view of the same
    // repositories rather than a second backend. It is deliberately not restored on the
    // next launch — geometry persistence owns the primary window only.
    extraWindows.forEach { id ->
        key(id) {
            Window(
                onCloseRequest = { extraWindows.remove(id) },
                title = "Thread",
                state = rememberWindowState(size = DpSize(1280.dp, 860.dp)),
                undecorated = true,
            ) {
                val crashHolder = remember { CrashStateHolder() }
                val translucency = remember { DesktopWindowTranslucency() }
                DisposableEffect(window, translucency) {
                    translucency.attach(window)
                    onDispose { translucency.detach() }
                }
                CompositionLocalProvider(
                    LocalWindowTranslucency provides translucency,
                ) {
                DesktopCrashHandler(holder = crashHolder) {
                ThreadApp(
                    di = di,
                    attachmentPicker = attachmentPicker,
                    customFontPort = customFontPort,
                    imageCompressor = imageCompressor,
                    voiceRecorder = voiceRecorder,
                    mediaDownloads = mediaDownloads,
                    onShare = { title, link -> shareService.shareLink(title, link) },
                    titleBarModifier = Modifier.threadWindowDrag(window),
                    windowActions = ThreadWindowActions(
                        close = { extraWindows.remove(id) },
                        minimize = { window.minimize() },
                        maximize = { window.toggleMaximized() },
                    ),
                    crashHolder = crashHolder,
                    // The process owns one coordinator; a second window is another view,
                    // not a second set of background loops.
                    shellBootstrap = shellBootstrap,
                )
                }
                }
            }
        }
    }
}

/**
 * Drag handler for the undecorated window.
 *
 * Applied to the title bar only, so dragging a row in the workspace never moves the
 * window. The delta is applied to the frame's live location, which keeps the pointer
 * anchored while the window follows it.
 */
internal fun Modifier.threadWindowDrag(window: java.awt.Window): Modifier = pointerInput(window) {
    detectDragGestures { change, dragAmount ->
        change.consume()
        val origin = window.location
        window.setLocation(
            origin.x + dragAmount.x.roundToInt(),
            origin.y + dragAmount.y.roundToInt(),
        )
    }
}.pointerInput(window) {
    detectTapGestures(
        onDoubleTap = {
            (window as? Frame)?.let { frame -> frame.toggleMaximized() }
        },
    )
}

/** Minimizes through the frame's own extended state; `Frame` has no iconified getter. */
private fun Frame.minimize() {
    extendedState = extendedState or Frame.ICONIFIED
}

/** Toggles MAXIMIZED_BOTH on the live frame; Compose's WindowState does not track it. */
private fun Frame.toggleMaximized() {
    extendedState = if (extendedState and Frame.MAXIMIZED_BOTH != 0) {
        extendedState and Frame.MAXIMIZED_BOTH.inv()
    } else {
        extendedState or Frame.MAXIMIZED_BOTH
    }
}
