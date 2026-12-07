package ai.saniou.thread.data.source.store

import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.JsonDecoder

/**
 * LD士多的响应包络。
 *
 * 线上实测（2026-12-07）两条必须记住的事实：
 * 1. 字段是 **snake_case**（`is_system`、`product_count`、`final_price`），但商品对象里
 *    同时混着 camelCase（`availableStock`、`cdkStats`、`purchase_limit`）。
 * 2. **2xx 也可能是业务失败**：`GET /api/shop/products/{id}/external-link` 对没有外链的
 *    商品回 `200 {"success":false,"error":{...}}`。所以只看 HTTP 状态码会把失败当成功。
 */
@Serializable
data class StoreEnvelope<T>(
    val success: Boolean? = null,
    val data: T? = null,
    val error: StoreError? = null,
    /** 某些端点把错误放在顶层（`{"code":"NOT_FOUND","message":"..."}`）。 */
    val code: String? = null,
    val message: String? = null,
)

@Serializable
data class StoreError(
    val code: String? = null,
    val message: String? = null,
    val status: Int? = null,
)

@Serializable
data class StoreCategoriesPayload(
    val categories: List<StoreCategoryDto> = emptyList(),
)

@Serializable
data class StoreCategoryDto(
    val id: Long? = null,
    val name: String = "",
    val icon: String? = null,
    @SerialName("sort_order")
    val sortOrder: Int? = null,
    @SerialName("product_count")
    val productCount: Int? = null,
)

@Serializable
data class StoreProductsPayload(
    val products: List<StoreProductDto> = emptyList(),
    val pagination: StorePaginationDto? = null,
)

@Serializable
data class StorePaginationDto(
    val total: Int? = null,
    val page: Int? = null,
    @SerialName("pageSize")
    val pageSize: Int? = null,
    @SerialName("totalPages")
    val totalPages: Int? = null,
)

/**
 * 商品。id 在线上既可能是数字（`13376`）也可能是 UUID 字符串
 * （`cc40d614-87fe-44a7-935f-b69eb732dea7`），所以解析成字符串。
 */
@Serializable
data class StoreProductDto(
    @Serializable(with = StoreIdSerializer::class)
    @SerialName("id")
    val id: String = "",
    val name: String = "",
    val description: String = "",
    @Serializable(with = StorePriceSerializer::class)
    val price: String? = null,
    @Serializable(with = StorePriceSerializer::class)
    val discount: String? = null,
    @Serializable(with = StorePriceSerializer::class)
    @SerialName("final_price")
    val finalPrice: String? = null,
    @SerialName("image_url")
    val imageUrl: String? = null,
    @Serializable(with = StoreNullableIdSerializer::class)
    @SerialName("category_id")
    val categoryId: String? = null,
    @SerialName("category_name")
    val categoryName: String? = null,
    val stock: Int? = null,
    @SerialName("sold_count")
    val soldCount: Int? = null,
    @SerialName("product_type")
    val productType: String? = null,
    @SerialName("seller_name")
    val sellerName: String? = null,
    @SerialName("canPurchase")
    val canPurchase: Boolean? = null,
)

@Serializable
data class StoreProductPayload(
    val product: StoreProductDto? = null,
)

/** `external-link` 的 data：线上给 `paymentLink`，参考客户端也接受 `url`。 */
@Serializable
data class StoreExternalLinkPayload(
    val paymentLink: String? = null,
    val url: String? = null,
)

/**
 * 商品 id 在线上既可能是数字也可能是 UUID 字符串（实测同一个列表里两种都有），
 * 而分类 id 是数字。统一读成字符串，调用方不需要关心是哪种。
 */
object StoreIdSerializer : KSerializer<String> {
    override val descriptor: SerialDescriptor =
        PrimitiveSerialDescriptor("StoreId", PrimitiveKind.STRING)

    override fun deserialize(decoder: Decoder): String {
        val json = decoder as? JsonDecoder ?: return decoder.decodeString()
        val element = json.decodeJsonElement()
        if (element is JsonNull) return ""
        return (element as? JsonPrimitive)?.content?.takeIf { it != "null" }.orEmpty()
    }

    override fun serialize(encoder: Encoder, value: String) = encoder.encodeString(value)
}

/**
 * 价格字段：线上是 **JSON 数字**（`"price":100,"final_price":80`，2026-12-07 实测），
 * 但同一个站点的其它端点也出现过字符串（`"99.00"`）。kotlinx 的 `isLenient` 不会把
 * 数字塞进 `String` 字段 —— 只声明 `String?` 会让整个商品列表解码失败，页面只剩
 * "读取商品失败"。
 *
 * 所以读的是 `JsonPrimitive.content`：数字 `100` 与字符串 `"99.00"` 都原样变成服务端的
 * 那段文本，既不补零也不截断。这是"价格用服务端字符串"那条规则的前提 —— 解析成
 * `Double` 再格式化会凭空造出一个小数位，而客户端的数字格式不是站点的事实。
 */
object StorePriceSerializer : KSerializer<String?> {
    override val descriptor: SerialDescriptor =
        PrimitiveSerialDescriptor("StorePrice", PrimitiveKind.STRING)

    override fun deserialize(decoder: Decoder): String? {
        val json = decoder as? JsonDecoder ?: return decoder.decodeString()
        val element = json.decodeJsonElement()
        if (element is JsonNull) return null
        // `content` 对数字/字符串都是原文；布尔或对象不是价格，当作未提供。
        val primitive = element as? JsonPrimitive ?: return null
        return primitive.content.takeIf { it.isNotEmpty() && it != "null" }
    }

    override fun serialize(encoder: Encoder, value: String?) {
        if (value == null) encoder.encodeNull() else encoder.encodeString(value)
    }
}

/** 可空的同一套读法（分类 id）。 */
object StoreNullableIdSerializer : KSerializer<String?> {
    override val descriptor: SerialDescriptor =
        PrimitiveSerialDescriptor("StoreNullableId", PrimitiveKind.STRING)

    override fun deserialize(decoder: Decoder): String? {
        val json = decoder as? JsonDecoder ?: return decoder.decodeString()
        val element = json.decodeJsonElement()
        if (element is JsonNull) return null
        return (element as? JsonPrimitive)?.content?.takeIf { it.isNotEmpty() && it != "null" }
    }

    override fun serialize(encoder: Encoder, value: String?) {
        if (value == null) encoder.encodeNull() else encoder.encodeString(value)
    }
}

/**
 * 从错误正文里抠出人话。
 *
 * 服务端两种形状都出现过：`{"success":false,"error":{"message":"..."}}` 与
 * `{"code":"NOT_FOUND","message":"..."}`。HTML（Cloudflare 拦截页）不是人话，丢掉 ——
 * 把一页 `<html>` 当错误消息显示，比只显示状态码还糟。
 */
internal fun storeMessageFromBody(body: String): String? {
    val text = body.trim()
    if (text.isEmpty() || text.startsWith("<")) return null
    val obj = runCatching { StoreJson.parseToJsonElement(text) as? JsonObject }.getOrNull()
        ?: return null
    val error = obj["error"] as? JsonObject
    val message = (error?.get("message") as? JsonPrimitive)?.contentOrNull()
        ?: (obj["message"] as? JsonPrimitive)?.contentOrNull()
    return message?.take(MAX_STORE_MESSAGE)?.takeIf { it.isNotBlank() }
}

private fun JsonPrimitive.contentOrNull(): String? = if (this is JsonNull) null else content

internal val StoreJson: Json = Json {
    ignoreUnknownKeys = true
    isLenient = true
    coerceInputValues = true
}

private const val MAX_STORE_MESSAGE = 200
