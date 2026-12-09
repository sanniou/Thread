package ai.saniou.thread.feature.auth

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The QR contract is the reference app's (`docs/reference/lightdao-inventory.md:287-288`:
 * "QR payload must be JSON `{name, cookie}`"). Anything else has to be refused by name — a bare
 * hash, a login URL or an avatar picture must never be stored as a cookie.
 */
class AuthCookiePayloadTest {

    @Test
    fun parsesTheDocumentedNameCookieObject() {
        val parsed = AuthCookiePayloadCodec.parse(
            """{"name":"小号","cookie":"abc123"}""",
        )

        val payload = assertIs<AuthCookiePayloadParse.Parsed>(parsed).payload
        assertEquals("小号", payload.alias)
        assertEquals("abc123", payload.cookie)
    }

    @Test
    fun acceptsAliasAsTheLabelAndUnknownKeys() {
        val parsed = AuthCookiePayloadCodec.parse(
            """{"alias":"备用","cookie":"abc123","source":"nmb"}""",
        )

        val payload = assertIs<AuthCookiePayloadParse.Parsed>(parsed).payload
        assertEquals("备用", payload.alias)
        assertEquals("abc123", payload.cookie)
    }

    @Test
    fun aNameIsOptional() {
        val parsed = AuthCookiePayloadCodec.parse("""{"cookie":"abc123"}""")

        assertNull(assertIs<AuthCookiePayloadParse.Parsed>(parsed).payload.alias)
    }

    @Test
    fun stripsThePrefixPeoplePasteAlongWithTheHash() {
        val parsed = AuthCookiePayloadCodec.parse("""{"name":"x","cookie":"userhash=abc123"}""")

        assertEquals("abc123", assertIs<AuthCookiePayloadParse.Parsed>(parsed).payload.cookie)
    }

    @Test
    fun trimsSurroundingWhitespaceLikeAClipboardWould() {
        val parsed = AuthCookiePayloadCodec.parse("  \n{\"cookie\":\" abc123 \"}\n ")

        assertEquals("abc123", assertIs<AuthCookiePayloadParse.Parsed>(parsed).payload.cookie)
    }

    @Test
    fun rejectsBlankContentByName() {
        val parsed = AuthCookiePayloadCodec.parse("   ")
        assertEquals("二维码内容为空", assertIs<AuthCookiePayloadParse.Invalid>(parsed).reason)
    }

    @Test
    fun rejectsABareHashInsteadOfGuessing() {
        val parsed = AuthCookiePayloadCodec.parse("abc123")
        assertTrue(
            assertIs<AuthCookiePayloadParse.Invalid>(parsed).reason.contains("JSON"),
        )
    }

    @Test
    fun rejectsAJsonObjectWithoutACookie() {
        val parsed = AuthCookiePayloadCodec.parse("""{"name":"小号"}""")
        assertEquals(
            "二维码里没有 cookie 字段",
            assertIs<AuthCookiePayloadParse.Invalid>(parsed).reason,
        )
    }

    @Test
    fun rejectsANonStringCookie() {
        val parsed = AuthCookiePayloadCodec.parse("""{"cookie":12345}""")
        assertEquals(
            "二维码里没有 cookie 字段",
            assertIs<AuthCookiePayloadParse.Invalid>(parsed).reason,
        )
    }

    @Test
    fun rejectsANonObjectPayload() {
        val parsed = AuthCookiePayloadCodec.parse("""["abc123"]""")
        assertTrue(
            assertIs<AuthCookiePayloadParse.Invalid>(parsed).reason.contains("JSON"),
        )
    }

    @Test
    fun loginInputsUseTheFieldNamesTheSourceDeclared() {
        val inputs = AuthCookiePayloadCodec.loginInputs(
            AuthCookiePayload(alias = "小号", cookie = "abc123"),
        )
        assertEquals(mapOf("cookie" to "abc123", "alias" to "小号"), inputs)

        val anonymous = AuthCookiePayloadCodec.loginInputs(
            AuthCookiePayload(alias = null, cookie = "abc123"),
        )
        assertEquals(mapOf("cookie" to "abc123"), anonymous)
    }
}
