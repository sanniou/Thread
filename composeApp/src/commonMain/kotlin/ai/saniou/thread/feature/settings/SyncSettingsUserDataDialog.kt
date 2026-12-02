package ai.saniou.thread.feature.settings

import ai.saniou.coreui.atoms.ThreadButton
import ai.saniou.coreui.atoms.ThreadButtonVariant
import ai.saniou.coreui.atoms.ThreadCard
import ai.saniou.coreui.atoms.ThreadTextField
import ai.saniou.coreui.foundation.spacing
import ai.saniou.coreui.widgets.AdaptiveModal
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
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
import thread.composeapp.generated.resources.Res
import thread.composeapp.generated.resources.action_cancel
import thread.composeapp.generated.resources.action_copy
import thread.composeapp.generated.resources.action_done
import thread.composeapp.generated.resources.action_export_user_data
import thread.composeapp.generated.resources.action_import_user_data
import thread.composeapp.generated.resources.s_038184cabc
import thread.composeapp.generated.resources.s_1ec7e560da
import thread.composeapp.generated.resources.s_4a88d2ab0b
import thread.composeapp.generated.resources.s_de6433b70d

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun UserDataTransferDialog(
    dialog: UserDataDialog,
    isWorking: Boolean,
    onDismiss: () -> Unit,
    onImport: (String) -> Unit,
    onExportToFile: (() -> Unit)? = null,
    onCopy: (() -> Unit)? = null,
) {
    val spacing = MaterialTheme.spacing
    var payload by remember(dialog) { mutableStateOf(dialog.payload) }
    AdaptiveModal(
        onDismissRequest = { if (!isWorking) onDismiss() },
        paneTitle = if (dialog.isImport) {
            stringResource(Res.string.action_import_user_data)
        } else {
            stringResource(Res.string.action_export_user_data)
        },
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(spacing.xl),
            verticalArrangement = Arrangement.spacedBy(spacing.md),
        ) {
            Text(
                text = if (dialog.isImport) {
                    stringResource(Res.string.action_import_user_data)
                } else {
                    stringResource(Res.string.action_export_user_data)
                },
                style = MaterialTheme.typography.titleLarge,
            )
            Text(
                text = if (dialog.isImport) {
                    stringResource(Res.string.s_038184cabc)
                } else {
                    stringResource(Res.string.s_1ec7e560da)
                },
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (dialog.isImport) {
                ThreadTextField(
                    value = payload,
                    onValueChange = { payload = it },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 260.dp, max = 480.dp),
                    singleLine = false,
                )
            } else {
                ThreadCard(
                    modifier = Modifier.fillMaxWidth().heightIn(min = 260.dp, max = 480.dp),
                    contentPadding = PaddingValues(spacing.lg),
                ) {
                    SelectionContainer {
                        Text(
                            text = payload,
                            modifier = Modifier.verticalScroll(rememberScrollState()),
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
            }
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(
                    space = spacing.sm,
                    alignment = Alignment.End,
                ),
                verticalArrangement = Arrangement.spacedBy(spacing.sm),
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
                        text = stringResource(Res.string.s_de6433b70d),
                        enabled = payload.isNotBlank() && !isWorking,
                        loading = isWorking,
                    )
                } else {
                    if (onCopy != null) {
                        ThreadButton(
                            onClick = onCopy,
                            text = stringResource(Res.string.action_copy),
                            variant = ThreadButtonVariant.Secondary,
                        )
                    }
                    if (onExportToFile != null) {
                        ThreadButton(
                            onClick = onExportToFile,
                            text = stringResource(Res.string.s_4a88d2ab0b),
                            variant = ThreadButtonVariant.Secondary,
                        )
                    }
                    ThreadButton(
                        onClick = onDismiss,
                        text = stringResource(Res.string.action_done),
                    )
                }
            }
        }
    }
}
