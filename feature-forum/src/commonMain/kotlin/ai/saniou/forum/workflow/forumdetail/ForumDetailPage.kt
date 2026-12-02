package ai.saniou.forum.workflow.forumdetail

import ai.saniou.coreui.atoms.ThreadAvatar
import ai.saniou.coreui.atoms.ThreadButton
import ai.saniou.coreui.atoms.ThreadButtonVariant
import ai.saniou.coreui.atoms.ThreadCard
import ai.saniou.coreui.atoms.ThreadTag
import ai.saniou.coreui.atoms.ThreadTone
import ai.saniou.coreui.foundation.spacing
import ai.saniou.coreui.patterns.ThreadSection
import ai.saniou.coreui.patterns.ThreadStateHost
import ai.saniou.coreui.widgets.ThreadDetailScaffold
import ai.saniou.forum.ui.components.ForumRulesDialog
import ai.saniou.forum.ui.components.TopicCard
import ai.saniou.forum.workflow.forumdetail.ForumDetailContract.Event
import ai.saniou.thread.domain.model.forum.ForumDetail
import ai.saniou.thread.domain.model.forum.ForumMember
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import cafe.adriel.voyager.core.model.rememberScreenModel
import cafe.adriel.voyager.core.screen.Screen
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.currentOrThrow
import org.kodein.di.compose.localDI
import org.kodein.di.direct
import org.kodein.di.factory
import org.jetbrains.compose.resources.stringResource
import thread.feature_forum.generated.resources.Res
import thread.feature_forum.generated.resources.forum_detail_followed
import thread.feature_forum.generated.resources.forum_detail_intro_empty
import thread.feature_forum.generated.resources.forum_detail_level
import thread.feature_forum.generated.resources.forum_detail_member_preview
import thread.feature_forum.generated.resources.forum_detail_members
import thread.feature_forum.generated.resources.forum_detail_threads
import thread.feature_forum.generated.resources.forum_detail_title
import thread.feature_forum.generated.resources.topic_action_rules
import thread.feature_forum.generated.resources.topic_hub_related_threads

/**
 * Read-only forum profile reached from the forum list / topic header.
 * Mirrors Tieba `getforumdetail` (intro, counts, user level, member preview, hot threads).
 */
data class ForumDetailPage(
    val sourceId: String,
    val channelId: String,
    val forumName: String = "",
) : Screen {

    @Composable
    override fun Content() {
        val navigator = LocalNavigator.currentOrThrow
        val di = localDI()
        val viewModel: ForumDetailViewModel = rememberScreenModel(tag = "$sourceId|forum|$channelId") {
            di.direct.factory<ForumDetailViewModelParams, ForumDetailViewModel>()(
                ForumDetailViewModelParams(
                    sourceId = sourceId,
                    channelId = channelId,
                    forumName = forumName,
                ),
            )
        }
        val state by viewModel.state.collectAsStateWithLifecycle()

        LaunchedEffect(viewModel) {
            viewModel.effect.collect { effect ->
                when (effect) {
                    is ForumDetailContract.Effect.NavigateToThread ->
                        navigator.push(
                            ai.saniou.forum.workflow.topicdetail.TopicDetailPage(effect.topicId),
                        )
                }
            }
        }

        ThreadDetailScaffold(
            title = state.forumName.takeIf(String::isNotBlank)
                ?: stringResource(Res.string.forum_detail_title),
            eyebrow = stringResource(Res.string.forum_detail_title),
            subtitle = state.detail?.memberCount?.let {
                stringResource(Res.string.forum_detail_members, it.toString())
            } ?: state.channelId,
            onBack = navigator::pop,
        ) { paddingValues ->
            ThreadStateHost(
                state = state.toThreadUiState(onRetry = { viewModel.onEvent(Event.Retry) }),
                modifier = Modifier.fillMaxSize().padding(paddingValues),
                content = { detail, _ ->
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(MaterialTheme.spacing.md),
                        verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.listGap),
                    ) {
                        item(key = "forum-profile") {
                            ForumProfileCard(
                                detail = detail,
                                supportsRules = state.supportsRules,
                                onOpenRules = { viewModel.onEvent(Event.LoadRules) },
                            )
                        }
                        if (detail.members.isNotEmpty()) {
                            item(key = "forum-members") {
                                ThreadSection(
                                    title = stringResource(Res.string.forum_detail_member_preview),
                                ) {
                                    MemberPreviewRow(detail.members)
                                }
                            }
                        }
                        if (detail.threads.isNotEmpty()) {
                            item(key = "forum-threads-title") {
                                Text(
                                    text = stringResource(Res.string.topic_hub_related_threads),
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                            }
                            items(detail.threads, key = { it.id }) { topic ->
                                TopicCard(
                                    topic = topic,
                                    onClick = { viewModel.onEvent(Event.OpenThread(topic.id)) },
                                    showChannelBadge = false,
                                )
                            }
                        }
                    }
                },
            )
        }

        if (state.showRules) {
            ForumRulesDialog(
                rules = state.rules,
                isLoading = state.isLoadingRules,
                onDismiss = { viewModel.onEvent(Event.HideRules) },
            )
        }
    }

}

@Composable
private fun ForumProfileCard(
    detail: ForumDetail,
    supportsRules: Boolean,
    onOpenRules: () -> Unit,
) {
    val spacing = MaterialTheme.spacing
    ThreadCard(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(spacing.lg),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.md),
        ) {
            ThreadAvatar(
                contentDescription = detail.forumName,
                url = detail.avatarUrl,
                name = detail.forumName,
                size = ai.saniou.coreui.atoms.ThreadAvatarSize.Lg,
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(spacing.xxs),
            ) {
                Text(
                    text = detail.displayName ?: detail.forumName,
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(spacing.xs)) {
                    detail.memberCount?.let {
                        ThreadTag(
                            text = stringResource(Res.string.forum_detail_members, it.toString()),
                            tone = ThreadTone.Brand,
                        )
                    }
                    detail.threadCount?.let {
                        ThreadTag(
                            text = stringResource(Res.string.forum_detail_threads, it.toString()),
                            tone = ThreadTone.Neutral,
                        )
                    }
                }
            }
        }
        Text(
            text = detail.intro?.takeIf(String::isNotBlank)
                ?: stringResource(Res.string.forum_detail_intro_empty),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = spacing.md),
        )
        Row(
            modifier = Modifier.padding(top = spacing.md),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.xs),
        ) {
            detail.level?.let { level ->
                ThreadTag(
                    text = stringResource(
                        Res.string.forum_detail_level,
                        detail.levelName?.takeIf(String::isNotBlank) ?: level.toString(),
                    ),
                    tone = ThreadTone.Success,
                )
            }
            if (detail.isFollowed) {
                ThreadTag(
                    text = stringResource(Res.string.forum_detail_followed),
                    tone = ThreadTone.Brand,
                )
            }
        }
        if (supportsRules) {
            ThreadButton(
                onClick = onOpenRules,
                text = stringResource(Res.string.topic_action_rules),
                variant = ThreadButtonVariant.Secondary,
                leadingIcon = {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.List,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                },
                modifier = Modifier.padding(top = spacing.md),
            )
        }
    }
}

@Composable
private fun MemberPreviewRow(members: List<ForumMember>) {
    Row(
        modifier = Modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.xs),
    ) {
        members.take(6).forEach { member ->
            ThreadTag(
                text = member.level?.let { "${member.name} Lv.$it" } ?: member.name,
                tone = ThreadTone.Neutral,
            )
        }
    }
}
