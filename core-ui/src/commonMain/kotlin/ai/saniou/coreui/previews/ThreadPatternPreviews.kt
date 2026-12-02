package ai.saniou.coreui.previews

import ai.saniou.coreui.foundation.spacing
import ai.saniou.coreui.patterns.ThreadEmptyReason
import ai.saniou.coreui.patterns.ThreadScreenScaffold
import ai.saniou.coreui.patterns.ThreadStateHost
import ai.saniou.coreui.patterns.ThreadUiError
import ai.saniou.coreui.patterns.ThreadUiState
import ai.saniou.coreui.theme.ThreadTheme
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.tooling.preview.Preview

/** Screen scaffold + state host in the loading state, wide window. */
@Preview(name = "Screen scaffold loading", widthDp = 1200, heightDp = 760, showBackground = true)
@Composable
private fun ThreadScreenScaffoldLoadingPreview() {
    ThreadTheme {
        ThreadScreenScaffold(
            title = "Topic detail",
            eyebrow = "Forum",
            subtitle = "Replies hidden while the thread loads",
            onBack = {},
            actions = {},
        ) { padding ->
            ThreadStateHost(
                state = ThreadUiState.Loading,
                modifier = Modifier.fillMaxSize().padding(padding),
            ) { _, _ -> }
        }
    }
}

/** Screen scaffold + state host across empty/error, narrow window. */
@Preview(name = "Screen scaffold states", widthDp = 400, heightDp = 720, showBackground = true)
@Composable
private fun ThreadScreenScaffoldStatesPreview() {
    ThreadTheme {
        ThreadScreenScaffold(
            title = "Bookmarks",
            onBack = {},
        ) { padding ->
            Column(
                modifier = Modifier.fillMaxSize().padding(padding),
            ) {
                Text(
                    text = "Empty",
                    style = MaterialTheme.typography.labelMedium,
                    modifier = Modifier.padding(bottom = MaterialTheme.spacing.sm),
                )
                ThreadStateHost(
                    state = ThreadUiState.Empty(
                        reason = ThreadEmptyReason.NoSource,
                        actionLabel = "Add source",
                        onAction = {},
                    ),
                ) { _, _ -> }
                Text(
                    text = "Error",
                    style = MaterialTheme.typography.labelMedium,
                    modifier = Modifier.padding(vertical = MaterialTheme.spacing.sm),
                )
                ThreadStateHost(
                    state = ThreadUiState.Error(
                        error = ThreadUiError(message = "Network unavailable. Check your connection."),
                        onRetry = {},
                    ),
                ) { _, _ -> }
            }
        }
    }
}
