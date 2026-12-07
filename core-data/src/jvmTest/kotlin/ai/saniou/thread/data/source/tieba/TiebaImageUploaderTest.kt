package ai.saniou.thread.data.source.tieba

import ai.saniou.thread.data.source.tieba.model.UploadPictureResultBean
import ai.saniou.thread.domain.model.forum.PostAttachment
import ai.saniou.thread.domain.model.forum.UploadProgress
import io.ktor.client.request.forms.MultiPartFormDataContent
import io.ktor.utils.io.ByteChannel
import io.ktor.utils.io.readRemaining
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.io.readByteArray
import kotlin.test.Test
import kotlin.test.assertEquals

class TiebaImageUploaderTest {
    @Test
    fun uploadsAllChunksAndReturnsOfficialReplyMarkup() = runBlocking {
        val requests = mutableListOf<MultiPartFormDataContent>()
        val uploader = TiebaImageUploader(
            client = TiebaPictureUploadClient { body ->
                requests += body
                response("pic-7", 1, 1)
            },
            chunkSize = 10,
        )

        val uploaded = uploader.upload(
            PostAttachment("tiny.png", png(width = 3, height = 5), "image/png"),
            forumName = "测试吧",
        )

        assertEquals(3, requests.size)
        assertEquals("#(pic,pic-7,1,1)", uploaded.markup)
    }

    @Test
    fun reportsRealChunkByteProgress() = runBlocking {
        val events = mutableListOf<UploadProgress>()
        val uploader = TiebaImageUploader(
            client = TiebaPictureUploadClient { response("pic-7", 1, 1) },
            chunkSize = 10,
        )

        uploader.upload(
            PostAttachment("tiny.png", png(width = 3, height = 5), "image/png"),
            forumName = "测试吧",
            onProgress = events::add,
        )

        // 24-byte image in 10-byte chunks: cumulative bytes after each request.
        assertEquals(0, events.first().uploadedBytes)
        assertEquals(24, events.first().totalBytes)
        assertEquals(listOf(10L, 20L, 24L), events.drop(1).map { it.uploadedBytes })
        assertEquals(1f, events.last().fraction)
    }

    @Test
    fun theMultipartCarriesTheForumDefaultWatermarkUnlessThePostTurnsItOff() = runBlocking {
        val requests = mutableListOf<MultiPartFormDataContent>()
        val uploader = TiebaImageUploader(
            client = TiebaPictureUploadClient { body ->
                requests += body
                response("pic-7", 1, 1)
            },
            chunkSize = 10_000,
        )
        val image = PostAttachment("tiny.png", png(width = 3, height = 5), "image/png")

        uploader.upload(image, forumName = "测试吧")
        // 2 = the official client's "stamp the forum name" default (TiebaLite uploader).
        assertEquals("2", requests.first().bodyText().formValue("pic_water_type"))

        requests.clear()
        uploader.upload(image, forumName = "测试吧", watermark = false)
        // 0 = explicit opt-out; omitting the field would let the server decide again.
        assertEquals("0", requests.first().bodyText().formValue("pic_water_type"))
    }

    @Test
    fun saveOriginFollowsThePerPostChoice() = runBlocking {
        val requests = mutableListOf<MultiPartFormDataContent>()
        val uploader = TiebaImageUploader(
            client = TiebaPictureUploadClient { body ->
                requests += body
                response("pic-7", 1, 1)
            },
            chunkSize = 10_000,
        )
        val image = PostAttachment("tiny.png", png(width = 3, height = 5), "image/png")

        uploader.upload(image, forumName = "测试吧")
        // Off by default: the server compresses unless the reader asks for 原图.
        assertEquals("false", requests.first().bodyText().formValue("saveOrigin"))

        requests.clear()
        uploader.upload(image, forumName = "测试吧", saveOriginal = true)
        // The reference's 原图 value (TiebaLite `ImageUploader.kt:152`) must reach the wire,
        // otherwise the toggle would be a decoration.
        assertEquals("true", requests.first().bodyText().formValue("saveOrigin"))
    }

    /** Serializes the real multipart body the client would send, without Ktor internals. */
    private suspend fun MultiPartFormDataContent.bodyText(): String = coroutineScope {
        val channel = ByteChannel()
        val writer = launch {
            writeTo(channel)
            channel.close()
        }
        val text = channel.readRemaining().readByteArray().decodeToString()
        writer.join()
        text
    }

    private fun String.formValue(name: String): String? {
        if (!contains("name=\"$name\"")) return null
        return substringAfter("name=\"$name\"")
            .substringAfter("\r\n\r\n")
            .substringBefore("\r\n")
    }

    @Test
    fun readsGifDimensionsInCommonCode() {
        val gif = "GIF89a".encodeToByteArray() + byteArrayOf(0x20, 0x00, 0x10, 0x00)
        assertEquals(ImageDimensions(32, 16), ImageDimensions.read(gif))
    }

    private fun png(width: Int, height: Int): ByteArray = byteArrayOf(
        0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A,
        0, 0, 0, 13, 0x49, 0x48, 0x44, 0x52,
        0, 0, 0, width.toByte(), 0, 0, 0, height.toByte(),
    )

    private fun response(picId: String, width: Int, height: Int) = UploadPictureResultBean(
        errorCode = "0",
        errorMsg = "",
        resourceId = "resource",
        chunkNo = "1",
        picId = picId,
        picInfo = UploadPictureResultBean.PicInfo(
            originPic = item(width, height),
            bigPic = item(width, height),
            smallPic = item(width, height),
        ),
    )

    private fun item(width: Int, height: Int) = UploadPictureResultBean.PicInfoItem(
        width = width.toString(),
        height = height.toString(),
        type = "png",
        picUrl = "https://example.test/image.png",
    )
}
