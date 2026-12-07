package ai.saniou.thread.v2.auth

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
class AuthCookiePayloadV2Test {

    @Test
    fun parsesTheDocumentedNameCookieObject() {
        val parsed = AuthCookiePayloadV2Codec.parse(
            """{"name":"小号","cookie":"abc123"}""",
        )

        val payload = assertIs<AuthCookiePayloadParseV2.Parsed>(parsed).payload
        assertEquals("小号", payload.alias)
        assertEquals("abc123", payload.cookie)
    }

    @Test
    fun acceptsAliasAsTheLabelAndUnknownKeys() {
        val parsed = AuthCookiePayloadV2Codec.parse(
            """{"alias":"备用","cookie":"abc123","source":"nmb"}""",
        )

        val payload = assertIs<AuthCookiePayloadParseV2.Parsed>(parsed).payload
        assertEquals("备用", payload.alias)
        assertEquals("abc123", payload.cookie)
    }

    @Test
    fun aNameIsOptional() {
        val parsed = AuthCookiePayloadV2Codec.parse("""{"cookie":"abc123"}""")

        assertNull(assertIs<AuthCookiePayloadParseV2.Parsed>(parsed).payload.alias)
    }

    @Test
    fun stripsThePrefixPeoplePasteAlongWithTheHash() {
        val parsed = AuthCookiePayloadV2Codec.parse("""{"name":"x","cookie":"userhash=abc123"}""")

        assertEquals("abc123", assertIs<AuthCookiePayloadParseV2.Parsed>(parsed).payload.cookie)
    }

    @Test
    fun trimsSurroundingWhitespaceLikeAClipboardWould() {
        val parsed = AuthCookiePayloadV2Codec.parse("  \n{\"cookie\":\" abc123 \"}\n ")

        assertEquals("abc123", assertIs<AuthCookiePayloadParseV2.Parsed>(parsed).payload.cookie)
    }

    @Test
    fun rejectsBlankContentByName() {
        val parsed = AuthCookiePayloadV2Codec.parse("   ")
        assertEquals("二维码内容为空", assertIs<AuthCookiePayloadParseV2.Invalid>(parsed).reason)
    }

    @Test
    fun rejectsABareHashInsteadOfGuessing() {
        val parsed = AuthCookiePayloadV2Codec.parse("abc123")
        assertTrue(
            assertIs<AuthCookiePayloadParseV2.Invalid>(parsed).reason.contains("JSON"),
        )
    }

    @Test
    fun rejectsAJsonObjectWithoutACookie() {
        val parsed = AuthCookiePayloadV2Codec.parse("""{"name":"小号"}""")
        assertEquals(
            "二维码里没有 cookie 字段",
            assertIs<AuthCookiePayloadParseV2.Invalid>(parsed).reason,
        )
    }

    @Test
    fun rejectsANonStringCookie() {
        val parsed = AuthCookiePayloadV2Codec.parse("""{"cookie":12345}""")
        assertEquals(
            "二维码里没有 cookie 字段",
            assertIs<AuthCookiePayloadParseV2.Invalid>(parsed).reason,
        )
    }

    @Test
    fun rejectsANonObjectPayload() {
        val parsed = AuthCookiePayloadV2Codec.parse("""["abc123"]""")
        assertTrue(
            assertIs<AuthCookiePayloadParseV2.Invalid>(parsed).reason.contains("JSON"),
        )
    }

    @Test
    fun loginInputsUseTheFieldNamesTheSourceDeclared() {
        val inputs = AuthCookiePayloadV2Codec.loginInputs(
            AuthCookiePayloadV2(alias = "小号", cookie = "abc123"),
        )
        assertEquals(mapOf("cookie" to "abc123", "alias" to "小号"), inputs)

        val anonymous = AuthCookiePayloadV2Codec.loginInputs(
            AuthCookiePayloadV2(alias = null, cookie = "abc123"),
        )
        assertEquals(mapOf("cookie" to "abc123"), anonymous)
    }
}
