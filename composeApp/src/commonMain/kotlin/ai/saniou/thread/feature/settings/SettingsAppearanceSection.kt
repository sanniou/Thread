package ai.saniou.thread.feature.settings

import ai.saniou.coreui.components.content.BodyEmojiSize
import ai.saniou.coreui.components.patterns.ThreadSectionHeader
import ai.saniou.coreui.components.primitives.ThreadButton
import ai.saniou.coreui.components.primitives.ThreadButtonSize
import ai.saniou.coreui.components.primitives.ThreadButtonVariant
import ai.saniou.coreui.components.primitives.ThreadDivider
import ai.saniou.coreui.components.primitives.ThreadDividerInset
import ai.saniou.coreui.components.theme.ThreadDensity
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag

/** 外观 and 阅读 groups, split out of the hub so each file stays under the line budget. */

/* ------------------------------------------------------------------------- */
/* Appearance / reading                                                      */
/* ------------------------------------------------------------------------- */

internal val ThemeOptions = ThemeChoice.entries

// 自定义 is not offered here: this surface has no file picker; the production
// 设置 ▸ 外观 panel owns the real import action.
internal val FontFamilyOptions = ai.saniou.coreui.components.theme.ThreadFontFamily.entries
    .filter { it != ai.saniou.coreui.components.theme.ThreadFontFamily.Custom }

internal val AccentOptions = ai.saniou.coreui.components.theme.ThreadAccent.entries

internal val DensityOptions = listOf(
    ai.saniou.coreui.components.theme.ThreadDensity.Comfortable,
    ai.saniou.coreui.components.theme.ThreadDensity.Compact,
    ai.saniou.coreui.components.theme.ThreadDensity.Spacious,
)

internal val MotionOptions = listOf(false, true)

internal val VisibilityOptions = listOf(true, false)

internal val EmojiSizeOptions = BodyEmojiSize.entries

internal val TreeDefaultOptions = listOf(false, true)

@Composable
internal fun AppearanceSection(
    state: SettingsState,
    onEvent: (SettingsEvent) -> Unit,
    enabled: Boolean,
) {
    Column {
        ThreadSectionHeader(title = "外观")
        SettingsChoiceRow(
            title = "主题",
            summary = themeSummary(state.themeSelection),
            options = ThemeOptions,
            selected = state.themeSelection,
            label = ::themeLabel,
            onSelect = { onEvent(SettingsEvent.ThemeSelected(it)) },
            enabled = enabled,
            testTag = "settings-theme",
        )
        ThreadDivider(inset = ThreadDividerInset.Start16)
        SettingsChoiceRow(
            title = "强调色",
            summary = "强调、选中、焦点与未读颜色一起换色；桌面没有壁纸取色，这是动态取色的桌面替代",
            options = AccentOptions,
            selected = state.appearance.accent,
            label = ::accentLabel,
            onSelect = { onEvent(SettingsEvent.AccentSelected(it)) },
            enabled = enabled,
            testTag = "settings-accent",
        )
        ThreadDivider(inset = ThreadDividerInset.Start16)
        SettingsChoiceRow(
            title = "密度",
            summary = "行高、间距与缩略图一起调整",
            options = DensityOptions,
            selected = SettingsAppearanceMapper.density(state.preferences.density),
            label = ::densityLabel,
            onSelect = { onEvent(SettingsEvent.DensitySelected(it)) },
            enabled = enabled,
            testTag = "settings-density",
        )
        ThreadDivider(inset = ThreadDividerInset.Start16)
        SettingsChoiceRow(
            title = "字体",
            summary = "界面与正文统一换用所选字族；代码与数字保持等宽。本地字体导入在「设置 ▸ 外观」里提供",
            options = FontFamilyOptions,
            selected = state.appearance.fontFamily,
            label = ::fontFamilyLabel,
            onSelect = { onEvent(SettingsEvent.FontFamilySelected(it)) },
            enabled = enabled,
            testTag = "settings-font-family",
        )
        ThreadDivider(inset = ThreadDividerInset.Start16)
        SettingsStepperRow(
            title = "字号",
            summary = "0.85× – 1.40×，步进 0.05×；界面文字与下方示例一起即时缩放",
            valueText = "${state.fontScalePercent}%",
            decreaseDescription = "减小字号",
            increaseDescription = "增大字号",
            canDecrease = state.fontScalePercent > SettingsAppearanceMapper.FONT_SCALE_MIN_PERCENT,
            canIncrease = state.fontScalePercent < SettingsAppearanceMapper.FONT_SCALE_MAX_PERCENT,
            onDecrease = { onEvent(SettingsEvent.FontScaleStep(-1)) },
            onIncrease = { onEvent(SettingsEvent.FontScaleStep(1)) },
            enabled = enabled,
            testTag = "settings-font-scale",
        )
        SettingsTypeScalePreview(fontScale = state.appearance.fontScale)
        ThreadDivider(inset = ThreadDividerInset.Start16)
        SettingsChoiceRow(
            title = "减少动效",
            summary = "开启后动画时长上限 120ms；「系统默认」目前等同关闭",
            options = MotionOptions,
            selected = state.appearance.reducedMotion,
            label = { reduced -> if (reduced) "减少动效" else "系统默认" },
            onSelect = { onEvent(SettingsEvent.MotionSelected(it)) },
            enabled = enabled,
            testTag = "settings-motion",
        )
        ThreadDivider(inset = ThreadDividerInset.Start16)
        LocalWindowTranslucency.current?.let { translucency ->
            SettingsStepperRow(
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
                    SettingsAppearanceMapper.WINDOW_OPACITY_MIN_PERCENT,
                canIncrease = state.preferences.windowOpacityPercent <
                    SettingsAppearanceMapper.WINDOW_OPACITY_MAX_PERCENT,
                onDecrease = { onEvent(SettingsEvent.WindowOpacityStep(-1)) },
                onIncrease = { onEvent(SettingsEvent.WindowOpacityStep(1)) },
                enabled = enabled,
                testTag = "settings-window-opacity",
            )
        }
        ThreadDivider(inset = ThreadDividerInset.Start16)
        SettingsActionRow(
            title = "恢复默认配置",
            summary = "外观、阅读与网络传输回到默认值；来源、账号、收藏、历史与草稿保留",
            enabled = enabled && !state.saving,
        ) {
            ThreadButton(
                onClick = { onEvent(SettingsEvent.RequestReset) },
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
internal fun ReadingSection(
    state: SettingsState,
    onEvent: (SettingsEvent) -> Unit,
    enabled: Boolean,
) {
    Column {
        ThreadSectionHeader(title = "阅读")
        SettingsStepperRow(
            title = "阅读宽度",
            summary = "520 – 1080 dp，步进 40 dp",
            valueText = "${state.readerWidthDp} dp",
            decreaseDescription = "减小阅读宽度",
            increaseDescription = "增大阅读宽度",
            canDecrease = state.readerWidthDp > SettingsAppearanceMapper.READER_WIDTH_MIN_DP,
            canIncrease = state.readerWidthDp < SettingsAppearanceMapper.READER_WIDTH_MAX_DP,
            onDecrease = { onEvent(SettingsEvent.ReaderWidthStep(-1)) },
            onIncrease = { onEvent(SettingsEvent.ReaderWidthStep(1)) },
            enabled = enabled,
            testTag = "settings-reader-width",
        )
        ThreadDivider(inset = ThreadDividerInset.Start16)
        SettingsStepperRow(
            title = "行高",
            summary = "1.20 – 2.20，步进 0.05",
            valueText = lineHeightLabel(state.readerLineHeightPercent),
            decreaseDescription = "减小行高",
            increaseDescription = "增大行高",
            canDecrease = state.readerLineHeightPercent >
                SettingsAppearanceMapper.READER_LINE_HEIGHT_MIN_PERCENT,
            canIncrease = state.readerLineHeightPercent <
                SettingsAppearanceMapper.READER_LINE_HEIGHT_MAX_PERCENT,
            onDecrease = { onEvent(SettingsEvent.ReaderLineHeightStep(-1)) },
            onIncrease = { onEvent(SettingsEvent.ReaderLineHeightStep(1)) },
            enabled = enabled,
            testTag = "settings-line-height",
        )
        ThreadDivider(inset = ThreadDividerInset.Start16)
        ThreadSectionHeader(title = "正文")
        SettingsChoiceRow(
            title = "图片",
            summary = "隐藏后每层楼显示「N 张图片已隐藏」，仍可为单层展开",
            options = VisibilityOptions,
            selected = state.preferences.showPostImages,
            label = { show -> if (show) "显示" else "隐藏" },
            onSelect = { onEvent(SettingsEvent.ShowImagesChanged(it)) },
            enabled = enabled,
            testTag = "settings-show-images",
        )
        ThreadDivider(inset = ThreadDividerInset.Start16)
        SettingsChoiceRow(
            title = "视频与音频",
            summary = "隐藏后媒体槽不挂载播放器，只留数量与单层展开入口",
            options = VisibilityOptions,
            selected = state.preferences.showPostVideo,
            label = { show -> if (show) "显示" else "隐藏" },
            onSelect = { onEvent(SettingsEvent.ShowVideoChanged(it)) },
            enabled = enabled,
            testTag = "settings-show-video",
        )
        ThreadDivider(inset = ThreadDividerInset.Start16)
        SettingsChoiceRow(
            title = "链接预览",
            summary = "关闭 onebox 卡片后，标题与域名仍以一行链接保留",
            options = VisibilityOptions,
            selected = state.preferences.showLinkPreviews,
            label = { show -> if (show) "卡片" else "紧凑链接" },
            onSelect = { onEvent(SettingsEvent.LinkPreviewsChanged(it)) },
            enabled = enabled,
            testTag = "settings-link-previews",
        )
        ThreadDivider(inset = ThreadDividerInset.Start16)
        SettingsChoiceRow(
            title = "表情大小",
            summary = "正文内联表情的尺寸；小 / 标准 / 大",
            options = EmojiSizeOptions,
            selected = state.appearance.emojiSize,
            label = ::emojiSizeLabel,
            onSelect = { onEvent(SettingsEvent.EmojiSizeSelected(it)) },
            enabled = enabled,
            testTag = "settings-emoji-size",
        )
        ThreadDivider(inset = ThreadDividerInset.Start16)
        SettingsChoiceRow(
            title = "中英文空格",
            summary = "在中文与拉丁字母/数字之间插入一个空格；代码块、行内代码与链接保持原样",
            options = VisibilityOptions,
            selected = state.preferences.panguSpacing,
            label = { on -> if (on) "开启" else "关闭" },
            onSelect = { onEvent(SettingsEvent.PanguSpacingChanged(it)) },
            enabled = enabled,
            testTag = "settings-pangu",
        )
        ThreadDivider(inset = ThreadDividerInset.Start16)
        ThreadSectionHeader(title = "楼中楼")
        SettingsChoiceRow(
            title = "树形话题默认状态",
            summary = "打开树形话题时根节点默认展开或折叠；之后的手动展开/收起不受影响",
            options = TreeDefaultOptions,
            selected = state.appearance.nestedTreeDefaultExpanded,
            label = { expanded -> if (expanded) "展开" else "折叠" },
            onSelect = { onEvent(SettingsEvent.NestedTreeDefaultChanged(it)) },
            enabled = enabled,
            testTag = "settings-tree-default",
        )
        ThreadDivider(inset = ThreadDividerInset.Start16)
        SettingsChoiceRow(
            title = "回复自动加载",
            summary = "展开节点时立即读取子回复；关闭后先显示「读取回复」，由读者决定何时请求",
            options = VisibilityOptions,
            selected = state.preferences.nestedTreeAutoLoad,
            label = { on -> if (on) "自动" else "手动" },
            onSelect = { onEvent(SettingsEvent.NestedTreeAutoLoadChanged(it)) },
            enabled = enabled,
            testTag = "settings-tree-autoload",
        )
    }
}

private fun emojiSizeLabel(size: BodyEmojiSize): String = when (size) {
    BodyEmojiSize.Small -> "小"
    BodyEmojiSize.Normal -> "标准"
    BodyEmojiSize.Large -> "大"
}
