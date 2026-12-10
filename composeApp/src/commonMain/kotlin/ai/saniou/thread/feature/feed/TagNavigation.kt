package ai.saniou.thread.feature.feed

import androidx.compose.runtime.staticCompositionLocalOf

/**
 * One tag page target: a tag belongs to a source, so the id and the name travel together.
 *
 * A bare tag name is not routable: two Discourse sites can both have `linux` with different
 * topics, and the tag page must read the server that produced the chip.
 */
data class ThreadTagTarget(
    val sourceId: String,
    val tag: String,
)

/**
 * Opens the real tag page from any surface that renders a tag chip (topic header, feed row,
 * search result).
 *
 * A composition local rather than a parameter on every row: the chip belongs to three
 * unrelated pages, and a host without a tag surface (previews, tests) leaves the local null so
 * the chip stays a plain label instead of a button that cannot go anywhere.
 */
val LocalThreadTagOpener = staticCompositionLocalOf<((ThreadTagTarget) -> Unit)?> { null }
