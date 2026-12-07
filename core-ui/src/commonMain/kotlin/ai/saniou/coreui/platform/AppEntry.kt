package ai.saniou.coreui.platform

import androidx.compose.runtime.staticCompositionLocalOf
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.receiveAsFlow

/**
 * Cross-platform entry bus for deep links, notification clicks and file-open intents.
 * Platform shells only enqueue URLs; common App code owns routing.
 *
 * Entries are a **one-shot queue**, not a broadcast: a launch argument enqueued
 * before the composition subscribes is buffered and delivered to the first
 * collector exactly once. Once consumed it is gone, so a recomposition, a
 * recreated window or a second collector never replays an old link.
 */
class AppEntryController {
    private val channel = Channel<AppEntry>(capacity = Channel.BUFFERED)
    val entries: Flow<AppEntry> = channel.receiveAsFlow()

    fun open(url: String, source: AppEntrySource = AppEntrySource.EXTERNAL) {
        val normalized = url.trim()
        if (normalized.isBlank()) return
        channel.trySend(AppEntry(normalized, source))
    }
}

data class AppEntry(
    val url: String,
    val source: AppEntrySource = AppEntrySource.EXTERNAL,
)

enum class AppEntrySource {
    LAUNCH_ARG,
    NOTIFICATION,
    EXTERNAL,
    FILE_IMPORT,
}

val LocalAppEntryController = staticCompositionLocalOf<AppEntryController?> { null }

/** Platform share boundary. Desktop falls back to clipboard when no OS share sheet exists. */
fun interface ShareService {
    /**
     * @return true when the platform accepted the share request.
     */
    fun shareText(text: String, title: String?): Boolean
}

fun ShareService.shareText(text: String): Boolean = shareText(text, null)

val LocalShareService = staticCompositionLocalOf<ShareService?> { null }

/** Local file import/export: portable user-data bundles and binary media saves. */
interface UserDataFileService {
    suspend fun exportText(suggestedFileName: String, text: String): Result<String>
    suspend fun importText(allowedExtensions: Set<String> = setOf("json", "txt")): Result<String>

    /**
     * Writes already-fetched bytes through the platform save path.
     *
     * Media saves reuse the same dialog as the bundle export instead of opening a
     * second, differently-behaving file picker. Platforms without a save path keep
     * the honest failure default.
     */
    suspend fun exportBytes(
        suggestedFileName: String,
        bytes: ByteArray,
        dialogTitle: String? = null,
    ): Result<String> = Result.failure(UnsupportedOperationException("当前平台没有保存文件的入口"))
}

val LocalUserDataFileService = staticCompositionLocalOf<UserDataFileService?> { null }

/**
 * A notification's category.
 *
 * On Android this is a `NotificationChannel` (per-category importance, sound and
 * user-controlled blocking); on desktop the tray balloon has no channels, so the
 * equivalent is the balloon's [java.awt.TrayIcon.MessageType] plus the category
 * carried in [SystemNotificationService.notify]. Both are real: a category with no
 * mapping would be a preference nothing reads.
 */
enum class NotificationCategory(
    val id: String,
    /** Shown in the OS settings surface where the platform supports categories. */
    val label: String,
) {
    Inbox("inbox", "收件箱"),
    Chat("chat", "聊天消息"),
    Download("download", "下载"),
    System("system", "应用状态"),
    ;

    companion object {
        val Default: NotificationCategory = Inbox

        fun fromId(id: String?): NotificationCategory =
            entries.firstOrNull { it.id.equals(id, ignoreCase = true) } ?: Default
    }
}

/**
 * OS notification surface. Click payloads are re-enqueued into [AppEntryController]
 * so routing stays identical to deep links.
 *
 * [category] is the notification channel: callers name the kind of event, and each
 * platform maps it to whatever its OS actually supports (an Android channel, a
 * desktop balloon severity).
 */
interface SystemNotificationService {
    fun isAvailable(): Boolean

    fun notify(
        title: String,
        body: String,
        deepLink: String? = null,
        notificationId: String = title,
        category: NotificationCategory = NotificationCategory.Default,
    ): Boolean
}

val LocalSystemNotificationService = staticCompositionLocalOf<SystemNotificationService?> { null }

/** Lifecycle-aware background refresh bridge owned by the platform shell. */
interface BackgroundRefreshBridge {
    fun start()
    fun stop()
}

val LocalBackgroundRefreshBridge = staticCompositionLocalOf<BackgroundRefreshBridge?> { null }
