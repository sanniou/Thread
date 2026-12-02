package ai.saniou.coreui.patterns

import ai.saniou.coreui.atoms.ThreadButton
import ai.saniou.coreui.atoms.ThreadButtonVariant
import ai.saniou.coreui.foundation.spacing
import ai.saniou.coreui.foundation.threadTextStyles
import ai.saniou.coreui.widgets.AdaptiveModal
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import org.jetbrains.compose.resources.stringResource
import thread.core_ui.generated.resources.Res
import thread.core_ui.generated.resources.action_cancel

/**
 * Confirmation dialog for destructive or irreversible actions.
 *
 * Renders as a bottom sheet on compact windows and a centered dialog on wider
 * ones (via [AdaptiveModal]). Focus moves to the confirm action on open so the
 * keyboard path does not require tabbing through the message. Danger actions use
 * [ThreadButtonVariant.Danger]; cancel is always a ghost button.
 */
@Composable
fun ThreadConfirmDialog(
    title: String,
    message: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    dismissLabel: String = stringResource(Res.string.action_cancel),
    danger: Boolean = false,
    confirmEnabled: Boolean = true,
) {
    val confirmFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) { confirmFocus.requestFocus() }

    AdaptiveModal(onDismissRequest = onDismiss, paneTitle = title) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(MaterialTheme.spacing.xl),
            verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.md),
        ) {
            Text(
                text = title,
                style = MaterialTheme.threadTextStyles.sectionTitle,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = message,
                style = MaterialTheme.threadTextStyles.body,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = MaterialTheme.spacing.sm),
                horizontalArrangement = Arrangement.spacedBy(
                    space = MaterialTheme.spacing.sm,
                    alignment = Alignment.End,
                ),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ThreadButton(
                    onClick = onDismiss,
                    text = dismissLabel,
                    variant = ThreadButtonVariant.Ghost,
                )
                ThreadButton(
                    onClick = onConfirm,
                    text = confirmLabel,
                    variant = if (danger) ThreadButtonVariant.Danger else ThreadButtonVariant.Primary,
                    enabled = confirmEnabled,
                    modifier = Modifier.focusRequester(confirmFocus),
                )
            }
        }
    }
}
