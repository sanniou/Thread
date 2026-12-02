package ai.saniou.thread.feature.settings

import ai.saniou.coreui.atoms.ThreadButton
import ai.saniou.coreui.atoms.ThreadButtonVariant
import ai.saniou.coreui.atoms.ThreadCard
import ai.saniou.coreui.atoms.ThreadTextField
import ai.saniou.coreui.foundation.spacing
import ai.saniou.coreui.layout.LocalThreadWindowInfo
import ai.saniou.coreui.layout.ThreadWindowWidthClass
import ai.saniou.coreui.patterns.ThreadSection
import ai.saniou.thread.domain.model.reader.ReaderSchedulerState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Upload
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import org.jetbrains.compose.resources.stringResource
import thread.composeapp.generated.resources.Res
import thread.composeapp.generated.resources.action_import
import thread.composeapp.generated.resources.reader_scheduler_running
import thread.composeapp.generated.resources.reader_scheduler_stopped
import thread.composeapp.generated.resources.s_10119439c7
import thread.composeapp.generated.resources.s_188896795f
import thread.composeapp.generated.resources.s_58333db940
import thread.composeapp.generated.resources.s_5d95923b6f
import thread.composeapp.generated.resources.s_7b15e5e8e7
import thread.composeapp.generated.resources.s_817af1870c
import thread.composeapp.generated.resources.s_a1aaf352cb
import thread.composeapp.generated.resources.s_b4cdd77c3f
import thread.composeapp.generated.resources.s_b703aea0f9
import thread.composeapp.generated.resources.s_b75af5b178
import thread.composeapp.generated.resources.s_c839a8ff17
import thread.composeapp.generated.resources.s_c929a1d2a2
import thread.composeapp.generated.resources.s_cf4b7d95a2
import thread.composeapp.generated.resources.s_d8e616516f
import thread.composeapp.generated.resources.s_e3ec414278
import thread.composeapp.generated.resources.s_ed59779c27

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun LocalTransferSection(
    isWorking: Boolean,
    hasFileService: Boolean,
    onExport: () -> Unit,
    onShowImport: () -> Unit,
    onImportFile: () -> Unit,
) {
    val spacing = MaterialTheme.spacing
    ThreadSection(
        title = stringResource(Res.string.s_cf4b7d95a2),
        description = stringResource(Res.string.s_e3ec414278),
    ) {
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(spacing.md),
            verticalArrangement = Arrangement.spacedBy(spacing.sm),
        ) {
            ThreadButton(
                onClick = onExport,
                text = stringResource(Res.string.s_188896795f),
                enabled = !isWorking,
                loading = isWorking,
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Default.Upload,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                },
            )
            ThreadButton(
                onClick = onShowImport,
                text = stringResource(Res.string.action_import),
                variant = ThreadButtonVariant.Secondary,
                enabled = !isWorking,
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Default.Download,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                },
            )
            if (hasFileService) {
                ThreadButton(
                    onClick = onImportFile,
                    text = stringResource(Res.string.s_58333db940),
                    variant = ThreadButtonVariant.Secondary,
                    enabled = !isWorking,
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Default.Download,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                    },
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun WebDavSection(
    endpoint: String,
    username: String,
    password: String,
    isWorking: Boolean,
    onEvent: (SyncSettingsContract.Event) -> Unit,
) {
    val spacing = MaterialTheme.spacing
    val stacked = LocalThreadWindowInfo.current.widthClass == ThreadWindowWidthClass.Compact
    ThreadSection(
        title = "WebDAV",
        description = stringResource(Res.string.s_c929a1d2a2),
    ) {
        ThreadTextField(
            value = endpoint,
            onValueChange = { onEvent(SyncSettingsContract.Event.EndpointChanged(it)) },
            label = stringResource(Res.string.s_d8e616516f),
            placeholder = "https://dav.example.com/thread/backup.json",
            modifier = Modifier.fillMaxWidth(),
        )
        if (stacked) {
            Column(verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
                WebDavUsernameField(username = username, onEvent = onEvent)
                WebDavPasswordField(password = password, onEvent = onEvent)
            }
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(spacing.md)) {
                WebDavUsernameField(
                    username = username,
                    onEvent = onEvent,
                    modifier = Modifier.weight(1f),
                )
                WebDavPasswordField(
                    password = password,
                    onEvent = onEvent,
                    modifier = Modifier.weight(1f),
                )
            }
        }
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(spacing.md),
            verticalArrangement = Arrangement.spacedBy(spacing.sm),
        ) {
            ThreadButton(
                onClick = { onEvent(SyncSettingsContract.Event.SaveWebDav) },
                text = stringResource(Res.string.s_817af1870c),
                enabled = endpoint.isNotBlank() && !isWorking,
            )
            ThreadButton(
                onClick = { onEvent(SyncSettingsContract.Event.ClearWebDav) },
                text = stringResource(Res.string.s_7b15e5e8e7),
                variant = ThreadButtonVariant.Ghost,
                enabled = !isWorking,
            )
        }
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(spacing.md),
            verticalArrangement = Arrangement.spacedBy(spacing.sm),
        ) {
            ThreadButton(
                onClick = { onEvent(SyncSettingsContract.Event.BackupWebDav) },
                text = stringResource(Res.string.s_10119439c7),
                variant = ThreadButtonVariant.Secondary,
                enabled = endpoint.isNotBlank() && !isWorking,
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Default.CloudUpload,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                },
            )
            ThreadButton(
                onClick = { onEvent(SyncSettingsContract.Event.RestoreWebDav) },
                text = stringResource(Res.string.s_b75af5b178),
                variant = ThreadButtonVariant.Secondary,
                enabled = endpoint.isNotBlank() && !isWorking,
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Default.CloudDownload,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                },
            )
        }
    }
}

@Composable
private fun WebDavUsernameField(
    username: String,
    onEvent: (SyncSettingsContract.Event) -> Unit,
    modifier: Modifier = Modifier,
) {
    ThreadTextField(
        value = username,
        onValueChange = { onEvent(SyncSettingsContract.Event.UsernameChanged(it)) },
        label = stringResource(Res.string.s_a1aaf352cb),
        modifier = modifier,
    )
}

@Composable
private fun WebDavPasswordField(
    password: String,
    onEvent: (SyncSettingsContract.Event) -> Unit,
    modifier: Modifier = Modifier,
) {
    SyncedPasswordField(
        value = password,
        onValueChange = { onEvent(SyncSettingsContract.Event.PasswordChanged(it)) },
        label = stringResource(Res.string.s_c839a8ff17),
        modifier = modifier,
    )
}

@Composable
internal fun ReaderSchedulerSection(
    scheduler: ReaderSchedulerState,
    activeRefreshCount: Int,
    failedRefreshCount: Int,
) {
    ThreadSection(
        title = stringResource(Res.string.s_5d95923b6f),
    ) {
        ThreadCard(modifier = Modifier.fillMaxWidth()) {
            Text(
                text = stringResource(
                    Res.string.s_b703aea0f9,
                    if (scheduler.isRunning) {
                        stringResource(Res.string.reader_scheduler_running)
                    } else {
                        stringResource(Res.string.reader_scheduler_stopped)
                    },
                ),
            )
            Text(
                text = stringResource(
                    Res.string.s_ed59779c27,
                    scheduler.dueCount,
                    scheduler.refreshingSourceIds.size,
                ),
            )
            Text(
                text = stringResource(
                    Res.string.s_b4cdd77c3f,
                    activeRefreshCount,
                    failedRefreshCount,
                ),
            )
        }
    }
}
