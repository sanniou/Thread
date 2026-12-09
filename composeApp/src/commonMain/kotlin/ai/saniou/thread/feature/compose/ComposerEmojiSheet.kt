package ai.saniou.thread.feature.compose

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import ai.saniou.coreui.components.content.ThreadEmoticonData
import ai.saniou.coreui.components.patterns.ThreadSheetScaffold
import ai.saniou.coreui.components.primitives.ThreadChip
import ai.saniou.coreui.components.theme.ThreadTheme

/**
 * Emoji/emoticon picker as a sheet, shared by the full compose page and the reply dock.
 *
 * Two grammars: 颜文字 inserts plain text every source stores verbatim; 表情 inserts Tieba's
 * `#(name)` token, which only a source declaring `supportsEmoticonTokens` renders — the tab
 * is absent elsewhere instead of producing literal text. Insertion is caret-aware: the
 * caller receives the token and applies it through [composerInsert].
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ComposerEmojiSheet(
    supportsTokens: Boolean,
    onInsert: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val spacing = ThreadTheme.spacing
    val typography = ThreadTheme.typography
    val colors = ThreadTheme.colors
    var tokens by remember { mutableStateOf(false) }
    val showTokens = supportsTokens && tokens

    ThreadSheetScaffold(title = "表情", onDismiss = onDismiss) {
        if (supportsTokens) {
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(spacing.s1),
            ) {
                ThreadChip(
                    label = "颜文字",
                    selected = !showTokens,
                    onClick = { tokens = false },
                )
                ThreadChip(
                    label = "表情",
                    selected = showTokens,
                    onClick = { tokens = true },
                )
            }
        }
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(spacing.s1),
            verticalArrangement = Arrangement.spacedBy(spacing.s1),
        ) {
            if (showTokens) {
                ThreadEmoticonData.tiebaEmoticons.forEach { name ->
                    ThreadChip(
                        label = name,
                        selected = false,
                        onClick = { onInsert(ThreadEmoticonData.tiebaToken(name)) },
                    )
                }
            } else {
                ThreadEmoticonData.kaomoji.forEach { text ->
                    ThreadChip(
                        label = text,
                        selected = false,
                        onClick = { onInsert(text) },
                    )
                }
            }
        }
        if (showTokens) {
            Text(
                text = "表情以 #(名称) 形式插入，仅贴吧渲染。",
                style = typography.micro,
                color = colors.inkMuted,
            )
        }
    }
}

/** Emoji strip rendered inline inside the dock (not as a sheet). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ComposerEmojiStrip(
    supportsTokens: Boolean,
    onInsert: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val spacing = ThreadTheme.spacing
    var tokens by remember(supportsTokens) { mutableStateOf(false) }
    val showTokens = supportsTokens && tokens
    Column(modifier = modifier.fillMaxWidth()) {
        if (supportsTokens) {
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(spacing.s1),
            ) {
                ThreadChip(label = "颜文字", selected = !showTokens, onClick = { tokens = false })
                ThreadChip(label = "表情", selected = showTokens, onClick = { tokens = true })
            }
        }
        FlowRow(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 140.dp)
                .verticalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(spacing.s1),
            verticalArrangement = Arrangement.spacedBy(spacing.s1),
        ) {
            val entries = if (showTokens) {
                ThreadEmoticonData.tiebaEmoticons.map(ThreadEmoticonData::tiebaToken)
            } else {
                ThreadEmoticonData.kaomoji
            }
            entries.forEach { text ->
                ThreadChip(
                    label = text,
                    selected = false,
                    onClick = { onInsert(text) },
                    modifier = Modifier.semantics {
                        contentDescription = if (showTokens) "插入表情 $text" else "插入颜文字 $text"
                    },
                )
            }
        }
    }
}
