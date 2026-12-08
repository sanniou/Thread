package ai.saniou.thread.data.source.discourse.remote.dto

import kotlinx.serialization.KSerializer
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonDecoder
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive

/**
 * Discourse changed a topic's `tags` from `["a","b"]` to `[{"id":1,"name":"a","slug":"a"}]`
 * (site setting `tag_style` / newer serializers). Decoding the object shape as a string threw
 * `Unexpected JSON token … Expected beginning of the string`, which failed the **whole**
 * `latest.json` decode — a modern site produced no feed at all.
 *
 * Both shapes are accepted and normalised to names; an entry with neither a string nor a
 * `name` is dropped rather than rendered as an empty tag.
 */
object DiscourseTagNamesSerializer : KSerializer<List<String>> {

    private val delegate = ListSerializer(String.serializer())

    override val descriptor: SerialDescriptor = delegate.descriptor

    override fun deserialize(decoder: Decoder): List<String> {
        val jsonDecoder = decoder as? JsonDecoder ?: return delegate.deserialize(decoder)
        val element: JsonElement = jsonDecoder.decodeJsonElement()
        val array = element as? JsonArray ?: return emptyList()
        return array.mapNotNull(::nameOf)
    }

    override fun serialize(encoder: Encoder, value: List<String>) {
        delegate.serialize(encoder, value)
    }

    private fun nameOf(element: JsonElement): String? = when (element) {
        is JsonPrimitive -> element.contentOrNull?.takeIf(String::isNotBlank)
        is JsonObject -> element["name"]?.jsonPrimitive?.contentOrNull?.takeIf(String::isNotBlank)
        else -> null
    }
}
