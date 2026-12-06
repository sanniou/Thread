package ai.saniou.thread.v2.inbox

/**
 * The server half of mark-read: the local SQLDelight write already succeeded, so a
 * failing connector call must not roll the row back — it becomes a retryable
 * banner naming the source whose server was not updated.
 *
 * Split out of [InboxReducerV2] purely to keep both files under the size budget;
 * the events are dispatched from the same `reduce` table.
 */
internal fun InboxStateV2.onServerReadFailed(
    failures: List<InboxServerReadFailureV2>,
): InboxReductionV2 {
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

internal fun InboxStateV2.onRetryServerRead(
    failure: InboxServerReadFailureV2,
): InboxReductionV2 {
    if (retryingServerReadSourceIds.contains(failure.sourceId)) return reduction()
    return copy(
        retryingServerReadSourceIds = retryingServerReadSourceIds + failure.sourceId,
    ).reduction(InboxEffectV2.RetryServerRead(failure))
}

internal fun InboxStateV2.onServerReadRetrySettled(
    failure: InboxServerReadFailureV2,
): InboxReductionV2 = copy(
    serverReadFailures = serverReadFailures.filterNot { it.sameCallAs(failure) },
    retryingServerReadSourceIds = retryingServerReadSourceIds - failure.sourceId,
).reduction()

internal fun InboxStateV2.onServerReadRetryFailed(
    failure: InboxServerReadFailureV2,
): InboxReductionV2 = copy(
    serverReadFailures = serverReadFailures.mergedWith(listOf(failure)),
    retryingServerReadSourceIds = retryingServerReadSourceIds - failure.sourceId,
).reduction()

internal fun InboxStateV2.dismissServerReadFailure(sourceId: String): InboxReductionV2 =
    copy(serverReadFailures = serverReadFailures.filterNot { it.sourceId == sourceId })
        .reduction()

internal fun InboxStateV2.onDismissNotice(): InboxReductionV2 {
    val notice = visibleNotice ?: return reduction()
    return copy(
        noticeDismissing = true,
        noticeError = null,
    ).reduction(InboxEffectV2.PersistNoticeRead(notice.id))
}

private fun InboxServerReadFailureV2.sameCallAs(other: InboxServerReadFailureV2): Boolean =
    sourceId == other.sourceId && notificationId == other.notificationId

private fun List<InboxServerReadFailureV2>.mergedWith(
    incoming: List<InboxServerReadFailureV2>,
): List<InboxServerReadFailureV2> {
    val merged = LinkedHashMap<Pair<String, String?>, InboxServerReadFailureV2>()
    forEach { failure -> merged[failure.sourceId to failure.notificationId] = failure }
    incoming.forEach { failure -> merged[failure.sourceId to failure.notificationId] = failure }
    return merged.values.toList()
}
