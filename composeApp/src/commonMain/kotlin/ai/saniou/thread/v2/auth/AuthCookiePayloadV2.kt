package ai.saniou.thread.v2.auth

import androidx.compose.runtime.Immutable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/**
 * The cookie handoff a QR code carries.
 *
 * The reference clients encode `{"name": "...", "cookie": "..."}` as JSON
 * (`docs/reference/lightdao-inventory.md:287-288`: "QR payload must be JSON `{name, cookie}`").
 * Nothing else is accepted: a QR that decodes to a bare hash, a URL or a login page must be
 * rejected with a named reason instead of being pasted into the cookie field as if it were one.
 */
@Immutable
data class AuthCookiePayloadV2(
    /** The scanner's label for the credential; optional, the site name is used when absent. */
    val alias: String?,
    val cookie: String,
)

/** Outcome of decoding a pasted/scanned QR payload. */
sealed interface AuthCookiePayloadParseV2 {
    data class Parsed(val payload: AuthCookiePayloadV2) : AuthCookiePayloadParseV2
    data class Invalid(val reason: String) : AuthCookiePayloadParseV2
}

/**
 * Pure decoder for the QR/paste handoff contract.
 *
 * Accepts only a JSON object; `name` and `alias` are interchangeable labels because the
 * reference app writes `name` while its own cookie list shows the alias. The cookie value is
 * normalised the same way the NMB login connector normalises manual input
 * (`NmbCapabilityConnectors.kt`: `userhash=` prefix stripped), so a scanned payload and a
 * pasted hash produce the identical credential.
 */
object AuthCookiePayloadV2Codec {

    private val json = Json { ignoreUnknownKeys = true; isLenient = false }

    fun parse(raw: String): AuthCookiePayloadParseV2 {
        val text = raw.trim()
        if (text.isEmpty()) {
            return AuthCookiePayloadParseV2.Invalid("二维码内容为空")
        }
        val element = runCatching { json.parseToJsonElement(text) }.getOrNull()
        val obj = element as? JsonObject
            ?: return AuthCookiePayloadParseV2.Invalid("二维码内容不是 {\"name\":…,\"cookie\":…} JSON")
        // Trim like the manual form does (`NmbCapabilityConnectors.kt`): a cookie never carries
        // surrounding whitespace, and a clipboard paste usually does.
        val cookie = obj.string("cookie")?.trim()?.removePrefix("userhash=")
        if (cookie.isNullOrBlank()) {
            return AuthCookiePayloadParseV2.Invalid("二维码里没有 cookie 字段")
        }
        val alias = (obj.string("name") ?: obj.string("alias"))?.trim()?.takeIf { it.isNotEmpty() }
        return AuthCookiePayloadParseV2.Parsed(AuthCookiePayloadV2(alias = alias, cookie = cookie))
    }

    /** Login inputs for a parsed payload; the field names are the ones the source declared. */
    fun loginInputs(payload: AuthCookiePayloadV2): Map<String, String> = buildMap {
        put("cookie", payload.cookie)
        payload.alias?.let { put("alias", it) }
    }

    private fun JsonObject.string(key: String): String? =
        (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull
}
