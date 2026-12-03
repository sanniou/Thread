package ai.saniou.thread.network.doh

/**
 * Record types this foundation can ask for.
 *
 * [code] is the IANA DNS type number returned in a DoH JSON `Answer.type` field.
 * CNAME (5) and other chain records are intentionally not modelled here: they are preserved
 * verbatim in [DohAnswer.type] so callers can still inspect a real chain without the resolver
 * inventing records.
 */
enum class DohRecordType(val wireName: String, val code: Int) {
    A("A", 1),
    AAAA("AAAA", 28),
    HTTPS("HTTPS", 65);

    companion object {
        fun fromCode(code: Int): DohRecordType? = entries.firstOrNull { it.code == code }

        fun fromWireName(name: String): DohRecordType? =
            entries.firstOrNull { it.wireName.equals(name.trim(), ignoreCase = true) }
    }
}

/**
 * One normalized record from a DoH JSON `Answer` array.
 *
 * Normalization performed by [JsonDohResolver]: [name] is lower-cased with any trailing dot
 * removed, [data] is trimmed, and records whose data cannot be a real answer for their type
 * (for example an `A` record whose data is not an IPv4 literal) are dropped rather than passed
 * on. [ttl] stays the value the provider returned (clamped to [MAX_TTL_SECONDS] to reject
 * absurd values); cache lifetime is bounded separately by
 * [JsonDohResolver]'s `cacheTtlMillis`.
 */
data class DohAnswer(
    val name: String,
    val type: Int,
    val ttl: Long,
    val data: String,
) {
    /** Known record type, or `null` for a real record this foundation does not model (for example CNAME). */
    val recordType: DohRecordType?
        get() = DohRecordType.fromCode(type)

    val isAddressRecord: Boolean
        get() = recordType == DohRecordType.A || recordType == DohRecordType.AAAA

    companion object {
        /** Seven days; longer provider TTLs are clamped so a stale answer cannot live forever. */
        const val MAX_TTL_SECONDS: Long = 7L * 24 * 60 * 60
    }
}

/** Address literals only, in provider order; CNAME/HTTPS chain records are filtered out. */
fun List<DohAnswer>.addressData(): List<String> =
    filter { it.isAddressRecord }.map { it.data }
