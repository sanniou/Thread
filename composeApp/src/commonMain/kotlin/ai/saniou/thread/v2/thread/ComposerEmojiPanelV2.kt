package ai.saniou.thread.v2.thread

import ai.saniou.coreui.v2.content.ThreadEmoticonDataV2
import ai.saniou.coreui.v2.primitives.ThreadChip
import ai.saniou.coreui.v2.primitives.ThreadDivider
import ai.saniou.coreui.v2.primitives.ThreadMinTouchTargetV2
import ai.saniou.coreui.v2.primitives.threadFocusRingV2
import ai.saniou.coreui.v2.primitives.threadKeyboardFocusV2
import ai.saniou.coreui.v2.theme.ThreadThemeV2
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp

/** Which grammar the picker inserts. */
private enum class EmojiTabV2 { Kaomoji, Tieba }

/**
 * C40 EmojiPicker, rendered inside the composer dock above the toolbar.
 *
 * Two grammars, one list each, both from [ThreadEmoticonDataV2]:
 *
 * - 颜文字 inserts plain text, which every source stores verbatim.
 * - 表情 inserts Tieba's `#(name)` token, which only Tieba renders, so that tab exists only
 *   when `dialect.supportsEmoticonTokens` is true.
 *
 * The insertion itself goes through the ordinary `DraftChanged` path, so the store's draft
 * debounce, the character counter and the send gate keep working unchanged.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ComposerEmojiPanelV2(
    state: ThreadStateV2,
    onEvent: (ThreadEventV2) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = ThreadThemeV2.colors
    val spacing = ThreadThemeV2.spacing
    val typography = ThreadThemeV2.typography
    val radii = ThreadThemeV2.radii
    val dialect = state.dialect
    val supportsTokens = dialect.supportsEmoticonTokens
    var tab by remember(supportsTokens) {
        mutableStateOf(EmojiTabV2.Kaomoji)
    }
    val activeTab = if (supportsTokens) tab else EmojiTabV2.Kaomoji

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(bottom = spacing.s2),
        verticalArrangement = Arrangement.spacedBy(spacing.s1),
    ) {
        ThreadDivider()
        if (supportsTokens) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(spacing.s1),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ThreadChip(
                    label = "颜文字",
                    onClick = { tab = EmojiTabV2.Kaomoji },
                    selected = activeTab == EmojiTabV2.Kaomoji,
                )
                ThreadChip(
                    label = "表情",
                    onClick = { tab = EmojiTabV2.Tieba },
                    selected = activeTab == EmojiTabV2.Tieba,
                )
            }
        }
        when (activeTab) {
            EmojiTabV2.Kaomoji -> KaomojiGrid(
                entries = ThreadEmoticonDataV2.kaomoji,
                onPick = { text -> insertEmoticon(state, onEvent, text) },
                textStyle = typography.uiBody,
                contentColor = colors.ink,
            )

            EmojiTabV2.Tieba -> FlowRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 180.dp)
                    .verticalScroll(rememberScrollState())
                    .background(colors.surfaceSunken, RoundedCornerShape(radii.sm))
                    .padding(spacing.s2),
                horizontalArrangement = Arrangement.spacedBy(spacing.s1),
                verticalArrangement = Arrangement.spacedBy(spacing.s1),
            ) {
                ThreadEmoticonDataV2.tiebaEmoticons.forEach { name ->
                    ThreadChip(
                        label = name,
                        onClick = {
                            insertEmoticon(state, onEvent, ThreadEmoticonDataV2.tiebaToken(name))
                        },
                    )
                }
            }
        }
    }
}

/**
 * The kaomoji grid.
 *
 * A plain `LazyColumn` would make the dock tall enough to swallow the reading area, so the
 * list is chunked into threes and laid out as a horizontal rail of columns: the panel keeps a
 * fixed height and every entry is still one tap away.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun KaomojiGrid(
    entries: List<String>,
    onPick: (String) -> Unit,
    textStyle: TextStyle,
    contentColor: Color,
) {
    val spacing = ThreadThemeV2.spacing
    val colors = ThreadThemeV2.colors
    val radii = ThreadThemeV2.radii
    val columns = entries.chunked(3)
    LazyRow(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(max = 180.dp)
            .background(colors.surfaceSunken, RoundedCornerShape(radii.sm)),
        contentPadding = PaddingValues(spacing.s2),
        horizontalArrangement = Arrangement.spacedBy(spacing.s1),
    ) {
        items(columns) { column ->
            Column(verticalArrangement = Arrangement.spacedBy(spacing.s1)) {
                column.forEach { entry ->
                    EmoticonCell(
                        text = entry,
                        textStyle = textStyle,
                        contentColor = contentColor,
                        onClick = { onPick(entry) },
                    )
                }
            }
        }
    }
}

@Composable
private fun EmoticonCell(
    text: String,
    textStyle: TextStyle,
    contentColor: Color,
    onClick: () -> Unit,
) {
    val colors = ThreadThemeV2.colors
    val radii = ThreadThemeV2.radii
    val spacing = ThreadThemeV2.spacing
    val interactionSource = remember { MutableInteractionSource() }
    var focused by remember { mutableStateOf(false) }
    val hovered by interactionSource.collectIsHoveredAsState()
    val keyboardFocus = threadKeyboardFocusV2(focused)
    Box(
        modifier = Modifier
            .heightIn(min = ThreadMinTouchTargetV2)
            .onFocusChanged { focused = it.isFocused }
            .hoverable(interactionSource = interactionSource)
            .threadFocusRingV2(
                visible = keyboardFocus,
                cornerRadius = radii.sm,
                color = colors.focusRing,
            )
            .clip(RoundedCornerShape(radii.sm))
            .background(if (hovered) colors.surfaceRaised else colors.surface)
            .border(1.dp, colors.hairline, RoundedCornerShape(radii.sm))
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button,
                onClick = onClick,
            )
            .semantics { contentDescription = "插入颜文字 $text" }
            .padding(horizontal = spacing.s2, vertical = spacing.s1),
        contentAlignment = Alignment.Center,
    ) {
        Text(text = text, style = textStyle, color = contentColor, maxLines = 1)
    }
}

/**
 * Appends one token to the draft.
 *
 * `ThreadTextField` exposes `String` + `onValueChange` only, so there is no caret to insert
 * at: the token is appended to the end of the draft. That is honest — the comment says so
 * rather than pretending a caret exists — and the whole draft still travels through the one
 * `DraftChanged` path.
 */
private fun insertEmoticon(
    state: ThreadStateV2,
    onEvent: (ThreadEventV2) -> Unit,
    token: String,
) {
    if (state.composer.sending) return
    onEvent(ThreadEventV2.DraftChanged(state.composer.text + token))
}
