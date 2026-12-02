package ai.saniou.coreui.patterns

import ai.saniou.coreui.atoms.ThreadButton
import ai.saniou.coreui.atoms.ThreadButtonVariant
import ai.saniou.coreui.atoms.ThreadCard
import ai.saniou.coreui.atoms.ThreadSkeleton
import ai.saniou.coreui.atoms.ThreadSkeletonShape
import ai.saniou.coreui.foundation.spacing
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.ui.graphics.graphicsLayer
import ai.saniou.coreui.theme.LocalThreadUiPreferences
import ai.saniou.coreui.theme.ThreadMotion
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import org.jetbrains.compose.resources.stringResource
import thread.core_ui.generated.resources.Res
import thread.core_ui.generated.resources.action_retry
import thread.core_ui.generated.resources.state_empty_filtered
import thread.core_ui.generated.resources.state_empty_no_data
import thread.core_ui.generated.resources.state_empty_no_source
import thread.core_ui.generated.resources.state_empty_search
import thread.core_ui.generated.resources.state_error_title

/** Why a data surface has nothing to show. Drives the default empty copy. */
enum class ThreadEmptyReason { NoData, NoSource, Filtered, Search }

/** Data-only error description; the retry callback lives on [ThreadUiState.Error]. */
@Immutable
data class ThreadUiError(
    val message: String,
    val title: String? = null,
    val retryable: Boolean = true,
)

/**
 * The four states every data surface must define.
 *
 * Domain-free by design: [Content] carries any `T` the caller renders.
 * [Content.refreshing] must keep the existing value on screen instead of
 * swapping back to a loading skeleton.
 */
sealed interface ThreadUiState<out T> {
    data object Loading : ThreadUiState<Nothing>

    data class Content<T>(val value: T, val refreshing: Boolean = false) : ThreadUiState<T>

    data class Empty(
        val reason: ThreadEmptyReason = ThreadEmptyReason.NoData,
        val actionLabel: String? = null,
        val onAction: (() -> Unit)? = null,
    ) : ThreadUiState<Nothing>

    data class Error(
        val error: ThreadUiError,
        val onRetry: (() -> Unit)? = null,
    ) : ThreadUiState<Nothing>
}

/**
 * Renders a [ThreadUiState] with consistent loading/empty/error treatments.
 *
 * Override any slot to change presentation; keep the state machine identical.
 * Refreshing content stays mounted and gets a 2dp progress bar on top.
 */
@Composable
fun <T> ThreadStateHost(
    state: ThreadUiState<T>,
    modifier: Modifier = Modifier,
    loading: @Composable () -> Unit = { ThreadStateLoading(modifier = Modifier.fillMaxWidth()) },
    empty: @Composable (ThreadUiState.Empty) -> Unit = { ThreadEmptyState(it) },
    error: @Composable (ThreadUiState.Error) -> Unit = { ThreadErrorState(it) },
    content: @Composable (value: T, refreshing: Boolean) -> Unit,
) {
    when (state) {
        is ThreadUiState.Loading -> Box(modifier) { loading() }
        is ThreadUiState.Content -> Column(modifier) {
            if (state.refreshing) {
                ThreadRefreshBar()
            }
            content(state.value, state.refreshing)
        }

        is ThreadUiState.Empty -> Box(modifier) { empty(state) }
        is ThreadUiState.Error -> Box(modifier) { error(state) }
    }
}

/** Thin "refreshing" bar; static (no pulse) when reduced motion is on. */
@Composable
private fun ThreadRefreshBar() {
    val reduced = LocalThreadUiPreferences.current.reducedMotion
    val alpha = if (reduced) {
        0.5f
    } else {
        val transition = rememberInfiniteTransition(label = "thread-refresh")
        val animated by transition.animateFloat(
            initialValue = 0.25f,
            targetValue = 0.75f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = ThreadMotion.SlowMs * 3),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "thread-refresh-alpha",
        )
        animated
    }
    Box(
        Modifier
            .fillMaxWidth()
            .height(2.dp)
            .graphicsLayer { this.alpha = alpha }
            .background(MaterialTheme.colorScheme.primary),
    )
}

/** Default empty state: reason copy, optional primary CTA, quiet layout. */
@Composable
fun ThreadEmptyState(
    state: ThreadUiState.Empty,
    modifier: Modifier = Modifier,
) {
    val title = when (state.reason) {
        ThreadEmptyReason.NoData -> stringResource(Res.string.state_empty_no_data)
        ThreadEmptyReason.NoSource -> stringResource(Res.string.state_empty_no_source)
        ThreadEmptyReason.Filtered -> stringResource(Res.string.state_empty_filtered)
        ThreadEmptyReason.Search -> stringResource(Res.string.state_empty_search)
    }
    Column(
        modifier = modifier.fillMaxWidth().padding(MaterialTheme.spacing.xl),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.md),
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center,
        )
        if (state.actionLabel != null && state.onAction != null) {
            ThreadButton(
                onClick = state.onAction,
                text = state.actionLabel,
                variant = ThreadButtonVariant.Tertiary,
            )
        }
    }
}

/** Default error state: message plus a retry action when the failure is retryable. */
@Composable
fun ThreadErrorState(
    state: ThreadUiState.Error,
    modifier: Modifier = Modifier,
) {
    val fallbackTitle = stringResource(Res.string.state_error_title)
    val retryLabel = stringResource(Res.string.action_retry)
    Box(modifier = modifier.fillMaxWidth().padding(MaterialTheme.spacing.lg)) {
        ThreadCard(modifier = Modifier.fillMaxWidth()) {
            Text(
                text = state.error.title ?: fallbackTitle,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = state.error.message,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = MaterialTheme.spacing.xs),
            )
            if (state.error.retryable && state.onRetry != null) {
                ThreadButton(
                    onClick = state.onRetry,
                    text = retryLabel,
                    variant = ThreadButtonVariant.Secondary,
                    modifier = Modifier.padding(top = MaterialTheme.spacing.md),
                )
            }
        }
    }
}

/** Default loading state: three muted card skeletons, not a spinner. */
@Composable
fun ThreadStateLoading(modifier: Modifier = Modifier) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.listGap),
    ) {
        repeat(3) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.sm),
            ) {
                ThreadSkeleton(shape = ThreadSkeletonShape.Line, modifier = Modifier.fillMaxWidth(0.6f))
                ThreadSkeleton(shape = ThreadSkeletonShape.Line, modifier = Modifier.fillMaxWidth())
                ThreadSkeleton(shape = ThreadSkeletonShape.Line, modifier = Modifier.width(120.dp))
            }
        }
    }
}
