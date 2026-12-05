package ai.saniou.forum.workflow.post

import ai.saniou.coreui.atoms.ThreadButton
import ai.saniou.coreui.atoms.ThreadCard
import ai.saniou.coreui.atoms.ThreadChip
import ai.saniou.coreui.atoms.ThreadIconButton
import ai.saniou.coreui.atoms.ThreadIconButtonVariant
import ai.saniou.coreui.atoms.ThreadTextField
import ai.saniou.coreui.foundation.spacing
import ai.saniou.coreui.foundation.threadColors
import ai.saniou.coreui.theme.Dimens
import ai.saniou.coreui.theme.threadTweenSpec
import ai.saniou.coreui.v2.content.ThreadEmoticonDataV2
import ai.saniou.thread.domain.model.forum.PostAttachment
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.EmojiEmotions
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardHide
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SecondaryTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import org.jetbrains.compose.resources.stringResource
import thread.feature_forum.generated.resources.Res
import thread.feature_forum.generated.resources.more_options
import thread.feature_forum.generated.resources.post_page_add_image
import thread.feature_forum.generated.resources.post_page_dice
import thread.feature_forum.generated.resources.post_page_dice_end
import thread.feature_forum.generated.resources.post_page_dice_insert
import thread.feature_forum.generated.resources.post_page_dice_start
import thread.feature_forum.generated.resources.post_page_emoticon
import thread.feature_forum.generated.resources.post_page_hide_keyboard
import thread.feature_forum.generated.resources.post_page_remove_image
import thread.feature_forum.generated.resources.post_page_success
import thread.feature_forum.generated.resources.post_page_watermark
import thread.feature_forum.generated.resources.s_50783db68a
import thread.feature_forum.generated.resources.s_61bd8c129c

/**
 * Attachment strip under the composer: thumbnail placeholder, file name,
 * remove affordance and the watermark toggle.
 */
@Composable
internal fun PostImagePreviewSection(
    attachment: PostAttachment,
    watermarkEnabled: Boolean,
    onToggleWatermark: (Boolean) -> Unit,
    onRemoveImage: () -> Unit,
) {
    val spacing = MaterialTheme.spacing
    Column(modifier = Modifier.padding(horizontal = spacing.xl)) {
        Box(
            modifier = Modifier
                .size(100.dp)
                .clip(RoundedCornerShape(Dimens.corner_radius_medium))
                .background(MaterialTheme.colorScheme.surfaceVariant)
        ) {
            Icon(
                Icons.Default.Image,
                contentDescription = null,
                modifier = Modifier.align(Alignment.Center),
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = attachment.fileName,
                style = MaterialTheme.typography.labelSmall,
                maxLines = 2,
                modifier = Modifier.align(Alignment.BottomCenter).padding(spacing.xs),
            )
            ThreadIconButton(
                onClick = onRemoveImage,
                contentDescription = stringResource(Res.string.post_page_remove_image),
                variant = ThreadIconButtonVariant.Ghost,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .background(MaterialTheme.threadColors.overlayScrim, CircleShape),
            ) {
                Icon(
                    Icons.Default.Close,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.surface,
                    modifier = Modifier.size(spacing.lg),
                )
            }
        }
        Spacer(modifier = Modifier.height(spacing.sm))
        ThreadChip(
            label = stringResource(Res.string.post_page_watermark),
            onClick = { onToggleWatermark(!watermarkEnabled) },
            selected = watermarkEnabled,
            leadingIcon = if (watermarkEnabled) {
                {
                    Icon(
                        Icons.Default.Image,
                        contentDescription = null,
                        modifier = Modifier.size(spacing.md)
                    )
                }
            } else {
                null
            },
        )
    }
}

/**
 * Bottom editor bar plus the emoticon / dice panels it can expand.
 */
@Composable
internal fun PostEditorToolbar(
    showEmoticonPicker: Boolean,
    showDiceInputs: Boolean,
    showMoreOptions: Boolean,
    canPickAttachment: Boolean,
    onPickAttachment: () -> Unit,
    onEvent: (PostContract.Event) -> Unit,
) {
    val focusManager = LocalFocusManager.current

    Column {
        // Toolbar Actions
        ThreadCard(
            shape = RoundedCornerShape(
                topStart = Dimens.corner_radius_extra_large,
                topEnd = Dimens.corner_radius_extra_large,
            ),
            contentPadding = PaddingValues(0.dp),
        ) {
            Column {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = Dimens.padding_small, vertical = 6.dp)
                        .navigationBarsPadding(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Left Group: Functional
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        ThreadIconButton(
                            onClick = { onEvent(PostContract.Event.ToggleMoreOptions) },
                            contentDescription = stringResource(Res.string.more_options),
                            variant = ThreadIconButtonVariant.Ghost,
                        ) {
                            Icon(
                                if (showMoreOptions) Icons.Default.KeyboardArrowDown else Icons.Default.Add,
                                contentDescription = null,
                                tint = if (showMoreOptions) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                            )
                        }
                        ThreadIconButton(
                            icon = Icons.Default.AddPhotoAlternate,
                            contentDescription = stringResource(Res.string.post_page_add_image),
                            onClick = onPickAttachment,
                            variant = ThreadIconButtonVariant.Ghost,
                            enabled = canPickAttachment,
                        )
                        ThreadIconButton(
                            onClick = { onEvent(PostContract.Event.ToggleEmoticonPicker) },
                            contentDescription = stringResource(Res.string.post_page_emoticon),
                            variant = ThreadIconButtonVariant.Ghost,
                        ) {
                            Icon(
                                Icons.Default.EmojiEmotions,
                                contentDescription = null,
                                tint = if (showEmoticonPicker) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                            )
                        }
                    }

                    // Right Group: Keyboard Control
                    ThreadIconButton(
                        icon = Icons.Default.KeyboardHide,
                        contentDescription = stringResource(Res.string.post_page_hide_keyboard),
                        onClick = { focusManager.clearFocus() },
                        variant = ThreadIconButtonVariant.Ghost,
                    )
                }
            }
        }

        // Expanded Panels (Emoticon / Dice)
        AnimatedVisibility(visible = showEmoticonPicker) {
            PostEmoticonPicker(onEmoticonSelected = {
                onEvent(PostContract.Event.InsertContent(it))
            })
        }

        AnimatedVisibility(visible = showDiceInputs) {
            PostDiceInputPanel(
                onInsert = { start, end ->
                    onEvent(PostContract.Event.InsertContent("[$start-$end]"))
                    onEvent(PostContract.Event.ToggleDiceInputs)
                }
            )
        }
    }
}

/** Dice range insert panel shown from the composer toolbar. */
@Composable
internal fun PostDiceInputPanel(onInsert: (String, String) -> Unit) {
    var start by remember { mutableStateOf("1") }
    var end by remember { mutableStateOf("100") }
    val isDiceInputValid = start.toIntOrNull() != null && end.toIntOrNull() != null

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surface)
            .padding(Dimens.padding_medium)
            .navigationBarsPadding()
    ) {
        Text(
            stringResource(Res.string.post_page_dice),
            style = MaterialTheme.typography.titleSmall
        )
        Spacer(modifier = Modifier.height(Dimens.padding_small))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Dimens.padding_small)
        ) {
            ThreadTextField(
                value = start,
                onValueChange = { value -> start = value.filter { it.isDigit() } },
                label = stringResource(Res.string.post_page_dice_start),
                modifier = Modifier.weight(1f),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            )
            Text("-")
            ThreadTextField(
                value = end,
                onValueChange = { value -> end = value.filter { it.isDigit() } },
                label = stringResource(Res.string.post_page_dice_end),
                modifier = Modifier.weight(1f),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            )
            ThreadButton(
                onClick = { onInsert(start, end) },
                enabled = isDiceInputValid,
                text = stringResource(Res.string.post_page_dice_insert),
            )
        }
    }
}

/** Emoticon grid grouped by category tabs. */
@Composable
internal fun PostEmoticonPicker(onEmoticonSelected: (String) -> Unit) {
    var selectedTabIndex by remember { mutableStateOf(0) }
    val groupKeys = ThreadEmoticonDataV2.kaomojiGroups.keys.toList()
    val titles = groupKeys.map { key ->
        when (key) {
            "common" -> stringResource(Res.string.s_50783db68a)
            "kaomoji" -> stringResource(Res.string.s_61bd8c129c)
            else -> key
        }
    }

    Column(
        modifier = Modifier
            .background(MaterialTheme.colorScheme.surface)
            .navigationBarsPadding()
    ) {
        SecondaryTabRow(selectedTabIndex = selectedTabIndex) {
            titles.forEachIndexed { index, title ->
                Tab(
                    selected = selectedTabIndex == index,
                    onClick = { selectedTabIndex = index },
                    text = { Text(title) }
                )
            }
        }
        Box(modifier = Modifier.heightIn(max = 250.dp)) {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 60.dp),
                contentPadding = PaddingValues(Dimens.padding_small)
            ) {
                items(ThreadEmoticonDataV2.kaomojiGroups.values.toList()[selectedTabIndex]) { emoticon ->
                    // LazyVerticalGrid uses LazyGridItemScope — no LazyItemScope.animateItem.
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .clip(RoundedCornerShape(Dimens.corner_radius_medium))
                            .clickable { onEmoticonSelected(emoticon) }
                            .padding(Dimens.padding_small)
                    ) {
                        Text(
                            text = emoticon,
                            style = MaterialTheme.typography.bodyMedium,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}

/** Centred success card shown after the post is accepted. */
@Composable
internal fun PostSuccessOverlay(visible: Boolean, modifier: Modifier = Modifier) {
    val spacing = MaterialTheme.spacing
    AnimatedVisibility(
        visible = visible,
        modifier = modifier,
        enter = fadeIn(animationSpec = threadTweenSpec()) +
            scaleIn(animationSpec = threadTweenSpec(), initialScale = 0.92f),
        exit = fadeOut(animationSpec = threadTweenSpec()) +
            scaleOut(animationSpec = threadTweenSpec(), targetScale = 0.92f),
    ) {
        ThreadCard(
            modifier = Modifier.padding(horizontal = spacing.xl, vertical = spacing.lg),
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(spacing.md),
            ) {
                androidx.compose.material3.Surface(
                    shape = MaterialTheme.shapes.extraLarge,
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.85f),
                ) {
                    Icon(
                        imageVector = Icons.Default.CheckCircle,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(spacing.md).size(spacing.xl),
                    )
                }
                Text(
                    text = stringResource(Res.string.post_page_success),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
        }
    }
}

/** Scrim + spinner that blocks input while the post is being submitted. */
@Composable
internal fun PostLoadingOverlay(visible: Boolean, modifier: Modifier = Modifier) {
    if (visible) {
        Box(
            modifier = modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.5f))
                .clickable(enabled = false) {}, // Block interaction
            contentAlignment = Alignment.Center
        ) {
            CircularProgressIndicator()
        }
    }
}
