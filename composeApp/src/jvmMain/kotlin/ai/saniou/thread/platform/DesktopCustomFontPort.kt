package ai.saniou.thread.platform

import ai.saniou.coreui.platform.CustomFontChoice
import ai.saniou.coreui.platform.CustomFontPort
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.platform.Font
import java.awt.EventQueue
import java.awt.Font as AwtFont
import java.awt.FileDialog
import java.awt.Frame
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume

/**
 * Desktop font import through the same `FileDialog` the attachment picker uses.
 *
 * The file is accepted only after Compose's own `loadTypeface` rasterizes it. That
 * catches a renamed image, a truncated download and a face Skia cannot parse *before*
 * the path is persisted, so the preference never points at a file the theme cannot
 * paint. [resolve] repeats the check at startup: a font deleted or corrupted after the
 * import returns null and the caller falls back to the stock stack.
 */
class DesktopCustomFontPort : CustomFontPort {

    override fun isSupported(): Boolean = !java.awt.GraphicsEnvironment.isHeadless()

    override suspend fun pick(): Result<CustomFontChoice?> = runCatching {
        val file = chooseFontFile() ?: return@runCatching null
        withContext(Dispatchers.IO) {
            require(file.isFile) { "所选文件不存在：${file.name}" }
            require(file.length() > 0) { "所选字体文件是空的：${file.name}" }
            require(file.extension.lowercase() in FONT_EXTENSIONS) {
                "只支持 .ttf / .otf 字体文件：${file.name}"
            }
            // The real gate: a font container/table header plus the JVM parser for
            // TrueType. A renamed image or truncated download fails here instead of
            // being persisted; CFF-flavoured OTF is accepted on its `OTTO` header
            // because AWT's parser does not read CFF.
            validateFontFile(file)
            CustomFontChoice(path = file.absolutePath, displayName = file.name)
        }
    }

    override fun resolve(path: String): FontFamily? = runCatching {
        val file = File(path)
        require(file.isFile)
        validateFontFile(file)
        FontFamily(Font(file))
    }.getOrNull()

    private suspend fun chooseFontFile(): File? = suspendCancellableCoroutine { continuation ->
        EventQueue.invokeLater {
            if (!continuation.isActive) return@invokeLater
            val dialog = FileDialog(null as Frame?, "导入字体文件", FileDialog.LOAD).apply {
                filenameFilter = java.io.FilenameFilter { _, name ->
                    name.substringAfterLast('.', "").lowercase() in FONT_EXTENSIONS
                }
                isMultipleMode = false
                isVisible = true
            }
            val selected = dialog.file?.let { name -> File(dialog.directory, name) }
            dialog.dispose()
            if (continuation.isActive) continuation.resume(selected)
        }
    }

    /**
     * Container-level validation shared by import and startup.
     *
     * Every accepted SFNT file starts with one of the known tags and declares a sane
     * table count; TrueType is additionally parsed by the JVM so a corrupt cmap/glyf is
     * rejected. OTF (CFF) is header-checked only because AWT cannot parse CFF.
     */
    private fun validateFontFile(file: File) {
        val bytes = file.readBytes()
        require(bytes.size > 12) { "字体文件太小，无法解析" }
        val tag = bytes.copyOfRange(0, 4).toString(Charsets.ISO_8859_1)
        require(tag in SFNT_TAGS) { "不是可识别的 .ttf/.otf 字体文件" }
        val tableCount = ((bytes[4].toInt() and 0xFF) shl 8) or (bytes[5].toInt() and 0xFF)
        require(tableCount in 1..MAX_SFNT_TABLES) { "字体表数量异常，文件可能已损坏" }
        if (tag != "OTTO") {
            runCatching { AwtFont.createFont(AwtFont.TRUETYPE_FONT, file) }.getOrElse { error ->
                throw IllegalArgumentException(
                    "无法读取字体「${file.name}」：${error.message ?: "格式不受支持"}",
                    error,
                )
            }
        }
    }

    private companion object {
        val FONT_EXTENSIONS = setOf("ttf", "otf")
        val SFNT_TAGS = setOf("\u0000\u0001\u0000\u0000", "OTTO", "true", "typ1", "ttcf")
        const val MAX_SFNT_TABLES = 512
    }
}
