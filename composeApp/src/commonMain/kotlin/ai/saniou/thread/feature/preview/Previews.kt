package ai.saniou.thread.feature.preview

import ai.saniou.thread.feature.feed.FeedPage
import ai.saniou.thread.feature.thread.ThreadPage
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import org.jetbrains.compose.ui.tooling.preview.Preview

@Preview(widthDp = 1280, heightDp = 800)
@Composable
private fun FeedPagePreview() {
    ThreadPreviewHost(width = 1280.dp, height = 800.dp) {
        FeedPage(state = PreviewFeedState, onEvent = {})
    }
}

@Preview(widthDp = 1280, heightDp = 800)
@Composable
private fun ThreadPagePreview() {
    ThreadPreviewHost(width = 1280.dp, height = 800.dp) {
        ThreadPage(state = previewThreadState(), onEvent = {})
    }
}

@Preview(widthDp = 392, heightDp = 844)
@Composable
private fun ThreadPagePhonePreview() {
    ThreadPreviewHost(width = 392.dp, height = 844.dp) {
        ThreadPage(state = previewThreadState(), onEvent = {})
    }
}
