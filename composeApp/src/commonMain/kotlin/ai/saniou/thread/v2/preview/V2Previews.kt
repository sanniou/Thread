package ai.saniou.thread.v2.preview

import ai.saniou.thread.v2.feed.FeedPageV2
import ai.saniou.thread.v2.thread.ThreadPageV2
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import org.jetbrains.compose.ui.tooling.preview.Preview

@Preview(widthDp = 1280, heightDp = 800)
@Composable
private fun FeedPageV2Preview() {
    ThreadPreviewHostV2(width = 1280.dp, height = 800.dp) {
        FeedPageV2(state = PreviewFeedState, onEvent = {})
    }
}

@Preview(widthDp = 1280, heightDp = 800)
@Composable
private fun ThreadPageV2Preview() {
    ThreadPreviewHostV2(width = 1280.dp, height = 800.dp) {
        ThreadPageV2(state = previewThreadState(), onEvent = {})
    }
}

@Preview(widthDp = 392, heightDp = 844)
@Composable
private fun ThreadPageV2PhonePreview() {
    ThreadPreviewHostV2(width = 392.dp, height = 844.dp) {
        ThreadPageV2(state = previewThreadState(), onEvent = {})
    }
}
