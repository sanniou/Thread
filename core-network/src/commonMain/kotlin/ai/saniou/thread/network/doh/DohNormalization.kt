package ai.saniou.thread.network.doh

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
internal data class DohAnswerDto(
    @SerialName("name") val name: String = "",
    @SerialName("type") val type: Int = 0,
    @SerialName("TTL") val ttl: Long = 0,
    @SerialName("data") val data: String = "",
)

/** Normalization shared by every provider; invalid records are dropped, never repaired into fake data. */
internal object DohAnswers {

    fun normalize(raw: List<DohAnswerDto>): List<DohAnswer> {
        val normalized = ArrayList<DohAnswer>(raw.size)
        for (dto in raw) {
            val name = DohHostname.normalizeAnswerName(dto.name)
            if (name.isEmpty() || dto.type <= 0) continue
            val data = DohHostname.normalizeData(dto.type, dto.data) ?: continue
            normalized += DohAnswer(
                name = name,
                type = dto.type,
                ttl = dto.ttl.coerceIn(0, DohAnswer.MAX_TTL_SECONDS),
                data = data,
            )
        }
        return normalized.distinctBy { Triple(it.name, it.type, it.data) }
    }
}

internal object DohHostname {
    private const val MAX_HOSTNAME_LENGTH = 253
    private const val MAX_LABEL_LENGTH = 63
    private const val TYPE_A = 1
    private const val TYPE_NS = 2
    private const val TYPE_CNAME = 5
    private const val TYPE_PTR = 12
    private const val TYPE_AAAA = 28
    private const val TYPE_DNAME = 39

    /**
     * Returns the canonical (lower-case, no trailing dot) form of a DNS hostname,
     * or `null` when [raw] is not a plain ASCII hostname.
     *
     * Non-ASCII input is rejected on purpose: IDN callers must pass the punycode (`xn--`) form,
     * because this foundation must not depend on an IDNA implementation to be correct.
     */
    fun normalize(raw: String): String? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return null
        if (trimmed.any { it.code > 0x7F }) return null
        if (trimmed.any { it.isWhitespace() }) return null
        if (trimmed.contains("://") || trimmed.contains('/') || trimmed.contains('?') ||
            trimmed.contains('#') || trimmed.contains('@') || trimmed.contains(':')
        ) {
            return null
        }
        val host = trimmed.removeSuffix(".").lowercase()
        if (host.isEmpty() || host.length > MAX_HOSTNAME_LENGTH) return null
        val labels = host.split('.')
        if (labels.any { label ->
                label.isEmpty() ||
                    label.length > MAX_LABEL_LENGTH ||
                    label.first() == '-' ||
                    label.last() == '-' ||
                    label.any { it !in 'a'..'z' && it !in '0'..'9' && it != '-' }
            }
        ) {
            return null
        }
        return host
    }

    /** Answer names are display metadata, so a provider's trailing dot is stripped and the rest kept. */
    fun normalizeAnswerName(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.isEmpty() || trimmed.any { it.isWhitespace() }) return ""
        return trimmed.removeSuffix(".").lowercase()
    }

    /**
     * Returns the canonical form of a record's `data` field, or `null` when the payload cannot be
     * a real answer for [type]. Address records keep their literal form; single-name record types
     * (NS/CNAME/PTR/DNAME) are lower-cased with the trailing dot removed; everything else
     * (HTTPS/SVCB parameters, TXT, MX, ...) is preserved verbatim.
     */
    fun normalizeData(type: Int, raw: String): String? {
        val data = raw.trim()
        if (data.isEmpty()) return null
        return when (type) {
            TYPE_A -> data.takeIf(::isIpv4Literal)
            TYPE_AAAA -> data.takeIf(::isIpv6Literal)
            TYPE_NS, TYPE_CNAME, TYPE_PTR, TYPE_DNAME -> normalize(data)
            else -> data
        }
    }

    /** True when [value] is an IPv4/IPv6 literal, so DoH is unnecessary and the platform resolver can parse it directly. */
    fun isIpLiteral(value: String): Boolean {
        val trimmed = value.trim()
        return isIpv4Literal(trimmed) || isIpv6Literal(trimmed)
    }

    private fun isIpv4Literal(value: String): Boolean {
        val octets = value.split('.')
        if (octets.size != 4) return false
        return octets.all { octet ->
            octet.isNotEmpty() &&
                octet.length <= 3 &&
                octet.all { it in '0'..'9' } &&
                octet.toIntOrNull()?.let { it in 0..255 } == true
        }
    }

    private fun isIpv6Literal(value: String): Boolean {
        if (value.length < 2 || !value.contains(':')) return false
        if (value.count { it == ':' } < 2) return false
        if (value.startsWith(':') && !value.startsWith("::")) return false
        if (value.endsWith(':') && !value.endsWith("::")) return false
        if (value.contains(":::")) return false
        return value.all { char ->
            char in '0'..'9' || char in 'a'..'f' || char in 'A'..'F' || char == ':' || char == '.'
        }
    }
}
