package ai.saniou.thread.v2.settings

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
data class BackupSummaryV2(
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
        fun from(summary: SyncContentSummary): BackupSummaryV2 = BackupSummaryV2(
            sourceCount = summary.sourceCount,
            feedSourceCount = summary.feedSourceCount,
            bookmarkCount = summary.bookmarkCount,
            articleStateCount = summary.articleStateCount,
            settingCount = summary.settingCount,
        )
    }
}

/** Which backup operation owns the section right now; only one runs at a time. */
enum class BackupOperationV2(val label: String) {
    Export("导出"),
    Import("导入"),
    SaveConfig("保存 WebDAV"),
    Backup("立即备份"),
    Restore("从备份恢复"),
    ClearConfig("清除 WebDAV"),
}

/** Where an export goes. [File] is only offered when the host has a save dialog. */
enum class BackupDestinationV2 { File, Clipboard }

/** Pre-import structural check, computed from the pasted payload itself. */
sealed interface BackupPayloadCheckV2 {
    data object Empty : BackupPayloadCheckV2

    data class Rejected(val message: String) : BackupPayloadCheckV2

    /** [declared] counts the payload's arrays; the importer may accept fewer rows. */
    data class Ready(
        val version: Int,
        val declared: BackupSummaryV2,
    ) : BackupPayloadCheckV2
}

@Immutable
data class BackupFeedbackV2(val message: String, val isError: Boolean = false)

/**
 * One immutable backup state.
 *
 * `configLoaded` is false until the repository emitted the stored config once; the
 * section disables writes until then so the first save cannot overwrite keys with
 * values the user never saw. `running` doubles as the per-action progress indicator
 * and the global guard (import cannot start while a restore is in flight).
 */
@Immutable
data class SettingsBackupV2(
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
    val running: BackupOperationV2? = null,
    val importDraft: String = "",
    val payloadCheck: BackupPayloadCheckV2 = BackupPayloadCheckV2.Empty,
    val importConfirm: String? = null,
    val restoreConfirm: Boolean = false,
    val clearConfigConfirm: Boolean = false,
    val lastExport: BackupSummaryV2? = null,
    val lastExportDestination: String? = null,
    val lastImport: BackupSummaryV2? = null,
    val lastBackup: BackupSummaryV2? = null,
    val feedback: BackupFeedbackV2? = null,
) {
    val anyRunning: Boolean
        get() = running != null

    /** Endpoint draft problems; a blank/odd scheme never reaches `WebDavConfig`. */
    val endpointError: String?
        get() = BackupValidationV2.endpointError(endpointDraft)

    val usernameError: String?
        get() = BackupValidationV2.usernameError(usernameDraft)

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
object BackupValidationV2 {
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
    fun inspect(payload: String): BackupPayloadCheckV2 {
        val text = payload.trim()
        if (text.isEmpty()) return BackupPayloadCheckV2.Empty
        val root = runCatching { json.parseToJsonElement(text).jsonObject }.getOrNull()
            ?: return BackupPayloadCheckV2.Rejected("不是有效的 JSON 对象")
        val format = (root["format"] as? JsonPrimitive)?.content
        if (format != USER_DATA_FORMAT) {
            return BackupPayloadCheckV2.Rejected(
                "不是 Thread 的导出数据（format=${format ?: "缺失"}，应为 $USER_DATA_FORMAT）",
            )
        }
        val version = (root["version"] as? JsonPrimitive)?.content?.toIntOrNull()
        if (version == null || version !in 1..CURRENT_USER_DATA_VERSION) {
            return BackupPayloadCheckV2.Rejected("不支持的导出数据版本：${version ?: "缺失"}")
        }
        val declared = BackupSummaryV2(
            sourceCount = root.arraySize("sources"),
            feedSourceCount = root.arraySize("feedSources"),
            bookmarkCount = root.arraySize("bookmarks"),
            articleStateCount = root.arraySize("articleStates"),
            settingCount = (root["settings"] as? JsonObject)?.size ?: 0,
        )
        return BackupPayloadCheckV2.Ready(version = version, declared = declared)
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
 * Backup intents. They extend [SettingsEventV2] so the page still exposes a single
 * event type; [SettingsReducerV2] routes the whole family to
 * [SettingsBackupReducerV2] in one branch.
 */
sealed interface SettingsBackupEventV2 : SettingsEventV2 {

    /** Store-side: what this host can actually do (save dialog, clipboard, picker). */
    data class CapabilitiesObserved(
        val canSaveFile: Boolean,
        val canCopyText: Boolean,
        val canReadFile: Boolean,
    ) : SettingsBackupEventV2

    /** Store-side: the `observeWebDavConfig` emission. */
    data class ConfigObserved(val config: WebDavConfig?) : SettingsBackupEventV2

    data class ConfigObserveFailed(val message: String) : SettingsBackupEventV2

    data class EndpointChanged(val value: String) : SettingsBackupEventV2
    data class UsernameChanged(val value: String) : SettingsBackupEventV2
    data class PasswordChanged(val value: String) : SettingsBackupEventV2

    data object SaveConfigRequested : SettingsBackupEventV2
    data object ClearConfigRequested : SettingsBackupEventV2
    data object CancelClearConfig : SettingsBackupEventV2
    data object ConfirmClearConfig : SettingsBackupEventV2

    data class ConfigSaveSucceeded(
        val revision: Long,
        /** The persisted value, `null` when the config was cleared. */
        val saved: WebDavConfig?,
    ) : SettingsBackupEventV2
    data class ConfigSaveFailed(val revision: Long, val message: String?) : SettingsBackupEventV2

    data class ExportRequested(
        val destination: BackupDestinationV2 = BackupDestinationV2.File,
    ) : SettingsBackupEventV2

    data class ExportSucceeded(
        val summary: BackupSummaryV2,
        val destinationLabel: String,
    ) : SettingsBackupEventV2

    data class ExportFailed(val message: String?) : SettingsBackupEventV2

    data class ImportDraftChanged(val value: String) : SettingsBackupEventV2

    /** Loads the pasted payload from a file the host picked; nothing is applied. */
    data object ImportFileRequested : SettingsBackupEventV2

    data class ImportFileLoaded(val payload: String) : SettingsBackupEventV2
    data class ImportFileFailed(val message: String?) : SettingsBackupEventV2

    /** Runs [BackupValidationV2.inspect] only; nothing is written. */
    data object ImportChecked : SettingsBackupEventV2

    /** Opens the destructive confirm sheet; only valid for a [BackupPayloadCheckV2.Ready]. */
    data object ImportConfirmRequested : SettingsBackupEventV2
    data object CancelImport : SettingsBackupEventV2
    data object ConfirmImport : SettingsBackupEventV2

    data class ImportSucceeded(val summary: BackupSummaryV2) : SettingsBackupEventV2

    /** The repository's own failure text, shown unchanged. */
    data class ImportFailed(val message: String?) : SettingsBackupEventV2

    data object BackupToWebDavRequested : SettingsBackupEventV2
    data class BackupToWebDavSucceeded(val summary: BackupSummaryV2) : SettingsBackupEventV2
    data class BackupToWebDavFailed(val message: String?) : SettingsBackupEventV2

    data object RestoreRequested : SettingsBackupEventV2
    data object CancelRestore : SettingsBackupEventV2
    data object ConfirmRestore : SettingsBackupEventV2
    data class RestoreSucceeded(val summary: BackupSummaryV2) : SettingsBackupEventV2
    data class RestoreFailed(val message: String?) : SettingsBackupEventV2

    data object DismissBackupFeedback : SettingsBackupEventV2
}

/* ------------------------------------------------------------------------- */
/* Effects                                                                   */
/* ------------------------------------------------------------------------- */

sealed interface SettingsBackupEffectV2 : SettingsEffectV2 {
    data class SaveConfig(val config: WebDavConfig?, val revision: Long) : SettingsBackupEffectV2
    data class Export(val destination: BackupDestinationV2) : SettingsBackupEffectV2
    data class Import(val payload: String) : SettingsBackupEffectV2

    data object ReadImportFile : SettingsBackupEffectV2
    data object BackupToWebDav : SettingsBackupEffectV2
    data object RestoreFromWebDav : SettingsBackupEffectV2
}
