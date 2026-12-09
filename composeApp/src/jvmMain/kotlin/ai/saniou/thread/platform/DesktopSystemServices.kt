package ai.saniou.thread.platform

import ai.saniou.coreui.platform.AppEntryController
import ai.saniou.coreui.platform.AppEntrySource
import ai.saniou.coreui.platform.BackgroundRefreshBridge
import ai.saniou.coreui.platform.NotificationCategory
import ai.saniou.coreui.platform.ShareService
import ai.saniou.coreui.platform.SystemNotificationService
import ai.saniou.coreui.platform.UserDataFileService
import ai.saniou.thread.feature.app.RefreshGate
import ai.saniou.thread.feature.app.runGatedRefresh
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.awt.EventQueue
import java.awt.FileDialog
import java.awt.Frame
import java.awt.TrayIcon
import java.awt.Toolkit
import java.awt.datatransfer.StringSelection
import java.io.File
import java.nio.charset.StandardCharsets
import kotlin.coroutines.resume
import org.jetbrains.compose.resources.getString
import thread.composeapp.generated.resources.Res
import thread.composeapp.generated.resources.s_2df6481f4e
import thread.composeapp.generated.resources.import_cancelled
import thread.composeapp.generated.resources.action_export_user_data
import thread.composeapp.generated.resources.action_import_user_data
import thread.composeapp.generated.resources.export_cancelled
import thread.composeapp.generated.resources.s_ffcf0a1eb0

class DesktopShareService : ShareService {
    override fun shareText(text: String, title: String?): Boolean {
        if (text.isBlank()) return false
        return runCatching {
            Toolkit.getDefaultToolkit().systemClipboard
                .setContents(StringSelection(text), null)
            true
        }.getOrDefault(false)
    }
}

class DesktopUserDataFileService : UserDataFileService {
    override suspend fun exportText(suggestedFileName: String, text: String): Result<String> =
        runCatching {
            val file = chooseFile(save = true, suggestedName = suggestedFileName)
                ?: error(getString(Res.string.export_cancelled))
            withContext(Dispatchers.IO) {
                file.parentFile?.mkdirs()
                file.writeText(text, StandardCharsets.UTF_8)
                file.absolutePath
            }
        }

    override suspend fun importText(allowedExtensions: Set<String>): Result<String> =
        runCatching {
            val file = chooseFile(save = false, allowedExtensions = allowedExtensions)
                ?: error(getString(Res.string.import_cancelled))
            withContext(Dispatchers.IO) {
                require(file.isFile) { getString(Res.string.s_ffcf0a1eb0) }
                require(file.length() <= MAX_IMPORT_BYTES) { getString(Res.string.s_2df6481f4e) }
                file.readText(StandardCharsets.UTF_8)
            }
        }

    /**
     * Binary save used by the image viewer. Same dialog as the text export, so the
     * user sees one save affordance in the app instead of two behaviours.
     */
    override suspend fun exportBytes(
        suggestedFileName: String,
        bytes: ByteArray,
        dialogTitle: String?,
    ): Result<String> = runCatching {
        require(bytes.isNotEmpty()) { "没有可写入的内容" }
        val file = chooseFile(
            save = true,
            suggestedName = suggestedFileName,
            title = dialogTitle,
        ) ?: error(getString(Res.string.export_cancelled))
        withContext(Dispatchers.IO) {
            file.parentFile?.mkdirs()
            file.writeBytes(bytes)
            file.absolutePath
        }
    }

    private suspend fun chooseFile(
        save: Boolean,
        suggestedName: String = "thread-user-data.json",
        allowedExtensions: Set<String> = setOf("json", "txt"),
        title: String? = null,
    ): File? {
        val dialogTitle = title ?: if (save) {
            getString(Res.string.action_export_user_data)
        } else {
            getString(Res.string.action_import_user_data)
        }
        return suspendCancellableCoroutine { continuation ->
        EventQueue.invokeLater {
            if (!continuation.isActive) return@invokeLater
            val dialog = FileDialog(
                null as Frame?,
                dialogTitle,
                if (save) FileDialog.SAVE else FileDialog.LOAD,
            ).apply {
                file = suggestedName
                // A save dialog must accept the extension the caller chose; the
                // filter only narrows a LOAD dialog's listing.
                if (!save) {
                    filenameFilter = java.io.FilenameFilter { _, name ->
                        name.substringAfterLast('.', "").lowercase() in allowedExtensions
                    }
                }
                isMultipleMode = false
                isVisible = true
            }
            val selected = dialog.file?.let { name -> File(dialog.directory, name) }
            dialog.dispose()
            if (continuation.isActive) continuation.resume(selected)
        }
        }
    }

    private companion object {
        const val MAX_IMPORT_BYTES = 8L * 1024L * 1024L
    }
}

class DesktopSystemNotificationService(
    private val entryController: AppEntryController,
) : SystemNotificationService {
    private val deepLinksByCaption = linkedMapOf<String, String>()
    val trayActions: DesktopTrayActionsV2 = DesktopTrayActionsV2()
    private val tray = DesktopTrayControllerV2(
        actions = trayActions,
        onActivate = {
            // A tray/notification click both restores the window and follows the last
            // deep link; the two used to be separate listeners on the same icon.
            trayActions.show()
            deepLinksByCaption.values.lastOrNull()?.takeIf { it.isNotBlank() }?.let { link ->
                entryController.open(link, AppEntrySource.NOTIFICATION)
            }
        },
    )

    /**
     * Create the tray icon eagerly. Called once by the desktop window once it has
     * bound [trayActions]; returns false on a platform with no system tray, where
     * close-to-exit remains the only behaviour.
     */
    fun startTray(): Boolean = tray.start()

    fun stopTray() = tray.stop()

    override fun isAvailable(): Boolean = tray.isSupported()

    override fun notify(
        title: String,
        body: String,
        deepLink: String?,
        notificationId: String,
        category: NotificationCategory,
    ): Boolean {
        if (!tray.isSupported()) return false
        if (!deepLink.isNullOrBlank()) {
            deepLinksByCaption[title] = deepLink
            while (deepLinksByCaption.size > 32) {
                deepLinksByCaption.remove(deepLinksByCaption.keys.first())
            }
        }
        if (!tray.start()) return false
        return tray.notify(title, body, category.messageType())
    }
}

/**
 * Category → balloon severity.
 *
 * AWT has no notification channel concept, so the desktop equivalent of a channel
 * is the balloon icon: 聊天 and 收件箱 use the information icon, a failed download
 * uses the warning icon. The mapping is total (every category has a type), which
 * is what keeps `NotificationCategory` from being a parameter nothing reads.
 */
internal fun NotificationCategory.messageType(): TrayIcon.MessageType = when (this) {
    NotificationCategory.Inbox, NotificationCategory.Chat -> TrayIcon.MessageType.INFO
    NotificationCategory.Download -> TrayIcon.MessageType.WARNING
    NotificationCategory.System -> TrayIcon.MessageType.NONE
}

/**
 * The desktop background refresh loop.
 *
 * The loop itself is in-process (there is no OS scheduler on desktop), but it is
 * *gated*: [gate] persists the last completed run, so a restart inside the interval
 * skips the tick instead of refreshing everything the previous session had just
 * refreshed. A null gate keeps the old always-tick behaviour.
 */
class DesktopBackgroundRefreshBridge(
    private val onTick: suspend () -> Unit,
    private val intervalMillis: Long = DEFAULT_TICK_MILLIS,
    private val gate: RefreshGate? = null,
) : BackgroundRefreshBridge {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var job: Job? = null

    override fun start() {
        if (job?.isActive == true) return
        job = scope.launch {
            while (isActive) {
                runCatching { runGatedRefresh(gate) { onTick() } }
                delay(intervalMillis)
            }
        }
    }

    override fun stop() {
        job?.cancel()
        job = null
    }

    private companion object {
        const val DEFAULT_TICK_MILLIS = 15 * 60 * 1000L
    }
}
