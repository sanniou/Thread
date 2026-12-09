package ai.saniou.thread.platform

import java.awt.MenuItem
import java.awt.PopupMenu
import java.awt.SystemTray
import java.awt.TrayIcon

/** One entry of the desktop tray menu. */
enum class DesktopTrayAction(val label: String) {
    Show("显示 Thread"),
    Hide("隐藏到托盘"),
    Quit("退出"),
}

/** The menu is a pure model so its labels/actions are testable in a headless JVM. */
object DesktopTrayMenu {
    val entries: List<DesktopTrayAction> = listOf(
        DesktopTrayAction.Show,
        DesktopTrayAction.Hide,
        DesktopTrayAction.Quit,
    )

    fun label(action: DesktopTrayAction): String = action.label
}

/**
 * Window callbacks the tray drives.
 *
 * The controller never touches the window directly: the desktop window rebinds
 * these lambdas once the AWT frame exists, so hiding/restoring works without the
 * tray knowing Compose's window lifecycle.
 */
class DesktopTrayActions {
    var show: () -> Unit = {}
    var hide: () -> Unit = {}
    var quit: () -> Unit = {}

    fun perform(action: DesktopTrayAction) {
        when (action) {
            DesktopTrayAction.Show -> show()
            DesktopTrayAction.Hide -> hide()
            DesktopTrayAction.Quit -> quit()
        }
    }
}

/**
 * The one system-tray icon of the process.
 *
 * It is created in [start], not on the first notification: the tray is the only way
 * to restore a window hidden by "隐藏到托盘", so an icon that appears only when a
 * notification arrives would make the hidden app unreachable. A platform without
 * tray support returns `false`, and the window keeps its normal close-to-exit path.
 */
internal class DesktopTrayController(
    private val actions: DesktopTrayActions,
    private val onActivate: () -> Unit = { actions.show() },
    private val tooltip: String = "Thread",
) {
    private var icon: TrayIcon? = null

    fun isSupported(): Boolean = runCatching { SystemTray.isSupported() }.getOrDefault(false)

    fun start(): Boolean {
        if (icon != null) return true
        if (!isSupported()) return false
        return runCatching {
            val tray = SystemTray.getSystemTray()
            val created = TrayIcon(trayImage(), tooltip).apply {
                isImageAutoSize = true
                popupMenu = buildMenu()
                addActionListener { onActivate() }
            }
            tray.add(created)
            icon = created
            true
        }.getOrDefault(false)
    }

    fun notify(title: String, body: String, type: TrayIcon.MessageType = TrayIcon.MessageType.INFO): Boolean {
        val current = icon ?: return false
        return runCatching {
            current.displayMessage(title, body, type)
            true
        }.getOrDefault(false)
    }

    fun stop() {
        val current = icon ?: return
        icon = null
        runCatching {
            SystemTray.getSystemTray().remove(current)
            current.popupMenu?.removeAll()
        }
    }

    private fun buildMenu(): PopupMenu = PopupMenu().apply {
        DesktopTrayMenu.entries.forEach { action ->
            add(
                MenuItem(DesktopTrayMenu.label(action)).apply {
                    addActionListener { actions.perform(action) }
                },
            )
        }
    }

    private fun trayImage() = java.awt.image.BufferedImage(
        16,
        16,
        java.awt.image.BufferedImage.TYPE_INT_ARGB,
    ).apply {
        val graphics = createGraphics()
        graphics.color = java.awt.Color(0x1A, 0x73, 0xE8)
        graphics.fillRoundRect(1, 1, 14, 14, 6, 6)
        graphics.dispose()
    }
}
