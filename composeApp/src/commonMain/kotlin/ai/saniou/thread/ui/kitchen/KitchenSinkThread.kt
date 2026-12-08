package ai.saniou.thread.ui.kitchen

import ai.saniou.coreui.design.primitives.ThreadButton
import ai.saniou.coreui.design.primitives.ThreadButtonVariant
import ai.saniou.coreui.design.primitives.ThreadChip
import ai.saniou.coreui.design.primitives.ThreadDialog
import ai.saniou.coreui.design.primitives.ThreadSegmented
import ai.saniou.coreui.design.primitives.ThreadSheet
import ai.saniou.coreui.design.primitives.ThreadSheetSide
import ai.saniou.coreui.design.primitives.ThreadTabItem
import ai.saniou.coreui.design.primitives.ThreadToast
import ai.saniou.coreui.design.primitives.ThreadToastMessage
import ai.saniou.coreui.design.primitives.ThreadToastTone
import ai.saniou.coreui.design.tokens.ThreadAccent
import ai.saniou.coreui.design.tokens.ThreadDensity
import ai.saniou.coreui.design.tokens.ThreadTheme
import ai.saniou.coreui.design.tokens.ThreadThemeMode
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
const val ThreadKitchenTestTag: String = "kitchen"

/**
 * Thread 3.0 kitchen sink: every thread primitive in every contract variant and state,
 * with live theme / accent / density / reduced-motion switches.
 *
 * Debug-only. It renders no product data and is reachable solely through the
 * desktop flag `--ui=kitchen`; the default v2 app never composes it.
 */
@Composable
fun KitchenSink(modifier: Modifier = Modifier) {
    var mode by remember { mutableStateOf(ThreadThemeMode.Paper) }
    var seed by remember { mutableStateOf(ThreadAccent.Indigo) }
    var density by remember { mutableStateOf(ThreadDensity.Comfortable) }
    var reducedMotion by remember { mutableStateOf(false) }
    var sheetOpen by remember { mutableStateOf(false) }
    var sheetSide by remember { mutableStateOf(ThreadSheetSide.Right) }
    var dialogOpen by remember { mutableStateOf(false) }
    var toast by remember { mutableStateOf<ThreadToastMessage?>(null) }
    var toastId by remember { mutableLongStateOf(0L) }

    ThreadTheme(
        mode = mode,
        accent = seed,
        density = density,
        reducedMotion = reducedMotion,
    ) {
        val colors = ThreadTheme.colors
        val typography = ThreadTheme.typography
        val spacing = ThreadTheme.spacing
        val radii = ThreadTheme.radius
        val motion = ThreadTheme.motion

        Box(
            modifier = modifier
                .fillMaxSize()
                .background(colors.surface)
                .testTag(ThreadKitchenTestTag),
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
                        sheetSide = ThreadSheetSide.Right
                        sheetOpen = true
                    },
                    onOpenBottomSheet = {
                        sheetSide = ThreadSheetSide.Bottom
                        sheetOpen = true
                    },
                    onOpenDialog = { dialogOpen = true },
                    onToast = { text, tone ->
                        toastId += 1
                        toast = ThreadToastMessage(text, tone, toastId)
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

            ThreadSheet(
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
                ThreadButton("Primary action", { sheetOpen = false })
            }
            ThreadDialog(
                visible = dialogOpen,
                onDismiss = { dialogOpen = false },
                title = "Discard draft?",
                actions = {
                    ThreadButton("Cancel", { dialogOpen = false }, variant = ThreadButtonVariant.Ghost)
                    ThreadButton("Discard", { dialogOpen = false }, variant = ThreadButtonVariant.Danger)
                },
            ) {
                BasicText(
                    text = "This cannot be undone.",
                    style = typography.body.copy(color = colors.inkSecondary),
                )
            }
            ThreadToast(message = toast, onDismiss = { toast = null })
        }
    }
}

@Composable
private fun Switchers(
    mode: ThreadThemeMode,
    seed: ThreadAccent,
    density: ThreadDensity,
    reducedMotion: Boolean,
    onMode: (ThreadThemeMode) -> Unit,
    onSeed: (ThreadAccent) -> Unit,
    onDensity: (ThreadDensity) -> Unit,
    onReducedMotion: (Boolean) -> Unit,
) {
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val spacing = ThreadTheme.spacing
    Column(verticalArrangement = Arrangement.spacedBy(spacing.s8)) {
        MenuLabel("Theme")
        ThreadSegmented(
            items = ThreadThemeMode.entries.map { ThreadTabItem(it.name, it.name) },
            selectedId = mode.name,
            onSelect = { onMode(ThreadThemeMode.valueOf(it)) },
        )
        MenuLabel("Accent seed")
        Row(horizontalArrangement = Arrangement.spacedBy(spacing.s8)) {
            ThreadAccent.entries.forEach { item ->
                ThreadChip(label = item.name, selected = item == seed, onClick = { onSeed(item) })
            }
        }
        MenuLabel("Density")
        ThreadSegmented(
            items = ThreadDensity.entries.map { ThreadTabItem(it.name, it.name) },
            selectedId = density.name,
            onSelect = { onDensity(ThreadDensity.valueOf(it)) },
        )
        MenuLabel("Motion")
        Row(
            horizontalArrangement = Arrangement.spacedBy(spacing.s8),
            verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
        ) {
            ThreadChip(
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
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val spacing = ThreadTheme.spacing
    Column(verticalArrangement = Arrangement.spacedBy(spacing.s12)) {
        BasicText(text = title, style = typography.heading.copy(color = colors.ink))
        content()
    }
    ai.saniou.coreui.design.primitives.ThreadHairline()
}

@Composable
internal fun MenuLabel(text: String, modifier: Modifier = Modifier) {
    BasicText(
        text = text,
        modifier = modifier,
        style = ThreadTheme.typography.meta.copy(color = ThreadTheme.colors.inkMuted),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

