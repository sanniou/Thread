package ai.saniou.thread.ui.pages.home

import ai.saniou.coreui.design.primitives.ThreadIcon
import ai.saniou.coreui.design.primitives.ThreadIconName
import ai.saniou.coreui.design.primitives.ThreadRemoteImage
import ai.saniou.coreui.design.primitives.ThreadSurface
import ai.saniou.coreui.design.tokens.ThreadSurfaceLevel
import ai.saniou.coreui.design.tokens.ThreadTheme
import ai.saniou.thread.domain.model.forum.Topic
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/**
 * Board hero: the greeting over a real photo when the recommended feed carries one,
 * otherwise the original gradient wash.
 *
 * The photo is only ever `Topic.images.first().originalUrl` of the first recommended
 * topic — never a stock image, a generated illustration or a remote placeholder. When
 * there is no such image the gradient stays exactly as it was. A vertical wash from
 * transparent to the theme surface sits between the photo and the copy, so the greeting
 * keeps token colours and stays legible in every theme instead of inventing a white
 * overlay colour.
 */
@Composable
internal fun HomeHero(
    topic: Topic?,
    onOpenTopic: ((Topic) -> Unit)?,
) {
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val spacing = ThreadTheme.spacing
    val imageUrl = topic?.images?.firstOrNull()?.originalUrl?.takeIf { it.isNotBlank() }
    val openTopic: (() -> Unit)? = if (topic != null) {
        onOpenTopic?.let { open -> { open(topic) } }
    } else {
        null
    }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(168.dp)
            .clip(RoundedCornerShape(ThreadTheme.radius.lg))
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
            if (imageUrl != null && topic != null) {
                BasicText(
                    text = "推荐 · ${topic.title?.takeIf { it.isNotBlank() } ?: "（无标题）"}",
                    style = typography.meta.copy(color = colors.inkMuted),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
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
            BasicText(
                action,
                style = typography.bodyStrong.copy(color = colors.accent),
                modifier = Modifier
                    .clip(RoundedCornerShape(ThreadTheme.radius.sm))
                    .clickable(onClick = onAction)
                    .padding(horizontal = 8.dp, vertical = 4.dp),
            )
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
