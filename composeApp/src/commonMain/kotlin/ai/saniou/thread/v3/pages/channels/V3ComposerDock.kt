package ai.saniou.thread.v3.pages.channels

import ai.saniou.coreui.v3.primitives.V3Button
import ai.saniou.coreui.v3.primitives.V3ButtonSize
import ai.saniou.coreui.v3.primitives.V3ButtonVariant
import ai.saniou.coreui.v3.primitives.V3Field
import ai.saniou.coreui.v3.primitives.V3FieldType
import ai.saniou.coreui.v3.primitives.V3Hairline
import ai.saniou.coreui.v3.primitives.V3IconButton
import ai.saniou.coreui.v3.primitives.V3IconButtonSize
import ai.saniou.coreui.v3.primitives.V3IconButtonVariant
import ai.saniou.coreui.v3.tokens.ThreadV3Theme
import ai.saniou.thread.v2.thread.ThreadEventV2
import ai.saniou.thread.v2.thread.ThreadStateV2
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow

/**
 * The one composer dock of the reader template (contract §7.2).
 *
 * It edits the v2 store's own composer buffer and sends through `ThreadEventV2.SendReply`,
 * which is the same `sendReply` port (`TopicRepository`/`PostActionConnector`) the v2 dock
 * uses. The send button's enabled state is the store's own `canSend` rule (blank draft,
 * over-limit draft, failed attachment, locked topic, in-flight send), so it is never a
 * decorative disabled button. The character count appears only when the source declares a
 * `maxPostLength`; `Ctrl+Enter` sends from inside the field.
 *
 * The field draws its own 2dp focus ring (`V3Field` → `v3FocusRing`); the dock's only chrome
 * is the hairline on top, because the reader body scrolls under it.
 */
@Composable
internal fun ComposerDock(state: ThreadStateV2, onEvent: (ThreadEventV2) -> Unit) {
    val colors = ThreadV3Theme.colors
    val typography = ThreadV3Theme.typography
    val spacing = ThreadV3Theme.spacing
    val composer = state.composer
    val dialect = state.dialect
    val canSend = composer.canSend(dialect, state.isLocked)
    val limit = dialect.maxPostLength
    val overLimit = composer.isOverLimit(dialect)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(colors.surfaceRaised)
            .testTag(V3ChannelsTestTags.ComposerDock)
            .onPreviewKeyEvent { event ->
                val sends = event.type == KeyEventType.KeyDown &&
                    event.isCtrlPressed &&
                    event.key == Key.Enter
                if (!sends) {
                    false
                } else {
                    if (canSend) onEvent(ThreadEventV2.SendReply)
                    true
                }
            },
    ) {
        V3Hairline()
        Column(
            modifier = Modifier.fillMaxWidth().padding(spacing.s16),
            verticalArrangement = Arrangement.spacedBy(spacing.s8),
        ) {
            if (composer.replyToName != null) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(spacing.s8),
                ) {
                    BasicText(
                        text = "回复 @${composer.replyToName}",
                        style = typography.meta.copy(color = colors.accent),
                        modifier = Modifier.weight(1f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    V3IconButton(
                        contentDescription = "取消回复目标",
                        onClick = { onEvent(ThreadEventV2.ClearComposerTarget) },
                        variant = V3IconButtonVariant.Plain,
                        size = V3IconButtonSize.Small,
                    ) {
                        BasicText(
                            text = "×",
                            style = typography.heading.copy(color = colors.inkMuted),
                        )
                    }
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(spacing.s8),
            ) {
                V3Field(
                    value = composer.text,
                    onValueChange = { text -> onEvent(ThreadEventV2.DraftChanged(text)) },
                    modifier = Modifier.weight(1f),
                    type = V3FieldType.Multiline,
                    placeholder = "写一条回复…",
                    errorMessage = composer.error,
                    enabled = !composer.sending,
                    fieldContentDescription = "回复内容",
                )
                V3Button(
                    text = "发送",
                    onClick = { onEvent(ThreadEventV2.SendReply) },
                    variant = V3ButtonVariant.Primary,
                    size = V3ButtonSize.Medium,
                    enabled = canSend,
                    loading = composer.sending,
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.s8),
            ) {
                BasicText(
                    text = "Ctrl+Enter 发送",
                    style = typography.meta.copy(color = colors.inkMuted),
                    maxLines = 1,
                )
                Spacer(modifier = Modifier.weight(1f))
                if (limit != null) {
                    BasicText(
                        text = "${composer.text.length} / $limit",
                        style = typography.meta.copy(
                            color = if (overLimit) colors.danger else colors.inkMuted,
                            fontFeatureSettings = "tnum",
                        ),
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

@Composable
internal fun LockedNotice() {
    val colors = ThreadV3Theme.colors
    val spacing = ThreadV3Theme.spacing
    Column(modifier = Modifier.fillMaxWidth().background(colors.surfaceRaised)) {
        V3Hairline()
        BasicText(
            text = "主题已锁定，不能回复。",
            style = ThreadV3Theme.typography.meta.copy(color = colors.inkMuted),
            modifier = Modifier.padding(horizontal = spacing.s16, vertical = spacing.s12),
        )
    }
}
