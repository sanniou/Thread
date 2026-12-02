package ai.saniou.forum.workflow.user

import ai.saniou.coreui.atoms.ThreadAvatar
import ai.saniou.coreui.atoms.ThreadAvatarSize
import ai.saniou.coreui.atoms.ThreadButton
import ai.saniou.coreui.atoms.ThreadButtonVariant
import ai.saniou.coreui.atoms.ThreadCard
import ai.saniou.coreui.atoms.ThreadChip
import ai.saniou.coreui.atoms.ThreadChipVariant
import ai.saniou.coreui.atoms.ThreadTextField
import ai.saniou.coreui.foundation.spacing
import ai.saniou.coreui.layout.LocalThreadWindowInfo
import ai.saniou.coreui.state.PagingAppendState
import ai.saniou.coreui.theme.threadAnimateItem
import ai.saniou.coreui.widgets.SaniouButton
import ai.saniou.coreui.widgets.SaniouTextButton
import ai.saniou.coreui.widgets.ThreadLoadingState
import ai.saniou.forum.ui.components.ThreadListSkeleton
import ai.saniou.forum.ui.components.TopicCard
import ai.saniou.forum.workflow.topicdetail.ThreadReply
import ai.saniou.thread.domain.model.forum.Comment
import ai.saniou.thread.domain.model.forum.Image
import ai.saniou.thread.domain.model.forum.Topic
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Star
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.paging.LoadState
import androidx.paging.compose.LazyPagingItems
import org.jetbrains.compose.resources.stringResource
import thread.feature_forum.generated.resources.Res
import thread.feature_forum.generated.resources.action_cancel
import thread.feature_forum.generated.resources.edit_profile
import thread.feature_forum.generated.resources.edit_profile_title
import thread.feature_forum.generated.resources.empty_title
import thread.feature_forum.generated.resources.follow_user
import thread.feature_forum.generated.resources.profile_avatar_clear
import thread.feature_forum.generated.resources.profile_avatar_pending
import thread.feature_forum.generated.resources.profile_change_avatar
import thread.feature_forum.generated.resources.profile_intro
import thread.feature_forum.generated.resources.profile_nick_name
import thread.feature_forum.generated.resources.profile_save
import thread.feature_forum.generated.resources.profile_sex
import thread.feature_forum.generated.resources.profile_sex_female
import thread.feature_forum.generated.resources.profile_sex_male
import thread.feature_forum.generated.resources.profile_sex_unknown
import thread.feature_forum.generated.resources.profile_upload_avatar
import thread.feature_forum.generated.resources.retry
import thread.feature_forum.generated.resources.s_2d0ce11e3d
import thread.feature_forum.generated.resources.s_76f1ed24cb
import thread.feature_forum.generated.resources.s_ad941b51d3
import thread.feature_forum.generated.resources.s_bdf32f0d53
import thread.feature_forum.generated.resources.unfollow_user
import thread.feature_forum.generated.resources.user_fans_count
import thread.feature_forum.generated.resources.user_follow_count
import thread.feature_forum.generated.resources.user_profile_loading

/** Test seam: the follow/unfollow action in the member header. */
internal const val USER_FOLLOW_ACTION_TAG = "user-follow-action"

/** Follow / edit-profile header above the member tabs. */
@Composable
internal fun UserRelationHeader(
    state: UserDetailUiState,
    onToggleFollow: () -> Unit,
    onEditProfile: () -> Unit,
    modifier: Modifier = Modifier,
) {
    ThreadCard(
        modifier = modifier,
        contentPadding = PaddingValues(
            horizontal = MaterialTheme.spacing.lg,
            vertical = MaterialTheme.spacing.md,
        ),
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.sm),
        ) {
            if (state.isProfileLoading && state.profile == null) {
                Text(
                    text = stringResource(Res.string.user_profile_loading),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                val profile = state.profile
                if (profile != null) {
                    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        profile.fansCount?.let {
                            Text(
                                text = stringResource(Res.string.user_fans_count, it.toString()),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        profile.followCount?.let {
                            Text(
                                text = stringResource(Res.string.user_follow_count, it.toString()),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (state.supportsProfileEdit && state.isSelf) {
                        SaniouButton(
                            onClick = onEditProfile,
                            text = stringResource(Res.string.edit_profile),
                        )
                    }
                    if (state.supportsUserFollow && !state.isSelf) {
                        SaniouButton(
                            onClick = onToggleFollow,
                            enabled = !state.isFollowBusy,
                            modifier = Modifier.testTag(USER_FOLLOW_ACTION_TAG),
                            text = if (state.profile?.isFollowing == true) {
                                stringResource(Res.string.unfollow_user)
                            } else {
                                stringResource(Res.string.follow_user)
                            },
                        )
                    }
                }
            }
        }
    }
}

/** Self-profile edit dialog (nickname, intro, sex chips, portrait upload). */
@Composable
internal fun EditProfileDialog(
    state: UserDetailUiState,
    onNickNameChange: (String) -> Unit,
    onIntroChange: (String) -> Unit,
    onSexChange: (Int) -> Unit,
    onPickPortrait: () -> Unit,
    onUploadPortrait: () -> Unit,
    onClearPortrait: () -> Unit,
    onDismiss: () -> Unit,
    onSubmit: () -> Unit,
) {
    val busy = state.isSavingProfile || state.isUploadingPortrait
    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text(text = stringResource(Res.string.edit_profile_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    val avatarUrl = state.profile?.avatar
                    ThreadAvatar(
                        contentDescription = state.profile?.name
                            ?: stringResource(Res.string.profile_change_avatar),
                        url = avatarUrl,
                        name = state.profile?.name,
                        size = ThreadAvatarSize.Lg,
                    )
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        SaniouTextButton(
                            onClick = onPickPortrait,
                            enabled = !busy,
                            text = stringResource(Res.string.profile_change_avatar),
                        )
                        val pending = state.pendingPortraitFileName
                        if (!pending.isNullOrBlank()) {
                            Text(
                                text = stringResource(Res.string.profile_avatar_pending, pending),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                SaniouButton(
                                    onClick = onUploadPortrait,
                                    enabled = !busy,
                                    loading = state.isUploadingPortrait,
                                    text = stringResource(Res.string.profile_upload_avatar),
                                )
                                SaniouTextButton(
                                    onClick = onClearPortrait,
                                    enabled = !busy,
                                    text = stringResource(Res.string.profile_avatar_clear),
                                )
                            }
                        }
                    }
                }
                ThreadTextField(
                    value = state.editNickName,
                    onValueChange = onNickNameChange,
                    label = stringResource(Res.string.profile_nick_name),
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !busy,
                )
                ThreadTextField(
                    value = state.editIntro,
                    onValueChange = onIntroChange,
                    singleLine = false,
                    label = stringResource(Res.string.profile_intro),
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !busy,
                )
                Text(
                    text = stringResource(Res.string.profile_sex),
                    style = MaterialTheme.typography.labelLarge,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(
                        0 to Res.string.profile_sex_unknown,
                        1 to Res.string.profile_sex_male,
                        2 to Res.string.profile_sex_female,
                    ).forEach { (value, labelRes) ->
                        ThreadChip(
                            label = stringResource(labelRes),
                            onClick = { onSexChange(value) },
                            variant = ThreadChipVariant.Filter,
                            selected = state.editSex == value,
                            enabled = !busy,
                        )
                    }
                }
            }
        },
        confirmButton = {
            ThreadButton(
                onClick = onSubmit,
                enabled = !busy && state.editNickName.isNotBlank(),
                loading = state.isSavingProfile,
                text = stringResource(Res.string.profile_save),
            )
        },
        dismissButton = {
            ThreadButton(
                onClick = onDismiss,
                enabled = !busy,
                variant = ThreadButtonVariant.Ghost,
                text = stringResource(Res.string.action_cancel),
            )
        },
    )
}

/** Tab-empty placeholder (star badge + copy). */
@Composable
internal fun UserDetailEmptyContent(
    modifier: Modifier = Modifier,
    message: String,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 48.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Surface(
            shape = MaterialTheme.shapes.extraLarge,
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)),
            tonalElevation = 0.dp,
            shadowElevation = 0.dp,
        ) {
            Box(Modifier.size(64.dp), contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Outlined.Star,
                    contentDescription = null,
                    modifier = Modifier.size(28.dp),
                    tint = MaterialTheme.colorScheme.primary,
                )
            }
        }
        Text(
            text = message,
            style = MaterialTheme.typography.bodyLarge,
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

/** "Topics" pager page for a member profile. */
@Composable
internal fun UserTopicsTab(
    topics: LazyPagingItems<Topic>,
    onTopicClick: (Topic) -> Unit,
    onImageClick: (Image) -> Unit,
) {
    LazyColumn(
        contentPadding = PaddingValues(
            horizontal = LocalThreadWindowInfo.current.pageHorizontalPadding,
            vertical = 12.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        items(topics.itemCount) { index ->
            val topic = topics[index]
            if (topic != null) {
                TopicCard(
                    topic = topic,
                    onClick = { onTopicClick(topic) },
                    onImageClick = onImageClick,
                    modifier = threadAnimateItem(),
                )
            }
        }

        when (topics.loadState.refresh) {
            is LoadState.Loading -> item { ThreadListSkeleton() }
            is LoadState.Error -> item {
                Box(
                    modifier = Modifier.fillMaxWidth().padding(32.dp),
                    contentAlignment = Alignment.Center
                ) {
                    SaniouButton(onClick = { topics.retry() }, text = stringResource(Res.string.retry))
                }
            }

            else -> {}
        }

        item { PagingAppendState(topics) }

        if (topics.loadState.refresh !is LoadState.Loading && topics.itemCount == 0) {
            item {
                UserDetailEmptyContent(message = stringResource(Res.string.s_76f1ed24cb))
            }
        }
    }
}

/** "Replies" pager page for a member profile. */
@Composable
internal fun UserCommentsTab(
    replies: LazyPagingItems<Comment>,
    onOpenTopic: (String) -> Unit,
    onImageClick: (Image) -> Unit,
    onUserClick: (String) -> Unit,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            horizontal = LocalThreadWindowInfo.current.pageHorizontalPadding,
            vertical = 12.dp,
        ),
    ) {
        items(replies.itemCount) { index ->
            val reply = replies[index]
            if (reply != null) {
                Column {
                    val replyTitle = reply.title
                    if (!replyTitle.isNullOrBlank() && replyTitle != stringResource(Res.string.empty_title)) {
                        Text(
                            text = stringResource(Res.string.s_2d0ce11e3d, replyTitle),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                        )
                    } else {
                        Text(
                            text = stringResource(Res.string.s_bdf32f0d53, reply.topicId),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                        )
                    }

                    ThreadReply(
                        reply = reply,
                        poUserHash = "",
                        onReplyClicked = { onOpenTopic(reply.topicId) },
                        refClick = { onOpenTopic(reply.topicId) }, // 简化处理，暂时跳转到主串
                        onImageClick = onImageClick,
                        onCopy = {},
                        onBookmark = {},
                        onUserClick = onUserClick,
                        onBookmarkImage = { _ -> }
                    )
                }
                HorizontalDivider(
                    thickness = 0.5.dp,
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                    modifier = Modifier.padding(horizontal = 16.dp)
                )
            }
        }

        when (replies.loadState.refresh) {
            is LoadState.Loading -> item {
                ThreadLoadingState(modifier = Modifier.fillMaxWidth())
            }
            is LoadState.Error -> item {
                Box(
                    modifier = Modifier.fillMaxWidth().padding(32.dp),
                    contentAlignment = Alignment.Center
                ) {
                    SaniouButton(onClick = { replies.retry() }, text = stringResource(Res.string.retry))
                }
            }

            else -> {}
        }

        item { PagingAppendState(replies) }

        if (replies.loadState.refresh !is LoadState.Loading && replies.itemCount == 0) {
            item {
                UserDetailEmptyContent(message = stringResource(Res.string.s_ad941b51d3))
            }
        }
    }
}
