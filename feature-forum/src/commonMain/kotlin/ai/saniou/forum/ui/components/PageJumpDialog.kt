package ai.saniou.forum.ui.components

import ai.saniou.coreui.theme.Dimens
import ai.saniou.coreui.widgets.SaniouButton
import ai.saniou.coreui.widgets.SaniouTextButton
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import kotlin.math.roundToInt
import org.jetbrains.compose.resources.stringResource
import thread.feature_forum.generated.resources.Res
import thread.feature_forum.generated.resources.jump_page
import thread.feature_forum.generated.resources.page_indicator
import thread.feature_forum.generated.resources.subscription_cancel
import thread.feature_forum.generated.resources.subscription_confirm
import thread.feature_forum.generated.resources.s_053dd510fc
import thread.feature_forum.generated.resources.s_3fbf1853e5
import thread.feature_forum.generated.resources.s_f374b88bfd

/**
 * 页面跳转对话框 — 现代安静表面，滑条 + 数字输入。
 */
@Composable
fun PageJumpDialog(
    currentPage: Int,
    totalPages: Int,
    onDismissRequest: () -> Unit,
    onJumpToPage: (Int) -> Unit,
) {
    val safeTotal = totalPages.coerceAtLeast(1)
    val safeCurrent = currentPage.coerceIn(1, safeTotal)
    var targetPage by remember { mutableStateOf(safeCurrent.toString()) }
    var sliderPosition by remember { mutableStateOf(safeCurrent.toFloat()) }
    var isError by remember { mutableStateOf(false) }

    fun validate(input: String) {
        val page = input.toIntOrNull()
        isError = page == null || page !in 1..safeTotal
    }

    LaunchedEffect(safeCurrent, safeTotal) {
        targetPage = safeCurrent.toString()
        sliderPosition = safeCurrent.toFloat()
        validate(targetPage)
    }

    Dialog(onDismissRequest = onDismissRequest) {
        Surface(
            shape = MaterialTheme.shapes.extraLarge,
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.42f)),
            tonalElevation = 0.dp,
            shadowElevation = 0.dp,
        ) {
            Column(
                modifier = Modifier
                    .padding(horizontal = 24.dp, vertical = 22.dp)
                    .fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = stringResource(Res.string.jump_page),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = stringResource(Res.string.page_indicator, safeCurrent, safeTotal),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        stringResource(Res.string.s_3fbf1853e5),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        stringResource(Res.string.s_f374b88bfd, safeTotal),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                OutlinedTextField(
                    value = targetPage,
                    onValueChange = {
                        targetPage = it
                        validate(it)
                        it.toIntOrNull()?.let { page ->
                            sliderPosition = page.coerceIn(1, safeTotal).toFloat()
                        }
                    },
                    isError = isError,
                    label = { Text(stringResource(Res.string.s_053dd510fc, safeTotal)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.medium,
                )

                if (safeTotal > 1) {
                    Slider(
                        value = sliderPosition.coerceIn(1f, safeTotal.toFloat()),
                        onValueChange = {
                            sliderPosition = it
                            targetPage = it.roundToInt().coerceIn(1, safeTotal).toString()
                            validate(targetPage)
                        },
                        valueRange = 1f..safeTotal.toFloat(),
                        steps = (safeTotal - 2).coerceAtLeast(0),
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    SaniouTextButton(
                        onClick = onDismissRequest,
                        text = stringResource(Res.string.subscription_cancel),
                    )
                    SaniouButton(
                        onClick = {
                            targetPage.toIntOrNull()?.let { page ->
                                onJumpToPage(page.coerceIn(1, safeTotal))
                            }
                            onDismissRequest()
                        },
                        enabled = !isError,
                        text = stringResource(Res.string.subscription_confirm),
                    )
                }
            }
        }
    }
}
