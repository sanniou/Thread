package ai.saniou.thread.domain.model.forum

/**
 * Feed vocabulary a source's feed connector actually honours.
 *
 * This is the declared source of truth for feed degradation: presentation maps
 * [filters] to its own chips and reads the axis flags to decide which optional
 * [FeedRequest] fields may be sent. A flag that is false means the connector
 * ignores the field, so callers must not forward it.
 *
 * @param filters filters the connector can serve; [FeedFilter.LATEST] is always present
 * @param supportsSort `order` / `ascending` are honoured
 * @param supportsPeriod `period` is honoured (top feeds)
 * @param supportsTags `tags` / `matchAllTags` are honoured
 * @param supportsCategories `categoryId` / `categorySlug` / `parentCategorySlug` are honoured
 * @param supportsSubset `subset` (`topics` / `replies`) is honoured
 */
data class FeedCapabilities(
    val filters: Set<FeedFilter> = setOf(FeedFilter.LATEST),
    val supportsSort: Boolean = false,
    val supportsPeriod: Boolean = false,
    val supportsTags: Boolean = false,
    val supportsCategories: Boolean = false,
    val supportsSubset: Boolean = false,
) {
    init {
        require(FeedFilter.LATEST in filters) { "A feed always supports the latest filter" }
    }

    fun supports(filter: FeedFilter): Boolean = filter in filters

    /** True when the source offers anything beyond an unparameterised latest feed. */
    val isExtended: Boolean
        get() = filters.any { it != FeedFilter.LATEST } ||
            supportsSort || supportsPeriod || supportsTags || supportsCategories || supportsSubset

    companion object {
        /** Channel-backed feeds: one latest page, no filter, order or tag axes. */
        val LatestOnly: FeedCapabilities = FeedCapabilities()
    }
}
