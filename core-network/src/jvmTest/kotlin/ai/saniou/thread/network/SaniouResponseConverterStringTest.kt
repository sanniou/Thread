package ai.saniou.thread.network

import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * The `String` response path used to `drop(1).dropLast(1)` unconditionally, which corrupted every
 * non-JSON body: `ref` HTML lost its leading `<` and trailing `>`, and a bare-text response lost
 * its first and last character.
 *
 * The end-to-end Ktorfit path (a real HTML body arriving intact) is covered by
 * `NmbPostingContractTest` and `NmbXdContractTest` in `:core-data`; these tests pin the shared
 * normalisation rule itself.
 */
class SaniouResponseConverterStringTest {

    @Test
    fun aJsonStringLiteralIsUnquoted() {
        assertEquals("订阅大成功→_→", "\"订阅大成功→_→\"".unquoteJsonStringOrSelf())
        assertEquals("取消订阅成功!", "\"取消订阅成功!\"".unquoteJsonStringOrSelf())
    }

    @Test
    fun htmlIsReturnedUnchanged() {
        val html = """<div class="h-threads-item">引用内容</div>"""

        assertEquals(html, html.unquoteJsonStringOrSelf())
    }

    @Test
    fun bareTextIsReturnedUnchanged() {
        assertEquals("取消订阅成功!", "取消订阅成功!".unquoteJsonStringOrSelf())
        assertEquals("a", "a".unquoteJsonStringOrSelf())
        assertEquals("", "".unquoteJsonStringOrSelf())
    }

    @Test
    fun aJsonArrayOrObjectBodyIsNotMistakenForAStringLiteral() {
        val array = """[{"url":"https://image.nmb.best/","rate":0.05}]"""
        val obj = """{"success":false,"error":"必须登入领取饼干后才可以访问"}"""

        assertEquals(array, array.unquoteJsonStringOrSelf())
        assertEquals(obj, obj.unquoteJsonStringOrSelf())
    }

    @Test
    fun aBodyThatMerelyStartsAndEndsWithAQuoteCharacterIsLeftAlone() {
        // Not a single JSON string literal: parsing yields an array/object or fails outright.
        assertEquals("\"a\" and \"b\"", "\"a\" and \"b\"".unquoteJsonStringOrSelf())
        assertEquals("\"unterminated", "\"unterminated".unquoteJsonStringOrSelf())
    }

    @Test
    fun escapedQuotesInsideAStringLiteralAreDecoded() {
        assertEquals("say \"hi\"", "\"say \\\"hi\\\"\"".unquoteJsonStringOrSelf())
    }

    @Test
    fun unicodeEscapesAreStillDecoded() {
        assertEquals("""{"msg":"中文"}""", """{"msg":"\u4e2d\u6587"}""".encodeToByteArray().decodeUnicodeEscapes())
    }
}
