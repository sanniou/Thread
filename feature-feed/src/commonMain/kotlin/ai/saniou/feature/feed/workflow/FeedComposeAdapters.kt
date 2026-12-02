package ai.saniou.feature.feed.workflow

import org.jetbrains.compose.resources.getString
import thread.feature_feed.generated.resources.Res
import thread.feature_feed.generated.resources.s_4d8b4193a3
import thread.feature_feed.generated.resources.s_52e6d8f7c0
import thread.feature_feed.generated.resources.s_6414520846
import thread.feature_feed.generated.resources.s_9fbd2eca51
import thread.feature_feed.generated.resources.s_b93442c95f
import thread.feature_feed.generated.resources.s_f15797df4e

/**
 * Production copy for [FeedMessages].
 *
 * Kept outside the holders so they stay free of Compose resources and can be tested with a
 * plain fake.
 */
internal fun feedMessages(): FeedMessages = FeedMessages(
    refreshSucceeded = { successCount -> getString(Res.string.s_52e6d8f7c0, successCount) },
    refreshPartial = { successCount, failureCount ->
        getString(Res.string.s_b93442c95f, successCount, failureCount)
    },
    refreshFailed = { failureCount -> getString(Res.string.s_6414520846, failureCount) },
    olderPostsLoaded = { getString(Res.string.s_4d8b4193a3) },
    olderPostsFailed = { getString(Res.string.s_9fbd2eca51) },
    postUpdated = { getString(Res.string.s_f15797df4e) },
)
