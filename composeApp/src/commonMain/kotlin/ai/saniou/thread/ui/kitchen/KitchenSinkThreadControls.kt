package ai.saniou.thread.ui.kitchen

import ai.saniou.coreui.design.primitives.ThreadButton
import ai.saniou.coreui.design.primitives.ThreadButtonSize
import ai.saniou.coreui.design.primitives.ThreadButtonVariant
import ai.saniou.coreui.design.primitives.ThreadChip
import ai.saniou.coreui.design.primitives.ThreadChipVariant
import ai.saniou.coreui.design.primitives.ThreadControlState
import ai.saniou.coreui.design.primitives.ThreadField
import ai.saniou.coreui.design.primitives.ThreadFieldType
import ai.saniou.coreui.design.primitives.ThreadIconButton
import ai.saniou.coreui.design.primitives.ThreadIconButtonSize
import ai.saniou.coreui.design.primitives.ThreadIconButtonVariant
import ai.saniou.coreui.design.tokens.ThreadTheme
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
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val spacing = ThreadTheme.spacing

    Section("Button — 5 variants × 3 sizes × 5 states") {
        ThreadButtonVariant.entries.forEach { variant ->
            MenuLabel("${variant.name} · sm / md / lg")
            ThreadControlState.entries.forEach { state ->
                Row(
                    horizontalArrangement = Arrangement.spacedBy(spacing.s8),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    MenuLabel(
                        text = state.name,
                        modifier = Modifier.widthIn(min = spacing.s48 + spacing.s24),
                    )
                    ThreadButtonSize.entries.forEach { size ->
                        ThreadButton(
                            text = if (size == ThreadButtonSize.Small) "Save" else "Save changes",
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
        ThreadIconButtonVariant.entries.forEach { variant ->
            MenuLabel(variant.name)
            ThreadIconButtonSize.entries.forEach { size ->
                Row(
                    horizontalArrangement = Arrangement.spacedBy(spacing.s8),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    MenuLabel(text = size.name, modifier = Modifier.widthIn(min = spacing.s48))
                    listOf(
                        ThreadControlState.Default,
                        ThreadControlState.Hover,
                        ThreadControlState.Pressed,
                        ThreadControlState.Disabled,
                    ).forEach { state ->
                        ThreadIconButton(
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
                                        ThreadIconButtonVariant.Filled -> colors.onAccent
                                        ThreadIconButtonVariant.Tonal -> colors.accent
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
            ThreadChip(
                label = "Filter on",
                selected = filterSelected,
                onClick = { filterSelected = !filterSelected },
            )
            ThreadChip("Filter off", selected = false, onClick = {})
            ThreadChip("Tag", variant = ThreadChipVariant.Tag)
            ThreadChip("Count", variant = ThreadChipVariant.Count, count = 12)
            ThreadChip("Selected", variant = ThreadChipVariant.Count, count = 3, selected = true)
            ThreadChip("Disabled", enabled = false, selected = false)
        }
    }

    Section("Field — single / multiline / search / label / helper / error") {
        var single by remember { mutableStateOf("") }
        var multiline by remember { mutableStateOf("The quick brown fox jumps over the lazy dog.") }
        var search by remember { mutableStateOf("") }
        Row(horizontalArrangement = Arrangement.spacedBy(spacing.s16)) {
            ThreadField(
                value = single,
                onValueChange = { single = it },
                modifier = Modifier.weight(1f),
                label = "Display name",
                placeholder = "Your name",
                helper = "Shown on every post",
            )
            ThreadField(
                value = single,
                onValueChange = { single = it },
                modifier = Modifier.weight(1f),
                label = "Display name",
                errorMessage = "This name is already taken",
            )
            ThreadField(
                value = single,
                onValueChange = { single = it },
                modifier = Modifier.weight(1f),
                label = "Disabled",
                helper = "Read only",
                enabled = false,
            )
        }
        ThreadField(
            value = multiline,
            onValueChange = { multiline = it },
            type = ThreadFieldType.Multiline,
            label = "Reply",
            helper = "Markdown is supported",
        )
        ThreadField(
            value = search,
            onValueChange = { search = it },
            type = ThreadFieldType.Search,
            label = "Search",
            placeholder = "Search channels and topics",
            onClear = { search = "" },
            modifier = Modifier.fillMaxWidth(),
        )
    }
}
