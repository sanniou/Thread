package ai.saniou.thread.ui.app

import ai.saniou.coreui.design.primitives.ThreadAvatar
import ai.saniou.coreui.design.primitives.ThreadPaneHeader
import ai.saniou.coreui.design.primitives.ThreadRow
import ai.saniou.coreui.design.primitives.ThreadToast
import ai.saniou.coreui.design.primitives.ThreadToastMessage
import ai.saniou.coreui.design.primitives.ThreadToastTone
import ai.saniou.coreui.design.tokens.ThreadTheme
import ai.saniou.thread.domain.model.forum.Account
import ai.saniou.thread.ui.pages.profile.ThreadProfileDependencies
import ai.saniou.thread.ui.pages.profile.ThreadProfileLoader
import ai.saniou.thread.ui.pages.profile.ThreadProfilePage
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

/**
 * The choose-account state shown when no account id was supplied.
 *
 * It lists the real signed-in accounts the loader can read; it never picks one silently and
 * never paints a profile. An empty list is the honest signed-out state.
 */
@Composable
private fun AccountChooser(
    loader: ThreadProfileLoader,
    onChoose: (String) -> Unit,
    onClose: () -> Unit,
) {
    val spacing = ThreadTheme.spacing
    val accounts by androidx.compose.runtime.produceState<List<Account>?>(null, loader) {
        value = loader.accounts()
    }
    val loaded = accounts
    if (loaded == null) {
        ThreadProfilePage(
            dependencies = ThreadProfileDependencies(isLoading = true, onClose = onClose),
        )
        return
    }
    if (loaded.isEmpty()) {
        ThreadProfilePage(
            dependencies = ThreadProfileDependencies(
                sourceName = "",
                onClose = onClose,
            ),
        )
        return
    }
    Column(Modifier.fillMaxSize()) {
        ThreadPaneHeader(title = "选择账号", subtitle = "查看哪个账号的个人资料")
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(horizontal = spacing.s16),
            verticalArrangement = Arrangement.spacedBy(spacing.s2),
        ) {
            items(loaded, key = { it.id }) { account ->
                val name = account.alias?.takeIf { it.isNotBlank() } ?: "账号 ${account.id.take(6)}"
                ThreadRow(
                    title = name,
                    meta = account.sourceId,
                    variant = ai.saniou.coreui.design.primitives.ThreadRowVariant.Setting,
                    leading = { ThreadAvatar(name = name, size = 36.dp, url = account.avatar) },
                    onClick = { onChoose(account.sourceId) },
                )
            }
        }
    }
}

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
    onChooseAccount: (String) -> Unit = {},
) {
    if (sourceId == null) {
        AccountChooser(loader = loader, onChoose = onChooseAccount, onClose = onClose)
        return
    }
    val scope = rememberCoroutineScope()
    var attempt by remember(sourceId) { mutableStateOf(0) }
    var followOverride by remember(sourceId) { mutableStateOf<Boolean?>(null) }
    var followBusy by remember(sourceId) { mutableStateOf(false) }
    var followError by remember(sourceId) { mutableStateOf<String?>(null) }
    var saveMessage by remember(sourceId) { mutableStateOf<String?>(null) }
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
    Box(Modifier.fillMaxSize()) {
        ThreadProfilePage(
            dependencies = loaded.copy(
                profile = profile?.copy(isFollowed = isFollowing),
                isLoading = false,
                followBusy = followBusy,
                followError = followError,
                onFollow = onFollow,
                onRetry = { attempt += 1 },
                onClose = onClose,
                // A save re-reads the profile instead of patching local strings, so the
                // header always shows what the server now returns.
                onProfileSaved = { message ->
                    saveMessage = message
                    attempt += 1
                },
            ),
        )
        ThreadToast(
            message = saveMessage?.let { text ->
                ThreadToastMessage(text = text, tone = ThreadToastTone.Success, id = attempt.toLong())
            },
            onDismiss = { saveMessage = null },
            modifier = Modifier.fillMaxSize(),
        )
    }
}
