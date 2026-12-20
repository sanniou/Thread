package ai.saniou.thread.ui.pages.home

import ai.saniou.coreui.design.primitives.ThreadButton
import ai.saniou.coreui.design.primitives.ThreadButtonSize
import ai.saniou.coreui.design.primitives.ThreadButtonVariant
import ai.saniou.coreui.design.primitives.ThreadIcon
import ai.saniou.coreui.design.primitives.ThreadIconName
import ai.saniou.coreui.design.primitives.ThreadRemoteImage
import ai.saniou.coreui.design.primitives.ThreadSurface
import ai.saniou.coreui.design.tokens.ThreadLayout
import ai.saniou.coreui.design.tokens.ThreadSurfaceLevel
import ai.saniou.coreui.design.tokens.ThreadTheme
import ai.saniou.thread.domain.model.forum.Topic
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/**
 * Board hero: the greeting over a real photo when the recommended feed carries one,
 * otherwise the original gradient wash.
 *
 * The photo is only ever `Topic.images.first().originalUrl` of one of the shown recommended
 * topics — never a stock image, a generated illustration or a remote placeholder. When
 * there is no such image the gradient stays exactly as it was. A vertical wash from
 * transparent to the theme surface sits between the photo and the copy, so the greeting
 * keeps token colours and stays legible in every theme instead of inventing a white
 * overlay colour.
 *
 * The carousel is the board's: three dots for `topics.take(3)`, the selected dot always
 * naming the topic actually on screen, and 换一批 as a real next batch of the aggregated
 * feed ([onShuffle]) rather than a local reshuffle of the rows already held. Each dot keeps
 * a 44dp hit target while its visible mark stays 6/8dp (contract §3). With one topic the
 * dots would be a lie, so they are omitted; 换一批 stays as long as another page exists,
 * and an aggregate with no further page says 没有更多推荐 instead of pretending.
 */
@Composable
internal fun HomeHero(
    topics: List<HomeTopic>,
    onOpenTopic: ((Topic) -> Unit)?,
    onShuffle: (() -> Unit)? = null,
    shuffling: Boolean = false,
    noMoreBatches: Boolean = false,
) {
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val spacing = ThreadTheme.spacing
    val pages = remember(topics) { topics.take(3) }
    var page by remember(pages) { mutableStateOf(0) }
    val shown = pages.getOrNull(page.coerceIn(0, (pages.size - 1).coerceAtLeast(0)))
    val imageUrl = shown?.topic?.images?.firstOrNull()?.originalUrl?.takeIf { it.isNotBlank() }
    val openTopic: (() -> Unit)? = if (shown != null) {
        onOpenTopic?.let { open -> { open(shown.topic) } }
    } else {
        null
    }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(168.dp)
            .clip(RoundedCornerShape(ThreadTheme.radius.lg))
            .testTag(HomeHeroTestTags.Hero)
            .then(
                if (openTopic != null) {
                    Modifier.clickable(role = Role.Button, onClick = openTopic)
                } else {
                    Modifier
                },
            ),
    ) {
        Box(
            Modifier.matchParentSize().background(
                androidx.compose.ui.graphics.Brush.linearGradient(
                    listOf(
                        colors.accentSoft,
                        colors.surfaceRaised,
                        colors.surfaceSunken,
                    ),
                ),
            ),
        )
        if (imageUrl != null) {
            ai.saniou.coreui.design.primitives.ThreadRemoteImage(
                url = imageUrl,
                contentDescription = null,
                modifier = Modifier.matchParentSize(),
                contentScale = ContentScale.Crop,
            )
            Box(
                Modifier.matchParentSize().background(
                    androidx.compose.ui.graphics.Brush.verticalGradient(
                        listOf(
                            androidx.compose.ui.graphics.Color.Transparent,
                            colors.surface.copy(alpha = 0.92f),
                        ),
                    ),
                ),
            )
        }
        Column(
            modifier = Modifier.align(Alignment.BottomStart).padding(spacing.s24),
            verticalArrangement = Arrangement.spacedBy(spacing.s4),
        ) {
            BasicText("首页", style = typography.display.copy(color = colors.ink))
            BasicText(
                "发现更多有趣的内容 · 接着上次的阅读",
                style = typography.body.copy(color = colors.inkSecondary),
            )
            if (shown != null) {
                BasicText(
                    // A title-less NMB topic has no label to append; the hero still names
                    // the section instead of printing an empty separator or a placeholder.
                    text = shown.title.takeIf { it.isNotBlank() }?.let { "推荐 · $it" } ?: "推荐",
                    style = typography.meta.copy(color = colors.inkMuted),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.testTag(HomeHeroTestTags.TopicLabel),
                )
            }
        }
        if (onShuffle != null) {
            ThreadButton(
                text = "换一批",
                onClick = onShuffle,
                variant = ThreadButtonVariant.Secondary,
                size = ThreadButtonSize.Small,
                loading = shuffling,
                enabled = !shuffling,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(spacing.s16)
                    .testTag(HomeHeroTestTags.Shuffle),
            )
        } else if (noMoreBatches) {
            // Honest end state: the repository produced no further page, so there is no
            // button to press. The label sits where 换一批 would be.
            BasicText(
                text = "没有更多推荐",
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(spacing.s16)
                    .testTag(HomeHeroTestTags.NoMore),
                style = typography.meta.copy(color = colors.inkMuted),
            )
        }
        if (pages.size > 1) {
            Row(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(spacing.s16)
                    .testTag(HomeHeroTestTags.Dots),
                horizontalArrangement = Arrangement.spacedBy(0.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                pages.forEachIndexed { index, _ ->
                    val selected = index == page
                    // 44dp hit target; the visible mark stays the board's 6/8dp dot.
                    Box(
                        modifier = Modifier
                            .size(ThreadLayout.minTouchTarget)
                            // No ripple: a 44dp indication around a 6dp dot reads as a
                            // stray box on the photo.
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                role = Role.Tab,
                            ) { page = index }
                            .semantics { if (selected) this.selected = true }
                            .testTag(HomeHeroTestTags.dot(index)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(if (selected) 8.dp else 6.dp)
                                .clip(CircleShape)
                                .background(
                                    if (selected) colors.accent else colors.inkMuted.copy(alpha = 0.45f),
                                ),
                        )
                    }
                }
            }
        }
    }
}

/** Test tags of the home hero: the carousel dots and the real 换一批 re-read. */
object HomeHeroTestTags {
    const val Hero: String = "thread-home-hero"
    const val Dots: String = "thread-home-hero-dots"
    const val Shuffle: String = "thread-home-hero-shuffle"
    const val TopicLabel: String = "thread-home-hero-topic"

    /** Honest end of the aggregate: shown instead of 换一批 when no page is left. */
    const val NoMore: String = "thread-home-hero-no-more"

    fun dot(index: Int): String = "thread-home-hero-dot-$index"
}

@Composable
internal fun SectionHeader(
    title: String,
    action: String? = null,
    onAction: () -> Unit = {},
) {
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BasicText(title, style = typography.heading.copy(color = colors.ink))
        Spacer(Modifier.weight(1f))
        if (action != null) {
            Box(
                modifier = Modifier
                    .heightIn(min = ThreadLayout.minTouchTarget)
                    .clip(RoundedCornerShape(ThreadTheme.radius.sm))
                    .clickable(onClick = onAction)
                    .padding(horizontal = 8.dp),
                contentAlignment = Alignment.Center,
            ) {
                BasicText(
                    action,
                    style = typography.bodyStrong.copy(color = colors.accent),
                )
            }
        }
    }
}

/** A one-line notice in the page's own type steps; the message is the repository's. */
@Composable
internal fun SectionNotice(title: String, message: String, tone: androidx.compose.ui.graphics.Color) {
    val typography = ThreadTheme.typography
    Column(verticalArrangement = Arrangement.spacedBy(ThreadTheme.spacing.s2)) {
        BasicText(title, style = typography.bodyStrong.copy(color = tone))
        BasicText(message, style = typography.meta.copy(color = tone))
    }
}

@Composable
internal fun MetricCard(label: String, value: Int, icon: ThreadIconName) {
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val spacing = ThreadTheme.spacing
    ThreadSurface(
        modifier = Modifier.width(180.dp),
        level = ThreadSurfaceLevel.Raised,
        contentPadding = spacing.s16,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            ThreadIcon(name = icon, size = 18.dp, tint = colors.accent)
            Spacer(Modifier.width(spacing.s8))
            BasicText(label, style = typography.meta.copy(color = colors.inkSecondary))
        }
        Spacer(Modifier.height(spacing.s8))
        BasicText(value.toString(), style = typography.display.copy(color = colors.ink))
    }
}

@Composable
internal fun QuickTile(label: String, icon: ThreadIconName, onClick: () -> Unit) {
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val spacing = ThreadTheme.spacing
    ThreadSurface(
        modifier = Modifier.width(140.dp).clickable(onClick = onClick),
        level = ThreadSurfaceLevel.Sunken,
        contentPadding = spacing.s16,
    ) {
        ThreadIcon(name = icon, size = 22.dp, tint = colors.accent)
        Spacer(Modifier.height(spacing.s8))
        BasicText(label, style = typography.bodyStrong.copy(color = colors.ink))
    }
}
