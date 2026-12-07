package ai.saniou.thread.v2.desktop

import ai.saniou.coreui.platform.AppEntryController
import ai.saniou.coreui.platform.BackgroundRefreshBridge
import ai.saniou.thread.platform.DesktopSystemNotificationService
import ai.saniou.thread.DesktopAttachmentPicker
import ai.saniou.thread.createAppDi
import ai.saniou.thread.v2.app.ThreadV2App
import ai.saniou.thread.v2.crash.CrashStateHolderV2
import ai.saniou.thread.v2.crash.DesktopCrashHandlerV2
import ai.saniou.thread.v2.shell.WorkbenchNavTextStoreV2
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowPosition
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import java.awt.Frame
import java.awt.event.ComponentAdapter
import java.awt.event.ComponentEvent
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.kodein.di.DI
import java.awt.Window as AwtWindow

/**
 * The real Thread 2.0 desktop window.
 *
 * Geometry is restored through `rememberWindowState`, not by mutating the live
 * AWT frame after creation: Compose owns the window state and would overwrite a
 * `setBounds` on the next frame. The stored placement is therefore clamped
 * against the monitors AWT reports *now* before it becomes the initial window
 * state, so a window saved on a display that is no longer attached opens on a
 * visible screen instead of offscreen.
 *
 * Saving happens on close and debounced while dragging/resizing — never per frame.
 * Navigation is persisted by [navStore] through the shell host.
 */
fun runThreadV2DesktopWindow(
    windowStore: DesktopWindowStateStoreV2 = DesktopWindowStateStoreV2(),
    navStore: WorkbenchNavTextStoreV2 = DesktopNavTextStoreV2(),
    /** One graph per window; `main` builds it so the platform bridge can share it. */
    di: DI = createAppDi(),
    systemNotificationService: DesktopSystemNotificationService? = null,
    backgroundRefreshBridge: BackgroundRefreshBridge? = null,
    /** Same instance the notification service enqueues into; entries are buffered. */
    appEntryController: AppEntryController? = null,
) = application {
    val attachmentPicker = remember { DesktopAttachmentPicker() }
    val scope = rememberCoroutineScope()
    // Window state is expressed in dp; the stored document is dp too. The
    // application composition has no Window yet, so LocalDensity is still 1.0
    // here; use AWT's platform transform instead.
    val density = remember { desktopWindowDensityV2() }
    val restored = remember(windowStore, density) {
        windowStore.read()?.let { DesktopWindowGeometryV2.clamp(it, desktopScreenAreasV2(density)) }
    }
    val windowState = rememberWindowState(
        position = restored?.absolutePositionV2() ?: WindowPosition(Alignment.Center),
        size = DpSize(
            (restored?.width ?: DesktopWindowGeometryV2.DefaultWidth).dp,
            (restored?.height ?: DesktopWindowGeometryV2.DefaultHeight).dp,
        ),
    )
    val currentDensity = rememberUpdatedState(density)
    // Tray state lives at application scope: `onCloseRequest` runs outside the
    // window composition and must know whether a tray icon can restore the window.
    // Created at application scope, outside the window composition: the platform
    // exception handler reports into it, and the shell boundary renders from it.
    val crashHolder = remember { CrashStateHolderV2() }
    var trayReady by remember { mutableStateOf(false) }
    var quitRequested by remember { mutableStateOf(false) }
    var awtFrame by remember { mutableStateOf<Frame?>(null) }
    val saver = remember(windowStore, scope) {
        // Density is read at write time: dragging the window to a 2x display must not
        // leave a second listener attached to the frame with a stale conversion.
        WindowPlacementSaverV2(scope, windowStore, densityProvider = { currentDensity.value })
    }
    Window(
        onCloseRequest = {
            // Close is the one path that must not wait for the debounce window.
            saver.flush()
            if (trayReady && !quitRequested) {
                // Background mode: closing the window hides it; the tray menu can
                // restore it, and 退出 is the only path that really tears down.
                awtFrame?.isVisible = false
            } else {
                // Clear-on-exit runs before teardown so it can still block on the delete.
                runExitStorageCleanupV2(di)
                exitApplication()
            }
        },
        title = "Thread",
        undecorated = false,
        state = windowState,
    ) {
        // Maximality is not part of WindowState; it is applied to the frame once the
        // platform window is actually showing — X11/Wayland drop a maximize request
        // sent while the frame is still un-mapped.
        LaunchedEffect(window, restored) {
            if (restored?.maximized != true) return@LaunchedEffect
            withFrameNanos { }
            (window as? Frame)?.let { frame ->
                frame.extendedState = frame.extendedState or Frame.MAXIMIZED_BOTH
            }
        }
        DisposableEffect(window) {
            saver.attach(window)
            awtFrame = window as? Frame
            val tray = systemNotificationService
            if (tray != null) {
                tray.trayActions.apply {
                    show = {
                        window.isVisible = true
                        window.toFront()
                    }
                    hide = { window.isVisible = false }
                    quit = {
                        quitRequested = true
                        saver.flush()
                        runExitStorageCleanupV2(di)
                        exitApplication()
                    }
                }
                trayReady = tray.startTray()
            }
            onDispose {
                saver.flush()
                saver.detach()
                systemNotificationService?.stopTray()
            }
        }
        // Real render-error capture: `Window` reads this factory and routes an
        // exception that escapes the composition into the same holder the shell
        // boundary reads, so a crash shows the fallback instead of a blank window.
        DesktopCrashHandlerV2(holder = crashHolder) {
            // The Settings -> 窗口不透明度 backend. Attachment happens in the same
            // composition that renders the app, so the first preference emission is
            // applied to the live frame rather than to a window that does not exist.
            val windowTranslucency = remember { DesktopWindowTranslucencyV2() }
            DisposableEffect(window) {
                windowTranslucency.attach(window)
                onDispose { windowTranslucency.detach() }
            }
            ThreadV2App(
                di = di,
                attachmentPicker = attachmentPicker,
                navStore = navStore,
                systemNotificationService = systemNotificationService,
                backgroundRefreshBridge = backgroundRefreshBridge,
                appEntryController = appEntryController,
                crashHolder = crashHolder,
                windowTranslucency = windowTranslucency,
            )
        }
    }
}

private fun DesktopWindowPlacementV2.absolutePositionV2(): WindowPosition? {
    val x = x ?: return null
    val y = y ?: return null
    return WindowPosition(x.dp, y.dp)
}

/** Current placement of a live window, in dp, maximized state included. */
internal fun desktopWindowPlacementV2(
    window: AwtWindow,
    density: Float = 1f,
): DesktopWindowPlacementV2 {
    val bounds = window.bounds
    val maximized = (window as? Frame)
        ?.let { it.extendedState and Frame.MAXIMIZED_BOTH != 0 }
        ?: false
    val safeDensity = if (density > 0f) density else 1f
    return DesktopWindowPlacementV2(
        x = (bounds.x / safeDensity).roundToInt(),
        y = (bounds.y / safeDensity).roundToInt(),
        width = (bounds.width / safeDensity).roundToInt(),
        height = (bounds.height / safeDensity).roundToInt(),
        maximized = maximized,
    )
}

/**
 * Debounced geometry writer. Resize/move events arrive per frame during a drag;
 * only the last placement after [debounceMillis] of quiet reaches the disk, and
 * an unchanged placement never rewrites the file.
 */
private class WindowPlacementSaverV2(
    private val scope: CoroutineScope,
    private val store: DesktopWindowStateStoreV2,
    private val densityProvider: () -> Float = { 1f },
    private val debounceMillis: Long = 400L,
) {
    private var job: Job? = null
    private var window: AwtWindow? = null
    private var written: String? = null

    private val listener = object : ComponentAdapter() {
        override fun componentResized(event: ComponentEvent) = schedule()
        override fun componentMoved(event: ComponentEvent) = schedule()
    }

    fun attach(target: AwtWindow) {
        window = target
        target.addComponentListener(listener)
    }

    fun detach() {
        window?.removeComponentListener(listener)
        job?.cancel()
        job = null
        window = null
    }

    fun flush() {
        job?.cancel()
        job = null
        persistNow()
    }

    private fun schedule() {
        job?.cancel()
        job = scope.launch {
            delay(debounceMillis)
            persistNow()
        }
    }

    private fun persistNow() {
        val target = window ?: return
        val density = densityProvider()
        // Re-clamp on the way out: a monitor that went away while the app was
        // running must not be persisted as the next launch position.
        val placement = DesktopWindowGeometryV2.clamp(
            desktopWindowPlacementV2(target, density),
            desktopScreenAreasV2(density),
        )
        val encoded = DesktopWindowGeometryV2.encode(placement)
        if (encoded == written) return
        if (runCatching { store.write(placement) }.isSuccess) written = encoded
    }
}
