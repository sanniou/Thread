package ai.saniou.coreui.components.primitives

import ai.saniou.coreui.components.theme.ThreadTheme
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag

/**
 * C34 HUD actions: save / copy / share / open original / display settings / close.
 *
 * A missing platform capability removes its button instead of showing a disabled
 * icon nobody can enable: [canSave], [canCopy] and [canShare] are the host
 * services' real answers, and [canOpenDisplay] is "this surface has reader-level
 * display preferences". Save switches to its loading spinner while an attempt is in
 * flight, so a second press cannot start a parallel write.
 */
@Composable
internal fun ThreadImageViewerTopActions(
    canSave: Boolean,
    canCopy: Boolean,
    canShare: Boolean,
    busy: Boolean,
    hasOriginalLink: Boolean,
    canOpenDisplay: Boolean,
    onSave: () -> Unit,
    onCopy: () -> Unit,
    onShare: () -> Unit,
    onOpenOriginal: () -> Unit,
    onOpenDisplay: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = ThreadTheme.colors
    val spacing = ThreadTheme.spacing
    Row(
        modifier = modifier.padding(spacing.s3),
        horizontalArrangement = Arrangement.spacedBy(spacing.s1),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (canSave) {
            ThreadIconButton(
                contentDescription = "保存图片",
                onClick = onSave,
                modifier = Modifier.testTag(ThreadImageViewerSaveTestTag),
                enabled = !busy,
                loading = busy,
                emphasis = ThreadIconButtonEmphasis.Solid,
                size = ThreadIconButtonSize.Large,
            ) {
                Icon(Icons.Default.Download, contentDescription = null, tint = colors.onAccent)
            }
        }
        if (canCopy) {
            ThreadIconButton(
                contentDescription = "复制图片",
                onClick = onCopy,
                modifier = Modifier.testTag(ThreadImageViewerCopyTestTag),
                enabled = !busy,
                emphasis = ThreadIconButtonEmphasis.Solid,
                size = ThreadIconButtonSize.Large,
            ) {
                Icon(Icons.Default.ContentCopy, contentDescription = null, tint = colors.onAccent)
            }
        }
        if (canShare) {
            ThreadIconButton(
                contentDescription = "分享原图链接",
                onClick = onShare,
                modifier = Modifier.testTag(ThreadImageViewerShareTestTag),
                enabled = !busy && hasOriginalLink,
                emphasis = ThreadIconButtonEmphasis.Solid,
                size = ThreadIconButtonSize.Large,
            ) {
                Icon(Icons.Default.Share, contentDescription = null, tint = colors.onAccent)
            }
        }
        if (hasOriginalLink) {
            ThreadIconButton(
                contentDescription = "在浏览器中打开原图",
                onClick = onOpenOriginal,
                modifier = Modifier.testTag(ThreadImageViewerOpenTestTag),
                emphasis = ThreadIconButtonEmphasis.Solid,
                size = ThreadIconButtonSize.Large,
            ) {
                Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null, tint = colors.onAccent)
            }
        }
        if (canOpenDisplay) {
            ThreadIconButton(
                contentDescription = "图片显示设置",
                onClick = onOpenDisplay,
                modifier = Modifier.testTag(ThreadImageViewerDisplayTestTag),
                emphasis = ThreadIconButtonEmphasis.Solid,
                size = ThreadIconButtonSize.Large,
            ) {
                Icon(Icons.Default.Tune, contentDescription = null, tint = colors.onAccent)
            }
        }
        ThreadIconButton(
            contentDescription = "Close",
            onClick = onClose,
            emphasis = ThreadIconButtonEmphasis.Solid,
            size = ThreadIconButtonSize.Large,
        ) {
            Icon(Icons.Default.Close, contentDescription = null, tint = colors.onAccent)
        }
    }
}

/**
 * C34 bottom pill: the real outcome of the last save/copy plus the viewer-wide
 * original/thumbnail switch.
 *
 * The switch is viewer-wide on purpose — flipping it on page 3 keeps page 1 and 2
 * on the same fidelity, and pages without a second URL simply keep their
 * original.
 */
@Composable
internal fun ThreadImageViewerBottomHud(
    status: MediaViewerStatus,
    canToggleSource: Boolean,
    showingOriginal: Boolean,
    onToggleSource: () -> Unit,
    onClearStatus: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = ThreadTheme.colors
    val spacing = ThreadTheme.spacing
    val radii = ThreadTheme.radii
    Column(
        modifier = modifier.padding(bottom = spacing.s7),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(spacing.s2),
    ) {
        if (status !is MediaViewerStatus.Idle) {
            val text = when (status) {
                is MediaViewerStatus.Working -> status.label
                is MediaViewerStatus.Message -> status.text
                MediaViewerStatus.Idle -> ""
            }
            val failed = status is MediaViewerStatus.Message && !status.success
            Text(
                text = text,
                style = ThreadTheme.typography.meta,
                color = if (failed) colors.danger else colors.ink,
                modifier = Modifier
                    .clip(RoundedCornerShape(radii.full))
                    .background(if (failed) colors.dangerSoft else colors.surfaceRaised)
                    .then(
                        if (status is MediaViewerStatus.Message) {
                            Modifier.clickable(onClick = onClearStatus)
                        } else {
                            Modifier
                        },
                    )
                    .padding(horizontal = spacing.s4, vertical = spacing.s2)
                    .testTag(ThreadImageViewerStatusTestTag),
            )
        }
        if (canToggleSource) {
            ThreadButton(
                onClick = onToggleSource,
                text = if (showingOriginal) "原图" else "缩略图",
                modifier = Modifier.testTag(ThreadImageViewerSourceToggleTestTag),
                variant = ThreadButtonVariant.Secondary,
                size = ThreadButtonSize.Compact,
                contentDescription = if (showingOriginal) {
                    "正在显示原图，切换到缩略图"
                } else {
                    "正在显示缩略图，切换到原图"
                },
            )
        }
    }
}
