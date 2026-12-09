package ai.saniou.thread.feature.update

import ai.saniou.thread.domain.model.update.UpdateCheckResult
import ai.saniou.thread.domain.model.update.UpdatePolicy
import ai.saniou.thread.domain.model.update.UpdateRelease
import androidx.compose.runtime.Immutable

/** What the update sheet can be asked to do. */
sealed interface UpdateEvent {
    data object CheckRequested : UpdateEvent

    data class CheckFinished(val result: UpdateCheckResult) : UpdateEvent

    data class PolicySelected(val policy: UpdatePolicy) : UpdateEvent

    data class PolicySaved(val policy: UpdatePolicy) : UpdateEvent

    data class PolicyFailed(val message: String) : UpdateEvent

    data object DownloadRequested : UpdateEvent

    data class DownloadProgressed(val received: Long, val total: Long?) : UpdateEvent

    data class DownloadFinished(val path: String) : UpdateEvent

    data class DownloadFailed(val message: String) : UpdateEvent

    data object CancelRequested : UpdateEvent

    data object OpenPackageRequested : UpdateEvent

    data class OpenPackageFinished(val message: String) : UpdateEvent

    data class OpenPackageFailed(val message: String) : UpdateEvent

    data object CopyDownloadLinkRequested : UpdateEvent

    /** The clipboard's own verdict; never fabricated by the reducer. */
    data class CopyDownloadLinkSettled(val message: String) : UpdateEvent
}

/** Effects the store executes. */
sealed interface UpdateEffect {
    data object Check : UpdateEffect

    data class SavePolicy(val policy: UpdatePolicy) : UpdateEffect

    data class Download(val release: UpdateRelease) : UpdateEffect

    data object Cancel : UpdateEffect

    data class OpenPackage(val path: String) : UpdateEffect

    data class CopyDownloadLink(val url: String) : UpdateEffect
}

@Immutable
data class UpdateReduction(
    val state: UpdateUiState,
    val effects: List<UpdateEffect> = emptyList(),
)

/**
 * Pure reducer for the update slice.
 *
 * Two invariants it enforces:
 *
 * - **A download cannot start twice.** `CheckRequested` and `DownloadRequested` are refused
 *   while a transfer runs, so a double click cannot write two files over each other.
 * - **A stale completion cannot overwrite a newer state.** Progress is only applied while a
 *   transfer is running; a late progress event after a cancel or failure is dropped instead of
 *   resurrecting a progress bar for a file that was deleted.
 */
object UpdateReducer {

    fun reduce(state: UpdateUiState, event: UpdateEvent): UpdateReduction =
        when (event) {
            UpdateEvent.CheckRequested ->
                if (state.checking || state.downloading) {
                    state.reduction()
                } else {
                    state.copy(checking = true, result = null, downloadError = null)
                        .reduction(UpdateEffect.Check)
                }

            is UpdateEvent.CheckFinished -> state.copy(
                checking = false,
                result = event.result,
                // A release the user already downloaded must keep its path, otherwise the
                // sheet offers to download the same package a second time.
                downloadedPath = state.downloadedPath?.takeIf { path ->
                    val available = event.result as? UpdateCheckResult.Available
                    available != null && path.contains(available.release.version)
                },
            ).reduction()

            is UpdateEvent.PolicySelected -> state.copy(policy = event.policy)
                .reduction(UpdateEffect.SavePolicy(event.policy))

            is UpdateEvent.PolicySaved -> state.copy(policy = event.policy).reduction()

            is UpdateEvent.PolicyFailed -> state.copy(
                policy = UpdatePolicy.Default,
                downloadError = event.message,
            ).reduction()

            UpdateEvent.DownloadRequested -> {
                val release = state.release
                when {
                    state.downloading || release == null -> state.reduction()
                    release.downloadUrl == null -> state.copy(
                        downloadError = "这个版本没有为当前平台提供安装包。",
                    ).reduction()
                    else -> state.copy(
                        downloadingVersion = release.version,
                        receivedBytes = 0L,
                        totalBytes = release.downloadBytes,
                        downloadError = null,
                        installMessage = null,
                    ).reduction(UpdateEffect.Download(release))
                }
            }

            is UpdateEvent.DownloadProgressed ->
                if (!state.downloading) {
                    state.reduction()
                } else {
                    state.copy(
                        receivedBytes = event.received,
                        totalBytes = event.total ?: state.totalBytes,
                    ).reduction()
                }

            is UpdateEvent.DownloadFinished -> state.copy(
                downloadingVersion = null,
                receivedBytes = 0L,
                downloadedPath = event.path,
                downloadError = null,
            ).reduction()

            is UpdateEvent.DownloadFailed -> state.copy(
                downloadingVersion = null,
                receivedBytes = 0L,
                totalBytes = null,
                downloadError = event.message,
            ).reduction()

            UpdateEvent.CancelRequested ->
                if (!state.downloading) {
                    state.reduction()
                } else {
                    // The store cancels the transfer and deletes the partial file; state
                    // clears immediately so the bar does not keep growing for a file that
                    // is being removed.
                    state.copy(
                        downloadingVersion = null,
                        receivedBytes = 0L,
                        totalBytes = null,
                        downloadError = null,
                    ).reduction(UpdateEffect.Cancel)
                }

            UpdateEvent.OpenPackageRequested -> {
                val path = state.downloadedPath
                if (path == null) {
                    state.reduction()
                } else {
                    state.copy(installMessage = null).reduction(UpdateEffect.OpenPackage(path))
                }
            }

            is UpdateEvent.OpenPackageFinished ->
                state.copy(installMessage = event.message).reduction()

            is UpdateEvent.OpenPackageFailed ->
                state.copy(installMessage = event.message).reduction()

            UpdateEvent.CopyDownloadLinkRequested -> {
                val url = state.release?.downloadUrl
                if (url.isNullOrBlank()) {
                    // Nothing honest to copy: say which release lacks a package instead of
                    // putting an empty string on the clipboard.
                    state.copy(copyMessage = "这个版本没有为当前平台提供安装包。").reduction()
                } else {
                    state.copy(copyMessage = null).reduction(UpdateEffect.CopyDownloadLink(url))
                }
            }

            is UpdateEvent.CopyDownloadLinkSettled ->
                state.copy(copyMessage = event.message).reduction()
        }

    private fun UpdateUiState.reduction(
        vararg effects: UpdateEffect,
    ): UpdateReduction = UpdateReduction(this, effects.toList())
}
