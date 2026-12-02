package ai.saniou.reader.workflow.reader

import ai.saniou.coreui.atoms.ThreadButton
import ai.saniou.coreui.atoms.ThreadButtonVariant
import ai.saniou.coreui.atoms.ThreadTextField
import ai.saniou.coreui.foundation.spacing
import ai.saniou.coreui.widgets.AdaptiveModal
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import org.jetbrains.compose.resources.stringResource
import thread.feature_reader.generated.resources.Res
import thread.feature_reader.generated.resources.s_22735a939e
import thread.feature_reader.generated.resources.s_251d583130
import thread.feature_reader.generated.resources.action_cancel
import thread.feature_reader.generated.resources.s_99250ff7cc
import thread.feature_reader.generated.resources.s_ea0ef2ae72

/** Test seams for the add-feed wizard. */
internal const val ADD_FEED_URL_FIELD_TAG = "add-feed-url-field"
internal const val ADD_FEED_NEXT_TAG = "add-feed-next"
internal const val ADD_FEED_SAVE_TAG = "add-feed-save"

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddFeedSourceSheet(
    viewModel: AddFeedSourceViewModel,
    onDismiss: () -> Unit,
    onSave: (ai.saniou.thread.domain.model.reader.FeedSource) -> Unit
) {
    val uiState by viewModel.uiState.collectAsState()
    AdaptiveModal(onDismissRequest = onDismiss) {
        Box {
            when (uiState.step) {
                AddFeedSourceUiState.Step.ENTER_URL -> {
                    Step1_EnterUrl(
                        onNext = { viewModel.onUrlEntered(it) },
                        onDismiss = onDismiss
                    )
                }

                AddFeedSourceUiState.Step.ANALYZING -> {
                    Step_Analyzing(uiState.url)
                }

                AddFeedSourceUiState.Step.ANALYSIS_FAILED -> {
                    Step_AnalysisFailed(
                        url = uiState.url,
                        error = uiState.error.orEmpty(),
                        onRetry = { viewModel.onUrlEntered(uiState.url) },
                        onBack = { viewModel.onBack() }
                    )
                }

                AddFeedSourceUiState.Step.SELECT_SOURCE -> {
                    Step_SelectSource(
                        sources = uiState.discoveredSources,
                        onSourceSelected = { viewModel.onSourceSelected(it) },
                        onBack = { viewModel.onBack() }
                    )
                }

                AddFeedSourceUiState.Step.CONFIRM_SOURCE -> {
                    uiState.source?.let { source ->
                        Step_ConfirmSource(
                            source = source,
                            onConfirm = { selected ->
                                viewModel.onConfirm(selected, onSuccess = { onSave(selected) })
                            },
                            onBack = { viewModel.onBack() }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun Step1_EnterUrl(onNext: (String) -> Unit, onDismiss: () -> Unit) {
    var url by remember { mutableStateOf("") }
    // 简单的 URL 格式验证
    val isUrlValid = url.isNotBlank() && (url.startsWith("http://") || url.startsWith("https://"))
    val spacing = MaterialTheme.spacing

    Column(
        modifier = Modifier.padding(spacing.xl),
        verticalArrangement = Arrangement.spacedBy(spacing.xl)
    ) {
        Text(stringResource(Res.string.s_22735a939e), style = MaterialTheme.typography.titleLarge)

        ThreadTextField(
            value = url,
            onValueChange = { url = it },
            label = stringResource(Res.string.s_99250ff7cc),
            placeholder = "https://example.com/feed",
            modifier = Modifier.fillMaxWidth().testTag(ADD_FEED_URL_FIELD_TAG),
            singleLine = true,
            isError = url.isNotBlank() && !isUrlValid,
            supportingText = if (url.isNotBlank() && !isUrlValid) {
                stringResource(Res.string.s_251d583130)
            } else {
                null
            },
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End
        ) {
            ThreadButton(
                onClick = onDismiss,
                text = stringResource(Res.string.action_cancel),
                variant = ThreadButtonVariant.Ghost,
            )
            Spacer(modifier = Modifier.width(spacing.sm))
            ThreadButton(
                onClick = { onNext(url) },
                enabled = isUrlValid,
                modifier = Modifier.testTag(ADD_FEED_NEXT_TAG),
                text = stringResource(Res.string.s_ea0ef2ae72),
            )
        }
    }
}
