package ai.saniou.thread.feature.account.login

import ai.saniou.coreui.components.primitives.ThreadButton
import ai.saniou.coreui.components.primitives.ThreadButtonVariant
import ai.saniou.coreui.components.primitives.ThreadSurface
import ai.saniou.coreui.components.primitives.ThreadTextField
import ai.saniou.coreui.components.theme.ThreadTheme
import ai.saniou.coreui.components.theme.ThreadWidthClass
import ai.saniou.thread.domain.model.user.LoginStrategy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

/**
 * Manual/API credential form.
 *
 * Relocated from the deleted `feature-forum` module. Fields, the required-field
 * gate on 保存 and the returned map are unchanged; the presentation now uses the
 * phone-sheet / desktop-dialog split instead of the legacy `AdaptiveModal`.
 */
@Composable
fun ManualLoginDialog(
    strategy: LoginStrategy.Manual,
    onDismissRequest: () -> Unit,
    onConfirm: (Map<String, String>) -> Unit,
) {
    val inputs = remember { mutableStateMapOf<String, String>() }
    val colors = ThreadTheme.colors
    val spacing = ThreadTheme.spacing
    val typography = ThreadTheme.typography
    val canConfirm = strategy.fields.all { !it.isRequired || !inputs[it.key].isNullOrBlank() }

    LoginModal(onDismissRequest = onDismissRequest) {
        Column(modifier = Modifier.fillMaxWidth().padding(spacing.s7)) {
            Text(
                text = strategy.title,
                style = typography.sectionTitle,
                color = colors.ink,
            )
            if (strategy.description.isNotBlank()) {
                Spacer(modifier = Modifier.height(spacing.s3))
                Text(
                    text = strategy.description,
                    style = typography.uiBody,
                    color = colors.inkSecondary,
                )
            }
            Spacer(modifier = Modifier.height(spacing.s4))
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 560.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(spacing.s3),
            ) {
                strategy.fields.forEach { field ->
                    ThreadTextField(
                        value = inputs[field.key].orEmpty(),
                        onValueChange = { inputs[field.key] = it },
                        label = field.label,
                        placeholder = field.hint,
                        modifier = Modifier.fillMaxWidth().then(
                            if (field.isMultiline) {
                                Modifier.heightIn(min = 120.dp)
                            } else {
                                Modifier
                            },
                        ),
                        singleLine = !field.isMultiline,
                    )
                }
            }
            Spacer(modifier = Modifier.height(spacing.s4))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(spacing.s3, Alignment.End),
            ) {
                ThreadButton(
                    onClick = onDismissRequest,
                    text = "取消",
                    variant = ThreadButtonVariant.Quiet,
                )
                ThreadButton(
                    onClick = { onConfirm(inputs.toMap()) },
                    enabled = canConfirm,
                    text = "保存",
                )
            }
        }
    }
}

/** Phone: bottom sheet. Wider windows: centred dialog over a dimmed surface. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LoginModal(
    onDismissRequest: () -> Unit,
    content: @Composable () -> Unit,
) {
    val window = ThreadTheme.window
    if (window.widthClass == ThreadWidthClass.Phone) {
        ModalBottomSheet(onDismissRequest = onDismissRequest) {
            Box(modifier = Modifier.fillMaxWidth().padding(bottom = ThreadTheme.spacing.s5)) {
                content()
            }
        }
    } else {
        Dialog(
            onDismissRequest = onDismissRequest,
            properties = DialogProperties(usePlatformDefaultWidth = false),
        ) {
            Box(
                modifier = Modifier.fillMaxSize().padding(ThreadTheme.spacing.s7),
                contentAlignment = Alignment.Center,
            ) {
                ThreadSurface(
                    modifier = Modifier
                        .fillMaxWidth(0.88f)
                        .widthIn(max = 760.dp)
                        .heightIn(max = 780.dp),
                    shape = ThreadTheme.radii.lgShape,
                    color = ThreadTheme.colors.surface,
                    borderColor = ThreadTheme.colors.lineStrong,
                ) {
                    content()
                }
            }
        }
    }
}
