package ai.saniou.thread.v3.kitchen

import ai.saniou.coreui.v3.primitives.V3Button
import ai.saniou.coreui.v3.primitives.V3ButtonVariant
import ai.saniou.coreui.v3.primitives.V3Chip
import ai.saniou.coreui.v3.primitives.V3Dialog
import ai.saniou.coreui.v3.primitives.V3Segmented
import ai.saniou.coreui.v3.primitives.V3Sheet
import ai.saniou.coreui.v3.primitives.V3SheetSide
import ai.saniou.coreui.v3.primitives.V3TabItem
import ai.saniou.coreui.v3.primitives.V3Toast
import ai.saniou.coreui.v3.primitives.V3ToastMessage
import ai.saniou.coreui.v3.primitives.V3ToastTone
import ai.saniou.coreui.v3.tokens.ThreadV3AccentSeed
import ai.saniou.coreui.v3.tokens.ThreadV3Density
import ai.saniou.coreui.v3.tokens.ThreadV3Theme
import ai.saniou.coreui.v3.tokens.ThreadV3ThemeMode
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow

/** Test tag for the smoke test; the page itself is a debug-only desktop entry. */
const val V3KitchenTestTag: String = "v3-kitchen"

/**
 * Thread 3.0 kitchen sink: every v3 primitive in every contract variant and state,
 * with live theme / accent / density / reduced-motion switches.
 *
 * Debug-only. It renders no product data and is reachable solely through the
 * desktop flag `--ui=v3-kitchen`; the default v2 app never composes it.
 */
@Composable
fun KitchenSinkV3(modifier: Modifier = Modifier) {
    var mode by remember { mutableStateOf(ThreadV3ThemeMode.Paper) }
    var seed by remember { mutableStateOf(ThreadV3AccentSeed.Indigo) }
    var density by remember { mutableStateOf(ThreadV3Density.Comfortable) }
    var reducedMotion by remember { mutableStateOf(false) }
    var sheetOpen by remember { mutableStateOf(false) }
    var sheetSide by remember { mutableStateOf(V3SheetSide.Right) }
    var dialogOpen by remember { mutableStateOf(false) }
    var toast by remember { mutableStateOf<V3ToastMessage?>(null) }
    var toastId by remember { mutableLongStateOf(0L) }

    ThreadV3Theme(
        mode = mode,
        accent = seed,
        density = density,
        reducedMotion = reducedMotion,
    ) {
        val colors = ThreadV3Theme.colors
        val typography = ThreadV3Theme.typography
        val spacing = ThreadV3Theme.spacing
        val radii = ThreadV3Theme.radius
        val motion = ThreadV3Theme.motion

        Box(
            modifier = modifier
                .fillMaxSize()
                .background(colors.surface)
                .testTag(V3KitchenTestTag),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(spacing.s24),
                verticalArrangement = Arrangement.spacedBy(spacing.s16),
            ) {
                BasicText(
                    text = "Thread 3.0 Kitchen Sink",
                    style = typography.display.copy(color = colors.ink),
                )
                BasicText(
                    text = "${mode.name} / ${seed.name} / ${density.name} — every primitive, every state",
                    style = typography.meta.copy(color = colors.inkMuted),
                )
                Switchers(
                    mode = mode,
                    seed = seed,
                    density = density,
                    reducedMotion = reducedMotion,
                    onMode = { mode = it },
                    onSeed = { seed = it },
                    onDensity = { density = it },
                    onReducedMotion = { reducedMotion = it },
                )
                KitchenControls()
                KitchenContent(
                    reducedMotion = reducedMotion,
                    onReducedMotion = { reducedMotion = it },
                )
                KitchenOverlayTriggers(
                    onOpenSheet = {
                        sheetSide = V3SheetSide.Right
                        sheetOpen = true
                    },
                    onOpenBottomSheet = {
                        sheetSide = V3SheetSide.Bottom
                        sheetOpen = true
                    },
                    onOpenDialog = { dialogOpen = true },
                    onToast = { text, tone ->
                        toastId += 1
                        toast = V3ToastMessage(text, tone, toastId)
                    },
                )
                BasicText(
                    text = "Radius ladder: ${radii.sm.value.toInt()} / ${radii.md.value.toInt()} / " +
                        "${radii.lg.value.toInt()} / ${radii.full.value.toInt()}dp · " +
                        "motion ${motion.feedbackMs}/${motion.quickMs}/${motion.standardMs}/" +
                        "${motion.sheetMs}/${motion.slowMs}ms",
                    style = typography.meta.copy(color = colors.inkMuted),
                )
            }

            V3Sheet(
                visible = sheetOpen,
                onDismiss = { sheetOpen = false },
                title = "Sheet title",
                subtitle = "Right-slide on desktop, 560 max",
                side = sheetSide,
            ) {
                BasicText(
                    text = "A sheet carries a title, meta and content. It never nests.",
                    style = typography.body.copy(color = colors.ink),
                )
                V3Button("Primary action", { sheetOpen = false })
            }
            V3Dialog(
                visible = dialogOpen,
                onDismiss = { dialogOpen = false },
                title = "Discard draft?",
                actions = {
                    V3Button("Cancel", { dialogOpen = false }, variant = V3ButtonVariant.Ghost)
                    V3Button("Discard", { dialogOpen = false }, variant = V3ButtonVariant.Danger)
                },
            ) {
                BasicText(
                    text = "This cannot be undone.",
                    style = typography.body.copy(color = colors.inkSecondary),
                )
            }
            V3Toast(message = toast, onDismiss = { toast = null })
        }
    }
}

@Composable
private fun Switchers(
    mode: ThreadV3ThemeMode,
    seed: ThreadV3AccentSeed,
    density: ThreadV3Density,
    reducedMotion: Boolean,
    onMode: (ThreadV3ThemeMode) -> Unit,
    onSeed: (ThreadV3AccentSeed) -> Unit,
    onDensity: (ThreadV3Density) -> Unit,
    onReducedMotion: (Boolean) -> Unit,
) {
    val colors = ThreadV3Theme.colors
    val typography = ThreadV3Theme.typography
    val spacing = ThreadV3Theme.spacing
    Column(verticalArrangement = Arrangement.spacedBy(spacing.s8)) {
        MenuLabel("Theme")
        V3Segmented(
            items = ThreadV3ThemeMode.entries.map { V3TabItem(it.name, it.name) },
            selectedId = mode.name,
            onSelect = { onMode(ThreadV3ThemeMode.valueOf(it)) },
        )
        MenuLabel("Accent seed")
        Row(horizontalArrangement = Arrangement.spacedBy(spacing.s8)) {
            ThreadV3AccentSeed.entries.forEach { item ->
                V3Chip(label = item.name, selected = item == seed, onClick = { onSeed(item) })
            }
        }
        MenuLabel("Density")
        V3Segmented(
            items = ThreadV3Density.entries.map { V3TabItem(it.name, it.name) },
            selectedId = density.name,
            onSelect = { onDensity(ThreadV3Density.valueOf(it)) },
        )
        MenuLabel("Motion")
        Row(
            horizontalArrangement = Arrangement.spacedBy(spacing.s8),
            verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
        ) {
            V3Chip(
                label = "Reduced motion",
                selected = reducedMotion,
                onClick = { onReducedMotion(!reducedMotion) },
            )
            BasicText(
                text = if (reducedMotion) {
                    "durations 0, fades ≤80ms, no displacement"
                } else {
                    "contract §5 timings"
                },
                style = typography.meta.copy(color = colors.inkMuted),
            )
        }
    }
}

@Composable
internal fun Section(title: String, content: @Composable ColumnScope.() -> Unit) {
    val colors = ThreadV3Theme.colors
    val typography = ThreadV3Theme.typography
    val spacing = ThreadV3Theme.spacing
    Column(verticalArrangement = Arrangement.spacedBy(spacing.s12)) {
        BasicText(text = title, style = typography.heading.copy(color = colors.ink))
        content()
    }
    ai.saniou.coreui.v3.primitives.V3Hairline()
}

@Composable
internal fun MenuLabel(text: String, modifier: Modifier = Modifier) {
    BasicText(
        text = text,
        modifier = modifier,
        style = ThreadV3Theme.typography.meta.copy(color = ThreadV3Theme.colors.inkMuted),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

