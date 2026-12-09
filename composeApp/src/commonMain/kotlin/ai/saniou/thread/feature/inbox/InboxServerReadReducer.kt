package ai.saniou.thread.feature.inbox

/**
 * The server half of mark-read: the local SQLDelight write already succeeded, so a
 * failing connector call must not roll the row back — it becomes a retryable
 * banner naming the source whose server was not updated.
 *
 * Split out of [InboxReducer] purely to keep both files under the size budget;
 * the events are dispatched from the same `reduce` table.
 */
internal fun InboxState.onServerReadFailed(
    failures: List<InboxServerReadFailure>,
): InboxReduction {
    if (failures.isEmpty()) return reduction()
    return copy(
        serverReadFailures = serverReadFailures.mergedWith(failures),
        retryingServerReadSourceIds = retryingServerReadSourceIds -
            failures.mapTo(mutableSetOf()) { it.sourceId },
        // The local writes above succeeded; only the server half is outstanding.
        markReadBackup = null,
        readBackup = null,
    ).reduction()
}

internal fun InboxState.onRetryServerRead(
    failure: InboxServerReadFailure,
): InboxReduction {
    if (retryingServerReadSourceIds.contains(failure.sourceId)) return reduction()
    return copy(
        retryingServerReadSourceIds = retryingServerReadSourceIds + failure.sourceId,
    ).reduction(InboxEffect.RetryServerRead(failure))
}

internal fun InboxState.onServerReadRetrySettled(
    failure: InboxServerReadFailure,
): InboxReduction = copy(
    serverReadFailures = serverReadFailures.filterNot { it.sameCallAs(failure) },
    retryingServerReadSourceIds = retryingServerReadSourceIds - failure.sourceId,
).reduction()

internal fun InboxState.onServerReadRetryFailed(
    failure: InboxServerReadFailure,
): InboxReduction = copy(
    serverReadFailures = serverReadFailures.mergedWith(listOf(failure)),
    retryingServerReadSourceIds = retryingServerReadSourceIds - failure.sourceId,
).reduction()

internal fun InboxState.dismissServerReadFailure(sourceId: String): InboxReduction =
    copy(serverReadFailures = serverReadFailures.filterNot { it.sourceId == sourceId })
        .reduction()

internal fun InboxState.onDismissNotice(): InboxReduction {
    val notice = visibleNotice ?: return reduction()
    return copy(
        noticeDismissing = true,
        noticeError = null,
    ).reduction(InboxEffect.PersistNoticeRead(notice.id))
}

private fun InboxServerReadFailure.sameCallAs(other: InboxServerReadFailure): Boolean =
    sourceId == other.sourceId && notificationId == other.notificationId

private fun List<InboxServerReadFailure>.mergedWith(
    incoming: List<InboxServerReadFailure>,
): List<InboxServerReadFailure> {
    val merged = LinkedHashMap<Pair<String, String?>, InboxServerReadFailure>()
    forEach { failure -> merged[failure.sourceId to failure.notificationId] = failure }
    incoming.forEach { failure -> merged[failure.sourceId to failure.notificationId] = failure }
    return merged.values.toList()
}
