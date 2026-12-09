package ai.saniou.thread.ui.pages.channels

import ai.saniou.coreui.design.primitives.ThreadRemoteImage
import ai.saniou.coreui.design.tokens.ThreadTheme
import ai.saniou.thread.v2.channels.ChannelItemV2
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp

/**
 * Catalog chrome shared by the channel list and the 版块目录 modal: the board tile, the
 * compact counts line, and the flattening of the real sub-channel tree.
 *
 * Kept apart from the modal so neither surface borrows a private helper from the other and
 * both read the same `color` / `emoji` / `logoUrl` / `topicCount` / `postCount` fields.
 */

/**
 * 36/40dp catalog artwork: the source logo when it sent one, else its emoji on its own
 * colour, else the title's first glyph on `accentSoft`.
 */
@Composable
internal fun ThreadChannelArtwork(
    channel: ChannelItemV2,
    size: Dp,
    modifier: Modifier = Modifier,
) {
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val shape = RoundedCornerShape(ThreadTheme.radius.md)
    val tileColor = threadChannelColor(channel.color) ?: colors.accentSoft
    val emoji = channel.emoji
    Box(
        modifier = modifier
            .size(size)
            .clip(shape)
            .background(tileColor),
        contentAlignment = Alignment.Center,
    ) {
        when {
            !channel.logoUrl.isNullOrBlank() -> ThreadRemoteImage(
                url = channel.logoUrl,
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
            )

            !emoji.isNullOrBlank() -> BasicText(
                text = emoji,
                style = typography.title.copy(
                    color = colors.ink,
                    lineHeight = typography.title.fontSize,
                ),
                maxLines = 1,
            )

            else -> BasicText(
                text = channel.title.take(1),
                style = typography.heading.copy(color = colors.onAccentSoft),
                maxLines = 1,
            )
        }
    }
}

/** Real counts of one catalog row: `12.5k 主题 · 8.7k 回复`; blank when the source sent none. */
internal fun threadChannelStats(channel: ChannelItemV2): String = listOfNotNull(
    channel.topicCount?.let { "${threadCompactCount(it)} 主题" },
    channel.postCount?.let { "${threadCompactCount(it)} 回复" },
).joinToString(" · ")

/**
 * Compact figure for directory stats: `842`, `8.7k`, `12.5k`, `1.2m`.
 * Computed from the catalog's real counts, never a placeholder.
 */
internal fun threadCompactCount(value: Long): String = when {
    value < 1_000 -> value.toString()
    value < 1_000_000 -> threadDecimal(value / 1_000.0) + "k"
    else -> threadDecimal(value / 1_000_000.0) + "m"
}

private fun threadDecimal(value: Double): String {
    val tenths = (value * 10).toLong()
    return if (tenths % 10 == 0L) "${tenths / 10}" else "${tenths / 10}.${tenths % 10}"
}

/**
 * Parses the catalog's hex colour (`#RRGGBB` or `#AARRGGBB`, `#` optional). Anything else
 * returns null so the tile falls back to `accentSoft` instead of an invented hue.
 */
internal fun threadChannelColor(hex: String?): Color? {
    val cleaned = hex?.trim()?.removePrefix("#") ?: return null
    val value = cleaned.toLongOrNull(16) ?: return null
    return when (cleaned.length) {
        6 -> Color(0xFF000000 or value)
        8 -> Color(value)
        else -> null
    }
}

/** One flattened catalog row plus its real nesting depth. */
internal class ChannelEntry(val channel: ChannelItemV2, val depth: Int)

/** Flattens the real sub-channel tree so a nested category still renders one row each. */
internal fun List<ChannelItemV2>.flattenChannelsWithDepth(depth: Int = 0): List<ChannelEntry> =
    flatMap { channel ->
        listOf(ChannelEntry(channel, depth)) + channel.children.flattenChannelsWithDepth(depth + 1)
    }
