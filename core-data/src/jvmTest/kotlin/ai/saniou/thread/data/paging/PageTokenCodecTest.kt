package ai.saniou.thread.data.paging

import ai.saniou.thread.domain.paging.PagingKind
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

/**
 * Wave 1 令牌编解码测试：往返、版本/形状/来源校验、查询过期、畸形载荷。
 */
class PageTokenCodecTest {

    private val source = "tieba"
    private val surface = "comments"
    private val query = "po:0;rev:0"

    @Test
    fun roundTripsEnvelopeWithPayload() {
        val payload = buildJsonObject {
            put("page", 2)
        }
        val raw = PageTokenCodec.encode(
            source = source,
            surface = surface,
            query = query,
            kind = PagingKind.NUMBERED,
            payload = payload,
        )

        val decoded = PageTokenCodec.decode(raw, source, surface, query)

        assertEquals(PAGE_TOKEN_VERSION, decoded.version)
        assertEquals(source, decoded.source)
        assertEquals(surface, decoded.surface)
        assertEquals(query, decoded.query)
        assertEquals(PagingKind.NUMBERED, decoded.kind)
        assertEquals(payload, decoded.payload)
    }

    @Test
    fun roundTripsEnvelopeObjectDirectly() {
        val envelope = PageTokenEnvelope(
            version = PAGE_TOKEN_VERSION,
            source = "discourse",
            surface = "topic",
            query = "t1",
            kind = PagingKind.WINDOW,
            payload = buildJsonObject {
                put("highest", 42)
            },
        )
        val raw = PageTokenCodec.encode(envelope)

        val decoded = PageTokenCodec.decode(raw, "discourse", "topic", "t1")

        assertEquals(envelope, decoded)
    }

    @Test
    fun encodeOmitsNullPayloadAndDecodesBackAsNull() {
        val raw = PageTokenCodec.encode(
            source = source,
            surface = surface,
            query = query,
            kind = PagingKind.NUMBERED,
        )

        val decoded = PageTokenCodec.decode(raw, source, surface, query)

        assertNull(decoded.payload)
        // 载荷为空时编码省略该字段
        assertEquals(false, raw.contains("\"payload\""))
    }

    @Test
    fun rejectsUnknownVersion() {
        val raw = """{"v":2,"source":"tieba","surface":"comments","query":"q","kind":"NUMBERED"}"""

        assertFailsWith<InvalidPageToken> {
            PageTokenCodec.decode(raw, source, surface, query)
        }
    }

    @Test
    fun rejectsMissingVersionField() {
        // 版本字段被删除（形状被篡改）
        val raw = """{"source":"tieba","surface":"comments","query":"q","kind":"NUMBERED"}"""

        assertFailsWith<InvalidPageToken> {
            PageTokenCodec.decode(raw, source, surface, query)
        }
    }

    @Test
    fun rejectsWrongSource() {
        val raw = PageTokenCodec.encode(
            source = "nmb",
            surface = surface,
            query = query,
            kind = PagingKind.NUMBERED,
        )

        assertFailsWith<InvalidPageToken> {
            PageTokenCodec.decode(raw, source, surface, query)
        }
    }

    @Test
    fun rejectsWrongSurface() {
        val raw = PageTokenCodec.encode(
            source = source,
            surface = "feed",
            query = query,
            kind = PagingKind.NUMBERED,
        )

        assertFailsWith<InvalidPageToken> {
            PageTokenCodec.decode(raw, source, surface, query)
        }
    }

    @Test
    fun rejectsWrongQueryWithStalePageToken() {
        val raw = PageTokenCodec.encode(
            source = source,
            surface = surface,
            query = "po:1;rev:0",
            kind = PagingKind.NUMBERED,
        )

        assertFailsWith<StalePageToken> {
            PageTokenCodec.decode(raw, source, surface, query)
        }
    }

    @Test
    fun rejectsMalformedJson() {
        assertFailsWith<InvalidPageToken> {
            PageTokenCodec.decode("not-json", source, surface, query)
        }
        assertFailsWith<InvalidPageToken> {
            PageTokenCodec.decode("", source, surface, query)
        }
    }

    @Test
    fun rejectsMalformedPayload() {
        // 载荷不是 JSON 对象（字符串）
        val raw =
            """{"v":1,"source":"tieba","surface":"comments","query":"q","kind":"NUMBERED","payload":"page-2"}"""

        assertFailsWith<InvalidPageToken> {
            PageTokenCodec.decode(raw, source, surface, query)
        }
    }

    @Test
    fun rejectsBlankRequiredFields() {
        val blankSource =
            """{"v":1,"source":"","surface":"comments","query":"q","kind":"NUMBERED"}"""
        val blankSurface =
            """{"v":1,"source":"tieba","surface":" ","query":"q","kind":"NUMBERED"}"""
        val blankQuery =
            """{"v":1,"source":"tieba","surface":"comments","query":"","kind":"NUMBERED"}"""

        assertFailsWith<InvalidPageToken> {
            PageTokenCodec.decode(blankSource, source, surface, query)
        }
        assertFailsWith<InvalidPageToken> {
            PageTokenCodec.decode(blankSurface, source, surface, query)
        }
        assertFailsWith<InvalidPageToken> {
            PageTokenCodec.decode(blankQuery, source, surface, query)
        }
    }

    @Test
    fun rejectsUnknownKind() {
        val raw =
            """{"v":1,"source":"tieba","surface":"comments","query":"q","kind":"PAGINATION"}"""

        assertFailsWith<InvalidPageToken> {
            PageTokenCodec.decode(raw, source, surface, query)
        }
    }

    @Test
    fun rejectsTamperedShapeWithUnknownField() {
        val raw =
            """{"v":1,"source":"tieba","surface":"comments","query":"q","kind":"NUMBERED","extra":true}"""

        assertFailsWith<InvalidPageToken> {
            PageTokenCodec.decode(raw, source, surface, query)
        }
    }
}
