package ai.saniou.forum.workflow.user

import ai.saniou.coreui.layout.LocalThreadWindowInfo
import ai.saniou.coreui.theme.Dimens
import ai.saniou.coreui.widgets.ThreadDetailScaffold
import ai.saniou.forum.workflow.image.ImagePreviewPage
import ai.saniou.forum.workflow.image.ImagePreviewViewModelParams
import ai.saniou.forum.workflow.post.LocalAttachmentPicker
import ai.saniou.forum.workflow.topicdetail.TopicDetailPage
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SecondaryTabRow
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.paging.compose.collectAsLazyPagingItems
import cafe.adriel.voyager.core.model.rememberScreenModel
import cafe.adriel.voyager.core.screen.Screen
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.currentOrThrow
import org.kodein.di.compose.localDI
import org.kodein.di.direct
import org.kodein.di.factory
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import thread.feature_forum.generated.resources.Res
import thread.feature_forum.generated.resources.eyebrow_member_activity
import thread.feature_forum.generated.resources.post_page_reply
import thread.feature_forum.generated.resources.s_1f63c99409
import thread.feature_forum.generated.resources.s_dca79914e5

data class UserDetailPage(
    val sourceId: String,
    val userHash: String,
) : Screen {

    @Composable
    override fun Content() {
        val navigator = LocalNavigator.currentOrThrow
        val di = localDI()
        val viewModel: UserDetailViewModel = rememberScreenModel(tag = "$sourceId:$userHash") {
            di.direct.factory<Pair<String, String>, UserDetailViewModel>()(
                sourceId to userHash,
            )
        }

        val state by viewModel.state.collectAsState()
        val pagerState = rememberPagerState(pageCount = { UserDetailContract.Tab.entries.size })
        val coroutineScope = rememberCoroutineScope()
        val snackbarHostState = remember { SnackbarHostState() }
        val attachmentPicker = LocalAttachmentPicker.current

        LaunchedEffect(Unit) {
            viewModel.effect.collectLatest { effect ->
                when (effect) {
                    UserDetailContract.Effect.NavigateBack -> navigator.pop()
                    UserDetailContract.Effect.RequestPortraitPicker -> {
                        val picker = attachmentPicker
                        if (picker == null) {
                            snackbarHostState.showSnackbar("当前平台暂不支持选择图片")
                            return@collectLatest
                        }
                        runCatching { picker.pickImage() }
                            .onSuccess { attachment ->
                                if (attachment != null) {
                                    viewModel.onEvent(
                                        UserDetailContract.Event.PortraitPicked(
                                            fileName = attachment.fileName,
                                            bytes = attachment.bytes,
                                            contentType = attachment.contentType,
                                        )
                                    )
                                }
                            }
                            .onFailure { error ->
                                snackbarHostState.showSnackbar(
                                    error.message ?: "选择头像失败",
                                )
                            }
                    }
                }
            }
        }

        LaunchedEffect(state.actionMessage) {
            val message = state.actionMessage?.text() ?: return@LaunchedEffect
            snackbarHostState.showSnackbar(message)
            viewModel.onEvent(UserDetailContract.Event.ConsumeActionMessage)
        }

        LaunchedEffect(state.currentTab) {
            pagerState.animateScrollToPage(state.currentTab.ordinal)
        }

        LaunchedEffect(pagerState.currentPage) {
            viewModel.onEvent(UserDetailContract.Event.SwitchTab(UserDetailContract.Tab.entries[pagerState.currentPage]))
        }

        val displayTitle = state.profile?.name?.takeIf { it.isNotBlank() } ?: userHash
        val subtitle = state.profile?.intro?.takeIf { it.isNotBlank() }
            ?: stringResource(Res.string.s_dca79914e5)

        if (state.isEditDialogOpen) {
            EditProfileDialog(
                state = state,
                onNickNameChange = { viewModel.onEvent(UserDetailContract.Event.EditNickNameChanged(it)) },
                onIntroChange = { viewModel.onEvent(UserDetailContract.Event.EditIntroChanged(it)) },
                onSexChange = { viewModel.onEvent(UserDetailContract.Event.EditSexChanged(it)) },
                onPickPortrait = { viewModel.onEvent(UserDetailContract.Event.PickPortrait) },
                onUploadPortrait = { viewModel.onEvent(UserDetailContract.Event.UploadPortrait) },
                onClearPortrait = { viewModel.onEvent(UserDetailContract.Event.ClearPendingPortrait) },
                onDismiss = { viewModel.onEvent(UserDetailContract.Event.DismissEditProfile) },
                onSubmit = { viewModel.onEvent(UserDetailContract.Event.SubmitEditProfile) },
            )
        }

        ThreadDetailScaffold(
            title = displayTitle,
            eyebrow = stringResource(Res.string.eyebrow_member_activity),
            subtitle = subtitle,
            onBack = { viewModel.onEvent(UserDetailContract.Event.Back) },
            snackbarHost = { SnackbarHost(snackbarHostState) },
        ) { paddingValues ->
            Column(Modifier.padding(paddingValues).fillMaxSize()) {
                if (state.supportsUserFollow || state.supportsProfileEdit) {
                    UserRelationHeader(
                        state = state,
                        onToggleFollow = { viewModel.onEvent(UserDetailContract.Event.ToggleFollow) },
                        onEditProfile = { viewModel.onEvent(UserDetailContract.Event.OpenEditProfile) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .widthIn(max = Dimens.contentMaxWidth)
                            .align(Alignment.CenterHorizontally)
                            .padding(horizontal = LocalThreadWindowInfo.current.pageHorizontalPadding, vertical = 8.dp),
                    )
                }
                SecondaryTabRow(
                    selectedTabIndex = state.currentTab.ordinal,
                    modifier = Modifier.fillMaxWidth().widthIn(max = Dimens.contentMaxWidth)
                        .align(Alignment.CenterHorizontally),
                ) {
                    UserDetailContract.Tab.entries.forEachIndexed { index, tab ->
                        Tab(
                            selected = state.currentTab.ordinal == index,
                            onClick = {
                                coroutineScope.launch {
                                    pagerState.animateScrollToPage(index)
                                }
                            },
                            text = {
                                Text(
                                    text = when (tab) {
                                        UserDetailContract.Tab.Topics -> stringResource(Res.string.s_1f63c99409)
                                        UserDetailContract.Tab.Comments -> stringResource(Res.string.post_page_reply)
                                    }
                                )
                            }
                        )
                    }
                }
                HorizontalPager(
                    state = pagerState,
                    modifier = Modifier.fillMaxSize().widthIn(max = Dimens.contentMaxWidth)
                        .align(Alignment.CenterHorizontally),
                ) { page ->
                    when (UserDetailContract.Tab.entries[page]) {
                        UserDetailContract.Tab.Topics -> {
                            state.topics?.let { flow ->
                                val topics = flow.collectAsLazyPagingItems()
                                UserTopicsTab(
                                    topics = topics,
                                    onTopicClick = { topic ->
                                        navigator.push(TopicDetailPage(threadId = topic.id))
                                    },
                                    onImageClick = { img ->
                                        navigator.push(
                                            ImagePreviewPage(
                                                ImagePreviewViewModelParams(
                                                    initialImages = listOf(img),
                                                )
                                            )
                                        )
                                    },
                                )
                            }
                        }

                        UserDetailContract.Tab.Comments -> {
                            state.comments?.let { flow ->
                                val replies = flow.collectAsLazyPagingItems()
                                UserCommentsTab(
                                    replies = replies,
                                    onOpenTopic = { threadId ->
                                        navigator.push(TopicDetailPage(threadId = threadId))
                                    },
                                    onImageClick = { img ->
                                        navigator.push(
                                            ImagePreviewPage(
                                                ImagePreviewViewModelParams(initialImages = listOf(img)),
                                            )
                                        )
                                    },
                                    onUserClick = { memberHash ->
                                        navigator.push(UserDetailPage(sourceId, memberHash))
                                    },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
