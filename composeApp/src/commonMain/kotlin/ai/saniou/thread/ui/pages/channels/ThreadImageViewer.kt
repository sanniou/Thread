package ai.saniou.thread.ui.pages.channels

import ai.saniou.coreui.design.primitives.ThreadIcon
import ai.saniou.coreui.design.primitives.ThreadIconButton
import ai.saniou.coreui.design.primitives.ThreadIconButtonSize
import ai.saniou.coreui.design.primitives.ThreadIconButtonVariant
import ai.saniou.coreui.design.primitives.ThreadIconName
import ai.saniou.coreui.design.primitives.ThreadRemoteImage
import ai.saniou.coreui.design.tokens.ThreadTheme
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp

/** Opens a set of images at [index]; provided by the workspace, consumed by post media. */
fun interface ThreadImageOpener {
    fun open(urls: List<String>, index: Int)
}

val LocalThreadImageOpener = compositionLocalOf<ThreadImageOpener?> { null }

/** Backing state of the fullscreen image viewer; the workspace owns one instance. */
class ThreadImageViewerState {
    var urls by mutableStateOf<List<String>>(emptyList())
        private set
    var index by mutableStateOf(0)
        private set

    fun open(urls: List<String>, index: Int) {
        if (urls.isEmpty()) return
        this.urls = urls
        this.index = index.coerceIn(urls.indices)
    }

    fun close() {
        urls = emptyList()
        index = 0
    }

    fun previous() {
        if (urls.isNotEmpty()) index = (index - 1 + urls.size) % urls.size
    }

    fun next() {
        if (urls.isNotEmpty()) index = (index + 1) % urls.size
    }
}

/**
 * Fullscreen 图片查看器, following the board: dark scrim, centred image, counter pill,
 * close and previous/next controls. The scrim click closes; arrows wrap around.
 */
@Composable
internal fun ThreadImageViewerHost(state: ThreadImageViewerState) {
    if (state.urls.isEmpty()) return
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val spacing = ThreadTheme.spacing
    val interaction = remember { MutableInteractionSource() }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.scrim.copy(alpha = 0.86f))
            .clickable(interactionSource = interaction, indication = null) { state.close() },
        contentAlignment = Alignment.Center,
    ) {
        ThreadRemoteImage(
            url = state.urls[state.index],
            contentDescription = "图片 ${state.index + 1}",
            modifier = Modifier.fillMaxSize().padding(spacing.s48),
            contentScale = ContentScale.Fit,
        )
        Row(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(spacing.s16),
            horizontalArrangement = Arrangement.spacedBy(spacing.s8),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BasicText(
                "${state.index + 1} / ${state.urls.size}",
                style = typography.meta.copy(color = colors.onAccent),
            )
            ThreadIconButton(
                contentDescription = "关闭图片",
                onClick = { state.close() },
                variant = ThreadIconButtonVariant.Plain,
                size = ThreadIconButtonSize.Small,
            ) {
                ThreadIcon(name = ThreadIconName.Close, tint = colors.onAccent)
            }
        }
        if (state.urls.size > 1) {
            Box(
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .padding(spacing.s16)
                    .size(40.dp)
                    .background(colors.surface.copy(alpha = 0.18f), androidx.compose.foundation.shape.CircleShape)
                    .clickable { state.previous() },
                contentAlignment = Alignment.Center,
            ) {
                BasicText("‹", style = typography.display.copy(color = colors.onAccent))
            }
            Box(
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .padding(spacing.s16)
                    .size(40.dp)
                    .background(colors.surface.copy(alpha = 0.18f), androidx.compose.foundation.shape.CircleShape)
                    .clickable { state.next() },
                contentAlignment = Alignment.Center,
            ) {
                BasicText("›", style = typography.display.copy(color = colors.onAccent))
            }
        }
    }
}
