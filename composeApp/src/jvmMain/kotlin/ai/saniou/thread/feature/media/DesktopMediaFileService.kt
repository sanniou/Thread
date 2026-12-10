package ai.saniou.thread.feature.media

import ai.saniou.coreui.platform.UserDataFileService
import ai.saniou.coreui.platform.MediaFileService
import ai.saniou.thread.feature.media.downloads.MediaDownloadTransport
import ai.saniou.thread.feature.media.downloads.desktopMediaLibraryDirectory
import ai.saniou.thread.network.NetworkPolicyProvider
import ai.saniou.thread.network.SaniouHttpClient
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsBytes
import io.ktor.client.statement.bodyAsChannel
import io.ktor.http.HttpHeaders
import io.ktor.http.isSuccess
import io.ktor.utils.io.readAvailable
import java.awt.Image
import java.awt.Toolkit
import java.awt.datatransfer.DataFlavor
import java.awt.datatransfer.Transferable
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileOutputStream
import javax.imageio.ImageIO
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/**
 * Desktop implementation of [MediaFileService].
 *
 * Bytes are fetched with the app's own Ktor client so the selected DoH chain and
 * HTTP/SOCKS5 proxy apply exactly as they do for the page. The save itself goes
 * through [UserDataFileService.exportBytes], i.e. the existing `FileDialog` save
 * path — the same one the user-data export uses — instead of a second picker that
 * would behave differently.
 *
 * Nothing is fabricated: a cancel, an empty body, an HTTP failure or a decode
 * failure each return a real `Result.failure` that the viewer renders inline.
 */
class DesktopMediaFileService(
    private val networkPolicy: NetworkPolicyProvider? = null,
    private val files: UserDataFileService,
) : MediaFileService, MediaDownloadTransport {

    private val client by lazy { SaniouHttpClient(networkPolicy) }

    override fun canSaveImage(): Boolean = true

    override suspend fun saveImage(url: String, suggestedFileName: String): Result<String> =
        runCatching {
            val bytes = fetchBytes(url)
            files.exportBytes(
                suggestedFileName = suggestedFileName,
                bytes = bytes,
                dialogTitle = "保存图片",
            ).getOrThrow()
        }

    override fun canCopyImage(): Boolean = true

    override suspend fun copyImage(url: String): Result<Unit> = runCatching {
        val bytes = fetchBytes(url)
        val image = withContext(Dispatchers.IO) {
            ImageIO.read(ByteArrayInputStream(bytes))
        } ?: error("这个地址不是可解码的图片")
        withContext(Dispatchers.Default) {
            Toolkit.getDefaultToolkit().systemClipboard
                .setContents(TransferableImage(image), null)
        }
    }

    /**
     * Offline download: streams straight into the app's media library directory.
     *
     * This is the same `client` (DoH, proxy, timeout and rate limits) the viewer uses,
     * so an offline copy obeys the user's network policy. The final name appears only
     * after the complete body is written; a cancel/failure deletes the `.part` file and
     * reports the real error. Progress is the bytes actually read off the socket.
     */
    override suspend fun download(
        url: String,
        suggestedFileName: String,
        onProgress: (receivedBytes: Long, totalBytes: Long?) -> Unit,
    ): Result<String> = try {
        Result.success(withContext(Dispatchers.IO) {
            require(url.startsWith("http://") || url.startsWith("https://")) {
                "只支持 http(s) 下载地址：$url"
            }
            val response = client.get(url)
            check(response.status.isSuccess()) {
                "下载失败：HTTP ${response.status.value}"
            }
            val total = response.headers[HttpHeaders.ContentLength]?.toLongOrNull()
            val directory = desktopMediaLibraryDirectory().apply { mkdirs() }
            val safeName = suggestedFileName
                .replace(Regex("[\\\\/:*?\"<>|\\u0000-\\u001f]"), "_")
                .take(120)
                .ifBlank { "media-${System.currentTimeMillis()}" }
            val target = File(directory, safeName)
            val temporary = File(directory, "$safeName.part")
            val channel = response.bodyAsChannel()
            val buffer = ByteArray(64 * 1024)
            var received = 0L
            try {
                FileOutputStream(temporary).use { output ->
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val read = channel.readAvailable(buffer, 0, buffer.size)
                        if (read <= 0) break
                        output.write(buffer, 0, read)
                        received += read
                        onProgress(received, total)
                    }
                }
                // Complete file on disk; only now does it become a rename target.
                check(temporary.isFile && temporary.length() > 0) { "下载内容为空" }
                if (target.exists()) target.delete()
                check(temporary.renameTo(target)) { "无法写入媒体库：${target.absolutePath}" }
                target.absolutePath
            } catch (failure: Throwable) {
                temporary.delete()
                throw failure
            }
        })
    } catch (cancelled: kotlinx.coroutines.CancellationException) {
        throw cancelled
    } catch (error: Throwable) {
        Result.failure(error)
    }

    private suspend fun fetchBytes(url: String): ByteArray {
        require(url.startsWith("http://") || url.startsWith("https://")) {
            "只支持 http(s) 图片地址：$url"
        }
        return withContext(Dispatchers.IO) {
            val response = client.get(url)
            check(response.status.isSuccess()) {
                "图片请求失败：HTTP ${response.status.value}"
            }
            val contentType = response.headers[HttpHeaders.ContentType].orEmpty()
            check(
                contentType.isBlank() ||
                    contentType.startsWith("image/", ignoreCase = true) ||
                    contentType.startsWith("application/octet-stream", ignoreCase = true),
            ) {
                "这个地址不是图片：$contentType"
            }
            val bytes = response.bodyAsBytes()
            require(bytes.isNotEmpty()) { "图片内容为空" }
            bytes
        }
    }
}

/** AWT transferable wrapper so "copy image" puts pixels, not a URL, on the clipboard. */
private class TransferableImage(private val image: Image) : Transferable {
    override fun getTransferDataFlavors(): Array<DataFlavor> = arrayOf(imageFlavor)

    override fun isDataFlavorSupported(flavor: DataFlavor): Boolean = flavor == imageFlavor

    override fun getTransferData(flavor: DataFlavor): Any {
        require(flavor == imageFlavor) { "unsupported flavor: $flavor" }
        return image
    }
}

private val imageFlavor: DataFlavor = DataFlavor.imageFlavor
