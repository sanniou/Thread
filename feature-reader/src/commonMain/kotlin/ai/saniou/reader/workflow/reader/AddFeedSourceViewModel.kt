package ai.saniou.reader.workflow.reader

import ai.saniou.thread.domain.model.reader.FeedSource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.StateFlow
import org.jetbrains.compose.resources.getString
import thread.feature_reader.generated.resources.Res
import thread.feature_reader.generated.resources.s_c9819795fe

/**
 * Thin lifecycle/scope adapter for the add/edit feed source wizard. All behavior lives in
 * [AddFeedSourceStateHolder] so it can be tested without Compose or a Main dispatcher.
 *
 * The sheet is remembered by the caller (not a Voyager `ScreenModel`), so this adapter owns the
 * scope it hands to the holder. `scope` is injectable for tests.
 */
class AddFeedSourceViewModel(
    sourceToEdit: FeedSource? = null,
    urlAnalyzer: UrlAnalyzer = UrlAnalyzer(),
    scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate),
) {
    private val holder = AddFeedSourceStateHolder(
        dependencies = AddFeedSourceDependencies(
            sourceToEdit = sourceToEdit,
            analyzeUrl = urlAnalyzer::analyze,
            texts = AddFeedSourceTextResolver {
                getString(Res.string.s_c9819795fe)
            },
        ),
        scope = scope,
    )

    val uiState: StateFlow<AddFeedSourceUiState> = holder.uiState

    /** Analyze a URL; blank input lands on the localized validation error. */
    fun onUrlEntered(url: String) = holder.onUrlEntered(url)

    /** Pick one of several discovered feeds (kept for the multi-source step). */
    fun onSourceSelected(source: FeedSource) = holder.onSourceSelected(source)

    /** Go back to the URL input step. */
    fun onBack() = holder.onBack()

    /** Final confirmation: the wizard does not persist; the caller saves the source. */
    fun onConfirm(source: FeedSource, onSuccess: () -> Unit) {
        holder.onConfirm(source)
        onSuccess()
    }
}
