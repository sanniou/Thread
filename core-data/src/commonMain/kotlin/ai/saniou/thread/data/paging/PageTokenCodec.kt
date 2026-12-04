package ai.saniou.thread.data.paging

import ai.saniou.thread.domain.paging.PagingKind
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject

/**
 * 当前分页令牌信封的版本号。
 *
 * 版本不匹配或形状被篡改的令牌一律视为无效（[InvalidPageToken]），
 * 表面层将其转换为"重置并重试"，而不是崩溃。
 */
const val PAGE_TOKEN_VERSION = 1

/**
 * 令牌无法解码或违反信封契约（版本、形状、source、surface、kind 不合法）
 * 时抛出。
 *
 * 表面层应将此异常转换为"重置并重试"。
 */
class InvalidPageToken(
    message: String,
    cause: Throwable? = null,
) : Exception(message, cause)

/**
 * 令牌与当前查询不匹配（query fingerprint 不一致）时抛出。
 *
 * 该令牌属于另一个查询，是过期的，表面层应从 `PageAnchor.Start` 重新开始，
 * 而不是复用。
 */
class StalePageToken(
    message: String,
) : Exception(message)

/**
 * 不透明分页令牌的 JSON 信封。
 *
 * 信封只负责携带和校验元信息（版本、来源、表面、查询、策略），
 * [payload] 是 source 私有的分页状态（页码、游标值、窗口 post ids 等），
 * 编解码层与表现层都不解释其内容——解析 source 私有载荷属于适配器职责。
 *
 * 示例载荷：
 * - `{"v":1,"source":"tieba","surface":"comments","query":"po:0;rev:0","kind":"NUMBERED","payload":{"page":2}}`
 * - `{"v":1,"source":"social","surface":"timeline","query":"all","kind":"CURSOR","payload":{"value":"12345"}}`
 */
@Serializable
data class PageTokenEnvelope(
    @SerialName("v") val version: Int,
    val source: String,
    val surface: String,
    val query: String,
    val kind: PagingKind,
    val payload: JsonObject? = null,
)

/**
 * 无状态的分页令牌编解码器（KMP 安全，基于 kotlinx.serialization）。
 *
 * 编码由 source 适配器从 source 自有数据构造信封；解码校验版本、形状、
 * source、surface、query、kind：
 * - query 不匹配抛 [StalePageToken]（令牌过期，重新开始）；
 * - 其余失败（版本未知、形状被篡改、source/surface 不匹配、载荷畸形、
 *   JSON 语法错误等）抛 [InvalidPageToken]。
 */
object PageTokenCodec {

    /**
     * 严格 JSON：未知字段、缺失字段都会被识别为被篡改的令牌。
     * `encodeDefaults = false` 使 null 载荷在编码时被省略。
     */
    private val json = Json { encodeDefaults = false }

    /**
     * 将信封编码为不透明令牌字符串。
     */
    fun encode(envelope: PageTokenEnvelope): String =
        json.encodeToString(PageTokenEnvelope.serializer(), envelope)

    /**
     * 便捷编码：以当前版本构造信封并编码。
     *
     * @param source 来源标识（如 "tieba"、"discourse"）
     * @param surface 分页表面（如 "comments"、"feed"）
     * @param query 查询指纹（filter/sort/search/po/reverse 等）
     * @param kind 分页策略
     * @param payload source 私有载荷，可为 null
     */
    fun encode(
        source: String,
        surface: String,
        query: String,
        kind: PagingKind,
        payload: JsonObject? = null,
    ): String = encode(
        PageTokenEnvelope(
            version = PAGE_TOKEN_VERSION,
            source = source,
            surface = surface,
            query = query,
            kind = kind,
            payload = payload,
        )
    )

    /**
     * 解码并校验令牌。
     *
     * @param raw 令牌字符串
     * @param expectedSource 解码方所属的 source
     * @param expectedSurface 解码方所属的 surface
     * @param expectedQuery 当前查询指纹
     * @return 通过校验的信封
     * @throws InvalidPageToken 版本未知、形状被篡改、source/surface 不匹配、
     *   kind 未知、载荷畸形或 JSON 语法错误
     * @throws StalePageToken 令牌的查询指纹与 [expectedQuery] 不一致
     */
    fun decode(
        raw: String,
        expectedSource: String,
        expectedSurface: String,
        expectedQuery: String,
    ): PageTokenEnvelope {
        val envelope = try {
            json.decodeFromString(PageTokenEnvelope.serializer(), raw)
        } catch (e: Exception) {
            // JSON 语法错误、字段缺失、类型不符、载荷不是 JSON 对象等
            throw InvalidPageToken("Malformed page token: ${e.message}", e)
        }
        if (envelope.version != PAGE_TOKEN_VERSION) {
            throw InvalidPageToken("Unsupported page token version: ${envelope.version}")
        }
        requireNonBlank(envelope.source, "source")
        requireNonBlank(envelope.surface, "surface")
        requireNonBlank(envelope.query, "query")
        if (envelope.source != expectedSource) {
            throw InvalidPageToken(
                "Page token source mismatch: expected '$expectedSource', got '${envelope.source}'"
            )
        }
        if (envelope.surface != expectedSurface) {
            throw InvalidPageToken(
                "Page token surface mismatch: expected '$expectedSurface', got '${envelope.surface}'"
            )
        }
        if (envelope.query != expectedQuery) {
            throw StalePageToken(
                "Page token query mismatch: expected '$expectedQuery', got '${envelope.query}'"
            )
        }
        return envelope
    }

    private fun requireNonBlank(value: String, field: String) {
        if (value.isBlank()) {
            throw InvalidPageToken("Page token field '$field' must not be blank")
        }
    }
}
