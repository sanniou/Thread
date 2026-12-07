package ai.saniou.thread.v2.update

import ai.saniou.thread.domain.model.update.UpdateCheckResult
import ai.saniou.thread.domain.model.update.UpdatePolicy
import ai.saniou.thread.domain.model.update.UpdateRelease
import androidx.compose.runtime.Immutable

/** What the update sheet can be asked to do. */
sealed interface UpdateEventV2 {
    data object CheckRequested : UpdateEventV2

    data class CheckFinished(val result: UpdateCheckResult) : UpdateEventV2

    data class PolicySelected(val policy: UpdatePolicy) : UpdateEventV2

    data class PolicySaved(val policy: UpdatePolicy) : UpdateEventV2

    data class PolicyFailed(val message: String) : UpdateEventV2

    data object DownloadRequested : UpdateEventV2

    data class DownloadProgressed(val received: Long, val total: Long?) : UpdateEventV2

    data class DownloadFinished(val path: String) : UpdateEventV2

    data class DownloadFailed(val message: String) : UpdateEventV2

    data object CancelRequested : UpdateEventV2

    data object OpenPackageRequested : UpdateEventV2

    data class OpenPackageFinished(val message: String) : UpdateEventV2

    data class OpenPackageFailed(val message: String) : UpdateEventV2

    data object CopyDownloadLinkRequested : UpdateEventV2

    /** The clipboard's own verdict; never fabricated by the reducer. */
    data class CopyDownloadLinkSettled(val message: String) : UpdateEventV2
}

/** Effects the store executes. */
sealed interface UpdateEffectV2 {
    data object Check : UpdateEffectV2

    data class SavePolicy(val policy: UpdatePolicy) : UpdateEffectV2

    data class Download(val release: UpdateRelease) : UpdateEffectV2

    data object Cancel : UpdateEffectV2

    data class OpenPackage(val path: String) : UpdateEffectV2

    data class CopyDownloadLink(val url: String) : UpdateEffectV2
}

@Immutable
data class UpdateReductionV2(
    val state: UpdateUiStateV2,
    val effects: List<UpdateEffectV2> = emptyList(),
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
object UpdateReducerV2 {

    fun reduce(state: UpdateUiStateV2, event: UpdateEventV2): UpdateReductionV2 =
        when (event) {
            UpdateEventV2.CheckRequested ->
                if (state.checking || state.downloading) {
                    state.reduction()
                } else {
                    state.copy(checking = true, result = null, downloadError = null)
                        .reduction(UpdateEffectV2.Check)
                }

            is UpdateEventV2.CheckFinished -> state.copy(
                checking = false,
                result = event.result,
                // A release the user already downloaded must keep its path, otherwise the
                // sheet offers to download the same package a second time.
                downloadedPath = state.downloadedPath?.takeIf { path ->
                    val available = event.result as? UpdateCheckResult.Available
                    available != null && path.contains(available.release.version)
                },
            ).reduction()

            is UpdateEventV2.PolicySelected -> state.copy(policy = event.policy)
                .reduction(UpdateEffectV2.SavePolicy(event.policy))

            is UpdateEventV2.PolicySaved -> state.copy(policy = event.policy).reduction()

            is UpdateEventV2.PolicyFailed -> state.copy(
                policy = UpdatePolicy.Default,
                downloadError = event.message,
            ).reduction()

            UpdateEventV2.DownloadRequested -> {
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
                    ).reduction(UpdateEffectV2.Download(release))
                }
            }

            is UpdateEventV2.DownloadProgressed ->
                if (!state.downloading) {
                    state.reduction()
                } else {
                    state.copy(
                        receivedBytes = event.received,
                        totalBytes = event.total ?: state.totalBytes,
                    ).reduction()
                }

            is UpdateEventV2.DownloadFinished -> state.copy(
                downloadingVersion = null,
                receivedBytes = 0L,
                downloadedPath = event.path,
                downloadError = null,
            ).reduction()

            is UpdateEventV2.DownloadFailed -> state.copy(
                downloadingVersion = null,
                receivedBytes = 0L,
                totalBytes = null,
                downloadError = event.message,
            ).reduction()

            UpdateEventV2.CancelRequested ->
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
                    ).reduction(UpdateEffectV2.Cancel)
                }

            UpdateEventV2.OpenPackageRequested -> {
                val path = state.downloadedPath
                if (path == null) {
                    state.reduction()
                } else {
                    state.copy(installMessage = null).reduction(UpdateEffectV2.OpenPackage(path))
                }
            }

            is UpdateEventV2.OpenPackageFinished ->
                state.copy(installMessage = event.message).reduction()

            is UpdateEventV2.OpenPackageFailed ->
                state.copy(installMessage = event.message).reduction()

            UpdateEventV2.CopyDownloadLinkRequested -> {
                val url = state.release?.downloadUrl
                if (url.isNullOrBlank()) {
                    // Nothing honest to copy: say which release lacks a package instead of
                    // putting an empty string on the clipboard.
                    state.copy(copyMessage = "这个版本没有为当前平台提供安装包。").reduction()
                } else {
                    state.copy(copyMessage = null).reduction(UpdateEffectV2.CopyDownloadLink(url))
                }
            }

            is UpdateEventV2.CopyDownloadLinkSettled ->
                state.copy(copyMessage = event.message).reduction()
        }

    private fun UpdateUiStateV2.reduction(
        vararg effects: UpdateEffectV2,
    ): UpdateReductionV2 = UpdateReductionV2(this, effects.toList())
}
