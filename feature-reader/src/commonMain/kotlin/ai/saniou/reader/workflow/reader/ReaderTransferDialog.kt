package ai.saniou.reader.workflow.reader

import ai.saniou.coreui.atoms.ThreadButton
import ai.saniou.coreui.atoms.ThreadButtonVariant
import ai.saniou.coreui.atoms.ThreadTextField
import ai.saniou.coreui.foundation.spacing
import ai.saniou.coreui.foundation.threadTextStyles
import ai.saniou.coreui.widgets.AdaptiveModal
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import org.jetbrains.compose.resources.stringResource
import thread.feature_reader.generated.resources.Res
import thread.feature_reader.generated.resources.action_cancel
import thread.feature_reader.generated.resources.action_done
import thread.feature_reader.generated.resources.action_import
import thread.feature_reader.generated.resources.reader_export_format_title
import thread.feature_reader.generated.resources.reader_import_format_title
import thread.feature_reader.generated.resources.s_3bbbd45469
import thread.feature_reader.generated.resources.s_54b8a90b3c
import thread.feature_reader.generated.resources.s_fbf6b9bcc8

// Import/export modal: the payload editor is a multi-line ThreadTextField. Export
// mode flips it to read-only, which keeps the payload selectable/copyable while
// blocking edits; the heightIn window gives the field its own scroll for long
// payloads on both modes.
@Composable
internal fun ReaderTransferDialog(
    dialog: ReaderTransferDialog,
    isWorking: Boolean,
    onDismiss: () -> Unit,
    onImport: (String) -> Unit,
) {
    var payload by remember(dialog) { mutableStateOf(dialog.payload) }
    val spacing = MaterialTheme.spacing
    val textStyles = MaterialTheme.threadTextStyles
    AdaptiveModal(
        onDismissRequest = { if (!isWorking) onDismiss() },
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(spacing.xl),
            verticalArrangement = Arrangement.spacedBy(spacing.md),
        ) {
            Text(
                text = stringResource(
                    if (dialog.isImport) Res.string.reader_import_format_title else Res.string.reader_export_format_title,
                    dialog.format.name,
                ),
                style = textStyles.sectionTitle,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = if (dialog.isImport) {
                    stringResource(Res.string.s_fbf6b9bcc8)
                } else {
                    stringResource(Res.string.s_3bbbd45469)
                },
                style = textStyles.body,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            // Height window + multi-line: long payloads scroll inside the field in both
            // modes; export mode only flips readOnly, so the text stays selectable.
            ThreadTextField(
                value = payload,
                onValueChange = { if (dialog.isImport) payload = it },
                readOnly = !dialog.isImport,
                modifier = Modifier.heightIn(min = 220.dp, max = 420.dp),
                textStyle = MaterialTheme.typography.bodySmall,
                singleLine = false,
                label = stringResource(Res.string.s_54b8a90b3c),
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(
                    space = spacing.sm,
                    alignment = Alignment.End,
                ),
            ) {
                if (dialog.isImport) {
                    ThreadButton(
                        onClick = onDismiss,
                        text = stringResource(Res.string.action_cancel),
                        variant = ThreadButtonVariant.Ghost,
                        enabled = !isWorking,
                    )
                    ThreadButton(
                        onClick = { onImport(payload) },
                        text = stringResource(Res.string.action_import),
                        enabled = payload.isNotBlank() && !isWorking,
                        loading = isWorking,
                    )
                } else {
                    ThreadButton(
                        onClick = onDismiss,
                        text = stringResource(Res.string.action_done),
                    )
                }
            }
        }
    }
}
