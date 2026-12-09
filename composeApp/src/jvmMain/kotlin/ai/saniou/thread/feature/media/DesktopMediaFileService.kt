package ai.saniou.thread.feature.media

import ai.saniou.coreui.platform.UserDataFileService
import ai.saniou.coreui.platform.MediaFileService
import ai.saniou.thread.network.NetworkPolicyProvider
import ai.saniou.thread.network.SaniouHttpClient
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsBytes
import io.ktor.http.HttpHeaders
import io.ktor.http.isSuccess
import java.awt.Image
import java.awt.Toolkit
import java.awt.datatransfer.DataFlavor
import java.awt.datatransfer.Transferable
import java.io.ByteArrayInputStream
import javax.imageio.ImageIO
import kotlinx.coroutines.Dispatchers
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
) : MediaFileService {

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
