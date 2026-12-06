package ai.saniou.thread.v2.wiring

import ai.saniou.thread.domain.model.user.PendingPost
import ai.saniou.thread.domain.model.user.UserHistorySlice
import ai.saniou.thread.domain.paging.PageAnchor
import ai.saniou.thread.domain.repository.SettingsRepository
import ai.saniou.thread.domain.repository.getValue
import ai.saniou.thread.domain.repository.saveValue
import ai.saniou.thread.domain.source.UserProfileConnector
import ai.saniou.thread.v2.format.relativeTimeLabelV2
import ai.saniou.thread.v2.profile.PendingPostV2
import ai.saniou.thread.v2.profile.ProfileActionPageV2
import ai.saniou.thread.v2.profile.ProfileStatsPrefsV2
import ai.saniou.thread.v2.profile.ProfileUnsupportedExceptionV2
import ai.saniou.thread.v2.wiring.toProfileActionV2
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.Serializable

/**
 * Reads that back the profile's plugin slices, moderation queue and local stat preference.
 *
 * Kept out of `DomainProfileDependenciesV2` because each one is a self-contained contract with
 * its own failure vocabulary; the adapter only decides *whether* a source may use them.
 */

/**
 * One page of a plugin slice.
 *
 * The connector's [UserProfileConnector.historyRequest] is the only place that knows the
 * endpoint's page size, fingerprint and cursor shape; `null` means this source cannot serve the
 * slice at all, which is a loud failure rather than an empty page.
 */
internal suspend fun profileHistorySlice(
    profile: UserProfileConnector,
    userId: String,
    slice: UserHistorySlice,
    anchor: PageAnchor,
    nowMs: () -> Long,
): Result<ProfileActionPageV2> = try {
    val first = profile.historyRequest(slice, userId)
        ?: return Result.failure(
            ProfileUnsupportedExceptionV2("该来源未接入${slice.label}动态"),
        )
    val request = when (anchor) {
        PageAnchor.Start -> first
        is PageAnchor.After -> first.copy(anchor = anchor)
        is PageAnchor.Before -> return Result.failure(
            IllegalArgumentException("${slice.label}动态只支持向后翻页"),
        )

        is PageAnchor.Index -> return Result.failure(
            IllegalArgumentException("${slice.label}动态不支持跳页"),
        )
    }
    profile.getHistory(slice, userId, request).map { page ->
        ProfileActionPageV2(
            items = page.items.mapIndexed { index, action ->
                action.toProfileActionV2(nowMs(), index)
            },
            // The connector decides whether a next token exists; a full page alone never
            // produces one.
            nextToken = page.next,
        )
    }
} catch (cancelled: CancellationException) {
    throw cancelled
} catch (error: Throwable) {
    Result.failure(error)
}

/** Maps the queue rows, using the connector's timestamp rather than inventing one. */
internal suspend fun profilePendingPosts(
    profile: UserProfileConnector,
    userId: String,
    now: Long,
): Result<List<PendingPostV2>> = profile.getPendingPosts(userId).map { posts ->
    posts.map { post -> post.toPendingPostV2(now) }
}

private fun PendingPost.toPendingPostV2(now: Long): PendingPostV2 = PendingPostV2.from(
    post = this,
    timeLabel = createdAt?.let { instant ->
        relativeTimeLabelV2(now, instant.toEpochMilliseconds())
    },
)

internal suspend fun profileWithdrawPendingPost(
    profile: UserProfileConnector,
    reviewableId: String,
): Result<Unit> = profile.withdrawPendingPost(reviewableId)

/** `null` settings means the host has no local store; the default set is still the answer. */
internal suspend fun loadStoredStatsPrefs(
    settings: SettingsRepository?,
): Result<ProfileStatsPrefsV2> = settings?.let { store ->
    try {
        val stored = store.getValue<StoredProfileStatsPrefsV2>(STATS_PREFS_KEY)
        Result.success(
            ProfileStatsPrefsV2.fromStored(hero = stored?.hero, summary = stored?.summary),
        )
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (error: Throwable) {
        Result.failure(error)
    }
} ?: Result.success(ProfileStatsPrefsV2.Default)

internal suspend fun saveStoredStatsPrefs(
    settings: SettingsRepository?,
    prefs: ProfileStatsPrefsV2,
): Result<Unit> {
    val store = settings
        ?: return Result.failure(ProfileUnsupportedExceptionV2("本机未接入设置存储"))
    return try {
        store.saveValue<StoredProfileStatsPrefsV2>(
            STATS_PREFS_KEY,
            StoredProfileStatsPrefsV2(
                hero = prefs.hero.map { it.name },
                summary = prefs.summary.map { it.name },
            ),
        )
        Result.success(Unit)
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (error: Throwable) {
        Result.failure(error)
    }
}

@Serializable
internal data class StoredProfileStatsPrefsV2(
    val hero: List<String>? = null,
    val summary: List<String>? = null,
)

internal const val STATS_PREFS_KEY = "v2.profile.stats-prefs"
