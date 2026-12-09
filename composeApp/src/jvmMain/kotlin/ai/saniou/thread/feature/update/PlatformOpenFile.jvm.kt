package ai.saniou.thread.feature.update

import java.awt.Desktop
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Desktop: hand the package to the system's default handler.
 *
 * `Desktop.getDesktop().open(file)` is exactly "what happens when you double-click it": on
 * Linux that is the package installer (or the archive manager for an AppImage), on Windows the
 * MSI/exe handler, on macOS the `.dmg`. It does **not** install anything by itself, which is why
 * the message says 已交给系统处理 rather than 已安装 — claiming an install here would be a lie
 * the user only discovers when the app is still the old version.
 *
 * Headless sessions and platforms without a `Desktop` implementation return `null` from the
 * factory, so the sheet offers 打开发布页 instead.
 */
actual fun platformOpenFile(): (suspend (String) -> Result<String>)? {
    if (!isSupported()) return null
    return { path ->
        withContext(Dispatchers.IO) {
            runCatching {
                val file = File(path)
                // A path that no longer exists (cache cleared, file moved) must fail here with
                // a readable message rather than opening nothing.
                require(file.isFile) { "安装包已不存在：$path" }
                Desktop.getDesktop().open(file)
                "已把 ${file.name} 交给系统处理，请在系统弹出的安装界面里完成安装。"
            }
        }
    }
}

/**
 * Whether this JVM can open a file at all.
 *
 * Checked once: `Desktop.isDesktopSupported()` is cheap but `isSupported(Action.OPEN)` throws on
 * some headless builds, so the probe is wrapped and a failure is treated as "cannot".
 */
private fun isSupported(): Boolean = runCatching {
    Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.OPEN)
}.getOrDefault(false)
