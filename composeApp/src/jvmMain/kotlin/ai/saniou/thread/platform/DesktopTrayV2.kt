package ai.saniou.thread.platform

import java.awt.MenuItem
import java.awt.PopupMenu
import java.awt.SystemTray
import java.awt.TrayIcon

/** One entry of the desktop tray menu. */
enum class DesktopTrayActionV2(val label: String) {
    Show("显示 Thread"),
    Hide("隐藏到托盘"),
    Quit("退出"),
}

/** The menu is a pure model so its labels/actions are testable in a headless JVM. */
object DesktopTrayMenuV2 {
    val entries: List<DesktopTrayActionV2> = listOf(
        DesktopTrayActionV2.Show,
        DesktopTrayActionV2.Hide,
        DesktopTrayActionV2.Quit,
    )

    fun label(action: DesktopTrayActionV2): String = action.label
}

/**
 * Window callbacks the tray drives.
 *
 * The controller never touches the window directly: `runThreadV2DesktopWindow`
 * rebinds these lambdas once the AWT frame exists, so hiding/restoring works
 * without the tray knowing Compose's window lifecycle.
 */
class DesktopTrayActionsV2 {
    var show: () -> Unit = {}
    var hide: () -> Unit = {}
    var quit: () -> Unit = {}

    fun perform(action: DesktopTrayActionV2) {
        when (action) {
            DesktopTrayActionV2.Show -> show()
            DesktopTrayActionV2.Hide -> hide()
            DesktopTrayActionV2.Quit -> quit()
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
internal class DesktopTrayControllerV2(
    private val actions: DesktopTrayActionsV2,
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
            val created = TrayIcon(trayImageV2(), tooltip).apply {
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
        DesktopTrayMenuV2.entries.forEach { action ->
            add(
                MenuItem(DesktopTrayMenuV2.label(action)).apply {
                    addActionListener { actions.perform(action) }
                },
            )
        }
    }

    private fun trayImageV2() = java.awt.image.BufferedImage(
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
