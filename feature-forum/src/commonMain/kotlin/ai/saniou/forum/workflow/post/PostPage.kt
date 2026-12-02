package ai.saniou.forum.workflow.post

import ai.saniou.coreui.atoms.ThreadButton
import ai.saniou.coreui.atoms.ThreadButtonVariant
import ai.saniou.coreui.atoms.ThreadIconButton
import ai.saniou.coreui.atoms.ThreadIconButtonVariant
import ai.saniou.coreui.atoms.ThreadTextField
import ai.saniou.coreui.layout.LocalThreadWindowInfo
import ai.saniou.coreui.patterns.ThreadConfirmDialog
import ai.saniou.coreui.theme.Dimens
import ai.saniou.coreui.widgets.ThreadDetailScaffold
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import cafe.adriel.voyager.core.model.rememberScreenModel
import cafe.adriel.voyager.core.screen.Screen
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.currentOrThrow
import org.kodein.di.compose.localDI
import org.kodein.di.direct
import org.kodein.di.factory
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import thread.feature_forum.generated.resources.Res
import thread.feature_forum.generated.resources.*

data class PostPage(
    val sourceId: String,
    val channelId: String? = null,
    val topicId: String? = null,
    val forumName: String? = null,
    val quotePostId: String? = null,
    val replyUserId: String? = null,
    val replyPreview: String? = null,
) : Screen {
    @Composable
    override fun Content() {
        val navigator = LocalNavigator.currentOrThrow
        val di = localDI()
        val viewModel: PostViewModel = rememberScreenModel(
            tag = "$sourceId:$channelId:$topicId:q:${quotePostId.orEmpty()}",
        ) {
            di.direct.factory<PostViewModelParams, PostViewModel>()(
                PostViewModelParams(
                    sourceId = sourceId,
                    channelId = channelId,
                    topicId = topicId,
                    forumName = forumName,
                    quotePostId = quotePostId,
                    replyUserId = replyUserId,
                    replyPreview = replyPreview,
                ),
            )
        }
        val state by viewModel.state.collectAsStateWithLifecycle()
        val snackbarHostState = remember { SnackbarHostState() }
        val imagePickErrorMsg = stringResource(Res.string.s_323931b66a)
        val scrollState = rememberScrollState()
        val contentFocusRequester = remember { FocusRequester() }
        val scope = rememberCoroutineScope()
        val attachmentPicker = LocalAttachmentPicker.current
        val supportsAttachments = state.supportsAttachments
        val isFloorReply = !quotePostId.isNullOrBlank()
        var showDiscardConfirm by remember { mutableStateOf(false) }

        LaunchedEffect(Unit) {
            viewModel.effect.collect { effect ->
                when (effect) {
                    is PostContract.Effect.ShowSnackbar -> snackbarHostState.showSnackbar(effect.message)
                    PostContract.Effect.NavigateBack -> navigator.pop()
                }
            }
        }

        // Auto focus on content
        LaunchedEffect(Unit) {
            contentFocusRequester.requestFocus()
        }

        if (state.showConfirmDialog) {
            ThreadConfirmDialog(
                title = stringResource(Res.string.post_page_send_confirm_title),
                message = stringResource(Res.string.post_page_send_confirm_message),
                confirmLabel = stringResource(Res.string.post_page_send_confirm_yes),
                onConfirm = { viewModel.onEvent(PostContract.Event.Submit) },
                onDismiss = { viewModel.onEvent(PostContract.Event.ToggleConfirmDialog) },
                dismissLabel = stringResource(Res.string.post_page_send_confirm_no),
            )
        }

        if (showDiscardConfirm) {
            ThreadConfirmDialog(
                title = stringResource(Res.string.s_4d4e5130dc),
                message = stringResource(Res.string.post_page_discard_confirm_message),
                confirmLabel = stringResource(Res.string.s_4d4e5130dc),
                onConfirm = {
                    showDiscardConfirm = false
                    viewModel.onEvent(PostContract.Event.DiscardDraft)
                },
                onDismiss = { showDiscardConfirm = false },
                danger = true,
            )
        }

        val error = state.error
        if (error != null) {
            val errorText = when (error) {
                is PostError.Text -> error.text
                PostError.DraftSaveFailed -> stringResource(Res.string.s_f95134f690)
            }
            androidx.compose.material3.AlertDialog(
                onDismissRequest = { viewModel.onEvent(PostContract.Event.ClearError) },
                title = { Text(text = stringResource(Res.string.post_page_error_title)) },
                text = { Text(text = errorText) },
                confirmButton = {
                    ThreadButton(
                        onClick = { viewModel.onEvent(PostContract.Event.ClearError) },
                        text = stringResource(Res.string.post_page_error_ok),
                        variant = ThreadButtonVariant.Ghost,
                    )
                },
                icon = { Icon(Icons.Default.Close, contentDescription = null) }
            )
        }

        val title = when {
            isFloorReply -> stringResource(Res.string.post_page_reply_floor)
            topicId != null -> stringResource(Res.string.post_page_reply)
            else -> stringResource(Res.string.post_page_new_post, state.forumName)
        }
        val canSend = state.canSubmit
        val subtitle = when {
            isFloorReply -> replyPreview?.takeIf { it.isNotBlank() }
                ?: stringResource(Res.string.s_fcd8a7e687, topicId.orEmpty())
            topicId == null -> stringResource(Res.string.s_5ad2e65cbd, state.forumName)
            else -> stringResource(Res.string.s_fcd8a7e687, topicId)
        }

        ThreadDetailScaffold(
            title = title,
            eyebrow = stringResource(Res.string.eyebrow_composer),
            subtitle = subtitle,
            onBack = { viewModel.onEvent(PostContract.Event.Close) },
            actions = {
                if (state.showsDraftActions) {
                    Text(
                        if (state.isDraftSaving) stringResource(Res.string.s_6644f06197) else stringResource(Res.string.s_9d84cfe84d),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    ThreadIconButton(
                        icon = Icons.Default.DeleteOutline,
                        contentDescription = stringResource(Res.string.s_4d4e5130dc),
                        onClick = { showDiscardConfirm = true },
                        variant = ThreadIconButtonVariant.Ghost,
                    )
                }
                if (!state.isLoading && !state.isSuccess) {
                    ThreadButton(
                        onClick = { viewModel.onEvent(PostContract.Event.ToggleConfirmDialog) },
                        enabled = canSend,
                        text = stringResource(Res.string.post_page_send),
                    )
                }
            },
            bottomBar = {
                PostEditorToolbar(
                    showEmoticonPicker = state.showEmoticonPicker,
                    showDiceInputs = state.showDiceInputs,
                    showMoreOptions = state.showMoreOptions,
                    canPickAttachment = supportsAttachments && attachmentPicker != null,
                    onPickAttachment = onPickAttachment@{
                        val picker = attachmentPicker ?: return@onPickAttachment
                        scope.launch {
                            runCatching { picker.pickImage() }.fold(
                                onSuccess = { attachment ->
                                    attachment?.let { viewModel.onEvent(PostContract.Event.UpdateImage(it)) }
                                },
                                onFailure = { error ->
                                    snackbarHostState.showSnackbar(error.message ?: imagePickErrorMsg)
                                },
                            )
                        }
                    },
                    onEvent = viewModel::onEvent,
                )
            },
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            contentWindowInsets = WindowInsets.ime,
        ) { innerPadding ->
            Box(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .widthIn(max = Dimens.readingMaxWidth)
                        .align(Alignment.TopCenter)
                        .verticalScroll(scrollState)
                        .padding(horizontal = LocalThreadWindowInfo.current.pageHorizontalPadding)
                ) {
                    // Extended Options Header
                    AnimatedVisibility(visible = state.showMoreOptions) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = Dimens.padding_medium)
                                .clip(MaterialTheme.shapes.large)
                                .background(MaterialTheme.colorScheme.surfaceContainerLow)
                                .padding(Dimens.padding_medium),
                            verticalArrangement = Arrangement.spacedBy(Dimens.padding_small),
                        ) {
                            if (topicId == null) { // New Thread Options
                                ThreadTextField(
                                    value = state.postBody.title ?: "",
                                    onValueChange = {
                                        viewModel.onEvent(
                                            PostContract.Event.UpdateTitle(
                                                it
                                            )
                                        )
                                    },
                                    label = stringResource(Res.string.post_page_title_optional),
                                    modifier = Modifier.fillMaxWidth(),
                                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next)
                                )
                                Spacer(modifier = Modifier.height(Dimens.padding_small))
                            }
                            ThreadTextField(
                                value = state.postBody.name ?: "",
                                onValueChange = { viewModel.onEvent(PostContract.Event.UpdateName(it)) },
                                label = stringResource(Res.string.post_page_name_optional),
                                modifier = Modifier.fillMaxWidth(),
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next)
                            )
                        }
                    }

                    // Main Content
                    ThreadTextField(
                        value = state.content.text,
                        onValueChange = { text ->
                            viewModel.onEvent(
                                PostContract.Event.UpdateContent(
                                    androidx.compose.ui.text.input.TextFieldValue(
                                        text = text,
                                        selection = androidx.compose.ui.text.TextRange(text.length),
                                    ),
                                ),
                            )
                        },
                        appearance = ai.saniou.coreui.atoms.ThreadTextFieldAppearance.Borderless,
                        placeholder = stringResource(Res.string.post_page_content),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 200.dp)
                            .focusRequester(contentFocusRequester),
                        singleLine = false,
                    )

                    // Image Preview Area
                    state.postBody.attachment?.let { attachment ->
                        PostImagePreviewSection(
                            attachment = attachment,
                            watermarkEnabled = state.postBody.water,
                            onToggleWatermark = {
                                viewModel.onEvent(
                                    PostContract.Event.ToggleWater(
                                        it
                                    )
                                )
                            },
                            onRemoveImage = { viewModel.onEvent(PostContract.Event.UpdateImage(null)) }
                        )
                    }

                    Spacer(modifier = Modifier.height(Dimens.padding_large))
                }

                // Success Overlay
                PostSuccessOverlay(
                    visible = state.isSuccess,
                    modifier = Modifier.align(Alignment.Center),
                )

                // Loading Overlay
                PostLoadingOverlay(visible = state.isLoading)
            }
        }
    }
}
