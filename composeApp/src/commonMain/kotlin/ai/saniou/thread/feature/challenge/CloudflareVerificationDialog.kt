package ai.saniou.thread.feature.challenge

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.BasicAlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import ai.saniou.coreui.atoms.ThreadIconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import org.jetbrains.compose.resources.stringResource
import thread.composeapp.generated.resources.Res
import thread.composeapp.generated.resources.action_close

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CloudflareVerificationDialog(
    url: String,
    onDismissRequest: () -> Unit,
    onChallengeSuccess: (String) -> Unit
) {

    BasicAlertDialog(
        onDismissRequest = onDismissRequest,
        properties = DialogProperties(usePlatformDefaultWidth = false),
        modifier = Modifier.fillMaxSize()
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.background
        ) {
            Scaffold(
                topBar = {
                    Box(Modifier.padding(top = MaterialTheme.typography.bodyLarge.fontSize.value.dp)) { // Simple padding
                        ThreadIconButton(
                            icon = Icons.Default.Close,
                            contentDescription = stringResource(Res.string.action_close),
                            onClick = onDismissRequest,
                        )
                    }
                }
            ) { padding ->
                Box(modifier = Modifier.padding(padding).fillMaxSize()) {
                    ChallengeWebView(
                        url = url,
                        modifier = Modifier.fillMaxSize(),
                        onChallengeSuccess = onChallengeSuccess
                    )
                }
            }
        }
    }
}
