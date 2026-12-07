package ai.saniou.thread.v2.settings

import ai.saniou.coreui.v2.content.BodyEmojiSizeV2
import ai.saniou.coreui.v2.patterns.ThreadSectionHeader
import ai.saniou.coreui.v2.primitives.ThreadButton
import ai.saniou.coreui.v2.primitives.ThreadButtonSize
import ai.saniou.coreui.v2.primitives.ThreadButtonVariant
import ai.saniou.coreui.v2.primitives.ThreadDivider
import ai.saniou.coreui.v2.primitives.ThreadDividerInset
import ai.saniou.coreui.v2.theme.ThreadDensityV2
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag

/** 外观 and 阅读 groups, split out of the hub so each file stays under the line budget. */

/* ------------------------------------------------------------------------- */
/* Appearance / reading                                                      */
/* ------------------------------------------------------------------------- */

internal val ThemeOptionsV2 = ThemeChoiceV2.entries

internal val FontFamilyOptionsV2 = ai.saniou.coreui.v2.theme.ThreadFontFamilyV2.entries

internal val AccentOptionsV2 = ai.saniou.coreui.v2.theme.ThreadAccentV2.entries

internal val DensityOptionsV2 = listOf(
    ai.saniou.coreui.v2.theme.ThreadDensityV2.Comfortable,
    ai.saniou.coreui.v2.theme.ThreadDensityV2.Compact,
    ai.saniou.coreui.v2.theme.ThreadDensityV2.Spacious,
)

internal val MotionOptionsV2 = listOf(false, true)

internal val VisibilityOptionsV2 = listOf(true, false)

internal val EmojiSizeOptionsV2 = BodyEmojiSizeV2.entries

internal val TreeDefaultOptionsV2 = listOf(false, true)

@Composable
internal fun AppearanceSectionV2(
    state: SettingsStateV2,
    onEvent: (SettingsEventV2) -> Unit,
    enabled: Boolean,
) {
    Column {
        ThreadSectionHeader(title = "外观")
        SettingsChoiceRowV2(
            title = "主题",
            summary = themeSummary(state.themeSelection),
            options = ThemeOptionsV2,
            selected = state.themeSelection,
            label = ::themeLabel,
            onSelect = { onEvent(SettingsEventV2.ThemeSelected(it)) },
            enabled = enabled,
            testTag = "settings-theme",
        )
        ThreadDivider(inset = ThreadDividerInset.Start16)
        SettingsChoiceRowV2(
            title = "强调色",
            summary = "强调、选中、焦点与未读颜色一起换色；桌面没有壁纸取色，这是动态取色的桌面替代",
            options = AccentOptionsV2,
            selected = state.appearance.accent,
            label = ::accentLabel,
            onSelect = { onEvent(SettingsEventV2.AccentSelected(it)) },
            enabled = enabled,
            testTag = "settings-accent",
        )
        ThreadDivider(inset = ThreadDividerInset.Start16)
        SettingsChoiceRowV2(
            title = "密度",
            summary = "行高、间距与缩略图一起调整",
            options = DensityOptionsV2,
            selected = SettingsAppearanceMapperV2.density(state.preferences.density),
            label = ::densityLabel,
            onSelect = { onEvent(SettingsEventV2.DensitySelected(it)) },
            enabled = enabled,
            testTag = "settings-density",
        )
        ThreadDivider(inset = ThreadDividerInset.Start16)
        SettingsChoiceRowV2(
            title = "字体",
            summary = "界面与正文统一换用所选字族；代码与数字保持等宽。导入本地字体文件需要额外的字形加载器，暂不提供",
            options = FontFamilyOptionsV2,
            selected = state.appearance.fontFamily,
            label = ::fontFamilyLabel,
            onSelect = { onEvent(SettingsEventV2.FontFamilySelected(it)) },
            enabled = enabled,
            testTag = "settings-font-family",
        )
        ThreadDivider(inset = ThreadDividerInset.Start16)
        SettingsStepperRowV2(
            title = "字号",
            summary = "0.85× – 1.40×，步进 0.05×；界面文字与下方示例一起即时缩放",
            valueText = "${state.fontScalePercent}%",
            decreaseDescription = "减小字号",
            increaseDescription = "增大字号",
            canDecrease = state.fontScalePercent > SettingsAppearanceMapperV2.FONT_SCALE_MIN_PERCENT,
            canIncrease = state.fontScalePercent < SettingsAppearanceMapperV2.FONT_SCALE_MAX_PERCENT,
            onDecrease = { onEvent(SettingsEventV2.FontScaleStep(-1)) },
            onIncrease = { onEvent(SettingsEventV2.FontScaleStep(1)) },
            enabled = enabled,
            testTag = "settings-font-scale",
        )
        SettingsTypeScalePreviewV2(fontScale = state.appearance.fontScale)
        ThreadDivider(inset = ThreadDividerInset.Start16)
        SettingsChoiceRowV2(
            title = "减少动效",
            summary = "开启后动画时长上限 120ms；「系统默认」目前等同关闭",
            options = MotionOptionsV2,
            selected = state.appearance.reducedMotion,
            label = { reduced -> if (reduced) "减少动效" else "系统默认" },
            onSelect = { onEvent(SettingsEventV2.MotionSelected(it)) },
            enabled = enabled,
            testTag = "settings-motion",
        )
        ThreadDivider(inset = ThreadDividerInset.Start16)
        LocalWindowTranslucencyV2.current?.let { translucency ->
            SettingsStepperRowV2(
                title = "窗口不透明度",
                summary = if (translucency.supported) {
                    "70% – 100%，步进 5%；透明由窗口系统合成，文字随窗口一起变淡"
                } else {
                    "当前窗口拒绝了系统透明，回退为不透明底色混合（仍可看到明暗变化）"
                },
                valueText = "${state.preferences.windowOpacityPercent}%",
                decreaseDescription = "降低窗口不透明度",
                increaseDescription = "提高窗口不透明度",
                canDecrease = state.preferences.windowOpacityPercent >
                    SettingsAppearanceMapperV2.WINDOW_OPACITY_MIN_PERCENT,
                canIncrease = state.preferences.windowOpacityPercent <
                    SettingsAppearanceMapperV2.WINDOW_OPACITY_MAX_PERCENT,
                onDecrease = { onEvent(SettingsEventV2.WindowOpacityStep(-1)) },
                onIncrease = { onEvent(SettingsEventV2.WindowOpacityStep(1)) },
                enabled = enabled,
                testTag = "settings-window-opacity",
            )
        }
        ThreadDivider(inset = ThreadDividerInset.Start16)
        SettingsActionRowV2(
            title = "恢复默认配置",
            summary = "外观、阅读与网络传输回到默认值；来源、账号、收藏、历史与草稿保留",
            enabled = enabled && !state.saving,
        ) {
            ThreadButton(
                onClick = { onEvent(SettingsEventV2.RequestReset) },
                text = "恢复默认",
                variant = ThreadButtonVariant.Destructive,
                size = ThreadButtonSize.Compact,
                enabled = enabled && !state.saving,
                modifier = Modifier.testTag("settings-reset"),
            )
        }
    }
}

@Composable
internal fun ReadingSectionV2(
    state: SettingsStateV2,
    onEvent: (SettingsEventV2) -> Unit,
    enabled: Boolean,
) {
    Column {
        ThreadSectionHeader(title = "阅读")
        SettingsStepperRowV2(
            title = "阅读宽度",
            summary = "520 – 1080 dp，步进 40 dp",
            valueText = "${state.readerWidthDp} dp",
            decreaseDescription = "减小阅读宽度",
            increaseDescription = "增大阅读宽度",
            canDecrease = state.readerWidthDp > SettingsAppearanceMapperV2.READER_WIDTH_MIN_DP,
            canIncrease = state.readerWidthDp < SettingsAppearanceMapperV2.READER_WIDTH_MAX_DP,
            onDecrease = { onEvent(SettingsEventV2.ReaderWidthStep(-1)) },
            onIncrease = { onEvent(SettingsEventV2.ReaderWidthStep(1)) },
            enabled = enabled,
            testTag = "settings-reader-width",
        )
        ThreadDivider(inset = ThreadDividerInset.Start16)
        SettingsStepperRowV2(
            title = "行高",
            summary = "1.20 – 2.20，步进 0.05",
            valueText = lineHeightLabel(state.readerLineHeightPercent),
            decreaseDescription = "减小行高",
            increaseDescription = "增大行高",
            canDecrease = state.readerLineHeightPercent >
                SettingsAppearanceMapperV2.READER_LINE_HEIGHT_MIN_PERCENT,
            canIncrease = state.readerLineHeightPercent <
                SettingsAppearanceMapperV2.READER_LINE_HEIGHT_MAX_PERCENT,
            onDecrease = { onEvent(SettingsEventV2.ReaderLineHeightStep(-1)) },
            onIncrease = { onEvent(SettingsEventV2.ReaderLineHeightStep(1)) },
            enabled = enabled,
            testTag = "settings-line-height",
        )
        ThreadDivider(inset = ThreadDividerInset.Start16)
        ThreadSectionHeader(title = "正文")
        SettingsChoiceRowV2(
            title = "图片",
            summary = "隐藏后每层楼显示「N 张图片已隐藏」，仍可为单层展开",
            options = VisibilityOptionsV2,
            selected = state.preferences.showPostImages,
            label = { show -> if (show) "显示" else "隐藏" },
            onSelect = { onEvent(SettingsEventV2.ShowImagesChanged(it)) },
            enabled = enabled,
            testTag = "settings-show-images",
        )
        ThreadDivider(inset = ThreadDividerInset.Start16)
        SettingsChoiceRowV2(
            title = "视频与音频",
            summary = "隐藏后媒体槽不挂载播放器，只留数量与单层展开入口",
            options = VisibilityOptionsV2,
            selected = state.preferences.showPostVideo,
            label = { show -> if (show) "显示" else "隐藏" },
            onSelect = { onEvent(SettingsEventV2.ShowVideoChanged(it)) },
            enabled = enabled,
            testTag = "settings-show-video",
        )
        ThreadDivider(inset = ThreadDividerInset.Start16)
        SettingsChoiceRowV2(
            title = "链接预览",
            summary = "关闭 onebox 卡片后，标题与域名仍以一行链接保留",
            options = VisibilityOptionsV2,
            selected = state.preferences.showLinkPreviews,
            label = { show -> if (show) "卡片" else "紧凑链接" },
            onSelect = { onEvent(SettingsEventV2.LinkPreviewsChanged(it)) },
            enabled = enabled,
            testTag = "settings-link-previews",
        )
        ThreadDivider(inset = ThreadDividerInset.Start16)
        SettingsChoiceRowV2(
            title = "表情大小",
            summary = "正文内联表情的尺寸；小 / 标准 / 大",
            options = EmojiSizeOptionsV2,
            selected = state.appearance.emojiSize,
            label = ::emojiSizeLabelV2,
            onSelect = { onEvent(SettingsEventV2.EmojiSizeSelected(it)) },
            enabled = enabled,
            testTag = "settings-emoji-size",
        )
        ThreadDivider(inset = ThreadDividerInset.Start16)
        SettingsChoiceRowV2(
            title = "中英文空格",
            summary = "在中文与拉丁字母/数字之间插入一个空格；代码块、行内代码与链接保持原样",
            options = VisibilityOptionsV2,
            selected = state.preferences.panguSpacing,
            label = { on -> if (on) "开启" else "关闭" },
            onSelect = { onEvent(SettingsEventV2.PanguSpacingChanged(it)) },
            enabled = enabled,
            testTag = "settings-pangu",
        )
        ThreadDivider(inset = ThreadDividerInset.Start16)
        ThreadSectionHeader(title = "楼中楼")
        SettingsChoiceRowV2(
            title = "树形话题默认状态",
            summary = "打开树形话题时根节点默认展开或折叠；之后的手动展开/收起不受影响",
            options = TreeDefaultOptionsV2,
            selected = state.appearance.nestedTreeDefaultExpanded,
            label = { expanded -> if (expanded) "展开" else "折叠" },
            onSelect = { onEvent(SettingsEventV2.NestedTreeDefaultChanged(it)) },
            enabled = enabled,
            testTag = "settings-tree-default",
        )
        ThreadDivider(inset = ThreadDividerInset.Start16)
        SettingsChoiceRowV2(
            title = "回复自动加载",
            summary = "展开节点时立即读取子回复；关闭后先显示「读取回复」，由读者决定何时请求",
            options = VisibilityOptionsV2,
            selected = state.preferences.nestedTreeAutoLoad,
            label = { on -> if (on) "自动" else "手动" },
            onSelect = { onEvent(SettingsEventV2.NestedTreeAutoLoadChanged(it)) },
            enabled = enabled,
            testTag = "settings-tree-autoload",
        )
    }
}

private fun emojiSizeLabelV2(size: BodyEmojiSizeV2): String = when (size) {
    BodyEmojiSizeV2.Small -> "小"
    BodyEmojiSizeV2.Normal -> "标准"
    BodyEmojiSizeV2.Large -> "大"
}
