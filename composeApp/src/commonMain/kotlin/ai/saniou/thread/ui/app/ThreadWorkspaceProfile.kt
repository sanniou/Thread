package ai.saniou.thread.ui.app

import ai.saniou.thread.ui.pages.profile.ThreadProfileDependencies
import ai.saniou.thread.ui.pages.profile.ThreadProfileLoader
import ai.saniou.thread.ui.pages.profile.ThreadProfilePage
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import kotlinx.coroutines.launch

/**
 * Loads the signed-in profile in a coroutine and paints the page once the read settles.
 *
 * The surface owns the three pieces of profile state: the dependency snapshot, the retry
 * counter, and the follow toggle. Nothing is painted from a placeholder — while the read
 * runs the page says so, and a failed read offers the server's message plus 重试. 关注 is
 * wired only when the loader proved a relation target and the follow state; otherwise the
 * page keeps the action hidden.
 */
@Composable
internal fun ProfileSurface(
    loader: ThreadProfileLoader,
    sourceId: String?,
    onClose: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var attempt by remember(sourceId) { mutableStateOf(0) }
    var followOverride by remember(sourceId) { mutableStateOf<Boolean?>(null) }
    var followBusy by remember(sourceId) { mutableStateOf(false) }
    var followError by remember(sourceId) { mutableStateOf<String?>(null) }
    val dependencies by androidx.compose.runtime.produceState<ThreadProfileDependencies?>(
        null,
        loader,
        sourceId,
        attempt,
    ) {
        value = loader.load(sourceId)
    }
    val loaded = dependencies
    if (loaded == null) {
        ThreadProfilePage(
            dependencies = ThreadProfileDependencies(isLoading = true, onClose = onClose),
        )
        return
    }

    val target = loaded.followTarget
    val profile = loaded.profile
    val isFollowing = followOverride ?: profile?.isFollowed
    val onFollow: (() -> Unit)? = if (target == null) {
        null
    } else {
        {
            if (!followBusy) {
                followBusy = true
                scope.launch {
                    val next = !(followOverride ?: target.isFollowing)
                    loader.setFollow(target, next)
                        .onSuccess {
                            followOverride = next
                            followError = null
                        }
                        .onFailure { failure ->
                            followError = failure.message?.takeIf { it.isNotBlank() }
                                ?: "关注操作失败"
                        }
                    followBusy = false
                }
            }
        }
    }
    ThreadProfilePage(
        dependencies = loaded.copy(
            profile = profile?.copy(isFollowed = isFollowing),
            isLoading = false,
            followBusy = followBusy,
            followError = followError,
            onFollow = onFollow,
            onRetry = { attempt += 1 },
            onClose = onClose,
        ),
    )
}
