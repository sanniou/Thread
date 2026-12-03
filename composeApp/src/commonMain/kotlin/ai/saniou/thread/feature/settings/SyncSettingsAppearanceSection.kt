package ai.saniou.thread.feature.settings

import ai.saniou.coreui.atoms.ThreadButton
import ai.saniou.coreui.atoms.ThreadButtonSize
import ai.saniou.coreui.atoms.ThreadButtonVariant
import ai.saniou.coreui.foundation.spacing
import ai.saniou.coreui.patterns.ThreadFilterBar
import ai.saniou.coreui.patterns.ThreadFilterItem
import ai.saniou.coreui.patterns.ThreadSection
import ai.saniou.thread.domain.model.settings.AppearancePreferences
import ai.saniou.thread.domain.model.settings.InterfaceDensity
import ai.saniou.thread.domain.model.settings.MotionMode
import ai.saniou.thread.domain.model.settings.ThemeMode
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import org.jetbrains.compose.resources.stringResource
import thread.composeapp.generated.resources.Res
import thread.composeapp.generated.resources.label_theme
import thread.composeapp.generated.resources.s_05b0dbf37a
import thread.composeapp.generated.resources.s_2c7433dbae
import thread.composeapp.generated.resources.s_30b2c979ac
import thread.composeapp.generated.resources.s_4373b82f21
import thread.composeapp.generated.resources.s_80ec9e2b1b
import thread.composeapp.generated.resources.s_967f446633
import thread.composeapp.generated.resources.s_ad25121b16
import thread.composeapp.generated.resources.s_ad30571e81
import thread.composeapp.generated.resources.s_b7da86531d
import thread.composeapp.generated.resources.s_b97c3bc09e
import thread.composeapp.generated.resources.s_c5e431f732
import thread.composeapp.generated.resources.s_c831720c36
import thread.composeapp.generated.resources.s_c837edc258
import thread.composeapp.generated.resources.s_ce14673623
import thread.composeapp.generated.resources.s_f4bbd91f79

@Composable
internal fun AppearanceSection(
    appearance: AppearancePreferences,
    onEvent: (SyncSettingsContract.Event) -> Unit,
) {
    val spacing = MaterialTheme.spacing
    val themeItems = ThemeMode.entries.map { mode ->
        ThreadFilterItem(
            id = mode.name,
            label = when (mode) {
                ThemeMode.SYSTEM -> stringResource(Res.string.s_f4bbd91f79)
                ThemeMode.LIGHT -> stringResource(Res.string.s_80ec9e2b1b)
                ThemeMode.DARK -> stringResource(Res.string.s_30b2c979ac)
                // No generated resource for this v2-only theme yet.
                ThemeMode.AMOLED -> "纯黑 / AMOLED"
            },
            selected = appearance.themeMode == mode,
        )
    }
    val densityItems = InterfaceDensity.entries.map { density ->
        ThreadFilterItem(
            id = density.name,
            label = when (density) {
                InterfaceDensity.COMPACT -> stringResource(Res.string.s_c837edc258)
                InterfaceDensity.COMFORTABLE -> stringResource(Res.string.s_b97c3bc09e)
                InterfaceDensity.SPACIOUS -> stringResource(Res.string.s_b7da86531d)
            },
            selected = appearance.density == density,
        )
    }

    ThreadSection(
        title = stringResource(Res.string.s_4373b82f21),
        description = stringResource(Res.string.s_c831720c36),
    ) {
        Text(
            text = stringResource(Res.string.label_theme),
            style = MaterialTheme.typography.labelLarge,
        )
        ThreadFilterBar(
            items = themeItems,
            onSelect = { item ->
                val mode = ThemeMode.entries.first { it.name == item.id }
                onEvent(
                    SyncSettingsContract.Event.AppearanceChanged(
                        appearance.copy(themeMode = mode),
                    ),
                )
            },
        )
        Text(
            text = stringResource(Res.string.s_2c7433dbae),
            style = MaterialTheme.typography.labelLarge,
        )
        ThreadFilterBar(
            items = densityItems,
            onSelect = { item ->
                val density = InterfaceDensity.entries.first { it.name == item.id }
                onEvent(
                    SyncSettingsContract.Event.AppearanceChanged(
                        appearance.copy(density = density),
                    ),
                )
            },
        )
        PreferenceSlider(
            label = stringResource(
                Res.string.s_05b0dbf37a,
                (appearance.fontScale * 100).toInt(),
            ),
            value = appearance.fontScale,
            range = 0.85f..1.4f,
            onValue = {
                onEvent(
                    SyncSettingsContract.Event.AppearanceChanged(
                        appearance.copy(fontScale = it),
                    ),
                )
            },
        )
        PreferenceSlider(
            label = stringResource(Res.string.s_ce14673623, appearance.readerWidthDp),
            value = appearance.readerWidthDp.toFloat(),
            range = 520f..1080f,
            onValue = {
                onEvent(
                    SyncSettingsContract.Event.AppearanceChanged(
                        appearance.copy(readerWidthDp = it.toInt()),
                    ),
                )
            },
        )
        PreferenceSlider(
            label = stringResource(Res.string.s_c5e431f732, appearance.readerLineHeight),
            value = appearance.readerLineHeight,
            range = 1.2f..2.2f,
            onValue = {
                onEvent(
                    SyncSettingsContract.Event.AppearanceChanged(
                        appearance.copy(readerLineHeight = it),
                    ),
                )
            },
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.md),
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(Res.string.s_ad25121b16),
                    style = MaterialTheme.typography.titleSmall,
                )
                Text(
                    text = stringResource(Res.string.s_967f446633),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Switch(
                checked = appearance.motionMode == MotionMode.REDUCED,
                onCheckedChange = { reduced ->
                    onEvent(
                        SyncSettingsContract.Event.AppearanceChanged(
                            appearance.copy(
                                motionMode = if (reduced) MotionMode.REDUCED else MotionMode.SYSTEM,
                            ),
                        ),
                    )
                },
            )
        }
        ThreadButton(
            onClick = { onEvent(SyncSettingsContract.Event.ResetAppearance) },
            text = stringResource(Res.string.s_ad30571e81),
            variant = ThreadButtonVariant.Ghost,
            size = ThreadButtonSize.Sm,
        )
    }
}

@Composable
private fun PreferenceSlider(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onValue: (Float) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.xs)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Slider(value = value, onValueChange = onValue, valueRange = range)
    }
}
