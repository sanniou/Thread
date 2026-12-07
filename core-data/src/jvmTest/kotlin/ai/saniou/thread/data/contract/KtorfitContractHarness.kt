package ai.saniou.thread.data.contract

import ai.saniou.thread.network.SaniouHttpClient
import ai.saniou.thread.network.SaniouKtorfit
import ai.saniou.thread.network.installDynamicHeader
import ai.saniou.thread.network.tieba.TiebaHttpStatusValidationPlugin
import com.squareup.wire.ProtoAdapter
import de.jensklingenberg.ktorfit.Ktorfit
import io.ktor.client.HttpClient
import io.ktor.http.parseQueryString

const val CONTRACT_BASE_URL = "https://fixture.thread.test/"

/**
 * Ktorfit client wired to a [ConnectorContractHarness]. Production `SaniouHttpClient`
 * configuration (content negotiation, Wire converters, logging) is reused as-is, so a
 * contract test exercises the same serialization path as the app.
 */
class KtorfitContract(
    val harness: ConnectorContractHarness,
    /** The same client the Ktorfit interface uses; raw-route connectors attach to it. */
    val client: HttpClient,
    val ktorfit: Ktorfit,
) : AutoCloseable {
    override fun close() = client.close()
}

fun ktorfitContract(
    vararg exchanges: FixtureExchange,
    baseUrl: String = CONTRACT_BASE_URL,
): KtorfitContract {
    val harness = ConnectorContractHarness(*exchanges)
    val client = SaniouHttpClient(harness.engine)
    return KtorfitContract(
        harness = harness,
        client = client,
        ktorfit = SaniouKtorfit(baseUrl, client),
    )
}

/**
 * Same production client wiring as [ktorfitContract] plus the Tieba non-2xx validation plugin,
 * so contract tests exercise the real Web/Official status behaviour rather than a raw decoder.
 */
fun tiebaKtorfitContract(
    vararg exchanges: FixtureExchange,
    baseUrl: String = CONTRACT_BASE_URL,
): KtorfitContract {
    val harness = ConnectorContractHarness(*exchanges)
    val client = SaniouHttpClient(harness.engine) {
        install(TiebaHttpStatusValidationPlugin)
    }
    return KtorfitContract(
        harness = harness,
        client = client,
        ktorfit = SaniouKtorfit(baseUrl, client),
    )
}

/** Production client wiring for Discourse, including the `User-Api-Key` header injection. */
fun discourseKtorfitContract(
    vararg exchanges: FixtureExchange,
    baseUrl: String = CONTRACT_BASE_URL,
    apiKey: String = "fixture-user-api-key",
): KtorfitContract {
    val harness = ConnectorContractHarness(*exchanges)
    val client = SaniouHttpClient(harness.engine) {
        installDynamicHeader("User-Api-Key") { apiKey }
    }
    return KtorfitContract(
        harness = harness,
        client = client,
        ktorfit = SaniouKtorfit(baseUrl, client),
    )
}

/** Decodes a `multipart/form-data` request body into raw part bytes keyed by form name. */
fun RecordedConnectorRequest.multipartParts(): Map<String, ByteArray> {
    val boundary = contentTypeBoundary() ?: return emptyMap()
    // ISO-8859-1 maps every byte 1:1 to a char, so binary protobuf parts survive the round trip.
    val raw = body.toString(Charsets.ISO_8859_1)
    return raw.split("--$boundary").mapNotNull { segment ->
        val part = segment.trimStart('\r', '\n')
        if (part.isEmpty() || part.startsWith("--")) return@mapNotNull null
        val headerEnd = part.indexOf("\r\n\r\n")
        if (headerEnd < 0) return@mapNotNull null
        val headerBlock = part.substring(0, headerEnd)
        val name = NAME_PATTERN.find(headerBlock)?.groupValues?.get(1) ?: return@mapNotNull null
        var content = part.substring(headerEnd + 4)
        if (content.endsWith("\r\n")) content = content.dropLast(2)
        name to content.toByteArray(Charsets.ISO_8859_1)
    }.toMap()
}

/** Text form field from a multipart body, or null when the part is absent. */
fun RecordedConnectorRequest.multipartField(name: String): String? =
    multipartParts()[name]?.toString(Charsets.UTF_8)

/**
 * Form names that appear in the multipart body *without* a `name=` parameter — e.g. the empty-name
 * parts Ktorfit's `@Part("")` used to emit. Empty when every part is properly named.
 */
fun RecordedConnectorRequest.multipartUnnamedPartCount(): Int {
    val boundary = contentTypeBoundary() ?: return 0
    val raw = body.toString(Charsets.ISO_8859_1)
    return raw.split("--$boundary").count { segment ->
        val part = segment.trimStart('\r', '\n')
        part.isNotEmpty() && !part.startsWith("--") &&
            part.indexOf("\r\n\r\n").let { it >= 0 } &&
            NAME_PATTERN.find(part.substring(0, part.indexOf("\r\n\r\n"))) == null
    }
}

/** Decodes the Wire protobuf `data` part that Tieba protobuf endpoints upload. */
fun <T> RecordedConnectorRequest.multipartProto(
    adapter: ProtoAdapter<T>,
    name: String = "data",
): T {
    val bytes = checkNotNull(multipartParts()[name]) { "Missing multipart part '$name'" }
    return adapter.decode(bytes)
}

/** Decodes an `application/x-www-form-urlencoded` request body. */
fun RecordedConnectorRequest.formFields(): Map<String, String> {
    if (body.isEmpty()) return emptyMap()
    return parseQueryString(bodyText).entries().associate { (key, values) ->
        key to values.firstOrNull().orEmpty()
    }
}

/** Parsed query string with repeated keys preserved (e.g. `tags[]`, `post_ids[]`). */
fun RecordedConnectorRequest.queryParameters(): Map<String, List<String>> =
    parseQueryString(query).entries().associate { (key, values) -> key to values }

private fun RecordedConnectorRequest.contentTypeBoundary(): String? {
    val contentType = bodyContentType ?: return null
    if (!contentType.startsWith("multipart/", ignoreCase = true)) return null
    return BOUNDARY_PATTERN.find(contentType)?.groupValues?.get(1)
}

private val NAME_PATTERN = Regex("""name="([^"]*)"""")
private val BOUNDARY_PATTERN = Regex("""boundary="?([^";]+)"?""")
