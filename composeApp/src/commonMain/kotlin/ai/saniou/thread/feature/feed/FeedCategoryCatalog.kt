package ai.saniou.thread.feature.feed

import ai.saniou.thread.domain.model.forum.Channel
import ai.saniou.thread.domain.repository.Source
import kotlinx.coroutines.flow.first

/**
 * The source's own category catalog, read from its cached channel tree.
 *
 * `Channel.slug` comes from the category payload (`ChannelMapper.kt:103`), so a path-based
 * category feed can be built. A category the cache does not know yet yields no tab, and the
 * connector then reads the category default view: an honest degradation instead of a fabricated
 * slug.
 */
internal suspend fun categoriesOf(source: Source): List<FeedCategoryOption> =
    runCatching {
        source.observeChannels().first()
            .flattenCategoryTree()
            .filter { it.id.isNotBlank() }
            .map {
                FeedCategoryOption(
                    id = it.id,
                    name = it.displayName ?: it.name,
                    slug = it.slug,
                )
            }
            .distinctBy { it.id }
    }.getOrDefault(emptyList())

/** Slug of one cached category; null when the catalog has not cached it yet. */
internal suspend fun categorySlugFor(source: Source, categoryId: String): String? =
    runCatching {
        source.observeChannels().first()
            .flattenCategoryTree()
            .firstOrNull { it.id == categoryId }
            ?.slug
            ?.takeIf { it.isNotBlank() }
    }.getOrNull()

/** The category tree arrives nested; a lookup must descend instead of scanning the top level. */
internal fun List<Channel>.flattenCategoryTree(): List<Channel> =
    flatMap { channel -> listOf(channel) + channel.children.flattenCategoryTree() }
