package ai.saniou.thread.feature.reader

import ai.saniou.coreui.theme.ThreadTheme
import ai.saniou.reader.workflow.reader.AddFeedSourceSheet
import ai.saniou.reader.workflow.reader.AddFeedSourceViewModel
import ai.saniou.thread.domain.model.reader.FeedSource
import ai.saniou.thread.domain.model.reader.FeedType
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.v2.runComposeUiTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

// Mirrors the ADD_FEED_* tags added to the feature-reader sheet.
private const val URL_FIELD_TAG = "add-feed-url-field"
private const val NEXT_TAG = "add-feed-next"
private const val SAVE_TAG = "add-feed-save"

/** Rendered smoke coverage for the add/edit feed-source wizard sheet. */
@OptIn(ExperimentalTestApi::class)
class AddFeedSourcePageSmokeTest {

    private fun viewModel(sourceToEdit: FeedSource? = null) = AddFeedSourceViewModel(
        sourceToEdit = sourceToEdit,
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
    )

    @Test
    fun validatesTheUrlThenConfirmsAFeedSource() = runComposeUiTest {
        var saved: FeedSource? = null
        val vm = viewModel()
        setContent {
            ThreadTheme(darkTheme = false, reducedMotion = true) {
                AddFeedSourceSheet(
                    viewModel = vm,
                    onDismiss = {},
                    onSave = { saved = it },
                )
            }
        }
        waitForIdle()

        onNodeWithTag(URL_FIELD_TAG).assertIsDisplayed()
        onNodeWithTag(NEXT_TAG).assertIsNotEnabled()

        onNodeWithTag(URL_FIELD_TAG).performTextReplacement("not-a-url")
        onNodeWithTag(NEXT_TAG).assertIsNotEnabled()

        onNodeWithTag(URL_FIELD_TAG).performTextReplacement("https://example.com/feed.rss")
        onNodeWithTag(NEXT_TAG).assertIsEnabled()
        onNodeWithTag(NEXT_TAG).performClick()
        waitForIdle()

        onNodeWithTag(SAVE_TAG).assertIsDisplayed()
        onNodeWithTag(SAVE_TAG).performClick()
        waitUntil(timeoutMillis = 10_000) { saved != null }
        assertEquals("https://example.com/feed.rss", saved?.url)
        assertEquals(FeedType.RSS, saved?.type)
    }

    @Test
    fun editModeOpensTheConfirmationStepWithTheExistingSource() = runComposeUiTest {
        var saved: FeedSource? = null
        val existing = FeedSource(
            id = "existing-feed",
            name = "Existing Feed",
            url = "https://example.com/existing.json",
            type = FeedType.JSON,
        )
        val vm = viewModel(sourceToEdit = existing)
        setContent {
            ThreadTheme(darkTheme = false, reducedMotion = true) {
                AddFeedSourceSheet(
                    viewModel = vm,
                    onDismiss = {},
                    onSave = { saved = it },
                )
            }
        }
        waitForIdle()

        onNodeWithText("Existing Feed").assertIsDisplayed()
        onNodeWithText("https://example.com/existing.json").assertIsDisplayed()
        onNodeWithTag(SAVE_TAG).performClick()
        waitUntil(timeoutMillis = 10_000) { saved != null }
        assertEquals("existing-feed", saved?.id)
        assertEquals(FeedType.JSON, saved?.type)
    }

    @Test
    fun readOnlyTypeAnchorOpensItsMenuAndAppliesTheSelection() = runComposeUiTest {
        var saved: FeedSource? = null
        val existing = FeedSource(
            id = "existing-feed",
            name = "Existing Feed",
            url = "https://example.com/existing.json",
            type = FeedType.JSON,
        )
        setContent {
            ThreadTheme(darkTheme = false, reducedMotion = true) {
                AddFeedSourceSheet(
                    viewModel = viewModel(sourceToEdit = existing),
                    onDismiss = {},
                    onSave = { saved = it },
                )
            }
        }
        waitForIdle()

        // The anchor is a read-only ThreadTextField: a click must still expand the
        // exposed dropdown instead of starting an IME session.
        onNodeWithText(FeedType.JSON.name).performClick()
        waitForIdle()
        onNodeWithText(FeedType.RSS.name).performClick()
        waitForIdle()

        onNodeWithTag(SAVE_TAG).performClick()
        waitUntil(timeoutMillis = 10_000) { saved != null }
        assertEquals(FeedType.RSS, saved?.type)
    }
}
