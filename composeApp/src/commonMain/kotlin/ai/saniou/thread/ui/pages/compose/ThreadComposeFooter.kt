package ai.saniou.thread.ui.pages.compose

import ai.saniou.coreui.design.primitives.ThreadButton
import ai.saniou.coreui.design.primitives.ThreadButtonSize
import ai.saniou.coreui.design.primitives.ThreadButtonVariant
import ai.saniou.coreui.design.primitives.ThreadHairline
import ai.saniou.coreui.design.tokens.ThreadTheme
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow

/**
 * The composer's footer: submit error, draft lifecycle label, 取消 and 发布.
 *
 * Split out of [ThreadComposePage] so the page keeps the editing/autosave rules and this file
 * keeps the action bar. Every value is passed in; the footer owns no state of its own, so it
 * cannot disagree with the page about whether a publish is allowed.
 *
 * @param submitError the host's own failure sentence, or null while there is none.
 * @param draftStatus painted verbatim; 发布 success does not clear a real cleanup failure.
 */
@Composable
internal fun ThreadComposeFooter(
    submitError: String?,
    draftStatus: DraftStatus,
    submitting: Boolean,
    closing: Boolean,
    canPublish: Boolean,
    onCancel: () -> Unit,
    onPublish: () -> Unit,
) {
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val spacing = ThreadTheme.spacing
    ThreadHairline()
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(colors.surfaceRaised)
            .padding(horizontal = spacing.s24, vertical = spacing.s12),
        verticalArrangement = Arrangement.spacedBy(spacing.s8),
    ) {
        if (submitError != null) {
            BasicText(
                text = submitError,
                modifier = Modifier.testTag(ThreadComposeTestTags.SubmitError),
                style = typography.meta.copy(color = colors.danger),
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.s8),
        ) {
            Box(modifier = Modifier.weight(1f)) {
                DraftStatusLabel(status = draftStatus)
            }
            ThreadButton(
                text = "取消",
                onClick = onCancel,
                modifier = Modifier.testTag(ThreadComposeTestTags.Cancel),
                variant = ThreadButtonVariant.Ghost,
                size = ThreadButtonSize.Medium,
                enabled = !submitting && !closing,
            )
            ThreadButton(
                text = "发布",
                onClick = onPublish,
                modifier = Modifier.testTag(ThreadComposeTestTags.Publish),
                variant = ThreadButtonVariant.Primary,
                size = ThreadButtonSize.Medium,
                enabled = canPublish,
                loading = submitting,
            )
        }
    }
}
