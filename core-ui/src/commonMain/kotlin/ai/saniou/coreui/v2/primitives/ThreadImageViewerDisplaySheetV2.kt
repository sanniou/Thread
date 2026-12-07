package ai.saniou.coreui.v2.primitives

import ai.saniou.coreui.v2.patterns.ThreadSheetScaffold
import ai.saniou.coreui.v2.theme.ThreadThemeV2
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription

/** Test tag of the viewer's "图片显示" opener. */
const val ThreadImageViewerDisplayTestTagV2: String = "thread-image-viewer-display"

/** Test tag of the 智能省流 policy chip. */
const val ThreadImageDisplayPolicySmartTestTagV2: String = "thread-image-display-policy-smart"

/** Test tag of the 原图模式 policy chip. */
const val ThreadImageDisplayPolicyOriginalTestTagV2: String = "thread-image-display-policy-original"

/** Test tag of the 不自动加载 policy chip. */
const val ThreadImageDisplayPolicyNeverTestTagV2: String = "thread-image-display-policy-never"

/** Test tag of the night-dim chip. */
const val ThreadImageDisplayNightDimTestTagV2: String = "thread-image-display-night-dim"

/**
 * Reader-level media display preferences, reachable from any image in the reader.
 *
 * The switch lives on the viewer on purpose: the reader's preference is *about* the
 * images they are looking at, and the viewer is reachable from every cell, so the
 * control needs no overflow menu and no new shell surface. Every change writes
 * through [ThreadImageDisplayControllerV2], i.e. it applies to the whole reading
 * surface and not just the picture on screen — that is what makes 原图模式 a
 * reader mode instead of a viewer mode.
 *
 * Only the modes desktop can honour are offered; see [ThreadImageLoadPolicyV2].
 */
@Composable
fun ThreadImageViewerDisplaySheetV2(
    controller: ThreadImageDisplayControllerV2,
    onDismiss: () -> Unit,
) {
    val colors = ThreadThemeV2.colors
    val spacing = ThreadThemeV2.spacing
    val typography = ThreadThemeV2.typography
    val display = controller.display

    ThreadSheetScaffold(
        title = "图片显示",
        subtitle = "作用于当前阅读页面，打开图片时可随时切换",
        onDismiss = onDismiss,
        actions = {
            ThreadButton(
                onClick = onDismiss,
                text = "完成",
                variant = ThreadButtonVariant.Quiet,
                size = ThreadButtonSize.Compact,
            )
        },
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(spacing.s3)) {
            Text(
                text = "列表中的图片",
                style = typography.label,
                color = colors.inkMuted,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(spacing.s2)) {
                PolicyChipV2(
                    policy = ThreadImageLoadPolicyV2.Smart,
                    current = display.loadPolicy,
                    label = "智能省流",
                    tag = ThreadImageDisplayPolicySmartTestTagV2,
                    onSelect = controller::setLoadPolicy,
                )
                PolicyChipV2(
                    policy = ThreadImageLoadPolicyV2.Original,
                    current = display.loadPolicy,
                    label = "原图模式",
                    tag = ThreadImageDisplayPolicyOriginalTestTagV2,
                    onSelect = controller::setLoadPolicy,
                )
                PolicyChipV2(
                    policy = ThreadImageLoadPolicyV2.Never,
                    current = display.loadPolicy,
                    label = "不自动加载",
                    tag = ThreadImageDisplayPolicyNeverTestTagV2,
                    onSelect = controller::setLoadPolicy,
                )
            }
            // The description states what the selected mode really does with the
            // network, instead of repeating the chip label.
            Text(
                text = when (display.loadPolicy) {
                    ThreadImageLoadPolicyV2.Smart -> "列表请求缩略图；没有缩略图时用原图。点开看原图。"
                    ThreadImageLoadPolicyV2.Original -> "列表直接请求原图，清晰但更费流量。"
                    ThreadImageLoadPolicyV2.Never ->
                        "列表不请求任何图片；点开某个格子才会加载它的原图。"
                },
                style = typography.meta,
                color = colors.inkSecondary,
            )
            ThreadDivider()
            Text(
                text = "夜间",
                style = typography.label,
                color = colors.inkMuted,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(spacing.s2)) {
                ThreadChip(
                    label = "压暗列表图片",
                    onClick = controller::toggleNightDim,
                    selected = display.nightDim,
                    modifier = Modifier
                        .testTag(ThreadImageDisplayNightDimTestTagV2)
                        .semantics {
                            stateDescription = if (display.nightDim) "已开启" else "已关闭"
                        },
                )
            }
            Text(
                text = "压暗只在深色主题下生效，大图查看始终显示未压暗的原图。",
                style = typography.meta,
                color = colors.inkSecondary,
            )
        }
    }
}

@Composable
private fun PolicyChipV2(
    policy: ThreadImageLoadPolicyV2,
    current: ThreadImageLoadPolicyV2,
    label: String,
    tag: String,
    onSelect: (ThreadImageLoadPolicyV2) -> Unit,
) {
    ThreadChip(
        label = label,
        onClick = { onSelect(policy) },
        selected = policy == current,
        modifier = Modifier
            .testTag(tag)
            .semantics { stateDescription = if (policy == current) "已选择" else "未选择" },
    )
}
