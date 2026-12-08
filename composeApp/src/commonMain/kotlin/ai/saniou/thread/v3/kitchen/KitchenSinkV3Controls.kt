package ai.saniou.thread.v3.kitchen

import ai.saniou.coreui.v3.primitives.V3Button
import ai.saniou.coreui.v3.primitives.V3ButtonSize
import ai.saniou.coreui.v3.primitives.V3ButtonVariant
import ai.saniou.coreui.v3.primitives.V3Chip
import ai.saniou.coreui.v3.primitives.V3ChipVariant
import ai.saniou.coreui.v3.primitives.V3ControlState
import ai.saniou.coreui.v3.primitives.V3Field
import ai.saniou.coreui.v3.primitives.V3FieldType
import ai.saniou.coreui.v3.primitives.V3IconButton
import ai.saniou.coreui.v3.primitives.V3IconButtonSize
import ai.saniou.coreui.v3.primitives.V3IconButtonVariant
import ai.saniou.coreui.v3.tokens.ThreadV3Theme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier

/** Buttons, icon buttons, chips and fields in every contract variant/state. */
@Composable
internal fun KitchenControls() {
    val colors = ThreadV3Theme.colors
    val typography = ThreadV3Theme.typography
    val spacing = ThreadV3Theme.spacing

    Section("Button — 5 variants × 3 sizes × 5 states") {
        V3ButtonVariant.entries.forEach { variant ->
            MenuLabel("${variant.name} · sm / md / lg")
            V3ControlState.entries.forEach { state ->
                Row(
                    horizontalArrangement = Arrangement.spacedBy(spacing.s8),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    MenuLabel(
                        text = state.name,
                        modifier = Modifier.widthIn(min = spacing.s48 + spacing.s24),
                    )
                    V3ButtonSize.entries.forEach { size ->
                        V3Button(
                            text = if (size == V3ButtonSize.Small) "Save" else "Save changes",
                            onClick = {},
                            variant = variant,
                            size = size,
                            forcedState = state,
                        )
                    }
                }
            }
        }
    }

    Section("IconButton — plain / filled / tonal × sm / md / lg × states") {
        V3IconButtonVariant.entries.forEach { variant ->
            MenuLabel(variant.name)
            V3IconButtonSize.entries.forEach { size ->
                Row(
                    horizontalArrangement = Arrangement.spacedBy(spacing.s8),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    MenuLabel(text = size.name, modifier = Modifier.widthIn(min = spacing.s48))
                    listOf(
                        V3ControlState.Default,
                        V3ControlState.Hover,
                        V3ControlState.Pressed,
                        V3ControlState.Disabled,
                    ).forEach { state ->
                        V3IconButton(
                            contentDescription = "${variant.name} ${size.name} ${state.name}",
                            onClick = {},
                            variant = variant,
                            size = size,
                            forcedState = state,
                        ) {
                            BasicText(
                                text = "+",
                                style = typography.heading.copy(
                                    color = when (variant) {
                                        V3IconButtonVariant.Filled -> colors.onAccent
                                        V3IconButtonVariant.Tonal -> colors.accent
                                        else -> colors.ink
                                    },
                                ),
                            )
                        }
                    }
                }
            }
        }
    }

    Section("Chip — filter / tag / count") {
        var filterSelected by remember { mutableStateOf(true) }
        Row(horizontalArrangement = Arrangement.spacedBy(spacing.s8)) {
            V3Chip(
                label = "Filter on",
                selected = filterSelected,
                onClick = { filterSelected = !filterSelected },
            )
            V3Chip("Filter off", selected = false, onClick = {})
            V3Chip("Tag", variant = V3ChipVariant.Tag)
            V3Chip("Count", variant = V3ChipVariant.Count, count = 12)
            V3Chip("Selected", variant = V3ChipVariant.Count, count = 3, selected = true)
            V3Chip("Disabled", enabled = false, selected = false)
        }
    }

    Section("Field — single / multiline / search / label / helper / error") {
        var single by remember { mutableStateOf("") }
        var multiline by remember { mutableStateOf("The quick brown fox jumps over the lazy dog.") }
        var search by remember { mutableStateOf("") }
        Row(horizontalArrangement = Arrangement.spacedBy(spacing.s16)) {
            V3Field(
                value = single,
                onValueChange = { single = it },
                modifier = Modifier.weight(1f),
                label = "Display name",
                placeholder = "Your name",
                helper = "Shown on every post",
            )
            V3Field(
                value = single,
                onValueChange = { single = it },
                modifier = Modifier.weight(1f),
                label = "Display name",
                errorMessage = "This name is already taken",
            )
            V3Field(
                value = single,
                onValueChange = { single = it },
                modifier = Modifier.weight(1f),
                label = "Disabled",
                helper = "Read only",
                enabled = false,
            )
        }
        V3Field(
            value = multiline,
            onValueChange = { multiline = it },
            type = V3FieldType.Multiline,
            label = "Reply",
            helper = "Markdown is supported",
        )
        V3Field(
            value = search,
            onValueChange = { search = it },
            type = V3FieldType.Search,
            label = "Search",
            placeholder = "Search channels and topics",
            onClear = { search = "" },
            modifier = Modifier.fillMaxWidth(),
        )
    }
}
