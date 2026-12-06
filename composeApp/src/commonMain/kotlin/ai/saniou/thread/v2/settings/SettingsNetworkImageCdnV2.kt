package ai.saniou.thread.v2.settings

import ai.saniou.coreui.v2.primitives.ThreadSegmentedTabs
import ai.saniou.coreui.v2.theme.ThreadThemeV2
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp

private const val CDN_SEGMENT_MAX_WIDTH_DP = 240

/** Off/on order matches the appearance rows: the default first. */
private val CdnOptionsV2: List<Boolean> = listOf(false, true)

/**
 * Image CDN toggle and the Cloudflare resizing base.
 *
 * Separate from [SettingsNetworkCdnSectionV2] on purpose: this pair is the global
 * rewrite the image loader applies to *every* http(s) URL, while that section owns
 * the per-source mirror list, its consent gate and the per-source override. Mixing
 * them would make "turn the rewrite off" look like "revoke the mirror consent".
 */
@Composable
internal fun SettingsNetworkImageCdnSectionV2(
    network: NetworkStateV2,
    enabled: Boolean,
    onEvent: (SettingsEventV2) -> Unit,
) {
    SettingsControlShellV2(
        title = "图片 CDN 加速",
        summary = "开启后图片地址经所选 CDN 重写（Cloudflare Image Resizing 格式）；关闭时保持原地址。",
    ) {
        ThreadSegmentedTabs(
            options = CdnOptionsV2,
            selected = network.settings.imageCdnEnabled,
            onSelect = { onEvent(SettingsEventV2.ImageCdnToggled(it)) },
            label = { on -> if (on) "开启" else "关闭" },
            enabled = enabled,
            modifier = Modifier
                .widthIn(max = CDN_SEGMENT_MAX_WIDTH_DP.dp)
                .fillMaxWidth()
                .testTag("settings-image-cdn"),
        )
    }

    if (network.settings.imageCdnEnabled) {
        NetworkCommitFieldV2(
            title = "CDN 基础地址",
            summary = "可选。留空表示不重写图片地址；非空时必须是 https 的绝对地址。保存后立即用于图片加载。",
            value = network.cdnBaseDraft,
            placeholder = "https://cdn.example.com",
            error = network.cdnBaseError,
            dirty = network.cdnBaseDirty,
            canSave = network.canSaveCdnBase,
            saveLabel = "保存地址",
            onValueChange = { onEvent(SettingsEventV2.ImageCdnBaseChanged(it)) },
            onCommit = { onEvent(SettingsEventV2.ImageCdnBaseCommitted) },
            enabled = enabled,
            testTag = "settings-image-cdn-base",
        )
    }
}
