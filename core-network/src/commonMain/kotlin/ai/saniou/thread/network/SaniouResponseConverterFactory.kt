package ai.saniou.thread.network

import de.jensklingenberg.ktorfit.Ktorfit
import de.jensklingenberg.ktorfit.converter.Converter
import de.jensklingenberg.ktorfit.converter.KtorfitResult
import de.jensklingenberg.ktorfit.converter.TypeData
import io.ktor.client.call.body
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsChannel
import io.ktor.http.isSuccess
import io.ktor.utils.io.toByteArray
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive

class SaniouResponseConverterFactory : Converter.Factory {

    override fun suspendResponseConverter(
        typeData: TypeData,
        ktorfit: Ktorfit,
    ): Converter.SuspendResponseConverter<HttpResponse, *>? {
        return when (typeData.typeInfo.type) {
            SaniouResult::class -> object :
                Converter.SuspendResponseConverter<HttpResponse, Any> {
                override suspend fun convert(result: KtorfitResult): Any {
                    return when (result) {
                        is KtorfitResult.Success -> {
                            if (!result.response.status.isSuccess()) {
                                return SaniouResult.error(result.response.toHttpStatusException())
                            }
                            val targetType = typeData.typeArgs.first().typeInfo
                            try {
                                return SaniouResult.success(
                                    result.response.body<Any>(targetType)
                                )
                            } catch (ex: Throwable) {
                                // nmb eg: {"success":false,"error":"必须登入领取饼干后才可以访问"}
                                // discrouse : {"errors":["您执行此操作的次数过多。请等待 15 秒后再试。"],"error_type":"rate_limit","extras":{"wait_seconds":15,"time_left":"15 秒"}}
                                val rawBody = runCatching {
                                    result.response.bodyAsChannel().toByteArray()
                                        .decodeUnicodeEscapes()
                                }.getOrNull()
                                // 空正文 + List 目标：服务端用空体表达“没有内容”（例如 `feed` 的
                                // 空订阅列表），不是解析失败。序列化器会抛 "Expected start of the
                                // array"，这里按空列表成功返回。
                                if (rawBody != null && rawBody.isBlank() &&
                                    targetType.type == List::class
                                ) {
                                    return SaniouResult.success(emptyList<Any>())
                                }
                                // Report what actually failed. The old `rawBody.split(":").last()`
                                // threw away the decoder's message (the missing field and its
                                // path) and surfaced a JSON fragment like `null}]}]}}`, which hid
                                // every server-shape change behind a meaningless string.
                                val detail = ex.message
                                    ?.lineSequence()
                                    ?.firstOrNull()
                                    ?.takeIf(String::isNotBlank)
                                val excerpt = rawBody
                                    ?.replace(WHITESPACE, " ")
                                    ?.trim()
                                    ?.take(240)
                                    ?.takeIf(String::isNotBlank)
                                SaniouResult.error(
                                    RuntimeException(decodeFailureMessage(detail, excerpt), ex),
                                )
                            }
                        }

                        is KtorfitResult.Failure -> {
                            SaniouResult.error(result.throwable)
                        }
                    }
                }
            }

            String::class -> object :
                Converter.SuspendResponseConverter<HttpResponse, String> {
                override suspend fun convert(result: KtorfitResult): String {
                    return when (result) {
                        is KtorfitResult.Success -> {
                            result.response.bodyAsChannel().toByteArray()
                                .decodeUnicodeEscapes()
                                .unquoteJsonStringOrSelf()
                        }

                        is KtorfitResult.Failure -> {
                            result.throwable.message ?: "Unknown error"
                        }
                    }
                }
            }


            else -> super.suspendResponseConverter(typeData, ktorfit)
        }
    }
}

/**
 * 只有当正文确实是一个 JSON 字符串字面量时才去掉引号，其余情况原样返回。
 *
 * NMB 的部分接口把结果包成 JSON 字符串（`"订阅大成功→_→"`），旧实现无条件
 * `drop(1).dropLast(1)`，会把 HTML（`<div …>` → `div …`）和裸文本的第一个/最后一个字符
 * 切掉。这里改为先按 JSON 解析：解析不出字符串就返回原文。
 */
internal fun String.unquoteJsonStringOrSelf(): String {
    val trimmed = trim()
    if (trimmed.length < 2 || !trimmed.startsWith('"') || !trimmed.endsWith('"')) return this
    val parsed = runCatching { Json.parseToJsonElement(trimmed) }.getOrNull() as? JsonPrimitive
    if (parsed == null || !parsed.isString) return this
    return parsed.content
}

fun ByteArray.decodeUnicodeEscapes(): String {
    val str = this.decodeToString()
    val result = StringBuilder(str.length)
    var i = 0
    while (i < str.length) {
        if (i + 5 < str.length && str[i] == '\\' && str[i + 1] == 'u') {
            try {
                val hex = str.substring(i + 2, i + 6)
                val codePoint = hex.toInt(16)
                result.append(codePoint.toChar())
                i += 6
                continue
            } catch (e: NumberFormatException) {
                // 无效的Unicode转义，保持原样
            }
        }
        result.append(str[i])
        i++
    }
    return result.toString()

}

private val WHITESPACE = Regex("\\s+")

/**
 * Message for a response that decoded to the wrong shape.
 *
 * Keeps the decoder's own detail (the missing field and its JSON path) and appends a short
 * body excerpt. The previous `rawBody.split(":").last()` reported a JSON fragment such as
 * `null}]}]}}`, which hid every server-shape change behind a meaningless string.
 */
internal fun decodeFailureMessage(detail: String?, excerpt: String?): String = when {
    detail != null && excerpt != null -> "$detail (body: $excerpt)"
    detail != null -> detail
    excerpt != null -> "响应无法解析：$excerpt"
    else -> "响应无法解析"
}
