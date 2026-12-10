package ai.saniou.thread.feature.settings

import ai.saniou.thread.domain.model.sync.SyncContentSummary
import ai.saniou.thread.domain.model.sync.WebDavConfig
import androidx.compose.runtime.Immutable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject

/**
 * Settings -> 备份与恢复: export/import of the app's own JSON bundle plus WebDAV.
 *
 * Shape mirrors the network slice: one immutable state, one event family, its own
 * revision and rollback floor (`lastSavedConfig`), its own inline banner. The port
 * returns `Result`, so a failure is shown verbatim instead of being swallowed.
 *
 * Honest notes encoded here:
 * - a summary is only ever built from the repository's [SyncContentSummary]; the
 *   pre-import preview is labelled 文件声明 because it counts the payload's own
 *   arrays, not the rows the importer accepted.
 * - the WebDAV password is not a write-only field: the repository hands the stored
 *   value back through `observeWebDavConfig`, so the draft carries it. Saving a
 *   blank password therefore *clears* it (the repository writes the config it is
 *   given), which the helper text states instead of promising "keeps the old one".
 */
@Immutable
data class BackupSummary(
    val sourceCount: Int,
    val feedSourceCount: Int,
    val bookmarkCount: Int,
    val articleStateCount: Int,
    val settingCount: Int,
) {
    /** One line for the section; never used for a count that no import reported. */
    val line: String
        get() = buildString {
            append("来源 $sourceCount")
            append(" · 订阅 $feedSourceCount")
            append(" · 书签 $bookmarkCount")
            append(" · 阅读状态 $articleStateCount")
            append(" · 设置 $settingCount")
        }

    companion object {
        fun from(summary: SyncContentSummary): BackupSummary = BackupSummary(
            sourceCount = summary.sourceCount,
            feedSourceCount = summary.feedSourceCount,
            bookmarkCount = summary.bookmarkCount,
            articleStateCount = summary.articleStateCount,
            settingCount = summary.settingCount,
        )
    }
}

/** Which backup operation owns the section right now; only one runs at a time. */
enum class BackupOperation(val label: String) {
    Export("导出"),
    Import("导入"),
    SaveConfig("保存 WebDAV"),
    Backup("立即备份"),
    Restore("从备份恢复"),
    ClearConfig("清除 WebDAV"),
}

/** Where an export goes. [File] is only offered when the host has a save dialog. */
enum class BackupDestination { File, Clipboard }

/** Pre-import structural check, computed from the pasted payload itself. */
sealed interface BackupPayloadCheck {
    data object Empty : BackupPayloadCheck

    data class Rejected(val message: String) : BackupPayloadCheck

    /** [declared] counts the payload's arrays; the importer may accept fewer rows. */
    data class Ready(
        val version: Int,
        val declared: BackupSummary,
    ) : BackupPayloadCheck
}

@Immutable
data class BackupFeedback(val message: String, val isError: Boolean = false)

/**
 * One immutable backup state.
 *
 * `configLoaded` is false until the repository emitted the stored config once; the
 * section disables writes until then so the first save cannot overwrite keys with
 * values the user never saw. `running` doubles as the per-action progress indicator
 * and the global guard (import cannot start while a restore is in flight).
 */
@Immutable
data class SettingsBackup(
    val config: WebDavConfig? = null,
    val lastSavedConfig: WebDavConfig? = null,
    val configLoaded: Boolean = false,
    /** Host capabilities, observed once: a real save dialog / a clipboard writer. */
    val canSaveFile: Boolean = false,
    val canCopyText: Boolean = false,
    val canReadFile: Boolean = false,
    val configRevision: Long = 0L,
    val endpointDraft: String = "",
    val usernameDraft: String = "",
    val passwordDraft: String = "",
    val configDirty: Boolean = false,
    val savingConfig: Boolean = false,
    val running: BackupOperation? = null,
    val importDraft: String = "",
    val payloadCheck: BackupPayloadCheck = BackupPayloadCheck.Empty,
    val importConfirm: String? = null,
    val restoreConfirm: Boolean = false,
    /** 远程已更新 dialog: the remote ETag no longer matches this device's. */
    val webDavConflict: Boolean = false,
    val clearConfigConfirm: Boolean = false,
    val lastExport: BackupSummary? = null,
    val lastExportDestination: String? = null,
    val lastImport: BackupSummary? = null,
    val lastBackup: BackupSummary? = null,
    val feedback: BackupFeedback? = null,
) {
    val anyRunning: Boolean
        get() = running != null

    /** Endpoint draft problems; a blank/odd scheme never reaches `WebDavConfig`. */
    val endpointError: String?
        get() = BackupValidation.endpointError(endpointDraft)

    val usernameError: String?
        get() = BackupValidation.usernameError(usernameDraft)

    /**
     * A blank password is legal for an anonymous WebDAV share, but it is *not* a
     * "keep the stored password" gesture — the repository overwrites what it gets.
     */
    val passwordHint: String
        get() = if (passwordDraft.isBlank() && lastSavedConfig?.password?.isNotBlank() == true) {
            "留空保存会清除已保存的密码（仓库按提交值写入，不会沿用旧密码）"
        } else {
            "随配置保存在本机；换设备后需重新输入"
        }

    val canSaveConfig: Boolean
        get() = configLoaded && !savingConfig && running == null &&
            endpointError == null && usernameError == null

    /** Storage + import are blocked until the config observation landed. */
    val configKnown: Boolean
        get() = configLoaded
}

/**
 * Checks and payload inspection for the backup slice.
 *
 * The format markers mirror `core-data/.../sync/UserDataBundle.kt` (`format =
 * "thread-user-data"`, current version 2). `SettingsBackupPayloadDriftTest` reads
 * that source file and fails when the two disagree, so this pre-check cannot drift
 * onto a format the importer no longer writes.
 */
object BackupValidation {
    const val USER_DATA_FORMAT: String = "thread-user-data"
    const val CURRENT_USER_DATA_VERSION: Int = 2

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    fun endpointError(raw: String): String? {
        val value = raw.trim()
        if (value.isEmpty()) return "请输入 WebDAV 地址"
        if (!value.startsWith("https://") && !value.startsWith("http://")) {
            return "地址必须以 http:// 或 https:// 开头"
        }
        if (value.any { it.isWhitespace() }) return "地址不能包含空格"
        if (value.length < "https://a".length) return "地址不完整"
        return null
    }

    fun usernameError(raw: String): String? =
        if (raw.any { it.isWhitespace() }) "用户名不能包含空格" else null

    /** Endpoint the repository should receive: trimmed, and never a blank draft. */
    fun toConfig(endpoint: String, username: String, password: String): WebDavConfig =
        WebDavConfig(endpoint = endpoint.trim(), username = username, password = password)

    /** Structural pre-check of a pasted bundle; applies nothing. */
    fun inspect(payload: String): BackupPayloadCheck {
        val text = payload.trim()
        if (text.isEmpty()) return BackupPayloadCheck.Empty
        val root = runCatching { json.parseToJsonElement(text).jsonObject }.getOrNull()
            ?: return BackupPayloadCheck.Rejected("不是有效的 JSON 对象")
        val format = (root["format"] as? JsonPrimitive)?.content
        if (format != USER_DATA_FORMAT) {
            return BackupPayloadCheck.Rejected(
                "不是 Thread 的导出数据（format=${format ?: "缺失"}，应为 $USER_DATA_FORMAT）",
            )
        }
        val version = (root["version"] as? JsonPrimitive)?.content?.toIntOrNull()
        if (version == null || version !in 1..CURRENT_USER_DATA_VERSION) {
            return BackupPayloadCheck.Rejected("不支持的导出数据版本：${version ?: "缺失"}")
        }
        val declared = BackupSummary(
            sourceCount = root.arraySize("sources"),
            feedSourceCount = root.arraySize("feedSources"),
            bookmarkCount = root.arraySize("bookmarks"),
            articleStateCount = root.arraySize("articleStates"),
            settingCount = (root["settings"] as? JsonObject)?.size ?: 0,
        )
        return BackupPayloadCheck.Ready(version = version, declared = declared)
    }

    /**
     * Rough byte budget for a pasted payload: an 8 MB export is the desktop import
     * dialog's own ceiling, so anything larger is rejected before it is parsed twice.
     */
    fun tooLarge(payload: String): Boolean = payload.length > MAX_PAYLOAD_CHARS

    private const val MAX_PAYLOAD_CHARS = 8 * 1024 * 1024
}

private fun JsonObject.arraySize(key: String): Int =
    (this[key] as? JsonArray)?.size ?: 0

/* ------------------------------------------------------------------------- */
/* Events                                                                    */
/* ------------------------------------------------------------------------- */

/**
 * Backup intents. They extend [SettingsEvent] so the page still exposes a single
 * event type; [SettingsReducer] routes the whole family to
 * [SettingsBackupReducer] in one branch.
 */
sealed interface SettingsBackupEvent : SettingsEvent {

    /** Store-side: what this host can actually do (save dialog, clipboard, picker). */
    data class CapabilitiesObserved(
        val canSaveFile: Boolean,
        val canCopyText: Boolean,
        val canReadFile: Boolean,
    ) : SettingsBackupEvent

    /** Store-side: the `observeWebDavConfig` emission. */
    data class ConfigObserved(val config: WebDavConfig?) : SettingsBackupEvent

    data class ConfigObserveFailed(val message: String) : SettingsBackupEvent

    data class EndpointChanged(val value: String) : SettingsBackupEvent
    data class UsernameChanged(val value: String) : SettingsBackupEvent
    data class PasswordChanged(val value: String) : SettingsBackupEvent

    data object SaveConfigRequested : SettingsBackupEvent
    data object ClearConfigRequested : SettingsBackupEvent
    data object CancelClearConfig : SettingsBackupEvent
    data object ConfirmClearConfig : SettingsBackupEvent

    data class ConfigSaveSucceeded(
        val revision: Long,
        /** The persisted value, `null` when the config was cleared. */
        val saved: WebDavConfig?,
    ) : SettingsBackupEvent
    data class ConfigSaveFailed(val revision: Long, val message: String?) : SettingsBackupEvent

    data class ExportRequested(
        val destination: BackupDestination = BackupDestination.File,
    ) : SettingsBackupEvent

    data class ExportSucceeded(
        val summary: BackupSummary,
        val destinationLabel: String,
    ) : SettingsBackupEvent

    data class ExportFailed(val message: String?) : SettingsBackupEvent

    data class ImportDraftChanged(val value: String) : SettingsBackupEvent

    /** Loads the pasted payload from a file the host picked; nothing is applied. */
    data object ImportFileRequested : SettingsBackupEvent

    data class ImportFileLoaded(val payload: String) : SettingsBackupEvent
    data class ImportFileFailed(val message: String?) : SettingsBackupEvent

    /** Runs [BackupValidation.inspect] only; nothing is written. */
    data object ImportChecked : SettingsBackupEvent

    /** Opens the destructive confirm sheet; only valid for a [BackupPayloadCheck.Ready]. */
    data object ImportConfirmRequested : SettingsBackupEvent
    data object CancelImport : SettingsBackupEvent
    data object ConfirmImport : SettingsBackupEvent

    data class ImportSucceeded(val summary: BackupSummary) : SettingsBackupEvent

    /** The repository's own failure text, shown unchanged. */
    data class ImportFailed(val message: String?) : SettingsBackupEvent

    data object BackupToWebDavRequested : SettingsBackupEvent
    data class BackupToWebDavSucceeded(val summary: BackupSummary) : SettingsBackupEvent
    data class BackupToWebDavFailed(val message: String?) : SettingsBackupEvent

    /** HTTP 412: the remote file changed; ask keep-local vs use-remote instead of overwriting. */
    data object BackupToWebDavConflict : SettingsBackupEvent
    data object WebDavKeepLocal : SettingsBackupEvent
    data object WebDavUseRemote : SettingsBackupEvent
    data object CancelWebDavConflict : SettingsBackupEvent

    data object RestoreRequested : SettingsBackupEvent
    data object CancelRestore : SettingsBackupEvent
    data object ConfirmRestore : SettingsBackupEvent
    data class RestoreSucceeded(val summary: BackupSummary) : SettingsBackupEvent
    data class RestoreFailed(val message: String?) : SettingsBackupEvent

    data object DismissBackupFeedback : SettingsBackupEvent
}

/* ------------------------------------------------------------------------- */
/* Effects                                                                   */
/* ------------------------------------------------------------------------- */

sealed interface SettingsBackupEffect : SettingsEffect {
    data class SaveConfig(val config: WebDavConfig?, val revision: Long) : SettingsBackupEffect
    data class Export(val destination: BackupDestination) : SettingsBackupEffect
    data class Import(val payload: String) : SettingsBackupEffect

    data object ReadImportFile : SettingsBackupEffect
    data class BackupToWebDav(val force: Boolean = false) : SettingsBackupEffect
    data object RestoreFromWebDav : SettingsBackupEffect
}
